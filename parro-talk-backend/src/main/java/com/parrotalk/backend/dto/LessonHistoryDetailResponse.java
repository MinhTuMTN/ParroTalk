package com.parrotalk.backend.dto;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.constant.MediaType;
import com.parrotalk.backend.constant.SourceType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Detailed dictation learning history response for a lesson, including all attempts
 * and the segment-by-segment answers for the selected attempt.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LessonHistoryDetailResponse {

    private LessonInfo lesson;
    private List<AttemptSummary> attempts;
    private UUID selectedAttemptId;
    private List<AnswerDetail> answers;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LessonInfo {
        private UUID id;
        private String title;
        private String thumbnailUrl;
        private String fileUrl;
        private Integer duration;
        private String program;
        private String source;
        private SourceType sourceType;
        private MediaType mediaType;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AttemptSummary {
        private UUID historyId;
        private int attemptNumber;
        private DictationMode dictationMode;
        private int overallScore;
        private Integer totalTimeSpent;
        private LocalDateTime submittedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnswerDetail {
        private UUID id;
        private UUID segmentId;
        private int displayOrder;
        private double startTime;
        private double endTime;
        private String referenceText;
        private String userAnswer;
        private int score;
    }
}
