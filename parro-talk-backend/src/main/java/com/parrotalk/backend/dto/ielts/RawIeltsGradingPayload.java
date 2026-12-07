package com.parrotalk.backend.dto.ielts;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured output payload returned by the single-call Anthropic assessment tool.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class RawIeltsGradingPayload {

    private RawCriterionBlock taTr;
    private RawCriterionBlock cc;
    private RawCriterionBlock lr;
    private RawCriterionBlock gra;

    @Builder.Default
    private List<RawInlineIssue> inlineIssues = new ArrayList<>();

    @Builder.Default
    private List<RawUpgradedSentence> upgradedSentences = new ArrayList<>();

    private String overallSummary;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RawCriterionBlock {
        @Builder.Default
        private List<String> evidenceQuotes = new ArrayList<>();
        @Builder.Default
        private Map<String, Boolean> checklist = new LinkedHashMap<>();
        @Builder.Default
        private List<String> negativeCapsTriggered = new ArrayList<>();
        private Integer rawBand;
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
    public static class RawInlineIssue {
        private String type;
        private String criterion;
        private String severity;
        private String original;
        private String suggestion;
        private String explanation;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RawUpgradedSentence {
        private String original;
        private String upgraded;
        private String targetBand;
        private String criterionFocus;
        private String explanation;
    }
}
