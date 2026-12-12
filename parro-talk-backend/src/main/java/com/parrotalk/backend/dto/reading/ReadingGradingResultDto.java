package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Aggregated grading result and band score breakdown for a submitted reading session.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingGradingResultDto {
    /** Number of correct answers */
    private int correctCount;

    /** Total number of graded questions */
    private int totalQuestions;

    /** Accuracy percentage (0-100) */
    private double accuracyPercent;

    /** Estimated IELTS Reading band score */
    private double estimatedBand;

    /** Explanatory note for scaled band calculation */
    private String scaledBandNote;

    /** Per-question grading details */
    @Builder.Default
    private List<ReadingQuestionResultDto> questionResults = new ArrayList<>();

    /** Accuracy breakdown grouped by question type */
    @Builder.Default
    private List<ReadingTypeBreakdownDto> typeBreakdown = new ArrayList<>();
}
