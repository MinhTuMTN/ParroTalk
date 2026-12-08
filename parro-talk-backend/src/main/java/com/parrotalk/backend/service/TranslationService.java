package com.parrotalk.backend.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.ChatModelProvider;
import com.parrotalk.backend.constant.CacheNames;
import com.parrotalk.backend.dto.ChatModelNode;
import com.parrotalk.backend.dto.LlmTranslateBatchPayload;
import com.parrotalk.backend.dto.LlmTranslateRequestItem;
import com.parrotalk.backend.dto.LlmTranslateResponseItem;
import com.parrotalk.backend.dto.SegmentTranslationResponse;
import com.parrotalk.backend.dto.SegmentTranslationResponseItem;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.SegmentTranslation;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.repository.LessonRepository;
import com.parrotalk.backend.repository.SegmentTranslationRepository;
import com.parrotalk.backend.repository.TranscriptionSegmentRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * Translates lesson segments and persists the results for later reads.
 */
@Service
@Slf4j
public class TranslationService {

    private static final String PROVIDER = "groq";
    private static final int DEFAULT_BATCH_SIZE = 20;
    private static final int CONTEXT_WINDOW_SIZE = 3;
    private static final int MAX_RETRIES = 3;

    private static final String SYSTEM_PROMPT = """
            You are an expert English translator for a language-learning dictation app.
            Input is a JSON object with:
            - "lessonTitle": optional title/topic of the lesson
            - "targetLanguage": target language name (default Vietnamese)
            - "contextBefore": read-only preceding segments (DO NOT translate)
            - "segments": array of {"index":<int>,"text":"<source>"} to translate
            - "contextAfter": read-only following segments (DO NOT translate)

            Rules:
            1. Read lessonTitle, contextBefore, segments, and contextAfter together as one continuous passage to understand the topic, speaker roles, pronouns, idioms, and tone.
            2. Translate ONLY the items in "segments" into natural, idiomatic, learner-friendly targetLanguage that flows smoothly across consecutive segments.
            3. Keep strict 1:1 alignment: each output item must translate its own segment's meaning without moving facts from another segment or leaving any item blank. When one English sentence spans consecutive segments, translate each part naturally so they read cohesively in order.
            4. Keep proper names, numbers, times, and places accurate.
            5. Output ONLY a JSON array with no markdown, code blocks, comments, or reasoning.
            Each item: {"index":<int>,"text":"<translation>"} matching every index in "segments".
            """;

    private static final ParameterizedTypeReference<List<LlmTranslateResponseItem>> LLM_RESPONSE_LIST_TYPE =
            new ParameterizedTypeReference<>() {};

    private final ChatModelProvider chatModelProvider;
    private final AiCoreClient aiCoreClient;
    private final ObjectMapper objectMapper;
    private final LessonRepository lessonRepository;
    private final TranscriptionSegmentRepository segmentRepository;
    private final SegmentTranslationRepository translationRepository;
    private final TransactionTemplate transactionTemplate;
    private final CacheManager cacheManager;

    public TranslationService(ChatModelProvider chatModelProvider, AiCoreClient aiCoreClient, ObjectMapper objectMapper,
            LessonRepository lessonRepository, TranscriptionSegmentRepository segmentRepository,
            SegmentTranslationRepository translationRepository, TransactionTemplate transactionTemplate,
            CacheManager cacheManager) {
        this.chatModelProvider = chatModelProvider;
        this.aiCoreClient = aiCoreClient;
        this.objectMapper = objectMapper;
        this.lessonRepository = lessonRepository;
        this.segmentRepository = segmentRepository;
        this.translationRepository = translationRepository;
        this.transactionTemplate = transactionTemplate;
        this.cacheManager = cacheManager;
    }

    /**
     * Translate only segments that do not have a stored translation yet.
     * 
     * @param lessonId Lesson ID
     * @param targetLanguage Target language
     */
    @Retryable(
            maxAttempts = MAX_RETRIES,
            backoff = @Backoff(delay = 1000, multiplier = 2.0),
            listeners = "translationRetryListener",
            retryFor = Exception.class)
    public void translateMissingSegments(UUID lessonId, String targetLanguage) {
        List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);
        if (segments.isEmpty()) {
            return;
        }

        Map<UUID, TranscriptionSegment> segmentsById =
                segments.stream().collect(Collectors.toMap(TranscriptionSegment::getId, segment -> segment));
        Set<UUID> translatedSegmentIds = translationRepository
                .findBySegmentIdInAndTargetLanguage(segmentsById.keySet(), targetLanguage)
                .stream()
                .map(translation -> translation.getSegment().getId())
                .collect(Collectors.toSet());

        List<TranscriptionSegment> missingSegments =
                segments.stream().filter(segment -> !translatedSegmentIds.contains(segment.getId())).toList();
        if (missingSegments.isEmpty()) {
            return;
        }

