package com.parrotalk.backend.dto.studynotes;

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
public class LlmStudyNotesResponse {
    private Overview overview;
    private List<VocabItem> vocabularies;
    private List<StructureItem> structures;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Overview {
        private String summaryVi;
        private String topicLabel;
        private String registerTone;
        private String communicativePurposeVi;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class VocabItem {
        private String term;
        private String lookupWord;
        private String category;
        private String partOfSpeech;
        private String cefrLevel;
        private String ipa;
        private String meaningVi;
        private String usageNoteVi;
        private Integer segmentIndex;
        private String quote;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class StructureItem {
        private String pattern;
        private String explanationVi;
        private Integer segmentIndex;
        private String quote;
        private List<Example> examples;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Example {
        private String en;
        private String vi;
    }
}
