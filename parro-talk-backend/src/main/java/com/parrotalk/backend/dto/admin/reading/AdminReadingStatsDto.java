package com.parrotalk.backend.dto.admin.reading;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Aggregate KPI metrics for the admin IELTS Reading management dashboard.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingStatsDto {

    /** Total number of non-deleted reading tests */
    private long totalTests;

    /** Number of non-deleted reading tests with PUBLIC visibility */
    private long publicTests;

    /** Number of non-deleted reading tests with PRIVATE visibility */
    private long privateTests;

    /** Number of non-deleted reading tests awaiting review */
    private long pendingReviewTests;

    /** Number of non-deleted reading tests missing an answer key */
    private long missingAnswerKeyTests;

    /** Total number of non-deleted reading practice sessions */
    private long totalSessions;

    /** Number of non-deleted reading sessions currently in progress */
    private long inProgressSessions;

    /** Number of non-deleted reading sessions that have been submitted */
    private long submittedSessions;
}
