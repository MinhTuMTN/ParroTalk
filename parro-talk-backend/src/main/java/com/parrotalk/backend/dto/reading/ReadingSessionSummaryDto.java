package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Lightweight summary of a reading practice session for history and active-session lists.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingSessionSummaryDto {
    /** Session ID */
    private UUID sessionId;

    /** Associated test ID */
    private UUID testId;

    /** Associated test title */
    private String testTitle;

    /** IELTS Reading module type */
    private ReadingTestType testType;

    /** Practice mode */
    private ReadingPracticeMode mode;

    /** Timer mode */
    private ReadingTimerMode timerMode;

    /** Selected passage numbers */
    @Builder.Default
    private List<Integer> selectedPassages = new ArrayList<>();

    /** Elapsed time in seconds */
    private int elapsedSeconds;

    /** Configured time limit in seconds, if any */
    private Integer timeLimitSeconds;

    /** Session status */
    private ReadingSessionStatus status;

    /** Number of questions with non-blank user answers */
    private int answeredCount;

    /** Correct answer count after submission */
    private Integer correctCount;

    /** Total gradable questions */
    private Integer totalQuestions;

    /** Accuracy percentage after submission */
    private Double accuracyPercent;

    /** Estimated IELTS band score after submission */
    private Double estimatedBand;

    /** Creation timestamp */
    private LocalDateTime createdAt;

    /** Last update timestamp */
    private LocalDateTime updatedAt;

    /** Submission timestamp */
    private LocalDateTime submittedAt;
}
