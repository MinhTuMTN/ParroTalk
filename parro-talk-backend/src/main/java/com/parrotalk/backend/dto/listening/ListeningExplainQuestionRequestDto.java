package com.parrotalk.backend.dto.listening;

import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ListeningExplainQuestionRequestDto {
    @Min(1)
    private int questionNumber;
}
