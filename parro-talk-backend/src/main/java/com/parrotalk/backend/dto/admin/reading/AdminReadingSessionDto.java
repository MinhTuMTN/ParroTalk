package com.parrotalk.backend.dto.admin.reading;

import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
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
 * Admin view of a user's reading practice session associated with a reading test.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingSessionDto {

    /** Reading session ID */
    private UUID sessionId;

    /** Associated reading test ID */
    private UUID testId;

    /** ID of the user who owns the session */
    private UUID userId;

    /** Full name of the user */
    private String userName;

    /** Email address of the user */
    private String userEmail;

    /** Practice mode (EXAM or DICTIONARY) */
    private ReadingPracticeMode mode;

    /** Timer behavior mode */
    private ReadingTimerMode timerMode;

    /** Selected passage numbers */
    @Builder.Default
    private List<Integer> selectedPassages = new ArrayList<>();

    /** Total elapsed seconds recorded */
    private int elapsedSeconds;

    /** Configured time limit in seconds, if any */
    private Integer timeLimitSeconds;

    /** Current lifecycle status of the session */
    private ReadingSessionStatus status;

    /** Number of questions with non-blank answers saved */
    private int answeredCount;

    /** Number of correctly answered questions after submission */
    private Integer correctCount;

    /** Total number of gradable questions */
    private Integer totalQuestions;

    /** Accuracy percentage (0-100) after submission */
    private Double accuracyPercent;

    /** Estimated IELTS Reading band score after submission */
    private Double estimatedBand;

    /** Creation timestamp */
    private LocalDateTime createdAt;

    /** Last update timestamp */
    private LocalDateTime updatedAt;

    /** Submission timestamp, if submitted */
    private LocalDateTime submittedAt;
}
