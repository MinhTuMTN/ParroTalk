package com.parrotalk.backend.dto.listening;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ListeningParseAnswersRequestDto {
    @NotBlank(message = "Answer key text is required.")
    private String rawAnswerKey;
}
