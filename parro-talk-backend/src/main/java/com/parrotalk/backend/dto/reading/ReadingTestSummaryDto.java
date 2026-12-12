package com.parrotalk.backend.dto.reading;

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
 * Summary card representation of an IELTS Reading test for hub listings.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingTestSummaryDto {
    /** Reading test ID */
    private UUID id;

    /** Test title */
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

    /** Number of passages */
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

    /** CEFR proficiency level (A1, A2, B1, B2, C1, C2) */
    private String cefrLevel;

    /** Creation timestamp */
    private LocalDateTime createdAt;
}
