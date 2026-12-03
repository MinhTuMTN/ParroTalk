package com.parrotalk.backend.config;

import com.openai.models.ReasoningEffort;
import com.parrotalk.backend.dto.ChatModelNode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Manages a rotating pool of {@link ChatModelNode} instances (API key + model pairs) for a single AI provider.
 * Tracks temporary rate-limit cooldowns, permanent key-level quarantines, manual admin disables,
 * and live-check telemetry.
 *
 * @author MinhTuMTN
 */
@Slf4j
@Component
public class ChatModelProvider {

    /** Quarantine duration for permanent authentication or account errors */
    private static final Duration PERMANENT_KEY_QUARANTINE = Duration.ofHours(6);

    /** Default cooldown duration for transient rate-limit or availability errors */
    private static final Duration RATE_LIMIT_COOLDOWN = Duration.ofSeconds(60);

    /** Minimum retry-after backoff duration in seconds */
    private static final long MIN_RETRY_AFTER_SECONDS = 60L;

    /** Maximum retry-after backoff duration in seconds */
    private static final long MAX_RETRY_AFTER_SECONDS = 300L;

    /** Regex pattern extracting retry-after delays from provider error messages */
    private static final Pattern TRY_AGAIN_IN_PATTERN = Pattern.compile(
            "try\\s+again\\s+in\\s+(?:(\\d+(?:\\.\\d+)?)\\s*m(?:\\s*(\\d+(?:\\.\\d+)?)\\s*s)?|(\\d+(?:\\.\\d+)?)\\s*(ms|s))\\b",
            Pattern.CASE_INSENSITIVE);

    /** Immutable list of configured chat model nodes */
    private final List<ChatModelNode> nodes;

    /** Atomic rotation pointer index into {@link #nodes} */
    private final AtomicInteger current = new AtomicInteger();

    /** Key-wide quarantine expiration timestamps keyed by masked API key */
    private final Map<String, Instant> quarantinedKeys = new ConcurrentHashMap<>();

    /** Node-specific quarantine expiration timestamps keyed by {@code maskedKey|modelName} */
    private final Map<String, Instant> quarantinedNodes = new ConcurrentHashMap<>();

    /** Manually disabled masked API keys */
    private final Set<String> disabledKeys = ConcurrentHashMap.newKeySet();

    /** Most recent error message per masked API key */
    private final Map<String, String> lastErrors = new ConcurrentHashMap<>();

    /** Timestamp of the most recent error per masked API key */
    private final Map<String, Instant> lastErrorTimes = new ConcurrentHashMap<>();

    /** Timestamp of the latest admin live-check per masked API key */
    private final Map<String, Instant> lastCheckedTimes = new ConcurrentHashMap<>();

    /** Measured latency in milliseconds of the latest admin live-check per masked API key */
    private final Map<String, Long> lastLatencyMs = new ConcurrentHashMap<>();

    /** Clock used for quarantine expiration checks */
    private final Clock clock;

    /**
     * Builds the default provider pool from {@link OpenAIProperties} using the system UTC clock.
     *
     * @param properties configured OpenAI-compatible provider properties
     */
    @Autowired
    public ChatModelProvider(OpenAIProperties properties) {
        this(buildNodes(properties.resolveProvider(properties.getDefaultProvider())), Clock.systemUTC());
    }

    /**
     * Package-private constructor for custom provider pools and deterministic testing clocks.
     *
     * @param nodes configured chat model nodes
     * @param clock clock used for quarantine expiration checks
     */
    ChatModelProvider(List<ChatModelNode> nodes, Clock clock) {
        this.nodes = List.copyOf(nodes);
        this.clock = clock;
    }

    /**
     * Returns the current healthy node, advancing if the active pointer is quarantined or disabled.
     *
     * @return active {@link ChatModelNode}
     * @throws IllegalStateException if no nodes are configured
     */
    public ChatModelNode current() {
        ensureConfigured();
        int idx = current.get();
        ChatModelNode candidate = nodes.get(idx);
        if (!isQuarantined(candidate)) {
            return candidate;
        }
        for (int offset = 1; offset < nodes.size(); offset++) {
            int nextIdx = Math.floorMod(idx + offset, nodes.size());
            ChatModelNode nextCandidate = nodes.get(nextIdx);
            if (!isQuarantined(nextCandidate)) {
                current.set(nextIdx);
                return nextCandidate;
            }
        }
        return candidate;
    }

