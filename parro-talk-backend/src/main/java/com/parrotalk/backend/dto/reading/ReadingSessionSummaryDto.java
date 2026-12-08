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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingSessionSummaryDto {
    private UUID sessionId;
    private UUID testId;
    private String testTitle;
    private ReadingTestType testType;
    private ReadingPracticeMode mode;
    private ReadingTimerMode timerMode;

    @Builder.Default
    private List<Integer> selectedPassages = new ArrayList<>();

    private int elapsedSeconds;
    private Integer timeLimitSeconds;
    private ReadingSessionStatus status;
    private Integer correctCount;
    private Integer totalQuestions;
    private Double accuracyPercent;
    private Double estimatedBand;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime submittedAt;
}
