package com.parrotalk.backend.dto.vocablist;

import java.time.LocalDateTime;
import java.util.UUID;

public record VocabularyListSummaryDto(
        UUID id,
        String title,
        String description,
        String targetCefr,
        String visibility,
        String status,
        String shareToken,
        String ownerName,
        boolean isOwner,
        int wordCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        int dueCount,
        int newCount,
        int masteredCount,
        int masteryPercent,
        int coveredTargetCount,
        int totalTargetCount
) {
    public VocabularyListSummaryDto(
            UUID id,
            String title,
            String description,
            String targetCefr,
            String visibility,
            String status,
            String shareToken,
            String ownerName,
            boolean isOwner,
            int wordCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(id, title, description, targetCefr, visibility, status, shareToken, ownerName, isOwner, wordCount,
                createdAt, updatedAt, 0, wordCount, 0, 0, 0, 0);
    }

    public VocabularyListSummaryDto(
            UUID id,
            String title,
            String description,
            String visibility,
            String status,
            String shareToken,
            String ownerName,
            boolean isOwner,
            int wordCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(id, title, description, null, visibility, status, shareToken, ownerName, isOwner, wordCount,
                createdAt, updatedAt, 0, wordCount, 0, 0, 0, 0);
    }
}
