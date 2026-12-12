package com.parrotalk.backend.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingParagraphDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verification tests for curated IELTS Reading sample data in {@code db/data/reading_samples.json}.
 *
 * @author MinhTuMTN
 */
class ReadingSampleDataVerificationTest {

    /** JSON mapper for loading sample seed definitions */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Deserialized seed entry representing a curated IELTS Reading test.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class SampleTestSeed {
        private String seedSlug;
        private String title;
        private ReadingTestType testType;
        private int recommendedTimeMinutes;
        private List<ReadingPassageDto> passages;
        private List<ReadingQuestionGroupDto> questionGroups;
        private List<ReadingAnswerSpecDto> answerKey;
    }

    /**
     * Verifies sample dataset completeness, question numbering, verbatim evidence quotes, and question type coverage.
     *
     * @throws Exception if reading the classpath resource fails
     */
    @Test
    void sampleDatasetIsValidAndAllEvidenceQuotesMatchPassagesVerbatim() throws Exception {
        ClassPathResource resource = new ClassPathResource("db/data/reading_samples.json");
        assertThat(resource.exists()).isTrue();

        List<SampleTestSeed> seeds;
        try (InputStream is = resource.getInputStream()) {
            seeds = objectMapper.readValue(is, new TypeReference<>() {});
        }

        assertThat(seeds).hasSize(4);

        Set<ReadingQuestionType> coveredTypes = new HashSet<>();
        for (SampleTestSeed seed : seeds) {
            Map<String, String> paragraphsById = new HashMap<>();
            for (ReadingPassageDto passage : seed.getPassages()) {
                for (ReadingParagraphDto para : passage.getParagraphs()) {
                    paragraphsById.put(para.getId(), para.getText());
                }
            }

            List<Integer> questionNumbers = seed.getQuestionGroups().stream()
                    .peek(g -> coveredTypes.add(g.getQuestionType()))
                    .flatMap(g -> g.getQuestions().stream())
                    .map(ReadingQuestionItemDto::getQuestionNumber)
                    .toList();

            assertThat(questionNumbers).isNotEmpty();
            for (int i = 0; i < questionNumbers.size(); i++) {
                assertThat(questionNumbers.get(i)).isEqualTo(i + 1);
            }

            assertThat(seed.getAnswerKey()).hasSize(questionNumbers.size());
            for (ReadingAnswerSpecDto ans : seed.getAnswerKey()) {
                assertThat(ans.getCorrectAnswer()).isNotBlank();
                assertThat(ans.getExplanationVn()).isNotBlank();
                assertThat(paragraphsById).containsKey(ans.getEvidenceParagraphId());
                assertThat(paragraphsById.get(ans.getEvidenceParagraphId()))
                        .as("Verbatim evidence quote check for %s Q%d", seed.getSeedSlug(), ans.getQuestionNumber())
                        .contains(ans.getEvidenceQuote());
            }
        }

        // Verify full mock test 1 has 3 passages & 40 questions
        assertThat(seeds.get(0).getPassages()).hasSize(3);
        assertThat(seeds.get(0).getAnswerKey()).hasSize(40);

        // Verify all 15 IELTS ReadingQuestionTypes are covered across the sample library!
        assertThat(coveredTypes).containsExactlyInAnyOrder(ReadingQuestionType.values());
    }
}
