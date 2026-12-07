package com.parrotalk.backend.dto.ielts;

import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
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
public class IeltsSubmissionDetailDto {
    private UUID id;
    private UUID testId;
    private IeltsPromptDto prompt;
    private UUID parentSubmissionId;
    private int revisionNumber;
    private IeltsPracticeMode practiceMode;
    private String feedbackLanguage;
    private String essayText;
    private IeltsSubmissionStatus status;
    private int wordCount;
    private int netWordCount;
    private int timeSpentSeconds;
    private Integer taTrBand;
    private Integer ccBand;
    private Integer lrBand;
    private Integer graBand;
    private Double overallBand;
    private IeltsNlpDossierDto nlpDossier;
    private IeltsGradingResultDto gradingResult;
    private String modelUsed;
    private boolean billedToQuota;
    private LocalDateTime gradedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Builder.Default
    private List<RevisionNodeDto> revisions = new ArrayList<>();

    private BandDeltaDto bandDeltaVsParent;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RevisionNodeDto {
        private UUID id;
        private int revisionNumber;
        private IeltsSubmissionStatus status;
        private Double overallBand;
        private Integer taTrBand;
        private Integer ccBand;
        private Integer lrBand;
        private Integer graBand;
        private LocalDateTime gradedAt;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BandDeltaDto {
        private Double overallDelta;
        private Integer taTrDelta;
        private Integer ccDelta;
        private Integer lrDelta;
        private Integer graDelta;
    }
}