    /**
     * Advances rotation to the next non-quarantined node (or the next sequential node if all are quarantined).
     *
     * @return next {@link ChatModelNode}
     * @throws IllegalStateException if no nodes are configured
     */
    public ChatModelNode next() {
        ensureConfigured();
        int startIdx = current.get();
        for (int offset = 1; offset <= nodes.size(); offset++) {
            int nextIdx = Math.floorMod(startIdx + offset, nodes.size());
            ChatModelNode candidate = nodes.get(nextIdx);
            if (!isQuarantined(candidate)) {
                current.set(nextIdx);
                return candidate;
            }
        }
        int fallbackIdx = Math.floorMod(startIdx + 1, nodes.size());
        current.set(fallbackIdx);
        return nodes.get(fallbackIdx);
    }

    /**
     * Records a failure on the given node, quarantining either the whole API key (for permanent
     * auth/account errors) or the specific (key, model) node (for transient 429/503/timeout errors),
     * and advances rotation to the next available node.
     *
     * @param node  failed node
     * @param error exception thrown during the AI call
     * @return next available {@link ChatModelNode}
     */
    public ChatModelNode markFailed(ChatModelNode node, Throwable error) {
        recordFailureAndQuarantine(node, error, clock.instant(), true);
        return next();
    }

    /**
     * Checks whether a node is currently disabled or quarantined.
     *
     * @param node candidate node
     * @return {@code true} if the node should be skipped during rotation
     */
    public boolean isQuarantined(ChatModelNode node) {
        if (node == null || node.maskedApiKey() == null) {
            return false;
        }
        String maskedKey = node.maskedApiKey();
        if (disabledKeys.contains(maskedKey)) {
            return true;
        }
        Instant now = clock.instant();
        Instant keyUntil = quarantinedKeys.get(maskedKey);
        if (keyUntil != null) {
            if (now.isBefore(keyUntil)) {
                return true;
            }
            quarantinedKeys.remove(maskedKey, keyUntil);
        }
        String nKey = nodeKey(node);
        Instant nodeUntil = quarantinedNodes.get(nKey);
        if (nodeUntil != null) {
            if (now.isBefore(nodeUntil)) {
                return true;
            }
            quarantinedNodes.remove(nKey, nodeUntil);
        }
        return false;
    }

    /**
     * Returns all immutable {@link ChatModelNode} entries in this provider pool.
     *
     * @return unmodifiable list of configured nodes
     */
    public List<ChatModelNode> getNodes() {
        return nodes;
    }

    /**
     * Returns the current rotation pointer index.
     *
     * @return zero-based index into {@link #getNodes()}
     */
    public int getCurrentIndex() {
        return current.get();
    }

    /**
     * Checks whether the given masked API key has been manually disabled by an administrator.
     *
     * @param maskedApiKey masked API key identifier
     * @return {@code true} if manually disabled
     */
    public boolean isDisabled(String maskedApiKey) {
        return maskedApiKey != null && disabledKeys.contains(maskedApiKey);
    }

    /**
     * Enables or disables all nodes associated with the given masked API key.
     *
     * @param maskedApiKey masked API key identifier
     * @param disabled     {@code true} to disable, {@code false} to re-enable
     */
    public void setDisabled(String maskedApiKey, boolean disabled) {
        if (StringUtils.isBlank(maskedApiKey)) {
            return;
        }
        if (disabled) {
            disabledKeys.add(maskedApiKey);
            ChatModelNode active = nodes.isEmpty() ? null : nodes.get(current.get());
            if (active != null && maskedApiKey.equals(active.maskedApiKey())) {
                next();
            }
        } else {
            disabledKeys.remove(maskedApiKey);
        }
    }

    /**
     * Clears quarantine, disable state, and recorded error metadata for a single masked API key.
     *
     * @param maskedApiKey masked API key identifier
     */
    public void resetKey(String maskedApiKey) {
        if (StringUtils.isBlank(maskedApiKey)) {
            return;
        }
        quarantinedKeys.remove(maskedApiKey);
        removeNodeQuarantinesForKey(maskedApiKey);
        disabledKeys.remove(maskedApiKey);
        lastErrors.remove(maskedApiKey);
        lastErrorTimes.remove(maskedApiKey);
    }

    /**
     * Clears quarantine, disable state, and recorded error metadata across all keys in this pool.
     */
    public void resetAll() {
        quarantinedKeys.clear();
        quarantinedNodes.clear();
        disabledKeys.clear();
        lastErrors.clear();
        lastErrorTimes.clear();
    }

