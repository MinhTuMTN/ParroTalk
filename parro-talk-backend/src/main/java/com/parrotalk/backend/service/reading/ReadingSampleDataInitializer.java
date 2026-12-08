package com.parrotalk.backend.service.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingSourceType;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.repository.ReadingTestRepository;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Seeds curated public IELTS Reading sample tests idempotently at startup
 * from {@code db/data/reading_samples.json}.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ReadingSampleDataInitializer implements CommandLineRunner {

    private static final String SAMPLES_RESOURCE_PATH = "db/data/reading_samples.json";

    private final ReadingTestRepository readingTestRepository;
    private final ReadingParsedStructureValidator structureValidator;
    private final ObjectMapper objectMapper;

    @Value("${app.reading.seed-samples:true}")
    private boolean seedSamplesEnabled;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SampleTestSeed {
        private String seedSlug;
        private String title;
        private String description;
        private ReadingTestType testType;
        private int recommendedTimeMinutes;
        private List<ReadingPassageDto> passages;
        private List<ReadingQuestionGroupDto> questionGroups;
        private List<ReadingAnswerSpecDto> answerKey;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!seedSamplesEnabled) {
            return;
        }
        seedSamples();
    }

    @Transactional
    public void seedSamples() {
        try {
            ClassPathResource resource = new ClassPathResource(SAMPLES_RESOURCE_PATH);
            if (!resource.exists()) {
                log.warn("Reading samples resource not found at {}", SAMPLES_RESOURCE_PATH);
                return;
            }
            List<SampleTestSeed> seeds;
            try (InputStream is = resource.getInputStream()) {
                seeds = objectMapper.readValue(is, new TypeReference<>() {});
            }
            if (seeds == null || seeds.isEmpty()) {
                return;
            }

            int inserted = 0;
            for (SampleTestSeed seed : seeds) {
                if (seed.getSeedSlug() == null || readingTestRepository.countBySeedSlugIncludingDeleted(seed.getSeedSlug()) > 0) {
                    continue;
                }
                ReadingParsedStructureValidator.NormalizedReadingTest normalized = structureValidator.normalize(
                        seed.getTitle(),
                        seed.getTestType(),
                        seed.getPassages(),
                        seed.getQuestionGroups(),
                        seed.getAnswerKey(),
                        List.of());

                Set<String> tags = new LinkedHashSet<>();
                normalized.getQuestionGroups().forEach(g -> tags.add(g.getQuestionType().name()));

                ReadingTest entity = ReadingTest.builder()
                        .owner(null)
                        .title(normalized.getTitle())
                        .description(seed.getDescription())
                        .testType(normalized.getTestType())
                        .visibility(ReadingTestVisibility.PUBLIC)
                        .status(ReadingTestStatus.READY)
                        .sourceType(ReadingSourceType.SYSTEM_SEED)
                        .sourceFileName(null)
                        .passageCount(normalized.getPassages().size())
                        .totalQuestions(normalized.getTotalQuestions())
                        .recommendedTimeMinutes(seed.getRecommendedTimeMinutes() > 0
                                ? seed.getRecommendedTimeMinutes()
                                : normalized.getRecommendedTimeMinutes())
                        .answerSource(ReadingAnswerSource.CURATED)
                        .systemSeed(true)
                        .seedSlug(seed.getSeedSlug())
                        .passagesJson(objectMapper.writeValueAsString(normalized.getPassages()))
                        .questionGroupsJson(objectMapper.writeValueAsString(normalized.getQuestionGroups()))
                        .answerKeyJson(objectMapper.writeValueAsString(normalized.getAnswerKey()))
                        .questionTypeTags(String.join(",", tags))
                        .build();

                readingTestRepository.save(entity);
                inserted++;
            }
            if (inserted > 0) {
                log.info("Seeded {} curated IELTS Reading sample tests.", inserted);
            }
        } catch (Exception e) {
            log.error("Failed to seed curated reading sample tests: {}", e.getMessage(), e);
        }
    }
}
