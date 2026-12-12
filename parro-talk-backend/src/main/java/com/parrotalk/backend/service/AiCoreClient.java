package com.parrotalk.backend.service;

import com.parrotalk.backend.ai.AiFeature;
import com.parrotalk.backend.ai.AiUsageContext;
import com.parrotalk.backend.ai.AiUsageRecorder;
import com.parrotalk.backend.config.ChatModelProvider;
import com.parrotalk.backend.config.ChatModelProviderRegistry;
import com.parrotalk.backend.dto.ChatModelNode;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.ratelimit.GroqRateLimiter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

/**
 * Generic AI client service providing structured prompt execution,
 * automatic key/model rotation on failure, optional multi-provider fallback,
 * Groq rate-limit protection, and post-processing validation.
 *
 * <p>Each failed attempt quarantines bad/rate-limited keys when applicable and
 * rotates to the next healthy API key/model.
 *
 * @author MinhTuMTN
 */
@Component
@Slf4j
public class AiCoreClient {

    /** Minimum retry attempts when rotating within a single provider */
    private static final int DEFAULT_MIN_ATTEMPTS = 3;

    /** Maximum retry attempts when rotating within a single provider */
    private static final int DEFAULT_MAX_ATTEMPTS = 15;

    /** Maximum retry attempts on a provider before falling back to the next provider */
    private static final int DEFAULT_FALLBACK_PROVIDER_MAX_ATTEMPTS = 2;

    /** Backoff base duration in milliseconds when retrying a single-key provider */
    private static final long SAME_KEY_BACKOFF_MS = 200L;

    /** Provider identifiers used for routing and rate limiting */
    private static final String PROVIDER_GROQ = "groq";
    private static final String PROVIDER_GEMINI_VOCAB = "gemini-vocab";
    private static final String PROVIDER_GEMINI = "gemini";
    private static final String PROVIDER_DEFAULT = "default";

    /** Fallback label when model or key metadata is unavailable */
    private static final String UNKNOWN_VALUE = "unknown";

    /** Primary/default chat model provider pool */
    private final ChatModelProvider chatModelProvider;

    /** Optional multi-provider registry for cross-provider fallback */
    @Nullable
    private final ChatModelProviderRegistry providerRegistry;

    /** Optional global rate limiter protecting Groq API calls */
    @Nullable
    private final GroqRateLimiter groqRateLimiter;

    /** Optional recorder for AI token usage statistics */
    @Nullable
    private final AiUsageRecorder usageRecorder;

    public AiCoreClient(
            ChatModelProvider chatModelProvider,
            @Nullable ChatModelProviderRegistry providerRegistry,
            @Nullable GroqRateLimiter groqRateLimiter) {
        this(chatModelProvider, providerRegistry, groqRateLimiter, null);
    }

    @Autowired
    public AiCoreClient(
            ChatModelProvider chatModelProvider,
            @Autowired(required = false) @Nullable ChatModelProviderRegistry providerRegistry,
            @Autowired(required = false) @Nullable GroqRateLimiter groqRateLimiter,
            @Autowired(required = false) @Nullable AiUsageRecorder usageRecorder) {
        this.chatModelProvider = chatModelProvider;
        this.providerRegistry = providerRegistry;
        this.groqRateLimiter = groqRateLimiter;
        this.usageRecorder = usageRecorder;
    }

    /**
     * Executes an AI prompt with the given system and user prompts on the default provider,
     * parses the output into the specified target class, and applies a custom validator/mapper.
     *
     * @param systemPrompt system instruction prompt
     * @param userPrompt   user input prompt
     * @param responseType target DTO class for structured output parsing
     * @param validator    post-processing validator/mapper applied to parsed entity
     * @param <T>          raw structured output type
     * @param <R>          validated return type
     * @return validated result payload
     */
    public <T, R> R callAndValidate(
            String systemPrompt,
            String userPrompt,
            Class<T> responseType,
            Function<T, R> validator) {
        return callAndValidateWithMetadata(systemPrompt, userPrompt, responseType, validator).data();
    }

