package com.parrotalk.backend.dto.vocablist;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Answer submission payload supporting both server-graded hybrid cards and legacy MCQ clients.
 *
 * @author MinhTuMTN
 */
public record SubmitCustomListAnswerRequest(
        @Nullable UUID listItemId,
        @Nullable UUID questionId,
        @Nullable UUID senseId,
        @Nullable UUID idiomId,
        @Nullable UUID phrasalVerbId,
        @Nullable String cardType,
        @Nullable String source,
        @Nullable String deterministicSubtype,
        @Nullable String userAnswer,
        @Nullable String selfRating,
        @Nullable Boolean usedHint,
        @Nullable Boolean retryAttempt,
        @Nullable Boolean isCorrect
) {
    /**
     * Backward-compatible constructor for legacy MCQ answer submissions.
     */
    public SubmitCustomListAnswerRequest(UUID listItemId, UUID questionId, boolean isCorrect) {
        this(listItemId, questionId, null, null, null, null, null, null, null, null, false, false, isCorrect);
    }

    public boolean resolvedIsCorrectFallback() {
        return Boolean.TRUE.equals(isCorrect);
    }
}
