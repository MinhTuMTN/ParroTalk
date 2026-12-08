package com.parrotalk.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.constant.LessonStatus;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.UserLessonDraftSegment;
import com.parrotalk.backend.entity.UserLessonDraftSegment.UserLessonDraftSegmentId;
import com.parrotalk.backend.entity.UserLessonProgress;
import com.parrotalk.backend.entity.UserLessonProgress.UserLessonProgressId;
import com.parrotalk.backend.repository.SegmentTranslationRepository;
import com.parrotalk.backend.repository.TranscriptionSegmentRepository;
import com.parrotalk.backend.repository.UserLessonDraftSegmentRepository;
import com.parrotalk.backend.repository.UserLessonProgressRepository;

@ExtendWith(MockitoExtension.class)
class TranscriptionSegmentServiceTest {

    @Mock
    private TranscriptionSegmentRepository transcriptionSegmentRepository;

    @Mock
    private SegmentTranslationRepository segmentTranslationRepository;

    @Mock
    private UserLessonProgressRepository userLessonProgressRepository;

    @Mock
    private UserLessonDraftSegmentRepository userLessonDraftSegmentRepository;

    @InjectMocks
    private TranscriptionSegmentService transcriptionSegmentService;

    @Test
    void replaceLessonSegments_softDeletesOldSegmentsDeletesDraftsAndResetsInProgressUsers() {
        UUID lessonId = UUID.randomUUID();
        Lesson lesson = Lesson.builder().id(lessonId).fileUrl("https://res.cloudinary.com/test.mp3").build();

        UUID oldSeg1Id = UUID.randomUUID();
        UUID oldSeg2Id = UUID.randomUUID();
        TranscriptionSegment oldSeg1 = TranscriptionSegment.builder()
                .id(oldSeg1Id).lesson(lesson).startTime(0.0).endTime(5.0).displayOrder(1).text("Old one").build();
        TranscriptionSegment oldSeg2 = TranscriptionSegment.builder()
                .id(oldSeg2Id).lesson(lesson).startTime(5.0).endTime(10.0).displayOrder(2).text("Old two").build();

        UUID newSeg1Id = UUID.randomUUID();
        UUID newSeg2Id = UUID.randomUUID();
        UUID newSeg3Id = UUID.randomUUID();
        TranscriptionSegment newSeg1 = TranscriptionSegment.builder()
                .id(newSeg1Id).lesson(lesson).startTime(0.0).endTime(4.8).displayOrder(1).text("New one").build();
        TranscriptionSegment newSeg2 = TranscriptionSegment.builder()
                .id(newSeg2Id).lesson(lesson).startTime(4.8).endTime(10.2).displayOrder(2).text("New two").build();
        TranscriptionSegment newSeg3 = TranscriptionSegment.builder()
                .id(newSeg3Id).lesson(lesson).startTime(10.2).endTime(15.0).displayOrder(3).text("New three").build();

        UUID activeUserId = UUID.randomUUID();
        UserLessonProgress activeProgress = UserLessonProgress.builder()
                .id(new UserLessonProgressId(activeUserId, lessonId, DictationMode.FULL))
                .currentSegmentId(oldSeg2Id)
                .totalSegmentsCompleted(1)
                .lastProgress(0.5)
                .build();

        UUID unsubmittedFullUserId = UUID.randomUUID();
        UserLessonProgress unsubmittedFullProgress = UserLessonProgress.builder()
                .id(new UserLessonProgressId(unsubmittedFullUserId, lessonId, DictationMode.FULL))
                .currentSegmentId(oldSeg2Id)
                .totalSegmentsCompleted(2)
                .lastProgress(1.0)
                .build();
        UserLessonDraftSegment unsubmittedDraft = UserLessonDraftSegment.builder()
                .id(new UserLessonDraftSegmentId(unsubmittedFullUserId, lessonId, oldSeg2Id, DictationMode.FULL))
                .userAnswer("Old two")
                .score(100)
                .isCorrect(true)
                .build();

        UUID completedUserId = UUID.randomUUID();
        UserLessonProgress completedProgress = UserLessonProgress.builder()
                .id(new UserLessonProgressId(completedUserId, lessonId, DictationMode.FULL))
                .currentSegmentId(oldSeg2Id)
                .totalSegmentsCompleted(2)
                .lastProgress(1.0)
                .build();

        when(transcriptionSegmentRepository.findByLessonIdOrderByDisplayOrderAsc(lessonId))
                .thenReturn(List.of(oldSeg1, oldSeg2));
        when(transcriptionSegmentRepository.saveAll(anyList()))
                .thenReturn(List.of(newSeg1, newSeg2, newSeg3));
        when(userLessonDraftSegmentRepository.findAllByLessonId(lessonId))
                .thenReturn(List.of(unsubmittedDraft));
        when(userLessonProgressRepository.findAllByLessonId(lessonId))
                .thenReturn(List.of(activeProgress, unsubmittedFullProgress, completedProgress));
        when(transcriptionSegmentRepository.softDeleteByIdIn(List.of(oldSeg1Id, oldSeg2Id)))
                .thenReturn(2);

        int savedCount = transcriptionSegmentService.replaceLessonSegmentsAndMigrateProgress(
                lesson, List.of(newSeg1, newSeg2, newSeg3));

        assertEquals(3, savedCount);

        // Never hard-deletes old segments; soft-deletes them instead
        verify(transcriptionSegmentRepository, never()).deleteByLessonId(any());
        verify(transcriptionSegmentRepository).softDeleteByIdIn(List.of(oldSeg1Id, oldSeg2Id));
        verify(segmentTranslationRepository).deleteBySegmentIdIn(List.of(oldSeg1Id, oldSeg2Id));

        // Deletes all draft segments and never remaps/saves drafts
        verify(userLessonDraftSegmentRepository).deleteAllByLessonId(lessonId);
        verify(userLessonDraftSegmentRepository).flush();
        verify(userLessonDraftSegmentRepository, never()).saveAll(anyList());

        // In-progress user is reset to first new segment with 0 progress
        assertEquals(newSeg1Id, activeProgress.getCurrentSegmentId());
        assertEquals(0, activeProgress.getTotalSegmentsCompleted());
        assertEquals(0.0, activeProgress.getLastProgress(), 1e-6);

        // User at 1.0 with unsubmitted drafts is also reset to 0 progress
        assertEquals(newSeg1Id, unsubmittedFullProgress.getCurrentSegmentId());
        assertEquals(0, unsubmittedFullProgress.getTotalSegmentsCompleted());
        assertEquals(0.0, unsubmittedFullProgress.getLastProgress(), 1e-6);

        // Completed user without drafts preserves lastProgress = 1.0, updated totalSegmentsCompleted, and first new segment pointer
        assertEquals(newSeg1Id, completedProgress.getCurrentSegmentId());
        assertEquals(1.0, completedProgress.getLastProgress(), 1e-6);
        assertEquals(3, completedProgress.getTotalSegmentsCompleted());

        verify(userLessonProgressRepository).saveAll(List.of(activeProgress, unsubmittedFullProgress, completedProgress));
    }

    @Test
    void retryLesson_doesNotDeleteSegmentsUpfront() {
        StorageService storageService = org.mockito.Mockito.mock(StorageService.class);
        LessonService lessonService = org.mockito.Mockito.mock(LessonService.class);
        TranscriptionSegmentService segmentService = org.mockito.Mockito.mock(TranscriptionSegmentService.class);
        AudioTaskProducer audioTaskProducer = org.mockito.Mockito.mock(AudioTaskProducer.class);

        AudioService audioService = new AudioService(storageService, lessonService, segmentService, audioTaskProducer);

        UUID lessonId = UUID.randomUUID();
        Lesson lesson = Lesson.builder()
                .id(lessonId)
                .fileUrl("https://res.cloudinary.com/dgrjyts1r/video/upload/v1/sample.mp3")
                .status(LessonStatus.DONE)
                .build();

        when(lessonService.findById(lessonId)).thenReturn(Optional.of(lesson));

        Lesson retried = audioService.retryLesson(lessonId);

        assertEquals(LessonStatus.PENDING, retried.getStatus());
        verify(segmentService, never()).deleteByLessonId(any());
        verify(audioTaskProducer).sendTranscriptionTask(lessonId, lesson.getFileUrl());
    }
}
