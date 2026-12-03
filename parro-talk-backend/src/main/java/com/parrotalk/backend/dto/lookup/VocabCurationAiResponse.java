package com.parrotalk.backend.dto.lookup;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class VocabCurationAiResponse {

    private String commonMeaningVn;
    private List<String> wordForms;
    private List<CuratedSenseItem> senses;
    private List<CuratedPhraseItem> idioms;
    private List<CuratedPhraseItem> phrasalVerbs;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExtraExampleItem {
        private String en;
        private String vn;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CollocationItem {
        private String phrase;
        private String meaningVn;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WordMeaningItem {
        private String word;
        private String meaningVn;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CuratedSenseItem {
        private Integer index;
        private Integer duplicateOfIndex;
        private Boolean recommended;
        private Integer priorityOrder;
        private String partOfSpeech;
        private String cefrLevel;
        private String definitionEn;
        private String definitionVn;
        private String usageContextVn;
        private String exampleEn;
        private String exampleVn;
        private List<ExtraExampleItem> extraExamples;
        private List<CollocationItem> collocations;
        private List<WordMeaningItem> synonyms;
        private List<WordMeaningItem> antonyms;
        private List<WordMeaningItem> relatedWords;
        private String topic;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CuratedPhraseItem {
        private Integer index;
        private String phrase;
        private Boolean recommended;
        private String definitionEn;
        private String definitionVn;
        private String usageContextVn;
        private String exampleEn;
        private String exampleVn;
    }
}
