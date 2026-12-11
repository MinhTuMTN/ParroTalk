package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingTestType;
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

    /** Optional title/description search keyword */
    private String search;

    /** Zero-based page index */
    @Builder.Default
    private int page = 0;

    /** Page size */
    @Builder.Default
    private int size = 12;
}
