package com.parrotalk.backend.dto.admin.reading;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Summary projection of a reading test for admin catalog management,
 * including owner attribution and session activity counts.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingTestSummaryDto {

    /** Reading test ID */
    private UUID id;

    /** Display title of the reading test */
    private String title;

    /** IELTS Reading module type */
    private ReadingTestType testType;

    /** Visibility scope */
    private ReadingTestVisibility visibility;

    /** Readiness status */
    private ReadingTestStatus status;

    /** Origin source type */
    private ReadingSourceType sourceType;

    /** Original uploaded file name, if any */
    private String sourceFileName;

    /** Number of passages in the test */
    private int passageCount;

    /** Total number of questions */
    private int totalQuestions;

    /** Recommended completion time in minutes */
    private int recommendedTimeMinutes;

    /** Provenance of the answer key */
    private ReadingAnswerSource answerSource;

    /** Question type tags present in the test */
    @Builder.Default
    private List<String> questionTypeTags = new ArrayList<>();

    /** Book or collection category */
    private String category;

    /** CEFR proficiency level (A1..C2) */
    private String cefrLevel;

    /** ID of the user who created/uploaded the test, if any */
    private UUID ownerId;

    /** Full name of the test owner, if any */
    private String ownerName;

    /** Email address of the test owner, if any */
    private String ownerEmail;

    /** Total number of non-deleted sessions for this test */
    private long sessionCount;

    /** Number of currently in-progress sessions for this test */
    private long inProgressSessionCount;

    /** Number of submitted sessions for this test */
    private long submittedSessionCount;

    /** Creation timestamp */
    private LocalDateTime createdAt;

    /** Last update timestamp */
    private LocalDateTime updatedAt;
}
