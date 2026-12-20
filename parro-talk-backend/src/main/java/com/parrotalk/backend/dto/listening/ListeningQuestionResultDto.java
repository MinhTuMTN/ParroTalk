package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningQuestionType;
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
public class ListeningQuestionResultDto {
    private int questionNumber;
    private ListeningQuestionType questionType;
    private String userAnswer;
    private String correctAnswer;
    @Builder.Default
    private List<String> acceptableAnswers = new ArrayList<>();
    private boolean correct;
    private boolean skipped;
    private String evidenceQuote;
    private String evidenceSegmentId;
    private Double evidenceTimestampSec;
    private String explanationVn;
    private boolean aiGenerated;
}
