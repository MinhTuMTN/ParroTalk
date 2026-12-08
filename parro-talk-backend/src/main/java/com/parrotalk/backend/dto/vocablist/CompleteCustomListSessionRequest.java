package com.parrotalk.backend.dto.vocablist;

/**
 * Completion payload submitted when finishing a custom list practice session.
 *
 * @author MinhTuMTN
 */
public record CompleteCustomListSessionRequest(
        int totalAnswered,
        int correctCount,
        int durationSeconds
) {}
