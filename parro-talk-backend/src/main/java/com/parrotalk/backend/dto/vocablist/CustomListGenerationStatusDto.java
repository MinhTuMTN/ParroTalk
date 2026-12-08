package com.parrotalk.backend.dto.vocablist;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;

/**
 * Live status, AI bank coverage, and quota metadata for Custom Vocabulary List question generation.
 *
 * @author MinhTuMTN
 */
@Builder
public record CustomListGenerationStatusDto(
        UUID listId,
        String listStatus,
        int totalSelectedTargets,
        int coveredTargets,
        int remainingTargets,
        long totalAiQuestions,
        int coveragePercent,
        int minQuestionsPerSense,
        int minQuestionsPerPhrase,
        int maxQuestionsPerSense,
        int maxQuestionsPerPhrase,
        int targetsPerCall,
        int maxCallsPerTrigger,
        int maxTargetsPerTrigger,
        int dailyCallsUsed,
        int dailyCallsLimit,
        int dailyCallsRemaining,
        long cooldownRemainingSeconds,
        boolean running,
        String jobState,
        int plannedCalls,
        int completedCalls,
        int plannedTargets,
        int processedTargets,
        int lastRunGeneratedCount,
        String lastProviderModel,
        String message,
        String lastError,
        LocalDateTime startedAt,
        LocalDateTime finishedAt
) {}
