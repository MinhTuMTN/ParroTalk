package com.parrotalk.backend.config;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties governing AI question generation, batching, concurrency,
 * rate-limit cooldowns, daily user quotas, and question count targets for Custom Vocabulary Lists.
 *
 * @author MinhTuMTN
 */
@Data
@Component
@ConfigurationProperties(prefix = "application.custom-list-questions")
public class CustomListQuestionProperties {

    private List<String> providerOrder = new ArrayList<>(List.of("groq", "gemini-vocab", "gemini"));
    private int targetsPerCall = 4;
    private int maxCallsPerTrigger = 1;
    private int maxConcurrency = 1;
    private long delayBetweenCallsMs = 6000L;
    private long cooldownSecondsBetweenTriggers = 15L;
    private int dailyCallLimitPerUser = 20;
    private int consecutiveFailuresToAbort = 2;
    private int minQuestionsPerSense = 3;
    private int minQuestionsPerPhrase = 2;
    private int maxQuestionsPerSense = 9;
    private int maxQuestionsPerPhrase = 5;

    public List<String> effectiveProviderOrder() {
        if (providerOrder == null || providerOrder.isEmpty()) {
            return List.of("groq", "gemini-vocab", "gemini");
        }
        List<String> cleaned = providerOrder.stream()
                .filter(StringUtils::isNotBlank)
                .map(String::trim)
                .toList();
        return cleaned.isEmpty() ? List.of("groq", "gemini-vocab", "gemini") : cleaned;
    }

    public int effectiveTargetsPerCall() {
        return Math.max(1, Math.min(targetsPerCall, 10));
    }

    public int effectiveMaxCallsPerTrigger() {
        return Math.max(1, Math.min(maxCallsPerTrigger, 50));
    }

    public int effectiveMaxConcurrency() {
        return Math.max(1, Math.min(maxConcurrency, 5));
    }

    public long effectiveDelayBetweenCallsMs() {
        return Math.max(0L, Math.min(delayBetweenCallsMs, 60_000L));
    }

    public long effectiveCooldownSeconds() {
        return Math.max(0L, Math.min(cooldownSecondsBetweenTriggers, 3600L));
    }

    public int effectiveDailyCallLimit() {
        return Math.max(1, Math.min(dailyCallLimitPerUser, 500));
    }

    public int effectiveConsecutiveFailuresToAbort() {
        return Math.max(1, Math.min(consecutiveFailuresToAbort, 10));
    }

    public int effectiveMinQuestionsPerSense() {
        return Math.max(1, Math.min(minQuestionsPerSense, 10));
    }

    public int effectiveMinQuestionsPerPhrase() {
        return Math.max(1, Math.min(minQuestionsPerPhrase, 6));
    }

    public int effectiveMaxQuestionsPerSense() {
        return Math.max(effectiveMinQuestionsPerSense(), Math.min(maxQuestionsPerSense, 20));
    }

    public int effectiveMaxQuestionsPerPhrase() {
        return Math.max(effectiveMinQuestionsPerPhrase(), Math.min(maxQuestionsPerPhrase, 12));
    }
}
