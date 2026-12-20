package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningPracticeMode;
import com.parrotalk.backend.constant.listening.ListeningSessionStatus;
import com.parrotalk.backend.constant.listening.ListeningTimerMode;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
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
public class ListeningSessionResponseDto {
    private UUID sessionId;
    private UUID testId;
    private String testTitle;
    private ListeningAudioMode audioMode;
    private String audioUrl;
    private int audioDurationSeconds;
    private ListeningAnswerSource answerSource;
    private ListeningTranscriptStatus transcriptStatus;
    private ListeningPracticeMode mode;
    private ListeningTimerMode timerMode;
    @Builder.Default
    private List<Integer> selectedParts = new ArrayList<>();
    private Integer timeLimitSeconds;
    private int elapsedSeconds;
    private double audioPositionSeconds;
    private int activePartNumber;
    private boolean audioCompleted;
    private ListeningSessionStatus status;
    @Builder.Default
    private List<ListeningPartDto> parts = new ArrayList<>();
    @Builder.Default
    private List<ListeningQuestionGroupDto> questionGroups = new ArrayList<>();
    @Builder.Default
    private Map<String, String> userAnswers = new LinkedHashMap<>();
    @Builder.Default
    private List<Integer> reviewFlags = new ArrayList<>();
    @Builder.Default
    private List<ListeningAnnotationDto> highlights = new ArrayList<>();
    @Builder.Default
    private List<ListeningFreeNoteDto> freeNotes = new ArrayList<>();
    private ListeningUiPreferencesDto uiPreferences;
    private Integer correctCount;
    private Integer totalQuestions;
    private Double accuracyPercent;
    private Double estimatedBand;
    private ListeningGradingResultDto gradingResult;
    private List<ListeningAnswerSpecDto> answerKey;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime submittedAt;
}
