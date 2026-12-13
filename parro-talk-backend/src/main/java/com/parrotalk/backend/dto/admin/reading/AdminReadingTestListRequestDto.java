package com.parrotalk.backend.dto.admin.reading;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Query parameters for filtering, sorting, and paginating reading tests in the admin panel.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingTestListRequestDto {

    /** Optional keyword matched against test title, category, or owner name/email */
    private String search;

    /** Optional visibility filter */
    private ReadingTestVisibility visibility;

    /** Optional readiness status filter */
    private ReadingTestStatus status;

    /** Optional IELTS module filter */
    private ReadingTestType testType;

    /** Optional category / collection filter */
    private String category;

    /** Optional CEFR proficiency level filter */
    private String cefrLevel;

    /** Optional answer key provenance filter */
    private ReadingAnswerSource answerSource;

    /** Zero-based page index */
    @Builder.Default
    @Min(0)
    private int page = 0;

    /** Page size (1..100) */
    @Builder.Default
    @Min(1)
    @Max(100)
    private int size = 15;

    /** Sort field: createdAt, updatedAt, title, totalQuestions, or sessionCount */
    @Builder.Default
    private String sortBy = "createdAt";

    /** Sort direction: asc or desc */
    @Builder.Default
    private String sortDir = "desc";
}
