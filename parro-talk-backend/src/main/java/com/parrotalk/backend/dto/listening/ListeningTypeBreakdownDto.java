package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningTypeBreakdownDto {
    private ListeningQuestionType questionType;
    private int correctCount;
    private int totalCount;
    private double accuracyPercent;
}