    /**
     * Executes an AI prompt using the specified ordered provider chain (falling back to the next
     * provider when all attempts on the current provider fail or when a provider has no keys).
     *
     * @param providerOrder ordered list of provider names to try
     * @param systemPrompt  system instruction prompt
     * @param userPrompt    user input prompt
     * @param responseType  target DTO class for structured output parsing
     * @param validator     post-processing validator/mapper applied to parsed entity
     * @param <T>           raw structured output type
     * @param <R>           validated return type
     * @return validated result payload
     */
    public <T, R> R callAndValidate(
            List<String> providerOrder,
            String systemPrompt,
            String userPrompt,
            Class<T> responseType,
            Function<T, R> validator) {
        return callAndValidateWithMetadata(providerOrder, systemPrompt, userPrompt, responseType, validator).data();
    }

    /**
     * Executes an AI prompt on the default provider and returns both the validated payload and provider/model metadata.
     *
     * @param systemPrompt system instruction prompt
     * @param userPrompt   user input prompt
     * @param responseType target DTO class for structured output parsing
     * @param validator    post-processing validator/mapper applied to parsed entity
     * @param <T>          raw structured output type
     * @param <R>          validated return type
     * @return {@link AiCallResult} containing validated data and provider/model identifier
     */
    public <T, R> AiCallResult<R> callAndValidateWithMetadata(
            String systemPrompt,
            String userPrompt,
            Class<T> responseType,
            Function<T, R> validator) {
        if (hasMultiProviderRegistry()) {
            return executeWithProviderFallback(
                    buildDefaultProviderChain(),
                    responseType.getSimpleName(),
                    node -> prompt(node, systemPrompt, userPrompt).responseEntity(responseType),
                    validator);
        }
        String defaultName = providerRegistry != null ? providerRegistry.getDefaultProviderName() : PROVIDER_DEFAULT;
        return executeWithRotation(
                defaultName,
                chatModelProvider,
                responseType.getSimpleName(),
                node -> prompt(node, systemPrompt, userPrompt).responseEntity(responseType),
                validator);
    }

    /**
     * Executes an AI prompt using the specified ordered provider chain and returns validated payload + provider/model metadata.
     *
     * @param providerOrder ordered list of provider names to try
     * @param systemPrompt  system instruction prompt
     * @param userPrompt    user input prompt
     * @param responseType  target DTO class for structured output parsing
     * @param validator     post-processing validator/mapper applied to parsed entity
     * @param <T>           raw structured output type
     * @param <R>           validated return type
     * @return {@link AiCallResult} containing validated data and provider/model identifier
     */
    public <T, R> AiCallResult<R> callAndValidateWithMetadata(
            List<String> providerOrder,
            String systemPrompt,
            String userPrompt,
            Class<T> responseType,
            Function<T, R> validator) {
        return executeWithProviderFallback(
                providerOrder,
                responseType.getSimpleName(),
                node -> prompt(node, systemPrompt, userPrompt).responseEntity(responseType),
                validator);
    }

    /**
     * Executes an AI prompt with generic return types (e.g. {@code List<T>}, {@code Map<K, V>})
     * on the default provider, parses the output using {@link ParameterizedTypeReference},
     * and applies a custom validator/mapper.
     *
     * @param systemPrompt system instruction prompt
     * @param userPrompt   user input prompt
     * @param responseType generic parameterized type reference
     * @param validator    post-processing validator/mapper applied to parsed entity
     * @param <T>          raw structured output type
     * @param <R>          validated return type
     * @return validated result payload
     */
    public <T, R> R callAndValidate(
            String systemPrompt,
            String userPrompt,
            ParameterizedTypeReference<T> responseType,
            Function<T, R> validator) {
        if (hasMultiProviderRegistry()) {
            return executeWithProviderFallback(
                    buildDefaultProviderChain(),
                    responseType.getType().getTypeName(),
                    node -> prompt(node, systemPrompt, userPrompt).responseEntity(responseType),
                    validator).data();
        }
        String defaultName = providerRegistry != null ? providerRegistry.getDefaultProviderName() : PROVIDER_DEFAULT;
        return executeWithRotation(
                defaultName,
                chatModelProvider,
                responseType.getType().getTypeName(),
                node -> prompt(node, systemPrompt, userPrompt).responseEntity(responseType),
                validator).data();
    }

