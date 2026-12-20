package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningSourceType;
import com.parrotalk.backend.constant.listening.ListeningTestStatus;
import com.parrotalk.backend.constant.listening.ListeningTestVisibility;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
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
public class ListeningTestSummaryDto {
    private UUID id;
    private String title;
    private ListeningTestVisibility visibility;
    private ListeningTestStatus status;
    private ListeningSourceType sourceType;
    private String sourceFileName;
    private ListeningAudioMode audioMode;
    private int audioDurationSeconds;
    private int partCount;
    private int totalQuestions;
    private int recommendedTimeMinutes;
    private ListeningAnswerSource answerSource;
    private ListeningTranscriptStatus transcriptStatus;
    @Builder.Default
    private List<String> questionTypeTags = new ArrayList<>();
    private String category;
    private String cefrLevel;
    private LocalDateTime createdAt;
}
