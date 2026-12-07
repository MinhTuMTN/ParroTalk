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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingSessionResponseDto {
    private UUID sessionId;
    private UUID testId;
    private String testTitle;
    private ReadingTestType testType;
    private ReadingAnswerSource answerSource;
    private ReadingPracticeMode mode;
    private ReadingTimerMode timerMode;

    @Builder.Default
    private List<Integer> selectedPassages = new ArrayList<>();

    private Integer timeLimitSeconds;
    private int elapsedSeconds;
    private ReadingSessionStatus status;
    private String guestToken;

    @Builder.Default
    private List<ReadingPassageDto> passages = new ArrayList<>();

    @Builder.Default
    private List<ReadingQuestionGroupDto> questionGroups = new ArrayList<>();

    @Builder.Default
    private Map<String, String> userAnswers = new LinkedHashMap<>();

    @Builder.Default
    private List<Integer> reviewFlags = new ArrayList<>();

    @Builder.Default
    private List<ReadingAnnotationDto> highlights = new ArrayList<>();

    private ReadingUiPreferencesDto uiPreferences;
    private Integer correctCount;
    private Integer totalQuestions;
    private Double accuracyPercent;
    private Double estimatedBand;

    /** Populated only after status == SUBMITTED. */
    private ReadingGradingResultDto gradingResult;

    /** Populated only after status == SUBMITTED to guarantee zero spoilers while IN_PROGRESS. */
    private List<ReadingAnswerSpecDto> answerKey;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime submittedAt;
}
