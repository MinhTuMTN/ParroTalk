package com.parrotalk.backend.dto.vocablist;

/**
 * Response returned when completing a custom list practice session (including study streak update status).
 *
 * @author MinhTuMTN
 */
public record CompleteCustomListSessionResponse(
        boolean streakUpdated,
        int totalAnswered,
        int correctCount,
        int accuracyPercent
) {}