    /**
     * Executes an AI prompt with generic return types using the specified ordered provider chain.
     *
     * @param providerOrder ordered list of provider names to try
     * @param systemPrompt  system instruction prompt
     * @param userPrompt    user input prompt
     * @param responseType  generic parameterized type reference
     * @param validator     post-processing validator/mapper applied to parsed entity
     * @param <T>           raw structured output type
     * @param <R>           validated return type
     * @return validated result payload
     */
    public <T, R> R callAndValidate(
            List<String> providerOrder,
            String systemPrompt,
            String userPrompt,
            ParameterizedTypeReference<T> responseType,
            Function<T, R> validator) {
        return executeWithProviderFallback(
                providerOrder,
                responseType.getType().getTypeName(),
                node -> prompt(node, systemPrompt, userPrompt).responseEntity(responseType),
                validator).data();
    }

    /**
     * Executes a multimodal vision AI prompt with attached JPEG page images using the specified ordered
     * provider chain, parses the output into the specified target class, and applies a custom validator.
     *
     * @param providerOrder ordered provider names
     * @param systemPrompt  system prompt text
     * @param userPrompt    user prompt text
     * @param jpegPages     ordered JPEG page byte arrays to attach as vision media
     * @param responseType  target response class
     * @param validator     validator/mapper for the parsed entity
     * @param <T>           raw response entity type
     * @param <R>           validated return type
     * @return validated response value
     */
    public <T, R> R callVisionAndValidate(
            List<String> providerOrder,
            String systemPrompt,
            String userPrompt,
            List<byte[]> jpegPages,
            Class<T> responseType,
            Function<T, R> validator) {
        return executeWithProviderFallback(
                providerOrder,
                responseType.getSimpleName(),
                node -> promptVision(node, systemPrompt, userPrompt, jpegPages).responseEntity(responseType),
                validator).data();
    }

    /**
     * Checks whether more than one provider is registered for automatic fallback.
     *
     * @return {@code true} if multiple providers exist in {@link #providerRegistry}
     */
    private boolean hasMultiProviderRegistry() {
        return providerRegistry != null && providerRegistry.getAllProviders().size() > 1;
    }

    /**
     * Builds the default ordered provider fallback chain starting with the configured default provider.
     *
     * @return immutable ordered list of provider names
     */
    private List<String> buildDefaultProviderChain() {
        LinkedHashSet<String> chain = new LinkedHashSet<>();
        if (providerRegistry != null && StringUtils.isNotBlank(providerRegistry.getDefaultProviderName())) {
            chain.add(providerRegistry.getDefaultProviderName());
        }
        chain.add(PROVIDER_GEMINI_VOCAB);
        chain.add(PROVIDER_GROQ);
        chain.add(PROVIDER_GEMINI);
        return List.copyOf(chain);
    }

    /**
     * Invokes Spring AI {@link ChatClient} on the selected {@link ChatModelNode}.
     *
     * @param node         target model node
     * @param systemPrompt system prompt text
     * @param userPrompt   user prompt text
     * @return Spring AI call response specification
     */
    private ChatClient.CallResponseSpec prompt(ChatModelNode node, String systemPrompt, String userPrompt) {
        return node.chatClient().prompt()
                .system(systemPrompt)
                .user(userPrompt)
                .call();
    }

