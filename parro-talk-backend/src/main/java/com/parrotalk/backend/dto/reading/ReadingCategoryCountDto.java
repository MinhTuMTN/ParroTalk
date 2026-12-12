package com.parrotalk.backend.dto.reading;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Aggregated category summary with the number of matching public reading tests.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingCategoryCountDto {
    /** Category or book/collection name */
    private String category;

    /** Number of public ready tests in this category */
    private long testCount;
}
