package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Accuracy breakdown for a single {@link ReadingQuestionType} in a graded session.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingTypeBreakdownDto {
    /** Reading question type */
    private ReadingQuestionType questionType;

    /** Number of correct answers for this question type */
    private int correctCount;

    /** Total questions of this type */
    private int totalCount;

    /** Accuracy percentage for this question type */
    private double accuracyPercent;
}