        log.info(
            "Translating {} missing segments for lesson {} to {}",
            missingSegments.size(),
            lessonId,
            targetLanguage);

        String lessonTitle = lessonRepository.findById(lessonId).map(Lesson::getTitle).orElse(null);
        String targetLanguageName = resolveLanguageName(targetLanguage);
        Map<UUID, Integer> positionById = new HashMap<>();
        for (int i = 0; i < segments.size(); i++) {
            positionById.put(segments.get(i).getId(), i);
        }

        ChatModelNode chatModelNode = chatModelProvider.current();
        for (int start = 0; start < missingSegments.size(); start += DEFAULT_BATCH_SIZE) {
            int end = Math.min(start + DEFAULT_BATCH_SIZE, missingSegments.size());
            List<TranscriptionSegment> batch = missingSegments.subList(start, end);
            int firstPos = positionById.get(batch.get(0).getId());
            int lastPos = positionById.get(batch.get(batch.size() - 1).getId());
            List<String> contextBefore = segments
                    .subList(Math.max(0, firstPos - CONTEXT_WINDOW_SIZE), firstPos)
                    .stream()
                    .map(TranscriptionSegment::getText)
                    .toList();
            List<String> contextAfter = segments
                    .subList(Math.min(segments.size(), lastPos + 1), Math.min(segments.size(), lastPos + 1 + CONTEXT_WINDOW_SIZE))
                    .stream()
                    .map(TranscriptionSegment::getText)
                    .toList();
            List<SegmentTranslationResponseItem> responseItems = requestTranslations(
                    batch,
                    lessonTitle,
                    targetLanguageName,
                    contextBefore,
                    contextAfter);
            saveBatch(batch, responseItems, targetLanguage, chatModelNode.modelName());
            evictLessonDetailCache(lessonId);
        }
    }

    private record SingleSegmentContext(
            TranscriptionSegment segment,
            UUID lessonId,
            String lessonTitle,
            List<String> contextBefore,
            List<String> contextAfter) {
    }

    /**
     * Translate one segment immediately and replace an existing stored translation if present.
     * 
     * @param segmentId The ID of the segment to translate.
     * @param targetLanguage The target language for translation.
     * @return The translated segment.
     */
    public SegmentTranslationResponse translateOneSegment(UUID segmentId, String targetLanguage) {
        SingleSegmentContext ctx = transactionTemplate.execute(status -> {
            TranscriptionSegment segment = segmentRepository
                    .findById(segmentId)
                    .orElseThrow(() -> new IllegalArgumentException("Segment not found"));
            Lesson lesson = segment.getLesson();
            UUID lessonId = lesson.getId();
            String lessonTitle = lesson.getTitle();
            List<TranscriptionSegment> segments = segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId);
            int pos = -1;
            for (int i = 0; i < segments.size(); i++) {
                if (segments.get(i).getId().equals(segmentId)) {
                    pos = i;
                    break;
                }
            }
            List<String> contextBefore = pos <= 0
                    ? List.of()
                    : segments
                            .subList(Math.max(0, pos - CONTEXT_WINDOW_SIZE), pos)
                            .stream()
                            .map(TranscriptionSegment::getText)
                            .toList();
            List<String> contextAfter = (pos < 0 || pos + 1 >= segments.size())
                    ? List.of()
                    : segments
                            .subList(pos + 1, Math.min(segments.size(), pos + 1 + CONTEXT_WINDOW_SIZE))
                            .stream()
                            .map(TranscriptionSegment::getText)
                            .toList();
            return new SingleSegmentContext(segment, lessonId, lessonTitle, contextBefore, contextAfter);
        });
        if (ctx == null) {
            throw new IllegalArgumentException("Segment not found");
        }

        ChatModelNode chatModelNode = chatModelProvider.current();
        String modelName = chatModelNode.modelName();

        try {
            List<SegmentTranslationResponseItem> responseItems = requestTranslations(
                    List.of(ctx.segment()),
                    ctx.lessonTitle(),
                    resolveLanguageName(targetLanguage),
                    ctx.contextBefore(),
                    ctx.contextAfter());
            SegmentTranslationResponseItem responseItem = responseItems.get(0);

            transactionTemplate.executeWithoutResult(status -> {
                SegmentTranslation translation = translationRepository
                        .findBySegmentIdAndTargetLanguage(segmentId, targetLanguage)
                        .orElseGet(
                                () -> SegmentTranslation
                                        .builder()
                                        .segment(ctx.segment())
                                        .targetLanguage(targetLanguage)
                                        .provider(PROVIDER)
                                        .model(modelName)
                                        .build());
                translation.setTranslatedText(responseItem.translatedText().trim());
                translation.setProvider(PROVIDER);
                translation.setModel(modelName);
                translationRepository.save(translation);
            });

            evictLessonDetailCache(ctx.lessonId());
            return new SegmentTranslationResponse(targetLanguage, responseItem.translatedText().trim());
        } catch (Exception e) {
            log
                    .error(
                            "Failed to translate segment {} with provider {} and model {}",
                            segmentId,
                            PROVIDER,
                            modelName,
                            e);
            throw new IllegalStateException("Failed to translate segment", e);
        }
    }

    private List<SegmentTranslationResponseItem> requestTranslations(
            List<TranscriptionSegment> batch,
            String lessonTitle,
            String targetLanguageName,
            List<String> contextBefore,
            List<String> contextAfter) {

        List<LlmTranslateRequestItem> requestItems = IntStream
                .range(0, batch.size())
                .mapToObj(i -> new LlmTranslateRequestItem(i, batch.get(i).getText()))
                .toList();

        String requestJson;
        try {
            requestJson = objectMapper.writeValueAsString(new LlmTranslateBatchPayload(
                    lessonTitle,
                    targetLanguageName,
                    contextBefore,
                    requestItems,
                    contextAfter));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize translation request items to JSON", e);
        }

        return com.parrotalk.backend.ai.AiUsageContext.withFeature(
                com.parrotalk.backend.ai.AiFeature.TRANSLATION,
                () -> aiCoreClient.callAndValidate(
                SYSTEM_PROMPT,
                requestJson,
                LLM_RESPONSE_LIST_TYPE,
                rawResponse -> {
                    if (rawResponse == null) {
                        throw new IllegalArgumentException("Translation response is null");
                    }
                    List<SegmentTranslationResponseItem> items = rawResponse.stream()
                            .map(r -> {
                                if (r == null || r.index() < 0 || r.index() >= batch.size()) {
                                    throw new IllegalArgumentException(
                                            "Translation response contains an out-of-range index");
                                }
                                return new SegmentTranslationResponseItem(batch.get(r.index()).getId(), r.text());
                            })
                            .toList();
                    validateResponse(batch, items);
                    return items;
                }
        ));
    }

    static String resolveLanguageName(String code) {
        if (code == null || code.isBlank()) {
            return "Vietnamese";
        }
        return switch (code.trim().toLowerCase(Locale.ROOT)) {
            case "vi" -> "Vietnamese";
            case "en" -> "English";
            case "ja" -> "Japanese";
            case "ko" -> "Korean";
            case "zh" -> "Chinese";
            default -> code;
        };
    }

    void validateResponse(List<TranscriptionSegment> batch, List<SegmentTranslationResponseItem> responseItems) {
        if (responseItems == null) {
            throw new IllegalArgumentException("Translation response is null");
        }

        Set<UUID> expectedIds = batch.stream().map(TranscriptionSegment::getId).collect(Collectors.toSet());
        Set<UUID> actualIds = new HashSet<>();

        for (SegmentTranslationResponseItem item : responseItems) {
            if (item == null || item.segmentId() == null || item.translatedText() == null
                    || item.translatedText().isBlank()) {
                throw new IllegalArgumentException("Translation response contains an invalid item");
            }
            if (!expectedIds.contains(item.segmentId())) {
                throw new IllegalArgumentException("Translation response contains an unknown segment id");
            }
            if (!actualIds.add(item.segmentId())) {
                throw new IllegalArgumentException("Translation response contains duplicate segment ids");
            }
        }

        if (!actualIds.equals(expectedIds)) {
            throw new IllegalArgumentException("Translation response does not match requested segment ids");
        }
    }

    private void saveBatch(List<TranscriptionSegment> batch, List<SegmentTranslationResponseItem> responseItems,
            String targetLanguage, String modelName) {
        Map<UUID, TranscriptionSegment> segmentsById =
                batch.stream().collect(Collectors.toMap(segment -> segment.getId(), segment -> segment));
        Map<UUID, SegmentTranslationResponseItem> responseById = new HashMap<>();
        responseItems.forEach(item -> responseById.put(item.segmentId(), item));

        List<SegmentTranslation> translations = new ArrayList<>();
        for (TranscriptionSegment segment : batch) {
            SegmentTranslationResponseItem item = responseById.get(segment.getId());
            translations
                    .add(
                            SegmentTranslation
                                    .builder()
                                    .segment(segmentsById.get(segment.getId()))
                                    .targetLanguage(targetLanguage)
                                    .translatedText(item.translatedText().trim())
                                    .provider(PROVIDER)
                                    .model(modelName)
                                    .build());
        }

        transactionTemplate.executeWithoutResult(status -> translationRepository.saveAll(translations));
    }

    private void evictLessonDetailCache(UUID lessonId) {
        Cache cache = cacheManager.getCache(CacheNames.LESSON_DETAIL_CACHE);
        if (cache != null) {
            cache.evict(lessonId);
        }
    }
}
