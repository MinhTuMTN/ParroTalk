package com.parrotalk.backend.reading;

import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingGradingResultDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.service.reading.ReadingAnswerGrader;
import com.parrotalk.backend.service.reading.ReadingBandCalculator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ReadingAnswerGrader} and {@link ReadingBandCalculator}.
 *
 * @author MinhTuMTN
 */
class ReadingAnswerGraderTest {

    /** Grader instance under test */
    private final ReadingAnswerGrader grader = new ReadingAnswerGrader();

    /**
     * Verifies case-insensitive matching, optional parenthetical words, slash alternatives, and UK/US spelling.
     */
    @Test
    void gradesCaseInsensitiveParenthesesSlashesAndUkUsEquivalence() {
        ReadingQuestionGroupDto completionGroup = ReadingQuestionGroupDto.builder()
                .groupId("g1")
                .passageNumber(1)
                .questionType(ReadingQuestionType.NOTE_COMPLETION)
                .startQuestion(1)
                .endQuestion(4)
                .questions(List.of(
                        ReadingQuestionItemDto.builder().questionNumber(1).wordLimit(3).build(),
                        ReadingQuestionItemDto.builder().questionNumber(2).wordLimit(1).build(),
                        ReadingQuestionItemDto.builder().questionNumber(3).wordLimit(2).build(),
                        ReadingQuestionItemDto.builder().questionNumber(4).wordLimit(1).build()
                ))
                .build();

        List<ReadingAnswerSpecDto> keys = List.of(
                ReadingAnswerSpecDto.builder().questionNumber(1).correctAnswer("(the) industrial revolution").build(),
                ReadingAnswerSpecDto.builder().questionNumber(2).correctAnswer("19 / nineteen").build(),
                ReadingAnswerSpecDto.builder().questionNumber(3).correctAnswer("city centre").build(),
                ReadingAnswerSpecDto.builder().questionNumber(4).correctAnswer("colour").build()
        );

        ReadingGradingResultDto result = grader.grade(
                List.of(completionGroup),
                keys,
                Map.of(
                        "1", "Industrial Revolution",
                        "2", "NINETEEN.",
                        "3", "city center",
                        "4", "COLOR"
                ),
                ReadingTestType.ACADEMIC
        );

        assertThat(result.getCorrectCount()).isEqualTo(4);
        assertThat(result.getTotalQuestions()).isEqualTo(4);
        assertThat(result.getAccuracyPercent()).isEqualTo(100.0);
    }

    /**
     * Verifies word-limit enforcement and TRUE/FALSE/NOT GIVEN shorthand normalization.
     */
    @Test
    void enforcesWordLimitAndHandlesTfngYnngShorthands() {
        ReadingQuestionGroupDto tfng = ReadingQuestionGroupDto.builder()
                .groupId("tfng")
                .passageNumber(1)
                .questionType(ReadingQuestionType.TRUE_FALSE_NOT_GIVEN)
                .startQuestion(1)
                .endQuestion(3)
                .questions(List.of(
                        ReadingQuestionItemDto.builder().questionNumber(1).build(),
                        ReadingQuestionItemDto.builder().questionNumber(2).build(),
                        ReadingQuestionItemDto.builder().questionNumber(3).build()
                ))
                .build();

        ReadingQuestionGroupDto shortAns = ReadingQuestionGroupDto.builder()
                .groupId("sa")
                .passageNumber(1)
                .questionType(ReadingQuestionType.SHORT_ANSWER)
                .startQuestion(4)
                .endQuestion(5)
                .questions(List.of(
                        ReadingQuestionItemDto.builder().questionNumber(4).wordLimit(1).build(),
                        ReadingQuestionItemDto.builder().questionNumber(5).wordLimit(2).build()
                ))
                .build();

        List<ReadingAnswerSpecDto> keys = List.of(
                ReadingAnswerSpecDto.builder().questionNumber(1).correctAnswer("TRUE").build(),
                ReadingAnswerSpecDto.builder().questionNumber(2).correctAnswer("FALSE").build(),
                ReadingAnswerSpecDto.builder().questionNumber(3).correctAnswer("NOT GIVEN").build(),
                ReadingAnswerSpecDto.builder().questionNumber(4).correctAnswer("melanopsin").build(),
                ReadingAnswerSpecDto.builder().questionNumber(5).correctAnswer("solar-powered gliders").build()
        );

        ReadingGradingResultDto result = grader.grade(
                List.of(tfng, shortAns),
                keys,
                Map.of(
                        "1", "t",
                        "2", "false",
                        "3", "ng",
                        "4", "the melanopsin", // 2 words exceeds ONE WORD ONLY limit!
                        "5", "solar-powered gliders" // hyphenated word counts as 1 word -> total 2 words OK
                ),
                ReadingTestType.ACADEMIC
        );

        assertThat(result.getQuestionResults().get(0).isCorrect()).isTrue();
        assertThat(result.getQuestionResults().get(1).isCorrect()).isTrue();
        assertThat(result.getQuestionResults().get(2).isCorrect()).isTrue();
        assertThat(result.getQuestionResults().get(3).isCorrect()).isFalse();
        assertThat(result.getQuestionResults().get(4).isCorrect()).isTrue();
    }

