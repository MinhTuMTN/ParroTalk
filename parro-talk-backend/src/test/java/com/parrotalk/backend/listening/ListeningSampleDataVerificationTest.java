package com.parrotalk.backend.listening;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningGradingResultDto;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.service.listening.ListeningAnswerGrader;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ListeningSampleDataVerificationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ListeningAnswerGrader grader = new ListeningAnswerGrader();

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class SeedSample {
        public String seedSlug;
        public String title;
        public List<ListeningPartDto> parts;
        public List<ListeningQuestionGroupDto> questionGroups;
        public List<ListeningAnswerSpecDto> answerKey;
    }

    @Test
    void showcaseSeedTestHas4Parts40QuestionsAllTypesAndScoresPerfect() throws Exception {
        ClassPathResource resource = new ClassPathResource("db/data/listening_samples.json");
        assertThat(resource.exists()).isTrue();

        List<SeedSample> samples;
        try (InputStream is = resource.getInputStream()) {
            samples = objectMapper.readValue(is, new TypeReference<>() {});
        }
        assertThat(samples).hasSize(1);

        SeedSample sample = samples.get(0);
        assertThat(sample.parts).hasSize(4);
        assertThat(sample.answerKey).hasSize(40);

        // Verify Map diagram hotspots exist on Part 2
        assertThat(sample.parts.get(1).getDiagrams()).isNotEmpty();
        assertThat(sample.parts.get(1).getDiagrams().get(0).getHotspots()).hasSize(5);

        // Verify all timestamps are valid
        for (ListeningPartDto part : sample.parts) {
            assertThat(part.getTranscriptSegments()).isNotEmpty();
            for (var seg : part.getTranscriptSegments()) {
                assertThat(seg.getEndTime()).isGreaterThan(seg.getStartTime());
            }
        }

        // Verify core IDP question types are represented
        Set<ListeningQuestionType> types = sample.questionGroups.stream()
                .map(ListeningQuestionGroupDto::getQuestionType)
                .collect(Collectors.toSet());
        assertThat(types).contains(
                ListeningQuestionType.FORM_COMPLETION,
                ListeningQuestionType.NOTE_COMPLETION,
                ListeningQuestionType.MATCHING,
                ListeningQuestionType.MAP_PLAN_DIAGRAM_LABELLING,
                ListeningQuestionType.MULTIPLE_CHOICE_SINGLE,
                ListeningQuestionType.MULTIPLE_CHOICE_MULTIPLE,
                ListeningQuestionType.FLOW_CHART_COMPLETION,
                ListeningQuestionType.TABLE_COMPLETION,
                ListeningQuestionType.SENTENCE_COMPLETION,
                ListeningQuestionType.SHORT_ANSWER
        );

        // Grade the test using its own curated answer key -> must be 40/40 = Band 9.0
        Map<String, String> userAnswers = new HashMap<>();
        for (ListeningAnswerSpecDto spec : sample.answerKey) {
            userAnswers.put(String.valueOf(spec.getQuestionNumber()), spec.getCorrectAnswer());
        }
        ListeningGradingResultDto grading = grader.grade(sample.questionGroups, sample.answerKey, userAnswers);
        assertThat(grading.getTotalQuestions()).isEqualTo(40);
        assertThat(grading.getCorrectCount()).isEqualTo(40);
        assertThat(grading.getEstimatedBand()).isEqualTo(9.0);
    }
}
