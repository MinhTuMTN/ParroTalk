package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingTypeBreakdownDto {
    private ReadingQuestionType questionType;
    private int correctCount;
    private int totalCount;
    private double accuracyPercent;
}