    /**
     * Returns the latest active quarantine expiration instant for a masked API key (across key-wide and node-level entries).
     *
     * @param maskedApiKey masked API key identifier
     * @return expiration timestamp, or {@code null} if not currently quarantined
     */
    public Instant getQuarantinedUntil(String maskedApiKey) {
        if (maskedApiKey == null) {
            return null;
        }
        Instant now = clock.instant();
        Instant latest = null;
        Instant keyUntil = quarantinedKeys.get(maskedApiKey);
        if (keyUntil != null) {
            if (now.isBefore(keyUntil)) {
                latest = keyUntil;
            } else {
                quarantinedKeys.remove(maskedApiKey, keyUntil);
            }
        }
        String prefix = maskedApiKey + "|";
        for (Map.Entry<String, Instant> entry : quarantinedNodes.entrySet()) {
            if (!entry.getKey().startsWith(prefix)) {
                continue;
            }
            Instant nodeUntil = entry.getValue();
            if (nodeUntil == null || !now.isBefore(nodeUntil)) {
                quarantinedNodes.remove(entry.getKey(), nodeUntil);
            } else if (latest == null || nodeUntil.isAfter(latest)) {
                latest = nodeUntil;
            }
        }
        return latest;
    }

    /**
     * Returns the most recent error message recorded for a masked API key.
     *
     * @param maskedApiKey masked API key identifier
     * @return error message, or {@code null}
     */
    public String getLastError(String maskedApiKey) {
        return maskedApiKey != null ? lastErrors.get(maskedApiKey) : null;
    }

    /**
     * Returns the timestamp of the most recent error recorded for a masked API key.
     *
     * @param maskedApiKey masked API key identifier
     * @return error timestamp, or {@code null}
     */
    public Instant getLastErrorAt(String maskedApiKey) {
        return maskedApiKey != null ? lastErrorTimes.get(maskedApiKey) : null;
    }

    /**
     * Returns the timestamp of the latest admin live-check for a masked API key.
     *
     * @param maskedApiKey masked API key identifier
     * @return last checked timestamp, or {@code null}
     */
    public Instant getLastCheckedAt(String maskedApiKey) {
        return maskedApiKey != null ? lastCheckedTimes.get(maskedApiKey) : null;
    }

    /**
     * Returns the measured latency in milliseconds from the latest admin live-check for a masked API key.
     *
     * @param maskedApiKey masked API key identifier
     * @return latency in milliseconds, or {@code null}
     */
    public Long getLastLatencyMs(String maskedApiKey) {
        return maskedApiKey != null ? lastLatencyMs.get(maskedApiKey) : null;
    }

    /**
     * Records a successful admin live-check, clearing prior quarantines and errors for the key.
     *
     * @param maskedApiKey masked API key identifier
     * @param latencyMs    measured request latency in milliseconds
     */
    public void recordCheckSuccess(String maskedApiKey, long latencyMs) {
        if (maskedApiKey == null) {
            return;
        }
        Instant now = clock.instant();
        quarantinedKeys.remove(maskedApiKey);
        removeNodeQuarantinesForKey(maskedApiKey);
        lastErrors.remove(maskedApiKey);
        lastErrorTimes.remove(maskedApiKey);
        lastCheckedTimes.put(maskedApiKey, now);
        lastLatencyMs.put(maskedApiKey, latencyMs);
    }

    /**
     * Records a failed admin live-check with latency telemetry and updates quarantine state.
     *
     * @param node      tested node
     * @param error     exception thrown by the live check
     * @param latencyMs measured request latency in milliseconds
     */
    public void recordCheckFailure(ChatModelNode node, Throwable error, long latencyMs) {
        if (node == null || node.maskedApiKey() == null) {
            return;
        }
        Instant now = clock.instant();
        lastCheckedTimes.put(node.maskedApiKey(), now);
        lastLatencyMs.put(node.maskedApiKey(), latencyMs);
        recordFailureAndQuarantine(node, error, now, false);
    }

