package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingTestDetailDto {
    private UUID id;
    private String title;
    private String description;
    private ReadingTestType testType;
    private ReadingTestVisibility visibility;
    private ReadingTestStatus status;
    private ReadingSourceType sourceType;
    private String sourceFileName;
    private int passageCount;
    private int totalQuestions;
    private int recommendedTimeMinutes;
    private ReadingAnswerSource answerSource;
    private boolean systemSeed;
    private boolean owner;

    @Builder.Default
    private List<ReadingPassageDto> passages = new ArrayList<>();

    @Builder.Default
    private List<ReadingQuestionGroupDto> questionGroups = new ArrayList<>();

    /** Populated only when explicitly requested by the owner/admin for manual editing. */
    private List<ReadingAnswerSpecDto> answerKey;

    private LocalDateTime createdAt;
}
