package com.parrotalk.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.cache.CacheManager;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.ChatModelProvider;
import com.parrotalk.backend.dto.ChatModelNode;
import com.parrotalk.backend.dto.LlmTranslateBatchPayload;
import com.parrotalk.backend.dto.LlmTranslateResponseItem;
import com.parrotalk.backend.dto.SegmentTranslationResponse;
import com.parrotalk.backend.dto.SegmentTranslationResponseItem;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.repository.LessonRepository;
import com.parrotalk.backend.repository.SegmentTranslationRepository;
import com.parrotalk.backend.repository.TranscriptionSegmentRepository;

class TranslationServiceTest {

    private ChatModelProvider chatModelProvider;
    private AiCoreClient aiCoreClient;
    private ObjectMapper objectMapper;
    private LessonRepository lessonRepository;
    private TranscriptionSegmentRepository segmentRepository;
    private SegmentTranslationRepository translationRepository;
    private TransactionTemplate transactionTemplate;
    private CacheManager cacheManager;
    private TranslationService translationService;

    @BeforeEach
    void setUp() {
        chatModelProvider = mock(ChatModelProvider.class);
        aiCoreClient = mock(AiCoreClient.class);
        objectMapper = new ObjectMapper();
        lessonRepository = mock(LessonRepository.class);
        segmentRepository = mock(TranscriptionSegmentRepository.class);
        translationRepository = mock(SegmentTranslationRepository.class);
        transactionTemplate = new TransactionTemplate(mock(PlatformTransactionManager.class));
        cacheManager = mock(CacheManager.class);

        when(chatModelProvider.current()).thenReturn(new ChatModelNode(null, "llama-3.3-70b", "gsk_***"));

        translationService = new TranslationService(
                chatModelProvider,
                aiCoreClient,
                objectMapper,
                lessonRepository,
                segmentRepository,
                translationRepository,
                transactionTemplate,
                cacheManager);
    }

    @Test
    void translateMissingSegmentsIncludesLessonTitleAndBoundaryContext() throws Exception {
        UUID lessonId = UUID.randomUUID();
        Lesson lesson = Lesson.builder()
                .id(lessonId)
                .title("Ordering Coffee at a Cafe")
                .fileUrl("https://cdn.example.com/audio.mp3")
                .build();

        List<TranscriptionSegment> segments = IntStream.range(0, 25)
                .mapToObj(i -> TranscriptionSegment.builder()
                        .id(UUID.randomUUID())
                        .text("Segment " + i)
                        .displayOrder(i)
                        .lesson(lesson)
                        .build())
                .toList();

        when(lessonRepository.findById(lessonId)).thenReturn(Optional.of(lesson));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(translationRepository.findBySegmentIdInAndTargetLanguage(any(), anyString())).thenReturn(List.of());
        when(aiCoreClient.callAndValidate(
                anyString(),
                anyString(),
                ArgumentMatchers.<ParameterizedTypeReference<List<LlmTranslateResponseItem>>>any(),
                any()))
                .thenAnswer(invocation -> {
                    String userPrompt = invocation.getArgument(1);
                    LlmTranslateBatchPayload payload = objectMapper.readValue(
                            userPrompt,
                            LlmTranslateBatchPayload.class);
                    Function<List<LlmTranslateResponseItem>, List<SegmentTranslationResponseItem>> validator =
                            invocation.getArgument(3);
                    List<LlmTranslateResponseItem> rawResponse = payload.segments().stream()
                            .map(item -> new LlmTranslateResponseItem(item.index(), "Translated " + item.text()))
                            .toList();
                    return validator.apply(rawResponse);
                });

        translationService.translateMissingSegments(lessonId, "vi");

        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiCoreClient, times(2)).callAndValidate(
                anyString(),
                userPromptCaptor.capture(),
                ArgumentMatchers.<ParameterizedTypeReference<List<LlmTranslateResponseItem>>>any(),
                any());

        List<String> prompts = userPromptCaptor.getAllValues();
        LlmTranslateBatchPayload firstBatch = objectMapper.readValue(prompts.get(0), LlmTranslateBatchPayload.class);
        assertEquals("Ordering Coffee at a Cafe", firstBatch.lessonTitle());
        assertEquals("Vietnamese", firstBatch.targetLanguage());
        assertEquals(List.of(), firstBatch.contextBefore());
        assertEquals(20, firstBatch.segments().size());
        assertEquals("Segment 0", firstBatch.segments().get(0).text());
        assertEquals("Segment 19", firstBatch.segments().get(19).text());
        assertEquals(List.of("Segment 20", "Segment 21", "Segment 22"), firstBatch.contextAfter());