    /**
     * Counts how many configured nodes are currently healthy (not disabled or quarantined).
     *
     * @return number of healthy nodes
     */
    public int healthyCount() {
        int count = 0;
        for (ChatModelNode node : nodes) {
            if (!isQuarantined(node)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Returns the total number of configured nodes in this pool.
     *
     * @return pool size
     */
    public int size() {
        return nodes.size();
    }

    /**
     * Builds the ordered list of {@link ChatModelNode} instances from provider configuration.
     *
     * @param properties resolved provider properties
     * @return list of configured chat model nodes
     */
    private static List<ChatModelNode> buildNodes(OpenAIProperties properties) {
        List<ChatModelNode> result = new ArrayList<>();
        if (properties.isExhaustModelsPerKey()) {
            // Iterate apiKey outer, model inner so one key exhausts its models before rotating keys.
            for (String apiKey : properties.getApiKeys()) {
                for (String modelName : properties.getModel()) {
                    addNodeIfValid(result, properties, apiKey, modelName);
                }
            }
        } else {
            // Iterate model outer, apiKey inner so next() switches API key first.
            for (String modelName : properties.getModel()) {
                for (String apiKey : properties.getApiKeys()) {
                    addNodeIfValid(result, properties, apiKey, modelName);
                }
            }
        }
        return result;
    }

    /**
     * Validates an API key and model name pair and appends a configured node to {@code target}.
     *
     * @param target     destination node list
     * @param properties provider configuration properties
     * @param apiKey     raw API key
     * @param modelName  model identifier
     */
    private static void addNodeIfValid(
            List<ChatModelNode> target,
            OpenAIProperties properties,
            String apiKey,
            String modelName) {
        if (StringUtils.isBlank(modelName) || StringUtils.isBlank(apiKey)) {
            return;
        }
        String trimmedModel = modelName.trim();
        String trimmedKey = apiKey.trim();
        target.add(new ChatModelNode(
                ChatClient.builder(createChatModel(properties, trimmedKey, trimmedModel)).build(),
                trimmedModel,
                maskedApiKey(trimmedKey)));
    }

    /**
     * Creates an {@link OpenAiChatModel} instance for the given key and model.
     *
     * @param properties provider configuration properties
     * @param apiKey     trimmed API key
     * @param modelName  trimmed model name
     * @return configured {@link OpenAiChatModel}
     */
    private static OpenAiChatModel createChatModel(OpenAIProperties properties, String apiKey, String modelName) {
        int maxTokens = properties.getMaxTokens() > 0 ? properties.getMaxTokens() : 4096;
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
                .apiKey(apiKey)
                .baseUrl(properties.getBaseUrl())
                .model(modelName)
                .maxTokens(maxTokens)
                .temperature(0.1)
                .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                .maxRetries(properties.getSdkMaxRetries());

        if ("qwen/qwen3.8-27b".equals(modelName)) {
            options.reasoningEffort(ReasoningEffort.NONE.asString());
        } else if ("openai/gpt-oss-120b".equals(modelName)) {
            options.reasoningEffort(ReasoningEffort.LOW.asString());
        }

        return OpenAiChatModel.builder()
                .options(options.build())
                .build();
    }

    /**
     * Masks an API key so only the first and last 4 characters are visible.
     *
     * @param apiKey raw API key
     * @return masked API key string
     */
    private static String maskedApiKey(String apiKey) {
        if (apiKey == null || apiKey.length() <= 4) {
            return apiKey;
        }
        return apiKey.substring(0, 4) + "..." + apiKey.substring(apiKey.length() - 4);
    }

    /**
     * Records error metadata and applies key-wide or node-level quarantine when applicable.
     *
     * @param node       failed node
     * @param error      exception thrown during execution
     * @param now        current timestamp
     * @param logWarning whether to emit a warning log entry
     */
    private void recordFailureAndQuarantine(ChatModelNode node, Throwable error, Instant now, boolean logWarning) {
        if (node == null || node.maskedApiKey() == null) {
            return;
        }
        String maskedKey = node.maskedApiKey();
        String msg = rootMessage(error);
        lastErrors.put(maskedKey, msg);
        lastErrorTimes.put(maskedKey, now);

        QuarantineDecision decision = classifyQuarantine(error);
        if (!decision.duration().isZero()) {
            Instant until = now.plus(decision.duration());
            if (decision.keyWide()) {
                quarantinedKeys.put(maskedKey, until);
                if (logWarning) {
                    log.warn("Quarantined AI key {} (all models) for {} due to error: {}",
                            maskedKey, decision.duration(), msg);
                }
            } else {
                quarantinedNodes.put(nodeKey(node), until);
                if (logWarning) {
                    log.warn("Quarantined AI node {} (model: {}) for {} due to error: {}",
                            maskedKey, node.modelName(), decision.duration(), msg);
                }
            }
        }
    }

    /**
     * Ensures at least one chat model node is configured in the pool.
     */
    private void ensureConfigured() {
        if (nodes.isEmpty()) {
            throw new IllegalStateException("No AI chat models/API keys are configured.");
        }
    }

    /**
     * Builds the composite quarantine key for a specific (maskedKey, modelName) pair.
     *
     * @param node target node
     * @return composite node key
     */
    private static String nodeKey(ChatModelNode node) {
        String model = node.modelName() != null ? node.modelName() : "";
        return node.maskedApiKey() + "|" + model;
    }

    /**
     * Removes all node-level quarantine entries associated with the given masked API key.
     *
     * @param maskedApiKey masked API key identifier
     */
    private void removeNodeQuarantinesForKey(String maskedApiKey) {
        String prefix = maskedApiKey + "|";
        quarantinedNodes.keySet().removeIf(k -> k.startsWith(prefix));
    }

    /**
     * Quarantine classification result for an AI provider failure.
     *
     * @param duration quarantine duration ({@link Duration#ZERO} if none)
     * @param keyWide  {@code true} to quarantine the entire API key, {@code false} for node-only
     * @author MinhTuMTN
     */
    private record QuarantineDecision(Duration duration, boolean keyWide) {
        /** Decision indicating no quarantine is required */
        static final QuarantineDecision NONE = new QuarantineDecision(Duration.ZERO, false);
    }

    /**
     * Inspects the exception cause chain to determine whether to quarantine the key or node.
     *
     * @param error thrown exception
     * @return classified {@link QuarantineDecision}
     */
    private static QuarantineDecision classifyQuarantine(Throwable error) {
        Throwable cursor = error;
        for (int depth = 0; cursor != null && depth < 10; depth++) {
            String msg = cursor.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);

                // Permanent auth/account errors: quarantine the entire API key across all models
                if (lower.contains("organization has been restricted")
                        || lower.contains("invalid_api_key")
                        || lower.contains("invalid api key")
                        || lower.contains("api_key_invalid")
                        || lower.contains("permission_denied")
                        || lower.contains("incorrect api key")
                        || lower.contains("account deactivated")
                        || lower.contains("api key expired")
                        || lower.contains("401")) {
                    return new QuarantineDecision(PERMANENT_KEY_QUARANTINE, true);
                }

                // Transient rate-limit or availability errors: quarantine only this (key, model) node
                if (lower.contains("429")
                        || lower.contains("rate_limit_exceeded")
                        || lower.contains("rate limit")
                        || lower.contains("too many requests")
                        || lower.contains("503")
                        || lower.contains("service unavailable")
                        || lower.contains("overloaded")
                        || lower.contains("request failed")
                        || lower.contains("timeout")
                        || lower.contains("timed out")) {
                    return new QuarantineDecision(
                            parseRetryAfterDuration(msg).orElse(RATE_LIMIT_COOLDOWN),
                            false);
                }
            }
            cursor = cursor.getCause();
        }
        return QuarantineDecision.NONE;
    }

    /**
     * Parses a bounded retry-after duration from provider rate-limit error messages.
     *
     * @param message error message text
     * @return parsed and clamped {@link Duration}, if present
     */
    private static Optional<Duration> parseRetryAfterDuration(String message) {
        if (StringUtils.isBlank(message)) {
            return Optional.empty();
        }
        Matcher matcher = TRY_AGAIN_IN_PATTERN.matcher(message);
        if (!matcher.find()) {
            return Optional.empty();
        }
        try {
            long seconds;
            // Format 1: "<minutes>m" or "<minutes>m <seconds>s"
            if (matcher.group(1) != null) {
                double minutes = Double.parseDouble(matcher.group(1));
                double extraSeconds = matcher.group(2) != null ? Double.parseDouble(matcher.group(2)) : 0.0d;
                seconds = (long) Math.ceil(minutes * 60.0d + extraSeconds);
            } else {
                // Format 2: "<value>ms" or "<value>s"
                double value = Double.parseDouble(matcher.group(3));
                String unit = matcher.group(4).toLowerCase(Locale.ROOT);
                seconds = "ms".equals(unit)
                        ? (long) Math.ceil(value / 1000.0d)
                        : (long) Math.ceil(value);
            }
            long clamped = Math.max(MIN_RETRY_AFTER_SECONDS, Math.min(MAX_RETRY_AFTER_SECONDS, seconds));
            return Optional.of(Duration.ofSeconds(clamped));
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    /**
     * Extracts a concise non-null message from a {@link Throwable}.
     *
     * @param error throwable instance
     * @return error message or simple class name
     */
    private static String rootMessage(Throwable error) {
        if (error == null) {
            return "unknown";
        }
        return error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
    }
}
