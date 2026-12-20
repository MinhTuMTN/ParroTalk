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
public class ListeningAnswerSpecDto {
    private int questionNumber;
    private String correctAnswer;
    @Builder.Default
    private List<String> acceptableAnswers = new ArrayList<>();
    private String evidenceQuote;
    private String evidenceSegmentId;
    private Double evidenceTimestampSec;
    private String explanationVn;
    private boolean aiGenerated;
}
