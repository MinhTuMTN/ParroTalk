package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingQuestionType;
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
public class ReadingQuestionResultDto {
    private int questionNumber;
    private ReadingQuestionType questionType;
    private String userAnswer;
    private String correctAnswer;

    @Builder.Default
    private List<String> acceptableAnswers = new ArrayList<>();

    private boolean correct;
    private boolean skipped;
    private String evidenceQuote;
    private String evidenceParagraphId;
    private String explanationVn;
    private boolean aiGenerated;
}
