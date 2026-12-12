package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Query parameter DTO for filtering and paginating public IELTS Reading tests.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingTestListRequestDto {

    /** Optional IELTS module filter */
    private ReadingTestType testType;

    /** Optional passage count filter (3+ matches full tests) */
    private Integer passageCount;

    /** Optional question type tag filter */
    private String questionType;

    /** Optional category / collection filter */
    private String category;

    /** Optional CEFR proficiency level filter (e.g. A1..C2) */
    private String cefrLevel;

    /** Optional title search keyword */
    private String search;

    /** Zero-based page index */
    @Builder.Default
    @Min(0)
    private int page = 0;

    /** Page size */
    @Builder.Default
    @Min(1)
    @Max(50)
    private int size = 12;
}
