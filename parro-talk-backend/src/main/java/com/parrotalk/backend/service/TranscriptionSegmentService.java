package com.parrotalk.backend.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.UserLessonDraftSegment;
import com.parrotalk.backend.entity.UserLessonProgress;
import com.parrotalk.backend.entity.UserLessonProgress.UserLessonProgressId;
import com.parrotalk.backend.repository.SegmentTranslationRepository;
import com.parrotalk.backend.repository.TranscriptionSegmentRepository;
import com.parrotalk.backend.repository.UserLessonDraftSegmentRepository;
import com.parrotalk.backend.repository.UserLessonProgressRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Transcription segment service.
 * 
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TranscriptionSegmentService {

    /** Transcription Segment Repository */
    private final TranscriptionSegmentRepository transcriptionSegmentRepository;

    /** Segment Translation Repository */
    private final SegmentTranslationRepository segmentTranslationRepository;

    /** User Lesson Progress Repository */
    private final UserLessonProgressRepository userLessonProgressRepository;

    /** User Lesson Draft Segment Repository */
    private final UserLessonDraftSegmentRepository userLessonDraftSegmentRepository;

    /**
     * Delete all transcription segment by lesson ID.
     * 
     * @param lessonId Lesson ID
     */
    @Transactional
    public void deleteByLessonId(UUID lessonId) {
        transcriptionSegmentRepository.deleteByLessonId(lessonId);
    }

    /**
     * Save all transcription segments.
     * 
     * @param segments List of transcription segments
     * @return Number of segments saved
     */
    @Transactional
    public int saveAllTranscriptionSegment(List<TranscriptionSegment> segments) {
        transcriptionSegmentRepository.saveAll(segments);
        return segments.size();
    }

    /**
     * Replace a lesson's active transcription segments while preserving historical
     * FK references (answer details, reports, vocabulary occurrences) and cleanly
     * resetting in-progress user drafts.
     *
     * <p>Existing segments are soft-deleted instead of hard-deleted so historical records
     * remain valid. All draft segments for the lesson are deleted, in-progress user
     * progress records are reset to the first new segment, and completed user progress
     * records keep {@code lastProgress = 1.0} with updated segment counts and pointer.
     *
     * @param lesson      Target lesson
     * @param newSegments Newly transcribed segments (unsaved)
     * @return Number of active segments saved
     */
    @Transactional
    public int replaceLessonSegmentsAndMigrateProgress(Lesson lesson, List<TranscriptionSegment> newSegments) {
        UUID lessonId = lesson.getId();
        List<TranscriptionSegment> oldSegments = transcriptionSegmentRepository
                .findByLessonIdOrderByDisplayOrderAsc(lessonId);

        List<TranscriptionSegment> savedNewSegments = transcriptionSegmentRepository.saveAll(newSegments);
        transcriptionSegmentRepository.flush();

        if (!oldSegments.isEmpty()) {
            List<UUID> oldSegmentIds = oldSegments.stream()
                    .map(TranscriptionSegment::getId)
                    .toList();

            resetUserDraftsAndProgress(lessonId, savedNewSegments);

            segmentTranslationRepository.deleteBySegmentIdIn(oldSegmentIds);
            int softDeleted = transcriptionSegmentRepository.softDeleteByIdIn(oldSegmentIds);
            log.info("Replaced {} old segment(s) with {} new segment(s) for lesson {}",
                    softDeleted, savedNewSegments.size(), lessonId);
        }

        return savedNewSegments.size();
    }

    private void resetUserDraftsAndProgress(UUID lessonId, List<TranscriptionSegment> savedNewSegments) {
        List<UserLessonDraftSegment> existingDrafts = userLessonDraftSegmentRepository.findAllByLessonId(lessonId);
        Set<UserLessonProgressId> progressIdsWithDrafts = new HashSet<>();
        for (UserLessonDraftSegment draft : existingDrafts) {
            if (draft.getId() != null) {
                progressIdsWithDrafts.add(new UserLessonProgressId(
                        draft.getId().getUserId(),
                        draft.getId().getLessonId(),
                        draft.getId().getDictationMode()));
            }
        }

        userLessonDraftSegmentRepository.deleteAllByLessonId(lessonId);
        userLessonDraftSegmentRepository.flush();

        List<UserLessonProgress> progresses = userLessonProgressRepository.findAllByLessonId(lessonId);
        if (progresses.isEmpty()) {
            return;
        }

        UUID firstNewSegmentId = savedNewSegments.isEmpty() ? null : savedNewSegments.get(0).getId();
        int newTotalSegments = savedNewSegments.size();

        for (UserLessonProgress progress : progresses) {
            boolean isCompletedWithoutDrafts = progress.getLastProgress() >= 1.0
                    && !progressIdsWithDrafts.contains(progress.getId());
            if (isCompletedWithoutDrafts) {
                progress.setLastProgress(1.0);
                progress.setTotalSegmentsCompleted(newTotalSegments);
                progress.setCurrentSegmentId(firstNewSegmentId);
            } else {
                progress.setLastProgress(0.0);
                progress.setTotalSegmentsCompleted(0);
                progress.setCurrentSegmentId(firstNewSegmentId);
            }
        }

        userLessonProgressRepository.saveAll(progresses);
        log.info("Reset drafts and updated {} user progress record(s) on lesson {}",
                progresses.size(), lessonId);
    }
}
