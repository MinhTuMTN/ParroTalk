package com.parrotalk.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.LessonStatus;
import com.parrotalk.backend.constant.LessonStudyNoteStatus;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.studynotes.LessonStudyNotesContentDto;
import com.parrotalk.backend.dto.studynotes.LessonStudyNotesResponse;
import com.parrotalk.backend.dto.studynotes.StudyNoteOverviewDto;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.LessonStudyNote;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.repository.LessonRepository;
import com.parrotalk.backend.repository.LessonStudyNoteRepository;
import com.parrotalk.backend.repository.TranscriptionSegmentRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class LessonStudyNotesServiceTest {

    @Mock
    private LessonStudyNoteRepository studyNoteRepository;

    @Mock
    private LessonRepository lessonRepository;

    @Mock
    private TranscriptionSegmentRepository segmentRepository;

    @Mock
    private LessonStudyNotesAiService aiService;

    @Mock
    private TransactionTemplate transactionTemplate;

    private ObjectMapper objectMapper;
    private Executor directExecutor;
    private LessonStudyNotesService service;

    private UUID lessonId;
    private UUID userId;
    private User learner;
    private Lesson lesson;
    private List<TranscriptionSegment> segments;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();
        directExecutor = Runnable::run;

        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> cb = invocation.getArgument(0);
            return cb.doInTransaction(null);
        });
        lenient().doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        service = new LessonStudyNotesService(
                studyNoteRepository,
                lessonRepository,
                segmentRepository,
                aiService,
                objectMapper,
                transactionTemplate,
                directExecutor);

        lessonId = UUID.randomUUID();
        userId = UUID.randomUUID();
        learner = User.builder().id(userId).role(Role.USER).build();
        lesson = Lesson.builder()
                .id(lessonId)
                .title("Test Lesson")
                .status(LessonStatus.DONE)
                .build();
        segments = List.of(TranscriptionSegment.builder()
                .id(UUID.randomUUID())
                .text("We need to catch up soon.")
                .startTime(0.0)
                .endTime(3.0)
                .displayOrder(1)
                .build());
    }

    @Test
    void getStudyNotesForUser_returnsReadyCachedNotesWithoutCallingAi() throws Exception {
        String checksum = service.computeSegmentsChecksum(segments);
        LessonStudyNotesContentDto content = LessonStudyNotesContentDto.builder()
                .overview(StudyNoteOverviewDto.builder().summaryVi("Tóm tắt bài nghe.").build())
                .vocabularies(List.of())
                .structures(List.of())
                .build();
        LessonStudyNote existing = LessonStudyNote.builder()
                .id(UUID.randomUUID())
                .lesson(lesson)
                .targetLanguage("vi")
                .status(LessonStudyNoteStatus.READY)
                .contentJson(objectMapper.writeValueAsString(content))
                .segmentsChecksum(checksum)
                .generatedAt(LocalDateTime.now())
                .build();

        when(lessonRepository.findAccessibleByIdAndOwnerId(lessonId, userId)).thenReturn(Optional.of(lesson));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, "vi")).thenReturn(Optional.of(existing));

        LessonStudyNotesResponse response = service.getStudyNotesForUser(lessonId, learner, "vi");

        assertEquals(LessonStudyNoteStatus.READY, response.getStatus());
        assertFalse(response.isStale());
        assertEquals("Tóm tắt bài nghe.", response.getOverview().getSummaryVi());
        verify(aiService, never()).generateAndEnrich(any(), any(), any(), any());
    }

    @Test
    void getStudyNotesForUser_marksStaleWhenSegmentsChecksumDiffers() throws Exception {
        LessonStudyNotesContentDto content = LessonStudyNotesContentDto.builder()
                .overview(StudyNoteOverviewDto.builder().summaryVi("Old summary").build())
                .vocabularies(List.of())
                .structures(List.of())
                .build();
        LessonStudyNote existing = LessonStudyNote.builder()
                .id(UUID.randomUUID())
                .lesson(lesson)
                .targetLanguage("vi")
                .status(LessonStudyNoteStatus.READY)
                .contentJson(objectMapper.writeValueAsString(content))
                .segmentsChecksum("outdated-checksum")
                .build();

        when(lessonRepository.findAccessibleByIdAndOwnerId(lessonId, userId)).thenReturn(Optional.of(lesson));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, "vi")).thenReturn(Optional.of(existing));

        LessonStudyNotesResponse response = service.getStudyNotesForUser(lessonId, learner, "vi");

        assertEquals(LessonStudyNoteStatus.READY, response.getStatus());
        assertTrue(response.isStale());
        verify(aiService, never()).generateAndEnrich(any(), any(), any(), any());
    }

    @Test
    void getStudyNotesForUser_triggersAsyncGenerationOnDemandWhenMissing() {
        when(lessonRepository.findAccessibleByIdAndOwnerId(lessonId, userId)).thenReturn(Optional.of(lesson));
        when(lessonRepository.findById(lessonId)).thenReturn(Optional.of(lesson));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, "vi")).thenReturn(Optional.empty());
        when(studyNoteRepository.save(any(LessonStudyNote.class))).thenAnswer(inv -> inv.getArgument(0));
        when(aiService.generateAndEnrich(any(), any(), any(), any())).thenReturn(
                new AiCallResult<>(
                        LessonStudyNotesContentDto.builder()
                                .overview(StudyNoteOverviewDto.builder().summaryVi("Generated!").build())
                                .vocabularies(List.of())
                                .structures(List.of())
                                .build(),
                        "groq:openai/gpt-oss-120b"));

        LessonStudyNotesResponse response = service.getStudyNotesForUser(lessonId, learner, "vi");

        assertNotNull(response);
        assertEquals(LessonStudyNoteStatus.GENERATING, response.getStatus());
        verify(aiService).generateAndEnrich(lesson, segments, "vi", userId);
    }

    @Test
    void retryFailedForUser_doesNotRegenerateWhenAlreadyReady() throws Exception {
        LessonStudyNotesContentDto content = LessonStudyNotesContentDto.builder()
                .overview(StudyNoteOverviewDto.builder().summaryVi("Ready summary").build())
                .vocabularies(List.of())
                .structures(List.of())
                .build();
        LessonStudyNote existing = LessonStudyNote.builder()
                .id(UUID.randomUUID())
                .lesson(lesson)
                .targetLanguage("vi")
                .status(LessonStudyNoteStatus.READY)
                .contentJson(objectMapper.writeValueAsString(content))
                .segmentsChecksum(service.computeSegmentsChecksum(segments))
                .build();

        when(lessonRepository.findAccessibleByIdAndOwnerId(lessonId, userId)).thenReturn(Optional.of(lesson));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, "vi")).thenReturn(Optional.of(existing));

        LessonStudyNotesResponse response = service.retryFailedForUser(lessonId, learner, "vi");

        assertEquals(LessonStudyNoteStatus.READY, response.getStatus());
        verify(aiService, never()).generateAndEnrich(any(), any(), any(), any());
    }

    @Test
    void requestAdminRegeneration_forcesAiRunEvenIfPreviouslyReady() {
        UUID adminId = UUID.randomUUID();
        LessonStudyNote existing = LessonStudyNote.builder()
                .id(UUID.randomUUID())
                .lesson(lesson)
                .targetLanguage("vi")
                .status(LessonStudyNoteStatus.READY)
                .build();

        when(lessonRepository.findById(lessonId)).thenReturn(Optional.of(lesson));
        when(segmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId)).thenReturn(segments);
        when(studyNoteRepository.findByLessonIdAndTargetLanguage(lessonId, "vi")).thenReturn(Optional.of(existing));
        when(studyNoteRepository.save(any(LessonStudyNote.class))).thenAnswer(inv -> inv.getArgument(0));
        when(aiService.generateAndEnrich(any(), any(), any(), any())).thenReturn(
                new AiCallResult<>(
                        LessonStudyNotesContentDto.builder()
                                .overview(StudyNoteOverviewDto.builder().summaryVi("Regenerated").build())
                                .vocabularies(List.of())
                                .structures(List.of())
                                .build(),
                        "gemini:gemini-3.1-flash-lite"));

        LessonStudyNotesResponse response = service.requestAdminRegeneration(lessonId, "vi", adminId);

        assertEquals(LessonStudyNoteStatus.GENERATING, response.getStatus());
        verify(aiService).generateAndEnrich(lesson, segments, "vi", adminId);
    }
}
