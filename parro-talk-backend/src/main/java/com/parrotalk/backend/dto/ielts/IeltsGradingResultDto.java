package com.parrotalk.backend.dto.ielts;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.parrotalk.backend.constant.ielts.IeltsCriterion;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class IeltsGradingResultDto {

    private double overallBand;
    private Double rawMeanBand;
    private int taTrBand;
    private int ccBand;
    private int lrBand;
    private int graBand;

    private int rawTaTrBand;
    private int rawCcBand;
    private int rawLrBand;
    private int rawGraBand;

    @Builder.Default
    private List<CriterionAssessmentDto> criteria = new ArrayList<>();

    @Builder.Default
    private List<AppliedBandCapDto> appliedBandCaps = new ArrayList<>();

    @Builder.Default
    private List<InlineIssueDto> inlineIssues = new ArrayList<>();

    @Builder.Default
    private List<UpgradedSentenceDto> upgradedSentences = new ArrayList<>();

    private String overallSummary;
    private String feedbackLanguage;
    private IeltsNlpDossierDto nlpDossier;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CriterionAssessmentDto {
        private IeltsCriterion criterion;
        private String nameEn;
        private String nameVn;
        private int rawBand;
        private int band;
        @Builder.Default
        private List<String> evidenceQuotes = new ArrayList<>();
        @Builder.Default
        private Map<String, Boolean> checklist = new LinkedHashMap<>();
        @Builder.Default
        private List<String> negativeCapsTriggered = new ArrayList<>();
        @Builder.Default
        private List<String> strengths = new ArrayList<>();
        @Builder.Default
        private List<String> weaknesses = new ArrayList<>();
        private String nextBandAdvice;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AppliedBandCapDto {
        private IeltsCriterion criterion;
        private int beforeBand;
        private int afterBand;
        private String capCode;
        private String reasonEn;
        private String reasonVn;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class InlineIssueDto {
        private String id;
        private String source; // LANGUAGETOOL | AI
        private String type;   // GRAMMAR | SPELLING | WORD_CHOICE | PUNCTUATION | COHESION | TASK_DATA | TONE
        private IeltsCriterion criterion;
        private String severity; // MAJOR | MINOR
        private int offset;
        private int length;
        private String original;
        private String suggestion;
        private String explanation;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UpgradedSentenceDto {
        private String original;
        private String upgraded;
        private String targetBand;
        private IeltsCriterion criterionFocus;
        private String explanation;
    }
}
