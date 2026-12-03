package com.parrotalk.backend.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for OpenAI-compatible AI chat providers and multi-provider pools.
 *
 * @author MinhTuMTN
 */
@Component
@ConfigurationProperties(prefix = "application.ai")
@Data
public class OpenAIProperties {

    /** Default provider name when none is explicitly configured */
    private static final String DEFAULT_PROVIDER_GROQ = "groq";

    /** Name of the primary AI provider pool */
    private String defaultProvider = DEFAULT_PROVIDER_GROQ;

    /** Legacy/default API keys for the primary provider */
    private List<String> apiKeys = new ArrayList<>();

    /** Legacy/default OpenAI-compatible API base URL */
    private String baseUrl;

    /** Ordered list of model IDs for the primary provider */
    private List<String> model = new ArrayList<>();

    /** Whether rotation exhausts all models per key before switching keys */
    private boolean exhaustModelsPerKey = false;

    /** Default maximum completion tokens per request */
    private int maxTokens = 4096;

    /** Per-provider configuration overrides keyed by provider name */
    private Map<String, ProviderProperties> providers = new LinkedHashMap<>();

    /**
     * Per-request HTTP timeout (seconds). Keep it short so a stuck/slow key fails fast
     * and {@code AiCoreClient} can rotate to the next key instead of hanging.
     */
    private int timeoutSeconds = 30;

    /**
     * Retries performed silently inside the OpenAI SDK (it honours Groq's Retry-After on 429,
     * which can block a request for 10-20s+). Defaults to 0 because the application already
     * retries with key/model rotation via {@code AiCoreClient}.
     */
    private int sdkMaxRetries = 0;

    /**
     * Per-provider override properties nested under {@code application.ai.providers.<name>}.
     *
     * @author MinhTuMTN
     */
    @Data
    public static class ProviderProperties {

        /** API keys configured for this provider */
        private List<String> apiKeys = new ArrayList<>();

        /** OpenAI-compatible API base URL for this provider */
        private String baseUrl;

        /** Ordered model IDs for this provider */
        private List<String> model = new ArrayList<>();

        /** Optional override for model-vs-key rotation order */
        private Boolean exhaustModelsPerKey;

        /** Optional override for max completion tokens */
        private Integer maxTokens;

        /** Optional override for HTTP request timeout in seconds */
        private Integer timeoutSeconds;

        /** Optional override for SDK-level retry count */
        private Integer sdkMaxRetries;
    }

    /**
     * Resolves an effective {@link OpenAIProperties} snapshot for the given provider name.
     * Falls back to top-level properties when {@code providerName} matches {@code defaultProvider}
     * and no explicit provider entry is configured (preserving legacy config and unit tests).
     *
     * @param providerName target provider name
     * @return resolved properties snapshot
     */
    public OpenAIProperties resolveProvider(String providerName) {
        OpenAIProperties resolved = new OpenAIProperties();
        resolved.setDefaultProvider(defaultProvider);
        resolved.setTimeoutSeconds(timeoutSeconds);
        resolved.setSdkMaxRetries(sdkMaxRetries);
        resolved.setExhaustModelsPerKey(exhaustModelsPerKey);
        resolved.setMaxTokens(maxTokens);

        if (StringUtils.isBlank(providerName)) {
            return resolved;
        }

        String trimmedProvider = providerName.trim();
        ProviderProperties matched = findProviderProperties(trimmedProvider);
        if (matched != null) {
            resolved.setApiKeys(matched.getApiKeys() != null ? new ArrayList<>(matched.getApiKeys()) : new ArrayList<>());
            resolved.setBaseUrl(matched.getBaseUrl());
            resolved.setModel(matched.getModel() != null ? new ArrayList<>(matched.getModel()) : new ArrayList<>());
            if (matched.getExhaustModelsPerKey() != null) {
                resolved.setExhaustModelsPerKey(matched.getExhaustModelsPerKey());
            }
            if (matched.getMaxTokens() != null) {
                resolved.setMaxTokens(matched.getMaxTokens());
            }
            if (matched.getTimeoutSeconds() != null) {
                resolved.setTimeoutSeconds(matched.getTimeoutSeconds());
            }
            if (matched.getSdkMaxRetries() != null) {
                resolved.setSdkMaxRetries(matched.getSdkMaxRetries());
            }
            return resolved;
        }

        // Fall back to top-level fields when resolving the default provider without an explicit map entry
        if (StringUtils.isNotBlank(defaultProvider) && defaultProvider.trim().equalsIgnoreCase(trimmedProvider)) {
            resolved.setApiKeys(apiKeys != null ? new ArrayList<>(apiKeys) : new ArrayList<>());
            resolved.setBaseUrl(baseUrl);
            resolved.setModel(model != null ? new ArrayList<>(model) : new ArrayList<>());
        }
        return resolved;
    }

    /**
     * Finds provider properties by exact key or case-insensitive fallback match.
     *
     * @param providerName trimmed provider name
     * @return matching {@link ProviderProperties}, or {@code null} if absent
     */
    private ProviderProperties findProviderProperties(String providerName) {
        if (providers == null || providers.isEmpty()) {
            return null;
        }
        ProviderProperties exact = providers.get(providerName);
        if (exact != null) {
            return exact;
        }
        String target = providerName.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, ProviderProperties> entry : providers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).equals(target)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
