package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import com.parrotalk.backend.constant.listening.ListeningSourceType;
import com.parrotalk.backend.constant.listening.ListeningTestStatus;
import com.parrotalk.backend.constant.listening.ListeningTestVisibility;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningStructureVerificationDto {
    private UUID testId;
    private String title;
    private ListeningTestVisibility visibility;
    private ListeningTestStatus status;
    private ListeningSourceType sourceType;
    private String sourceFileName;
    private ListeningAudioMode audioMode;
    private String audioUrl;
    private int audioDurationSeconds;
    private int partCount;
    private int totalQuestions;
    private int recommendedTimeMinutes;
    private ListeningAnswerSource answerSource;
    private ListeningTranscriptStatus transcriptStatus;
    private int answeredCount;
    @Builder.Default
    private List<String> questionTypeTags = new ArrayList<>();
    @Builder.Default
    private List<PartSummary> partSummaries = new ArrayList<>();
    @Builder.Default
    private List<GroupSummary> questionGroupSummaries = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PartSummary {
        private int partNumber;
        private String title;
        private boolean hasAudio;
        private Double audioStartSec;
        private Double audioEndSec;
        private int durationSeconds;
        private int transcriptSegmentCount;
        private boolean hasDiagrams;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GroupSummary {
        private String groupId;
        private int partNumber;
        private ListeningQuestionType questionType;
        private int startQuestion;
        private int endQuestion;
        private int questionCount;
        private String instructionPreview;
    }
}
