package com.parrotalk.backend.service.listening;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningSourceType;
import com.parrotalk.backend.constant.listening.ListeningTestStatus;
import com.parrotalk.backend.constant.listening.ListeningTestVisibility;
import com.parrotalk.backend.constant.listening.ListeningTranscriptStatus;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.entity.ListeningTest;
import com.parrotalk.backend.repository.ListeningTestRepository;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Idempotently seeds curated IDP IELTS Listening showcase tests from
 * {@code db/data/listening_samples.json} on startup (disabled in {@code test} profile).
 *
 * @author MinhTuMTN
 */
@Component
@Profile("!test")
@Slf4j
@RequiredArgsConstructor
public class ListeningSampleDataSeeder implements ApplicationRunner {

    private final ListeningTestRepository listeningTestRepository;
    private final ObjectMapper objectMapper;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class SeedSamplePayload {
        private String seedSlug;
        private String title;
        private String category;
        private String cefrLevel;
        private ListeningAudioMode audioMode;
        private String audioUrl;
        private int audioDurationSeconds;
        private int recommendedTimeMinutes;
        private List<ListeningPartDto> parts;
        private List<ListeningQuestionGroupDto> questionGroups;
        private List<ListeningAnswerSpecDto> answerKey;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            ClassPathResource resource = new ClassPathResource("db/data/listening_samples.json");
            if (!resource.exists()) {
                return;
            }
            List<SeedSamplePayload> samples;
            try (InputStream is = resource.getInputStream()) {
                samples = objectMapper.readValue(is, new TypeReference<>() {});
            }
            for (SeedSamplePayload sample : samples) {
                if (sample.getSeedSlug() == null || listeningTestRepository.existsBySeedSlug(sample.getSeedSlug())) {
                    continue;
                }
                int totalQ = sample.getQuestionGroups().stream()
                        .mapToInt(g -> g.getQuestions() != null ? g.getQuestions().size() : 0)
                        .sum();
                String tags = sample.getQuestionGroups().stream()
                        .map(g -> g.getQuestionType().name())
                        .distinct()
                        .collect(Collectors.joining(","));

                ListeningTest entity = ListeningTest.builder()
                        .title(sample.getTitle())
                        .category(sample.getCategory())
                        .cefrLevel(sample.getCefrLevel())
                        .visibility(ListeningTestVisibility.PUBLIC)
                        .status(ListeningTestStatus.READY)
                        .sourceType(ListeningSourceType.SYSTEM_SEED)
                        .audioMode(sample.getAudioMode() != null ? sample.getAudioMode() : ListeningAudioMode.PER_PART)
                        .audioUrl(sample.getAudioUrl())
                        .audioDurationSeconds(sample.getAudioDurationSeconds())
                        .partCount(sample.getParts().size())
                        .totalQuestions(totalQ)
                        .recommendedTimeMinutes(sample.getRecommendedTimeMinutes() > 0 ? sample.getRecommendedTimeMinutes() : 32)
                        .answerSource(ListeningAnswerSource.CURATED)
                        .transcriptStatus(ListeningTranscriptStatus.READY)
                        .systemSeed(true)
                        .seedSlug(sample.getSeedSlug())
                        .partsJson(objectMapper.writeValueAsString(sample.getParts()))
                        .questionGroupsJson(objectMapper.writeValueAsString(sample.getQuestionGroups()))
                        .answerKeyJson(objectMapper.writeValueAsString(sample.getAnswerKey()))
                        .questionTypeTags(tags)
                        .build();
                listeningTestRepository.save(entity);
                log.info("Seeded IELTS Listening showcase test: {}", sample.getSeedSlug());
            }
        } catch (Exception e) {
            log.warn("Failed to seed listening_samples.json: {}", e.getMessage());
        }
    }
}