        LlmTranslateBatchPayload secondBatch = objectMapper.readValue(prompts.get(1), LlmTranslateBatchPayload.class);
        assertEquals("Ordering Coffee at a Cafe", secondBatch.lessonTitle());
        assertEquals("Vietnamese", secondBatch.targetLanguage());
        assertEquals(List.of("Segment 17", "Segment 18", "Segment 19"), secondBatch.contextBefore());
        assertEquals(5, secondBatch.segments().size());
        assertEquals("Segment 20", secondBatch.segments().get(0).text());
        assertEquals("Segment 24", secondBatch.segments().get(4).text());
        assertEquals(List.of(), secondBatch.contextAfter());
    }

    @Test
    void translateOneSegmentIncludesNeighboringContext() throws Exception {
        UUID lessonId = UUID.randomUUID();
        Lesson lesson = Lesson.builder()
                .id(lessonId)
                .title("Airport Check-in")
                .fileUrl("https://cdn.example.com/audio.mp3")
                .build();

        List<TranscriptionSegment> segments = IntStream.range(0, 8)
                .mapToObj(i -> TranscriptionSegment.builder()
                        .id(UUID.randomUUID())
                        .text("Segment " + i)
                        .displayOrder(i)
                        .lesson(lesson)
                        .build())
                .toList();

        TranscriptionSegment targetSegment = segments.get(4);
        when(segmentRepository.findById(targetSegment.getId())).thenReturn(Optional.of(targetSegment));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(translationRepository.findBySegmentIdAndTargetLanguage(targetSegment.getId(), "vi"))
                .thenReturn(Optional.empty());
        when(aiCoreClient.callAndValidate(
                anyString(),
                anyString(),
                ArgumentMatchers.<ParameterizedTypeReference<List<LlmTranslateResponseItem>>>any(),
                any()))
                .thenAnswer(invocation -> {
                    Function<List<LlmTranslateResponseItem>, List<SegmentTranslationResponseItem>> validator =
                            invocation.getArgument(3);
                    return validator.apply(List.of(new LlmTranslateResponseItem(0, "Ban dich 4")));
                });

        SegmentTranslationResponse response = translationService.translateOneSegment(targetSegment.getId(), "vi");
        assertEquals("vi", response.getTargetLanguage());
        assertEquals("Ban dich 4", response.getTranslatedText());

        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiCoreClient, times(1)).callAndValidate(
                anyString(),
                userPromptCaptor.capture(),
                ArgumentMatchers.<ParameterizedTypeReference<List<LlmTranslateResponseItem>>>any(),
                any());

        LlmTranslateBatchPayload payload = objectMapper.readValue(
                userPromptCaptor.getValue(),
                LlmTranslateBatchPayload.class);
        assertEquals("Airport Check-in", payload.lessonTitle());
        assertEquals("Vietnamese", payload.targetLanguage());
        assertEquals(List.of("Segment 1", "Segment 2", "Segment 3"), payload.contextBefore());
        assertEquals(1, payload.segments().size());
        assertEquals(0, payload.segments().get(0).index());
        assertEquals("Segment 4", payload.segments().get(0).text());
        assertEquals(List.of("Segment 5", "Segment 6", "Segment 7"), payload.contextAfter());
    }

    @Test
    void validateResponseRejectsOutOfRangeDuplicateOrMissingIndices() {
        UUID lessonId = UUID.randomUUID();
        Lesson lesson = Lesson.builder()
                .id(lessonId)
                .title("Test Lesson")
                .fileUrl("https://cdn.example.com/audio.mp3")
                .build();

        List<TranscriptionSegment> segments = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            segments.add(TranscriptionSegment.builder()
                    .id(UUID.randomUUID())
                    .text("Segment " + i)
                    .displayOrder(i)
                    .lesson(lesson)
                    .build());
        }

        when(lessonRepository.findById(lessonId)).thenReturn(Optional.of(lesson));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(translationRepository.findBySegmentIdInAndTargetLanguage(any(), anyString())).thenReturn(List.of());

        List<List<LlmTranslateResponseItem>> invalidPayloads = List.of(
                List.of(new LlmTranslateResponseItem(-1, "Neg"), new LlmTranslateResponseItem(1, "One")),
                List.of(new LlmTranslateResponseItem(0, "Zero"), new LlmTranslateResponseItem(2, "Out")),
                List.of(new LlmTranslateResponseItem(0, "Zero"), new LlmTranslateResponseItem(0, "Dup")),
                List.of(new LlmTranslateResponseItem(0, "Only one")),
                List.of(new LlmTranslateResponseItem(0, "   "), new LlmTranslateResponseItem(1, "One")));

        for (List<LlmTranslateResponseItem> rawResponse : invalidPayloads) {
            doAnswer(invocation -> {
                Function<List<LlmTranslateResponseItem>, List<SegmentTranslationResponseItem>> validator =
                        invocation.getArgument(3);
                return validator.apply(rawResponse);
            }).when(aiCoreClient).callAndValidate(
                    anyString(),
                    anyString(),
                    ArgumentMatchers.<ParameterizedTypeReference<List<LlmTranslateResponseItem>>>any(),
                    any());

            IllegalArgumentException ex = assertThrows(
                    IllegalArgumentException.class,
                    () -> translationService.translateMissingSegments(lessonId, "vi"));
            assertTrue(ex.getMessage() != null && !ex.getMessage().isBlank());
        }
    }
}
