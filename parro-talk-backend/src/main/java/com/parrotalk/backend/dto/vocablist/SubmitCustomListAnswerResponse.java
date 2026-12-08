package com.parrotalk.backend.dto.vocablist;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;

/**
 * Server-graded feedback and updated SM-2 SRS state returned after answering a custom list card.
 *
 * @author MinhTuMTN
 */
@Builder
public record SubmitCustomListAnswerResponse(
        boolean isCorrect,
        UUID listItemId,
        String targetWord,
        String correctAnswer,
        String completedSentence,
        String explanationEn,
        String explanationVn,
        String usageContextVn,
        String userNote,
        String phoneticUk,
        String phoneticUs,
        String audioUkUrl,
        String audioUsUrl,
        String masteryLevel,
        double easeFactor,
        int intervalDays,
        int repetitions,
        int lapses,
        int correctCount,
        int wrongCount,
        LocalDateTime nextReviewAt,
        String nextReviewLabel,
        boolean srsUpdated
) {}
