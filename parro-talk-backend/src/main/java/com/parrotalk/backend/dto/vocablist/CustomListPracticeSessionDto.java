package com.parrotalk.backend.dto.vocablist;

import java.util.List;
import java.util.UUID;
import lombok.Builder;

/**
 * Session payload for Custom Vocabulary List hybrid SRS practice.
 *
 * @author MinhTuMTN
 */
@Builder
public record CustomListPracticeSessionDto(
        UUID listId,
        String listTitle,
        String mode,
        boolean dueOnly,
        int totalItems,
        int dueCount,
        int newCount,
        int learningCount,
        int reviewingCount,
        int masteredCount,
        int masteryPercent,
        long aiQuestionCount,
        List<String> availableCategories,
        List<CustomListPracticeCardDto> cards
) {}