    /**
     * Verifies order-independent multi-select grading, duplicate prevention, and partial credit.
     */
    @Test
    void gradesMultipleChoiceMultipleOrderIndependentlyWithPartialCredit() {
        ReadingQuestionGroupDto multi = ReadingQuestionGroupDto.builder()
                .groupId("multi")
                .passageNumber(2)
                .questionType(ReadingQuestionType.MULTIPLE_CHOICE_MULTIPLE)
                .startQuestion(21)
                .endQuestion(22)
                .questions(List.of(
                        ReadingQuestionItemDto.builder()
                                .questionNumber(21)
                                .maxSelections(2)
                                .linkedQuestionNumbers(List.of(21, 22))
                                .build(),
                        ReadingQuestionItemDto.builder()
                                .questionNumber(22)
                                .maxSelections(2)
                                .linkedQuestionNumbers(List.of(21, 22))
                                .build()
                ))
                .build();

        List<ReadingAnswerSpecDto> keys = List.of(
                ReadingAnswerSpecDto.builder().questionNumber(21).correctAnswer("B").acceptableAnswers(List.of("B", "E")).build(),
                ReadingAnswerSpecDto.builder().questionNumber(22).correctAnswer("E").acceptableAnswers(List.of("B", "E")).build()
        );

        // User answers in reverse order: 21=E, 22=B -> both correct!
        ReadingGradingResultDto fullCorrect = grader.grade(
                List.of(multi), keys, Map.of("21", "E", "22", "B"), ReadingTestType.ACADEMIC);
        assertThat(fullCorrect.getCorrectCount()).isEqualTo(2);

        // User answers one right (E) and one wrong (A) -> partial credit 1/2!
        ReadingGradingResultDto partial = grader.grade(
                List.of(multi), keys, Map.of("21", "A", "22", "E"), ReadingTestType.ACADEMIC);
        assertThat(partial.getCorrectCount()).isEqualTo(1);

        // User puts duplicate B twice -> only 1 credit, never double counted, and slot 22 is blank rather than echoing B!
        ReadingGradingResultDto duplicate = grader.grade(
                List.of(multi), keys, Map.of("21", "B", "22", "B"), ReadingTestType.ACADEMIC);
        assertThat(duplicate.getCorrectCount()).isEqualTo(1);
        assertThat(duplicate.getQuestionResults().get(1).getUserAnswer()).isEmpty();

        // User answers only Q21="E" and skips Q22 -> Q22 must stay blank & marked skipped=true
        ReadingGradingResultDto partialSingleSlot = grader.grade(
                List.of(multi), keys, Map.of("21", "E"), ReadingTestType.ACADEMIC);
        assertThat(partialSingleSlot.getCorrectCount()).isEqualTo(1);
        assertThat(partialSingleSlot.getQuestionResults().get(1).getUserAnswer()).isEmpty();
        assertThat(partialSingleSlot.getQuestionResults().get(1).isSkipped()).isTrue();
    }

    /**
     * Verifies matching of prefixed option keys (e.g., {@code iv. ...}, {@code B. ...}, {@code C) ...}).
     */
    @Test
    void matchesPrefixedOptionKeysAcrossMatchingHeadingsFeaturesAndMcq() {
        ReadingQuestionGroupDto headings = ReadingQuestionGroupDto.builder()
                .groupId("mh")
                .passageNumber(1)
                .questionType(ReadingQuestionType.MATCHING_HEADINGS)
                .startQuestion(1)
                .endQuestion(3)
                .questions(List.of(
                        ReadingQuestionItemDto.builder().questionNumber(1).prompt("Section A").build(),
                        ReadingQuestionItemDto.builder().questionNumber(2).prompt("Section B").build(),
                        ReadingQuestionItemDto.builder().questionNumber(3).prompt("Section C").build()
                ))
                .build();

        List<ReadingAnswerSpecDto> keys = List.of(
                ReadingAnswerSpecDto.builder().questionNumber(1).correctAnswer("iv").build(),
                ReadingAnswerSpecDto.builder().questionNumber(2).correctAnswer("B").build(),
                ReadingAnswerSpecDto.builder().questionNumber(3).correctAnswer("C").build()
        );

        ReadingGradingResultDto res = grader.grade(
                List.of(headings),
                keys,
                Map.of(
                        "1", "iv. Strict architectural zoning",
                        "2", "B. Dr Elena Vance",
                        "3", "C) Harbor"
                ),
                ReadingTestType.ACADEMIC);

        assertThat(res.getCorrectCount()).isEqualTo(3);
    }

    /**
     * Verifies official Academic, General Training, and proportionally scaled band calculations.
     */
    @Test
    void calculatesOfficialAcademicGeneralAndScaledBands() {
        assertThat(ReadingBandCalculator.calculate(40, 40, ReadingTestType.ACADEMIC).getBand()).isEqualTo(9.0);
        assertThat(ReadingBandCalculator.calculate(30, 40, ReadingTestType.ACADEMIC).getBand()).isEqualTo(7.0);
        assertThat(ReadingBandCalculator.calculate(30, 40, ReadingTestType.GENERAL_TRAINING).getBand()).isEqualTo(6.0);

        // Scaled single passage: 11/13 ~ 34/40 -> Academic 7.5
        ReadingBandCalculator.BandCalculation scaled =
                ReadingBandCalculator.calculate(11, 13, ReadingTestType.ACADEMIC);
        assertThat(scaled.getBand()).isEqualTo(7.5);
        assertThat(scaled.getScaledNote()).contains("11/13");
    }
}
