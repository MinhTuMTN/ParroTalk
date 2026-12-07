package com.parrotalk.backend.dto.ielts;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class IeltsPromptCoachingDto {

    private String feedbackLanguage;

    @Builder.Default
    private List<OutlineStepDto> outlineSteps = new ArrayList<>();

    @Builder.Default
    private List<VocabItemDto> keyVocabulary = new ArrayList<>();

    @Builder.Default
    private List<String> usefulStructures = new ArrayList<>();

    private String band8ModelEssay;

    @Builder.Default
    private List<String> modelEssayHighlights = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class OutlineStepDto {
        private String paragraph;
        private String purpose;
        private List<String> keyPoints;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class VocabItemDto {
        private String term;
        private String cefr;
        private String meaning;
        private String example;
    }
}
