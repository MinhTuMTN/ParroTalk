package com.parrotalk.backend.dto.listening;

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
public class ListeningGradingResultDto {
    private int correctCount;
    private int totalQuestions;
    private double accuracyPercent;
    private double estimatedBand;
    private String scaledBandNote;
    @Builder.Default
    private List<ListeningQuestionResultDto> questionResults = new ArrayList<>();
    @Builder.Default
    private List<ListeningTypeBreakdownDto> typeBreakdown = new ArrayList<>();
}
