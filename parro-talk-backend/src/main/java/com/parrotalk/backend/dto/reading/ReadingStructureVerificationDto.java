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
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingStructureVerificationDto {
    /** Reading test ID */
    private UUID testId;

    /** Reading test title */
    private String title;

    /** IELTS Reading module type */
    private ReadingTestType testType;

    /** Test visibility scope */
    private ReadingTestVisibility visibility;

    /** Test readiness status */
    private ReadingTestStatus status;

    /** Origin source type */
    private ReadingSourceType sourceType;

    /** Original uploaded file name, if any */
    private String sourceFileName;

    /** Number of parsed passages */
    private int passageCount;

    /** Total number of parsed questions */
    private int totalQuestions;

    /** Recommended completion time in minutes */
    private int recommendedTimeMinutes;

    /** Provenance of the answer key */
    private ReadingAnswerSource answerSource;

    /** Number of questions that currently have an answer key entry */
    private int answeredCount;

    /** Question type tags present in the test */
    @Builder.Default
    private List<String> questionTypeTags = new ArrayList<>();

    /** Per-passage structural summaries */
    @Builder.Default
    private List<PassageSummary> passageSummaries = new ArrayList<>();

    /** Per-question-group structural summaries */
    @Builder.Default
    private List<QuestionGroupSummary> questionGroupSummaries = new ArrayList<>();

    /**
     * Structural summary of a single parsed reading passage.
     *
     * @author MinhTuMTN
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PassageSummary {
        /** 1-based passage number */
        private int passageNumber;

        /** Passage title */
        private String title;

        /** Number of paragraphs in the passage */
        private int paragraphCount;

        /** Approximate word count of the passage */
        private int wordCount;

        /** Whether the passage includes embedded diagrams */
        private boolean hasDiagrams;
    }

    /**
     * Structural summary of a single parsed question group.
     *
     * @author MinhTuMTN
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QuestionGroupSummary {
        /** Group identifier */
        private String groupId;

        /** 1-based passage number this group belongs to */
        private int passageNumber;

        /** Question type for this group */
        private ReadingQuestionType questionType;

        /** First question number in the group */
        private int startQuestion;

        /** Last question number in the group */
        private int endQuestion;

        /** Number of questions in the group */
        private int questionCount;

        /** Truncated preview of the group instruction */
        private String instructionPreview;
    }
}
