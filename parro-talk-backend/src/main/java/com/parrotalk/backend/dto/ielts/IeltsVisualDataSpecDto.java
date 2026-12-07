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
public class IeltsVisualDataSpecDto {

    private String chartType;
    private String title;
    private String units;
    private String timePeriod;

    @Builder.Default
    private List<String> categories = new ArrayList<>();

    @Builder.Default
    private List<KeyNumberItem> keyNumbers = new ArrayList<>();

    @Builder.Default
    private List<String> overviewTrends = new ArrayList<>();

    @Builder.Default
    private List<String> keyFeatures = new ArrayList<>();

    @Builder.Default
    private List<String> notableComparisons = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class KeyNumberItem {
        private String label;
        private String value;
        private String unit;
        private String period;
    }
}
