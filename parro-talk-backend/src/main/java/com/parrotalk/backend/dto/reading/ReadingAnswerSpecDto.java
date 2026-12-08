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
public class ReadingAnswerSpecDto {
    private int questionNumber;
    private String correctAnswer;

    @Builder.Default
    private List<String> acceptableAnswers = new ArrayList<>();

    private String evidenceQuote;
    private String evidenceParagraphId;
    private String explanationVn;
    private boolean aiGenerated;
}
