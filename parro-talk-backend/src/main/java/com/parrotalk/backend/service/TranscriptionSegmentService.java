package com.parrotalk.backend.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
     * Replace a lesson's active transcription segments while preserving user learning
     * progress and historical FK references (answer details, reports, vocabulary occurrences).
     *
     * <p>Existing segments are soft-deleted instead of hard-deleted so historical records
     * remain valid, and any in-progress user draft segments and progress pointers are
     * remapped onto the best time-overlapping new segments.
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

            if (!savedNewSegments.isEmpty()) {
                Map<UUID, UUID> oldToNewSegmentId = buildOldToNewSegmentMapping(oldSegments, savedNewSegments);
                migrateUserProgress(lessonId, oldToNewSegmentId, savedNewSegments);
            }

            segmentTranslationRepository.deleteBySegmentIdIn(oldSegmentIds);
            int softDeleted = transcriptionSegmentRepository.softDeleteByIdIn(oldSegmentIds);
            log.info("Replaced {} old segment(s) with {} new segment(s) for lesson {}",
                    softDeleted, savedNewSegments.size(), lessonId);
        }

        return savedNewSegments.size();
    }

    /**
     * Map each old segment ID to the best matching new segment ID by maximum time-interval
     * overlap, falling back to closest midpoint distance when there is no overlap.
     */
    Map<UUID, UUID> buildOldToNewSegmentMapping(
            List<TranscriptionSegment> oldSegments,
            List<TranscriptionSegment> newSegments) {
        Map<UUID, UUID> mapping = new HashMap<>(oldSegments.size());
        if (newSegments.isEmpty()) {
            return mapping;
        }

        for (TranscriptionSegment oldSeg : oldSegments) {
            TranscriptionSegment best = null;
            double bestOverlap = 0.0;
            double oldMid = (oldSeg.getStartTime() + oldSeg.getEndTime()) / 2.0;
            double bestDistance = Double.MAX_VALUE;

            for (TranscriptionSegment newSeg : newSegments) {
                double overlap = Math.max(
                        0.0,
                        Math.min(oldSeg.getEndTime(), newSeg.getEndTime())
                                - Math.max(oldSeg.getStartTime(), newSeg.getStartTime()));
                double newMid = (newSeg.getStartTime() + newSeg.getEndTime()) / 2.0;
                double distance = Math.abs(oldMid - newMid);

                if (overlap > bestOverlap
                        || (overlap == bestOverlap && distance < bestDistance)) {
                    bestOverlap = overlap;
                    bestDistance = distance;
                    best = newSeg;
                }
            }

            if (best != null) {
                mapping.put(oldSeg.getId(), best.getId());
            }
        }
        return mapping;
    }

    private void migrateUserProgress(
            UUID lessonId,
            Map<UUID, UUID> oldToNewSegmentId,
            List<TranscriptionSegment> newSegments) {
        List<UserLessonProgress> progresses = userLessonProgressRepository.findAllByLessonId(lessonId);
        if (progresses.isEmpty()) {
            return;
        }

        List<UserLessonDraftSegment> existingDrafts = userLessonDraftSegmentRepository.findAllByLessonId(lessonId);
        Map<UserLessonProgressId, List<UserLessonDraftSegment>> draftsByProgress = new HashMap<>();
        for (UserLessonDraftSegment draft : existingDrafts) {
            if (draft.getId() == null) {
                continue;
            }
            UserLessonProgressId progressKey = new UserLessonProgressId(
                    draft.getId().getUserId(),
                    draft.getId().getLessonId(),
                    draft.getId().getDictationMode());
            draftsByProgress.computeIfAbsent(progressKey, k -> new ArrayList<>()).add(draft);
        }

        UUID firstNewSegmentId = newSegments.get(0).getId();
        int newTotalSegments = newSegments.size();
        List<UserLessonDraftSegment> remappedDrafts = new ArrayList<>();

        for (UserLessonProgress progress : progresses) {
            UserLessonProgressId progressId = progress.getId();
            if (progress.getCurrentSegmentId() != null) {
                UUID mappedCurrentId = oldToNewSegmentId.getOrDefault(
                        progress.getCurrentSegmentId(), firstNewSegmentId);
                progress.setCurrentSegmentId(mappedCurrentId);
            }

            List<UserLessonDraftSegment> userDrafts = draftsByProgress.getOrDefault(progressId, List.of());
            if (userDrafts.isEmpty()) {
                // User already submitted/completed or has no active drafts; preserve lastProgress
                if (progress.getLastProgress() >= 1.0) {
                    progress.setTotalSegmentsCompleted(newTotalSegments);
                } else if (progress.getTotalSegmentsCompleted() != null) {
                    progress.setTotalSegmentsCompleted(
                            Math.min(progress.getTotalSegmentsCompleted(), newTotalSegments));
                }
                continue;
            }

            Map<UUID, UserLessonDraftSegment> dedupedByNewSegment = new LinkedHashMap<>();
            for (UserLessonDraftSegment oldDraft : userDrafts) {
                UUID mappedSegId = oldToNewSegmentId.get(oldDraft.getId().getSegmentId());
                if (mappedSegId == null) {
                    continue;
                }
                UserLessonDraftSegment candidate = UserLessonDraftSegment.builder()
                        .id(new UserLessonDraftSegmentId(
                                progressId.getUserId(),
                                progressId.getLessonId(),
                                mappedSegId,
                                progressId.getDictationMode()))
                        .userAnswer(oldDraft.getUserAnswer())
                        .score(oldDraft.getScore())
                        .replayCount(oldDraft.getReplayCount())
                        .hintCount(oldDraft.getHintCount())
                        .isCorrect(oldDraft.isCorrect())
                        .build();

                dedupedByNewSegment.merge(mappedSegId, candidate, this::pickBetterDraft);
            }

            remappedDrafts.addAll(dedupedByNewSegment.values());
            int completedCount = (int) dedupedByNewSegment.values().stream()
                    .filter(UserLessonDraftSegment::isCorrect)
                    .count();
            progress.setTotalSegmentsCompleted(completedCount);
            progress.setLastProgress((double) completedCount / newTotalSegments);
        }

        if (!existingDrafts.isEmpty()) {
            userLessonDraftSegmentRepository.deleteAllByLessonId(lessonId);
            userLessonDraftSegmentRepository.flush();
        }
        if (!remappedDrafts.isEmpty()) {
            userLessonDraftSegmentRepository.saveAll(remappedDrafts);
        }
        userLessonProgressRepository.saveAll(progresses);
        log.info("Migrated progress for {} user progress record(s) ({} draft segment(s)) on lesson {}",
                progresses.size(), remappedDrafts.size(), lessonId);
    }

    private UserLessonDraftSegment pickBetterDraft(UserLessonDraftSegment a, UserLessonDraftSegment b) {
        if (a.isCorrect() != b.isCorrect()) {
            return a.isCorrect() ? a : b;
        }
        if (a.getScore() != b.getScore()) {
            return a.getScore() >= b.getScore() ? a : b;
        }
        return a.getHintCount() <= b.getHintCount() ? a : b;
    }
}
