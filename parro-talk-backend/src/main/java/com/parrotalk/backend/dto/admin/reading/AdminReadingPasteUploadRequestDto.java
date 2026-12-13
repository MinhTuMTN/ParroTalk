package com.parrotalk.backend.dto.admin.reading;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for admin creation of a reading test from pasted raw text.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingPasteUploadRequestDto {

    /** Raw passage and question text to parse */
    @NotBlank(message = "Reading test content must not be empty.")
    @Size(max = 120000, message = "Reading content is too large (max 120,000 characters).")
    private String rawText;

    /** Optional custom title for the test */
    @Size(max = 300, message = "Title must not exceed 300 characters.")
    private String title;

    /** Optional IELTS Reading module type */
    private ReadingTestType testType;

    /** Optional book or collection category */
    @Size(max = 120, message = "Category must not exceed 120 characters.")
    private String category;

    /** Optional CEFR proficiency level (A1..C2) */
    @Size(max = 16, message = "CEFR level must not exceed 16 characters.")
    private String cefrLevel;

    /** Initial visibility scope (defaults to PUBLIC for admin uploads) */
    @Builder.Default
    private ReadingTestVisibility visibility = ReadingTestVisibility.PUBLIC;

    /** Optional raw answer key text */
    @Size(max = 25000, message = "Answer key text is too large.")
    private String rawAnswerKey;
}
