package com.parrotalk.backend.dto.reading;

import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingExplainQuestionRequestDto {
    @Min(value = 1, message = "questionNumber must be >= 1.")
    private int questionNumber;
}
