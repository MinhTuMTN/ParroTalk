package com.parrotalk.backend.dto.vocablist;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record VocabularyListDetailDto(
        UUID id,
        String title,
        String description,
        String targetCefr,
        String visibility,
        String status,
        String shareToken,
        UUID clonedFromListId,
        String ownerName,
        boolean isOwner,
        List<SharedUserDto> sharedUsers,
        List<VocabularyListItemDto> items,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        int dueCount,
        int newCount,
        int learningCount,
        int reviewingCount,
        int masteredCount,
        int masteryPercent
) {
    public VocabularyListDetailDto(
            UUID id,
            String title,
            String description,
            String targetCefr,
            String visibility,
            String status,
            String shareToken,
            UUID clonedFromListId,
            String ownerName,
            boolean isOwner,
            List<SharedUserDto> sharedUsers,
            List<VocabularyListItemDto> items,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(id, title, description, targetCefr, visibility, status, shareToken, clonedFromListId, ownerName, isOwner,
                sharedUsers, items, createdAt, updatedAt, 0, items != null ? items.size() : 0, 0, 0, 0, 0);
    }

    public VocabularyListDetailDto(
            UUID id,
            String title,
            String description,
            String visibility,
            String status,
            String shareToken,
            UUID clonedFromListId,
            String ownerName,
            boolean isOwner,
            List<SharedUserDto> sharedUsers,
            List<VocabularyListItemDto> items,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(id, title, description, null, visibility, status, shareToken, clonedFromListId, ownerName, isOwner,
                sharedUsers, items, createdAt, updatedAt, 0, items != null ? items.size() : 0, 0, 0, 0, 0);
    }

    public record SharedUserDto(
            UUID userId,
            String email,
            String username,
            String fullName,
            String role
    ) {}
}
