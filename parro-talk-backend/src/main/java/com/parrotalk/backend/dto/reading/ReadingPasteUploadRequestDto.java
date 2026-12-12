package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for creating a reading test from pasted raw text.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingPasteUploadRequestDto {
    /** Optional custom title for the test */
    @Size(max = 300, message = "Title must not exceed 300 characters.")
    private String title;

    /** IELTS Reading module type */
    private ReadingTestType testType;

    /** Raw passage and question text to parse */
    @NotBlank(message = "Reading test content must not be empty.")
    @Size(max = 120000, message = "Reading content is too large (max 120,000 characters).")
    private String rawText;

    /** Optional raw answer key text */
    @Size(max = 25000, message = "Answer key text is too large.")
    private String rawAnswerKey;
}
