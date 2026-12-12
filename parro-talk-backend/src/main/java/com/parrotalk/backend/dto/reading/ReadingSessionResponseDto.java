package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Full response payload for an active or submitted IELTS Reading practice session.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingSessionResponseDto {
    /** Session ID */
    private UUID sessionId;

    /** Associated reading test ID */
    private UUID testId;

    /** Reading test title */
    private String testTitle;

    /** IELTS Reading module type */
    private ReadingTestType testType;

    /** Provenance of the test's answer key */
    private ReadingAnswerSource answerSource;

    /** Practice mode (EXAM or DICTIONARY) */
    private ReadingPracticeMode mode;

    /** Timer mode */
    private ReadingTimerMode timerMode;

    /** Selected passage numbers included in this session */
    @Builder.Default
    private List<Integer> selectedPassages = new ArrayList<>();

    /** Time limit in seconds, if countdown mode is enabled */
    private Integer timeLimitSeconds;

    /** Elapsed time in seconds */
    private int elapsedSeconds;

    /** Current session status */
    private ReadingSessionStatus status;

    /** Passages included in this session */
    @Builder.Default
    private List<ReadingPassageDto> passages = new ArrayList<>();

    /** Question groups included in this session */
    @Builder.Default
    private List<ReadingQuestionGroupDto> questionGroups = new ArrayList<>();

    /** Saved user answers keyed by question number string */
    @Builder.Default
    private Map<String, String> userAnswers = new LinkedHashMap<>();

    /** Question numbers flagged for review */
    @Builder.Default
    private List<Integer> reviewFlags = new ArrayList<>();

    /** User highlights and annotations */
    @Builder.Default
    private List<ReadingAnnotationDto> highlights = new ArrayList<>();

    /** User UI preferences for the exam workspace */
    private ReadingUiPreferencesDto uiPreferences;

    /** Correct answer count after submission */
    private Integer correctCount;

    /** Total gradable questions */
    private Integer totalQuestions;

    /** Accuracy percentage after submission */
    private Double accuracyPercent;

    /** Estimated IELTS band score after submission */
    private Double estimatedBand;

    /** Populated only after status == SUBMITTED. */
    private ReadingGradingResultDto gradingResult;

    /** Populated only after status == SUBMITTED to guarantee zero spoilers while IN_PROGRESS. */
    private List<ReadingAnswerSpecDto> answerKey;

    /** Creation timestamp */
    private LocalDateTime createdAt;

    /** Last update timestamp */
    private LocalDateTime updatedAt;

    /** Submission timestamp */
    private LocalDateTime submittedAt;
}