    /**
     * Invokes Spring AI {@link ChatClient} with optional JPEG page images on the selected {@link ChatModelNode}.
     *
     * @param node         target model node
     * @param systemPrompt system prompt text
     * @param userPrompt   user prompt text
     * @param jpegPages    ordered JPEG page byte arrays to attach
     * @return Spring AI call response specification
     */
    private ChatClient.CallResponseSpec promptVision(
            ChatModelNode node,
            String systemPrompt,
            String userPrompt,
            List<byte[]> jpegPages) {
        return node.chatClient().prompt()
                .system(systemPrompt)
                .user(spec -> {
                    spec.text(userPrompt);
                    // Attach each non-empty JPEG page as multimodal media
                    if (jpegPages != null) {
                        for (byte[] pageBytes : jpegPages) {
                            if (pageBytes != null && pageBytes.length > 0) {
                                spec.media(MimeTypeUtils.IMAGE_JPEG, new ByteArrayResource(pageBytes));
                            }
                        }
                    }
                })
                .call();
    }

    /**
     * Executes an AI call across the ordered {@code providerOrder} list until one succeeds or all fail.
     *
     * @param providerOrder ordered provider names
     * @param target        target response type description for logging
     * @param call          function invoking the AI call for a given node
     * @param validator     validator/mapper for the parsed entity
     * @param <T>           raw response entity type
     * @param <R>           validated return type
     * @return {@link AiCallResult} from the first succeeding provider
     */
    private <T, R> AiCallResult<R> executeWithProviderFallback(
            List<String> providerOrder,
            String target,
            Function<ChatModelNode, ResponseEntity<ChatResponse, T>> call,
            Function<T, R> validator) {
        if (providerOrder == null || providerOrder.isEmpty()) {
            String defaultName = providerRegistry != null ? providerRegistry.getDefaultProviderName() : PROVIDER_DEFAULT;
            return executeWithRotation(defaultName, chatModelProvider, target, call, validator);
        }

        RuntimeException lastException = null;
        for (int i = 0; i < providerOrder.size(); i++) {
            String providerName = providerOrder.get(i);
            ChatModelProvider provider = providerRegistry != null
                    ? providerRegistry.getProvider(providerName).orElse(null)
                    : null;
            if (provider == null || provider.size() == 0) {
                log.debug("Skipping AI provider '{}' for [{}] (not configured or no API keys).",
                        providerName, target);
                continue;
            }
            final int nextProviderIdx = i + 1;
            // Skip fully quarantined providers immediately when a fallback provider is configured
            if (provider.healthyCount() == 0 && hasConfiguredProviderAfter(providerOrder, nextProviderIdx)) {
                log.info("Skipping quarantined AI provider '{}' for [{}] (healthyCount=0); falling back immediately.",
                        providerName, target);
                continue;
            }

            try {
                return executeWithRotation(
                        providerName,
                        provider,
                        target,
                        call,
                        validator,
                        () -> hasConfiguredProviderAfter(providerOrder, nextProviderIdx));
            } catch (RuntimeException e) {
                lastException = e;
                log.warn("AI provider '{}' exhausted for [{}], trying next provider if available. Error: {}",
                        providerName, target, e.getMessage());
            }
        }

        if (lastException != null) {
            throw lastException;
        }
        throw new IllegalStateException("No AI chat models/API keys are configured for providers: " + providerOrder);
    }

