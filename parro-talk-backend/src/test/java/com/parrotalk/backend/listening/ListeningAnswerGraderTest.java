package com.parrotalk.backend.listening;

import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningGradingResultDto;
import com.parrotalk.backend.dto.listening.ListeningOptionDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionItemDto;
import com.parrotalk.backend.service.listening.ListeningAnswerGrader;
import com.parrotalk.backend.service.listening.ListeningBandCalculator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ListeningAnswerGraderTest {

    private final ListeningAnswerGrader grader = new ListeningAnswerGrader();

    @Test
    void bandCalculatorUsesUnifiedIeltsListeningTableAndScaling() {
        assertThat(ListeningBandCalculator.lookupListeningBand(40)).isEqualTo(9.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(39)).isEqualTo(9.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(37)).isEqualTo(8.5);
        assertThat(ListeningBandCalculator.lookupListeningBand(35)).isEqualTo(8.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(32)).isEqualTo(7.5);
        assertThat(ListeningBandCalculator.lookupListeningBand(30)).isEqualTo(7.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(26)).isEqualTo(6.5);
        assertThat(ListeningBandCalculator.lookupListeningBand(23)).isEqualTo(6.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(18)).isEqualTo(5.5);
        assertThat(ListeningBandCalculator.lookupListeningBand(16)).isEqualTo(5.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(13)).isEqualTo(4.5);
        assertThat(ListeningBandCalculator.lookupListeningBand(11)).isEqualTo(4.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(8)).isEqualTo(3.5);
        assertThat(ListeningBandCalculator.lookupListeningBand(6)).isEqualTo(3.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(4)).isEqualTo(2.5);
        assertThat(ListeningBandCalculator.lookupListeningBand(2)).isEqualTo(2.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(1)).isEqualTo(1.0);
        assertThat(ListeningBandCalculator.lookupListeningBand(0)).isEqualTo(0.0);

        ListeningBandCalculator.BandCalculation scaled = ListeningBandCalculator.calculate(8, 10);
        assertThat(scaled.getBand()).isEqualTo(7.5); // 32/40
        assertThat(scaled.getScaledNote()).contains("8/10").contains("32/40");
    }

    @Test
    void enforcesWordLimitNumberAllowedAndHyphenatedWords() {
        ListeningQuestionItemDto oneWordOnly = ListeningQuestionItemDto.builder()
                .questionNumber(1).wordLimit(1).numberAllowed(false).build();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.NOTE_COMPLETION, oneWordOnly, List.of(), "self-service", "self-service", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.NOTE_COMPLETION, oneWordOnly, List.of(), "15", "15", List.of())).isFalse();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.NOTE_COMPLETION, oneWordOnly, List.of(), "two words", "two words", List.of())).isFalse();

        ListeningQuestionItemDto oneWordAndOrNum = ListeningQuestionItemDto.builder()
                .questionNumber(2).wordLimit(1).numberAllowed(true).build();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, oneWordAndOrNum, List.of(), "15 minutes", "15 minutes", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, oneWordAndOrNum, List.of(), "fifteen minutes", "15 minutes", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, oneWordAndOrNum, List.of(), "15 big minutes", "15 big minutes", List.of())).isFalse();

        ListeningQuestionItemDto numberOnly = ListeningQuestionItemDto.builder()
                .questionNumber(3).wordLimit(0).numberAllowed(true).build();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, numberOnly, List.of(), "42", "42", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, numberOnly, List.of(), "books", "books", List.of())).isFalse();
    }

    @Test
    void normalizesNumbersTimesCurrenciesDatesAndUkUsSpelling() {
        ListeningQuestionItemDto open = ListeningQuestionItemDto.builder().questionNumber(1).build();

        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "fifteen", "15", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "twenty-first", "21st", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "2.30", "2:30", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "half past two", "2:30", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "45 pounds", "£45", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "20 dollars", "$20", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "July 14", "14 July", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "14th July", "14 July", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.FORM_COMPLETION, open, List.of(), "14/07", "14 July", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.NOTE_COMPLETION, open, List.of(), "color", "colour", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.NOTE_COMPLETION, open, List.of(), "library", "(the) library", List.of())).isTrue();
        assertThat(grader.isAnswerCorrect(ListeningQuestionType.NOTE_COMPLETION, open, List.of(), "THE LIBRARY", "(the) library", List.of())).isTrue();
    }

    @Test
    void acceptsOptionKeyOrTextForMatchingMapFlowChartAndOrderIndependentMcqMulti() {
        List<ListeningOptionDto> mapOpts = List.of(
                new ListeningOptionDto("A", "Ceramics Studio"),
                new ListeningOptionDto("B", "Main Theatre")
        );

        ListeningQuestionGroupDto mapGroup = ListeningQuestionGroupDto.builder()
                .groupId("g-map").partNumber(2).questionType(ListeningQuestionType.MAP_PLAN_DIAGRAM_LABELLING)
                .startQuestion(16).endQuestion(17).sharedOptions(mapOpts)
                .questions(List.of(
                        ListeningQuestionItemDto.builder().questionNumber(16).prompt("NW Wing").build(),
                        ListeningQuestionItemDto.builder().questionNumber(17).prompt("North Hall").build()
                )).build();

        ListeningQuestionGroupDto flowGroup = ListeningQuestionGroupDto.builder()
                .groupId("g-flow").partNumber(3).questionType(ListeningQuestionType.FLOW_CHART_COMPLETION)
                .startQuestion(26).endQuestion(26)
                .sharedOptions(List.of(new ListeningOptionDto("C", "gravel")))
                .questions(List.of(ListeningQuestionItemDto.builder().questionNumber(26).prompt("Step 3").build()))
                .build();

        ListeningQuestionGroupDto multiGroup = ListeningQuestionGroupDto.builder()
                .groupId("g-multi").partNumber(3).questionType(ListeningQuestionType.MULTIPLE_CHOICE_MULTIPLE)
                .startQuestion(24).endQuestion(25)
                .questions(List.of(
                        ListeningQuestionItemDto.builder().questionNumber(24).maxSelections(2).linkedQuestionNumbers(List.of(24, 25)).build(),
                        ListeningQuestionItemDto.builder().questionNumber(25).maxSelections(2).linkedQuestionNumbers(List.of(24, 25)).build()
                )).build();

        List<ListeningAnswerSpecDto> key = List.of(
                ListeningAnswerSpecDto.builder().questionNumber(16).correctAnswer("A").build(),
                ListeningAnswerSpecDto.builder().questionNumber(17).correctAnswer("B").build(),
                ListeningAnswerSpecDto.builder().questionNumber(26).correctAnswer("C").build(),
                ListeningAnswerSpecDto.builder().questionNumber(24).correctAnswer("B").build(),
                ListeningAnswerSpecDto.builder().questionNumber(25).correctAnswer("D").build()
        );

        ListeningGradingResultDto result = grader.grade(
                List.of(mapGroup, flowGroup, multiGroup),
                key,
                Map.of(
                        "16", "A",
                        "17", "Main Theatre", // option text accepted
                        "26", "gravel",       // option text accepted
                        "24", "D",            // swapped order accepted
                        "25", "B"
                )
        );

        assertThat(result.getCorrectCount()).isEqualTo(5);
        assertThat(result.getTotalQuestions()).isEqualTo(5);
        assertThat(result.getEstimatedBand()).isEqualTo(9.0);
    }
}
