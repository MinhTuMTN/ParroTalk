package com.parrotalk.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parrotalk.backend.constant.StudyNoteVocabCategory;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.studynotes.LessonStudyNotesContentDto;
import com.parrotalk.backend.dto.studynotes.LlmStudyNotesResponse;
import com.parrotalk.backend.dto.studynotes.StudyNoteVocabItemDto;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.VocabularyRepository;
import com.parrotalk.backend.util.WordFormGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class LessonStudyNotesAiServiceTest {

    @Mock
    private AiCoreClient aiCoreClient;

    @Mock
    private VocabularyRepository vocabularyRepository;

    @Mock
    private TransactionTemplate transactionTemplate;

    private LessonStudyNotesAiService service;

    @BeforeEach
    void setUp() {
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
        service = new LessonStudyNotesAiService(
                aiCoreClient,
                vocabularyRepository,
                new WordFormGenerator(),
                transactionTemplate);
    }

    @Test
    void generateAndEnrich_validatesDeduplicatesResolvesOutOfBoundsSegmentAndEnrichesFromDb() {
        UUID seg0Id = UUID.randomUUID();
        UUID seg1Id = UUID.randomUUID();
        UUID vocabId = UUID.randomUUID();

        Lesson lesson = Lesson.builder()
                .id(UUID.randomUUID())
                .title("Building Better Habits")
                .build();
        List<TranscriptionSegment> segments = List.of(
                TranscriptionSegment.builder()
                        .id(seg0Id)
                        .text("First, let us figure out why habits stick.")
                        .startTime(1.5)
                        .endTime(5.2)
                        .displayOrder(1)
                        .build(),
                TranscriptionSegment.builder()
                        .id(seg1Id)
                        .text("Not only does consistency matter, but it also compounds over time.")
                        .startTime(5.3)
                        .endTime(10.8)
                        .displayOrder(2)
                        .build());

        LlmStudyNotesResponse rawResponse = LlmStudyNotesResponse.builder()
                .overview(LlmStudyNotesResponse.Overview.builder()
                        .summaryVi("Bài nghe nói về cách xây dựng thói quen bền vững.")
                        .topicLabel("Phát triển bản thân")
                        .registerTone("Thân mật / Truyền cảm hứng")
                        .communicativePurposeVi("Giải thích tầm quan trọng của tính nhất quán.")
                        .build())
                .vocabularies(List.of(
                        LlmStudyNotesResponse.VocabItem.builder()
                                .term("figure out")
                                .lookupWord("figure out")
                                .category("PHRASAL_VERB")
                                .partOfSpeech("phrasal verb")
                                .cefrLevel("B1")
                                .meaningVi("tìm ra, hiểu ra")
                                .usageNoteVi("Rất phổ biến trong giao tiếp.")
                                .segmentIndex(0)
                                .quote("let us figure out why habits stick")
                                .build(),
                        // Duplicate term should be dropped
                        LlmStudyNotesResponse.VocabItem.builder()
                                .term("Figure Out")
                                .meaningVi("trùng lặp")
                                .segmentIndex(0)
                                .build(),
                        // Out-of-bounds segmentIndex should fall back via quote matching to segment 1
                        LlmStudyNotesResponse.VocabItem.builder()
                                .term("compounds")
                                .lookupWord("compound")
                                .category("WORD")
                                .partOfSpeech("verb")
                                .meaningVi("tích tụ, nhân lên theo thời gian")
                                .segmentIndex(99)
                                .quote("it also compounds over time")
                                .build()))
                .structures(List.of(
                        LlmStudyNotesResponse.StructureItem.builder()
                                .pattern("Not only + auxiliary + S + V, but also...")
                                .explanationVi("Đảo ngữ nhấn mạnh 'không những... mà còn...'.")
                                .segmentIndex(1)
                                .quote("Not only does consistency matter, but it also compounds over time.")
                                .examples(List.of(
                                        LlmStudyNotesResponse.Example.builder()
                                                .en("Not only did she listen carefully, but she also took notes.")
                                                .vi("Cô ấy không chỉ nghe kỹ mà còn ghi chép lại.")
                                                .build()))
                                .build()))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyString(),
                anyString(),
                eq(LlmStudyNotesResponse.class),
                any())).thenAnswer(invocation -> {
            Function<LlmStudyNotesResponse, LessonStudyNotesContentDto> validator = invocation.getArgument(3);
            LessonStudyNotesContentDto mapped = validator.apply(rawResponse);
            return new AiCallResult<>(mapped, "gemini:gemini-3.1-flash-lite");
        });

        Vocabulary compoundVocab = Vocabulary.builder()
                .id(vocabId)
                .word("compound")
                .normalizedWord("compound")
                .pronunciations(List.of(
                        VocabularyPronunciation.builder()
                                .accent("US")
                                .ipa("/ˈkɑːm.paʊnd/")
                                .audioUrl("https://cdn.example.com/compound-us.mp3")
                                .build()))
                .senses(List.of(
                        VocabularySense.builder()
                                .cefrLevel("C1")
                                .partOfSpeech("verb")
                                .build()))
                .build();
        when(vocabularyRepository.findByNormalizedWordInWithSenses(any()))
                .thenReturn(List.of(compoundVocab));

        AiCallResult<LessonStudyNotesContentDto> result = service.generateAndEnrich(
                lesson, segments, "vi", UUID.randomUUID());

        assertEquals("gemini:gemini-3.1-flash-lite", result.providerModel());
        LessonStudyNotesContentDto content = result.data();
        assertNotNull(content);
        assertEquals(2, content.getVocabularies().size());

        StudyNoteVocabItemDto v1 = content.getVocabularies().get(0);
        assertEquals(StudyNoteVocabCategory.PHRASAL_VERB, v1.getCategory());
        assertEquals(seg0Id, v1.getSegmentId());
        assertEquals(1.5, v1.getStartTime());

        StudyNoteVocabItemDto v2 = content.getVocabularies().get(1);
        assertEquals(seg1Id, v2.getSegmentId());
        assertEquals(vocabId, v2.getVocabularyId());
        assertEquals("/ˈkɑːm.paʊnd/", v2.getIpa());
        assertEquals("https://cdn.example.com/compound-us.mp3", v2.getAudioUrl());
        assertEquals("C1", v2.getCefrLevel());

        assertEquals(1, content.getStructures().size());
        assertEquals(seg1Id, content.getStructures().get(0).getSegmentId());
        assertEquals(1, content.getStructures().get(0).getExamples().size());
    }

    @Test
    void buildUserPrompt_adjustsSizingTierForMediumAndLongLessons() {
        Lesson lesson = Lesson.builder().title("Long Lecture").build();
        List<TranscriptionSegment> mediumSegments = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            mediumSegments.add(TranscriptionSegment.builder()
                    .id(UUID.randomUUID())
                    .text("Segment number " + i)
                    .build());
        }

        String mediumPrompt = service.buildUserPrompt(lesson, mediumSegments, "vi");
        assertTrue(mediumPrompt.contains("8-14"));
        assertTrue(mediumPrompt.contains("3-5"));

        List<TranscriptionSegment> longSegments = new ArrayList<>();
        for (int i = 0; i < 65; i++) {
            longSegments.add(TranscriptionSegment.builder()
                    .id(UUID.randomUUID())
                    .text("Long segment number " + i)
                    .build());
        }
        String longPrompt = service.buildUserPrompt(lesson, longSegments, "vi");
        assertTrue(longPrompt.contains("15-20"));
        assertTrue(longPrompt.contains("6-8"));
        verify(vocabularyRepository, org.mockito.Mockito.never()).findByNormalizedWordInWithSenses(any());
        ArgumentCaptor<String> dummy = ArgumentCaptor.forClass(String.class);
        assertNotNull(dummy);
    }
}
