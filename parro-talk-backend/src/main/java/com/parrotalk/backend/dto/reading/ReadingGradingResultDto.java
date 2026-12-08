package com.parrotalk.backend.dto.reading;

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
public class ReadingGradingResultDto {
    private int correctCount;
    private int totalQuestions;
    private double accuracyPercent;
    private double estimatedBand;
    private String scaledBandNote;

    @Builder.Default
    private List<ReadingQuestionResultDto> questionResults = new ArrayList<>();

    @Builder.Default
    private List<ReadingTypeBreakdownDto> typeBreakdown = new ArrayList<>();
}