    /**
     * Checks whether any configured non-empty provider remains after {@code startIndex}.
     *
     * @param providerOrder ordered provider list
     * @param startIndex    starting index to inspect
     * @return {@code true} if at least one subsequent provider has configured keys
     */
    private boolean hasConfiguredProviderAfter(List<String> providerOrder, int startIndex) {
        if (providerRegistry == null) {
            return false;
        }
        for (int i = startIndex; i < providerOrder.size(); i++) {
            ChatModelProvider next = providerRegistry.getProvider(providerOrder.get(i)).orElse(null);
            if (next != null && next.size() > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Executes an AI call with key/model rotation on a single provider without fallback providers.
     *
     * @param providerName provider identifier
     * @param provider     provider pool
     * @param target       target type description for logs
     * @param call         AI invocation function
     * @param validator    post-processing validator
     * @param <T>          raw entity type
     * @param <R>          validated return type
     * @return {@link AiCallResult} upon success
     */
    private <T, R> AiCallResult<R> executeWithRotation(
            String providerName,
            ChatModelProvider provider,
            String target,
            Function<ChatModelNode, ResponseEntity<ChatResponse, T>> call,
            Function<T, R> validator) {
        return executeWithRotation(providerName, provider, target, call, validator, () -> false);
    }

    /**
     * Executes an AI call with key/model rotation, Groq rate limiting, and early fallback support.
     *
     * @param providerName        provider identifier
     * @param provider            provider pool
     * @param target              target type description for logs
     * @param call                AI invocation function
     * @param validator           post-processing validator
     * @param hasFallbackProvider supplies whether another configured provider can take over on exhaustion
     * @param <T>                 raw entity type
     * @param <R>                 validated return type
     * @return {@link AiCallResult} upon success
     */
    private <T, R> AiCallResult<R> executeWithRotation(
            String providerName,
            ChatModelProvider provider,
            String target,
            Function<ChatModelNode, ResponseEntity<ChatResponse, T>> call,
            Function<T, R> validator,
            BooleanSupplier hasFallbackProvider) {
        int maxAttempts = Math.max(DEFAULT_MIN_ATTEMPTS, Math.min(provider.size(), DEFAULT_MAX_ATTEMPTS));
        RuntimeException lastException = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            boolean isGroq = PROVIDER_GROQ.equalsIgnoreCase(providerName) && groqRateLimiter != null;
            boolean acquiredGroqSlot = false;
            if (isGroq) {
                acquiredGroqSlot = groqRateLimiter.tryAcquireSlot();
                if (!acquiredGroqSlot) {
                    if (hasFallbackProvider.getAsBoolean()) {
                        log.warn("Groq rate limiter saturated for [{}] on attempt {}/{}; immediately falling back to next provider.",
                                target, attempt, maxAttempts);
                        throw lastException != null
                                ? lastException
                                : new IllegalStateException("Groq rate limiter saturated; falling back to next provider.");
                    }
                    throw lastException != null
                            ? lastException
                            : new IllegalStateException("Groq rate limiter timed out and no fallback provider available.");
                }
            }

            ChatModelNode node = null;
            // Ensure an acquired Groq semaphore permit is always released, even on Error or unexpected throwables
            try {
                try {
                    node = provider.current();
                    final ChatModelNode activeNode = node;
                    R data = execute(providerName, activeNode, target, () -> call.apply(activeNode), validator);
                    String providerModel = buildProviderModel(providerName, activeNode.modelName());
                    return new AiCallResult<>(data, providerModel);
                } catch (RuntimeException e) {
                    lastException = e;
                    if (node != null) {
                        provider.markFailed(node, e);
                    }
                    boolean hasFallback = hasFallbackProvider.getAsBoolean();
                    if (hasFallback) {
                        maxAttempts = Math.min(maxAttempts,
                                Math.max(1, Math.min(provider.size(), DEFAULT_FALLBACK_PROVIDER_MAX_ATTEMPTS)));
                    }
                    if (provider.healthyCount() == 0 && hasFallback) {
                        log.warn("AI call failed (model: {}, key: {}) and no healthy keys remain; falling back immediately. Error: {}",
                                node != null ? node.modelName() : UNKNOWN_VALUE,
                                node != null ? node.maskedApiKey() : UNKNOWN_VALUE,
                                e.getMessage());
                        break;
                    }
                    boolean hasMoreAttempts = attempt < maxAttempts;
                    log.warn("AI call or validation failed on attempt {}/{} (model: {}, key: {}). {} Error: {}",
                            attempt, maxAttempts,
                            node != null ? node.modelName() : UNKNOWN_VALUE,
                            node != null ? node.maskedApiKey() : UNKNOWN_VALUE,
                            hasMoreAttempts ? "Rotating key and retrying..." : "No more attempts.",
                            e.getMessage());
                    if (hasMoreAttempts && provider.size() <= 1) {
                        sleepQuietly(SAME_KEY_BACKOFF_MS * attempt);
                    }
                }
            } finally {
                if (acquiredGroqSlot) {
                    groqRateLimiter.releaseSlot();
                }
            }
        }
        throw lastException;
    }

    /**
     * Formats the {@code provider:model} metadata string for observability and persistence.
     *
     * @param providerName provider identifier
     * @param modelName    model identifier
     * @return formatted provider/model string
     */
    private static String buildProviderModel(String providerName, String modelName) {
        if (StringUtils.isNotBlank(providerName) && StringUtils.isNotBlank(modelName)) {
            return providerName.trim().toLowerCase(Locale.ROOT) + ":" + modelName.trim();
        }
        return modelName != null ? modelName.trim() : providerName;
    }

    /**
     * Executes the AI call, logs latency and token usage, and validates the parsed entity.
     *
     * @param node      active chat model node
     * @param target    target description for logging
     * @param call      supplier invoking the Spring AI call
     * @param validator post-processing validator/mapper
     * @param <T>       raw response entity type
     * @param <R>       validated return type
     * @return validated payload
     */
    private <T, R> R execute(
            String providerName,
            ChatModelNode node,
            String target,
            Supplier<ResponseEntity<ChatResponse, T>> call,
            Function<T, R> validator) {
        long startNs = System.nanoTime();
        ResponseEntity<ChatResponse, T> result = call.get();
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
        logUsage(node, target, elapsedMs, result.response());
        recordUsage(providerName, node, result.response());
        return validator.apply(result.entity());
    }

    private void recordUsage(String providerName, ChatModelNode node, ChatResponse response) {
        if (usageRecorder == null) {
            return;
        }
        try {
            Usage usage = response != null && response.getMetadata() != null
                    ? response.getMetadata().getUsage() : null;
            int in = usage != null && usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
            int out = usage != null && usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
            if (in <= 0 && out <= 0) {
                log.debug("Skipping AI usage record for model {}: no token usage reported", node.modelName());
                return;
            }
            AiUsageContext.Value ctx = AiUsageContext.current();
            UUID userId = ctx != null && ctx.userId() != null ? ctx.userId() : currentAuthenticatedUserId();
            String feature = ctx != null ? ctx.feature() : AiFeature.UNKNOWN;
            String normalizedProvider = StringUtils.isNotBlank(providerName)
                    ? providerName.trim().toLowerCase(Locale.ROOT)
                    : UNKNOWN_VALUE;
            usageRecorder.record(userId, normalizedProvider, node.modelName(), feature, in, out, "OK");
        } catch (RuntimeException e) {
            log.warn("Failed to record AI usage: {}", e.getMessage());
        }
    }

    @Nullable
    private UUID currentAuthenticatedUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User user) {
            return user.getId();
        }
        return null;
    }

    /**
     * Sleeps briefly between single-key retry attempts while preserving thread interruption status.
     *
     * @param millis sleep duration in milliseconds
     */
    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Logs call duration and token usage metadata extracted from the AI response.
     *
     * @param node      active chat model node
     * @param target    target description for logs
     * @param elapsedMs elapsed latency in milliseconds
     * @param response  raw Spring AI {@link ChatResponse}
     */
    private void logUsage(ChatModelNode node, String target, long elapsedMs, ChatResponse response) {
        Integer promptTokens = null;
        Integer completionTokens = null;
        if (response != null && response.getMetadata() != null) {
            Usage usage = response.getMetadata().getUsage();
            if (usage != null) {
                promptTokens = usage.getPromptTokens();
                completionTokens = usage.getCompletionTokens();
            }
        }
        log.info("AI call [{}] done in {} ms (model: {}, key: {}, promptTokens: {}, completionTokens: {})",
                target, elapsedMs, node.modelName(), node.maskedApiKey(), promptTokens, completionTokens);
    }
}
