package com.parrotalk.backend.listening;

import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningFlowChartStepDto;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionItemDto;
import com.parrotalk.backend.service.listening.ListeningParsedStructureValidator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ListeningParsedStructureValidatorTest {

    private final ListeningParsedStructureValidator validator = new ListeningParsedStructureValidator();

    @Test
    void canonicalizesBlanksAndParsesWordLimitInstructions() {
        assertThat(ListeningParsedStructureValidator.canonicalizeBlanks("Name: ___ 1 ___  Date: (2) ____  Room: [3]"))
                .isEqualTo("Name: {{1}}  Date: {{2}}  Room: {{3}}");

        var oneOnly = ListeningParsedStructureValidator.parseWordLimitInstruction("Write ONE WORD ONLY.");
        assertThat(oneOnly.wordLimit()).isEqualTo(1);
        assertThat(oneOnly.numberAllowed()).isFalse();

        var twoAndNum = ListeningParsedStructureValidator.parseWordLimitInstruction("NO MORE THAN TWO WORDS AND/OR A NUMBER");
        assertThat(twoAndNum.wordLimit()).isEqualTo(2);
        assertThat(twoAndNum.numberAllowed()).isTrue();

        var numOnly = ListeningParsedStructureValidator.parseWordLimitInstruction("Write A NUMBER ONLY");
        assertThat(numOnly.wordLimit()).isEqualTo(0);
        assertThat(numOnly.numberAllowed()).isTrue();
    }

    @Test
    void autoSlicesSingleCombinedAudioAndNormalizesFlowChartSteps() {
        var normalized = validator.normalize(
                "Mock Test",
                ListeningAudioMode.SINGLE_COMBINED,
                "https://cdn.example.com/full.mp3",
                400,
                List.of(
                        ListeningPartDto.builder().partNumber(1).title("Part 1").build(),
                        ListeningPartDto.builder().partNumber(2).title("Part 2").build()
                ),
                List.of(
                        ListeningQuestionGroupDto.builder()
                                .partNumber(1)
                                .questionType(ListeningQuestionType.FLOW_CHART_COMPLETION)
                                .wordLimitInstruction("ONE WORD ONLY")
                                .flowChartSteps(List.of(
                                        ListeningFlowChartStepDto.builder().content("Pour into (1) ____").build()
                                ))
                                .questions(List.of(ListeningQuestionItemDto.builder().questionNumber(1).prompt("Step 1").build()))
                                .build()
                ),
                List.of(),
                List.of()
        );

        assertThat(normalized.getParts()).hasSize(2);
        assertThat(normalized.getParts().get(0).getAudioStartSec()).isEqualTo(0.0);
        assertThat(normalized.getParts().get(0).getAudioEndSec()).isEqualTo(200.0);
        assertThat(normalized.getParts().get(1).getAudioStartSec()).isEqualTo(200.0);
        assertThat(normalized.getParts().get(1).getAudioEndSec()).isEqualTo(400.0);
        assertThat(normalized.getQuestionGroups().get(0).getFlowChartSteps().get(0).getContent())
                .isEqualTo("Pour into {{1}}");
        assertThat(normalized.getQuestionGroups().get(0).getQuestions().get(0).getWordLimit()).isEqualTo(1);
        assertThat(normalized.getQuestionGroups().get(0).getQuestions().get(0).getNumberAllowed()).isFalse();
    }

    @Test
    void parsesAnswerKeyDeterministicallyIncludingRanges() {
        String raw = """
                1. Bennett
                2) 14 July
                24-25: B, D
                """;
        List<ListeningAnswerSpecDto> answers = validator.parseAnswerKeyDeterministically(raw);
        assertThat(answers).hasSize(4);
        assertThat(answers.get(0).getQuestionNumber()).isEqualTo(1);
        assertThat(answers.get(0).getCorrectAnswer()).isEqualTo("Bennett");
        assertThat(answers.get(2).getQuestionNumber()).isEqualTo(24);
        assertThat(answers.get(2).getCorrectAnswer()).isEqualTo("B");
        assertThat(answers.get(3).getQuestionNumber()).isEqualTo(25);
        assertThat(answers.get(3).getCorrectAnswer()).isEqualTo("D");
    }
}
