package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Spoiler-free summary returned after parsing/updating a reading test so users can confirm
 * passage/question structure and answer availability without revealing correct answers.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingStructureVerificationDto {
    private UUID testId;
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
    private int answeredCount;

    @Builder.Default
    private List<String> questionTypeTags = new ArrayList<>();

    @Builder.Default
    private List<PassageSummary> passageSummaries = new ArrayList<>();

    @Builder.Default
    private List<QuestionGroupSummary> questionGroupSummaries = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PassageSummary {
        private int passageNumber;
        private String title;
        private int paragraphCount;
        private int wordCount;
        private boolean hasDiagrams;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QuestionGroupSummary {
        private String groupId;
        private int passageNumber;
        private ReadingQuestionType questionType;
        private int startQuestion;
        private int endQuestion;
        private int questionCount;
        private String instructionPreview;
    }
}
