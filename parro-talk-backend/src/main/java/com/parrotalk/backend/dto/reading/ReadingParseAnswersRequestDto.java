package com.parrotalk.backend.dto.reading;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for AI-assisted parsing of raw answer key text.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingParseAnswersRequestDto {
    /** Raw answer key text pasted by the user */
    @NotBlank(message = "Answer key text must not be empty.")
    @Size(max = 25000, message = "Answer key text is too large.")
    private String rawAnswerText;
}
