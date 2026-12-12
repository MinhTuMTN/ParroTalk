package com.parrotalk.backend.dto.reading;

import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload to generate an AI explanation for a specific reading question.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingExplainQuestionRequestDto {
    /** 1-based question number to explain */
    @Min(value = 1, message = "questionNumber must be >= 1.")
    private int questionNumber;
}
