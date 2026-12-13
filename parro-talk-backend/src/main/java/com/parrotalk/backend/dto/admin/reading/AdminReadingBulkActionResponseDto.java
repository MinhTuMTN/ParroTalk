package com.parrotalk.backend.dto.admin.reading;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response payload summarizing the number of reading tests affected by a bulk action.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingBulkActionResponseDto {

    /** Number of reading tests modified or deleted */
    private long affectedCount;
}
