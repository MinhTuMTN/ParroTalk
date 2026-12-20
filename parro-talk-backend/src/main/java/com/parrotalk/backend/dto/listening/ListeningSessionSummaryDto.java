package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningPracticeMode;
import com.parrotalk.backend.constant.listening.ListeningSessionStatus;
import com.parrotalk.backend.constant.listening.ListeningTimerMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningSessionSummaryDto {
    private UUID sessionId;
    private UUID testId;
    private String testTitle;
    private ListeningPracticeMode mode;
    private ListeningTimerMode timerMode;
    @Builder.Default
    private List<Integer> selectedParts = new ArrayList<>();
    private int elapsedSeconds;
    private Integer timeLimitSeconds;
    private ListeningSessionStatus status;
    private Integer correctCount;
    private Integer totalQuestions;
    private Double accuracyPercent;
    private Double estimatedBand;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime submittedAt;
}
