package com.parrotalk.backend.service;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.dto.LessonHistoryDetailResponse;
import com.parrotalk.backend.dto.LessonHistorySummaryDto;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.UserLessonAnswerDetail;
import com.parrotalk.backend.entity.UserLessonHistory;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.UserLessonAnswerDetailRepository;
import com.parrotalk.backend.repository.UserLessonHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Service for querying and managing dictation learning history.
 */
@Service
@RequiredArgsConstructor
public class LessonHistoryService {

    private static final int DEFAULT_PAGE_SIZE = 12;
    private static final int MAX_PAGE_SIZE = 50;

    private final UserLessonHistoryRepository historyRepository;
    private final UserLessonAnswerDetailRepository answerDetailRepository;

    /**
     * Get grouped dictation history for a user, one summary row per lesson.
     */
    @Transactional(readOnly = true)
    public PageResponse<LessonHistorySummaryDto> getGroupedHistory(
            UUID userId,
            String query,
            DictationMode mode,
            String sort,
            int page,
            int size) {
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String normalizedQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);

        List<UserLessonHistory> histories = historyRepository.findAllByUserIdWithLesson(userId, mode);

        // Group attempts by lessonId while preserving newest-first order from the query
        Map<UUID, List<UserLessonHistory>> groupedByLesson = new LinkedHashMap<>();
        for (UserLessonHistory history : histories) {
            Lesson lesson = history.getLesson();
            if (lesson == null || lesson.getId() == null) {
                continue;
            }
            if (!normalizedQuery.isEmpty()) {
                String title = lesson.getTitle() == null ? "" : lesson.getTitle().toLowerCase(Locale.ROOT);
                String program = lesson.getProgram() == null ? "" : lesson.getProgram().toLowerCase(Locale.ROOT);
                if (!title.contains(normalizedQuery) && !program.contains(normalizedQuery)) {
                    continue;
                }
            }
            groupedByLesson.computeIfAbsent(lesson.getId(), ignored -> new ArrayList<>()).add(history);
        }

        List<LessonHistorySummaryDto> summaries = new ArrayList<>(groupedByLesson.size());
        for (List<UserLessonHistory> attempts : groupedByLesson.values()) {
            UserLessonHistory latest = attempts.get(0);
            Lesson lesson = latest.getLesson();

            int bestScore = attempts.stream()
                    .mapToInt(UserLessonHistory::getOverallScore)
                    .max()
                    .orElse(0);

            Set<DictationMode> modesSet = new LinkedHashSet<>();
            for (UserLessonHistory attempt : attempts) {
                if (attempt.getDictationMode() != null) {
                    modesSet.add(attempt.getDictationMode());
                }
            }

            summaries.add(LessonHistorySummaryDto.builder()
                    .lessonId(lesson.getId())
                    .lessonTitle(lesson.getTitle())
                    .thumbnailUrl(lesson.getThumbnailUrl())
                    .duration(lesson.getDuration())
                    .program(lesson.getProgram())
                    .source(lesson.getSource())
                    .sourceType(lesson.getSourceType())
                    .mediaType(lesson.getMediaType())
                    .attemptCount(attempts.size())
                    .bestScore(bestScore)
                    .latestScore(latest.getOverallScore())
                    .latestHistoryId(latest.getHistoryId())
                    .latestDictationMode(latest.getDictationMode())
                    .lastSubmittedAt(latest.getCreatedAt())
                    .modesPracticed(new ArrayList<>(modesSet))
                    .build());
        }

        Comparator<LessonHistorySummaryDto> comparator = resolveComparator(sort);
        summaries.sort(comparator);

        int totalElements = summaries.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        long fromIndex = (long) safePage * safeSize;
        List<LessonHistorySummaryDto> pageContent = fromIndex >= totalElements
                ? List.of()
                : summaries.subList((int) fromIndex, (int) Math.min(fromIndex + safeSize, totalElements));

        return PageResponse.<LessonHistorySummaryDto>builder()
                .content(pageContent)
                .page(safePage)
                .size(safeSize)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .build();
    }

    /**
     * Get all attempts for a lesson and segment-by-segment answers for the selected (or latest) attempt.
     */
    @Transactional(readOnly = true)
    public LessonHistoryDetailResponse getLessonHistoryDetail(UUID userId, UUID lessonId, UUID attemptId) {
        List<UserLessonHistory> attempts = historyRepository.findAllByUserIdAndLessonIdWithLesson(userId, lessonId);
        if (attempts.isEmpty()) {
            throw new ParroTalkException(
                    "No learning history found for this lesson",
                    "HISTORY_NOT_FOUND",
                    HttpStatus.NOT_FOUND);
        }

        UserLessonHistory selectedAttempt;
        if (attemptId != null) {
            selectedAttempt = attempts.stream()
                    .filter(item -> attemptId.equals(item.getHistoryId()))
                    .findFirst()
                    .orElseThrow(() -> new ParroTalkException(
                            "History attempt not found for this lesson",
                            "HISTORY_ATTEMPT_NOT_FOUND",
                            HttpStatus.NOT_FOUND));
        } else {
            selectedAttempt = attempts.get(0);
        }

        Lesson lesson = selectedAttempt.getLesson();
        int totalAttempts = attempts.size();
        List<LessonHistoryDetailResponse.AttemptSummary> attemptSummaries = new ArrayList<>(totalAttempts);
        for (int i = 0; i < totalAttempts; i++) {
            UserLessonHistory item = attempts.get(i);
            attemptSummaries.add(LessonHistoryDetailResponse.AttemptSummary.builder()
                    .historyId(item.getHistoryId())
                    .attemptNumber(totalAttempts - i)
                    .dictationMode(item.getDictationMode())
                    .overallScore(item.getOverallScore())
                    .totalTimeSpent(item.getTotalTimeSpent())
                    .submittedAt(item.getCreatedAt())
                    .build());
        }

        List<UserLessonAnswerDetail> rawDetails = answerDetailRepository
                .findByHistoryIdWithSegmentOrderByDisplayOrderAsc(selectedAttempt.getHistoryId());

        List<LessonHistoryDetailResponse.AnswerDetail> answerDetails = rawDetails.stream()
                .map(detail -> {
                    TranscriptionSegment segment = detail.getSegment();
                    return LessonHistoryDetailResponse.AnswerDetail.builder()
                            .id(detail.getId())
                            .segmentId(segment.getId())
                            .displayOrder(segment.getDisplayOrder())
                            .startTime(segment.getStartTime())
                            .endTime(segment.getEndTime())
                            .referenceText(segment.getText())
                            .userAnswer(detail.getUserAnswer())
                            .score(detail.getScore())
                            .build();
                })
                .toList();

        return LessonHistoryDetailResponse.builder()
                .lesson(LessonHistoryDetailResponse.LessonInfo.builder()
                        .id(lesson.getId())
                        .title(lesson.getTitle())
                        .thumbnailUrl(lesson.getThumbnailUrl())
                        .fileUrl(lesson.getFileUrl())
                        .duration(lesson.getDuration())
                        .program(lesson.getProgram())
                        .source(lesson.getSource())
                        .sourceType(lesson.getSourceType())
                        .mediaType(lesson.getMediaType())
                        .build())
                .attempts(attemptSummaries)
                .selectedAttemptId(selectedAttempt.getHistoryId())
                .answers(answerDetails)
                .build();
    }

    /**
     * Soft-delete a single submission attempt owned by the user.
     */
    @Transactional
    public void deleteHistoryAttempt(UUID userId, UUID historyId) {
        UserLessonHistory history = historyRepository.findByHistoryIdAndUser_Id(historyId, userId)
                .orElseThrow(() -> new ParroTalkException(
                        "History attempt not found",
                        "HISTORY_ATTEMPT_NOT_FOUND",
                        HttpStatus.NOT_FOUND));
        historyRepository.delete(history);
    }

    private Comparator<LessonHistorySummaryDto> resolveComparator(String sort) {
        String normalized = sort == null ? "latest" : sort.trim().toLowerCase(Locale.ROOT);
        Comparator<LessonHistorySummaryDto> byLatestDesc = Comparator.comparing(
                LessonHistorySummaryDto::getLastSubmittedAt,
                Comparator.nullsLast(Comparator.reverseOrder()));

        return switch (normalized) {
            case "highest_score" -> Comparator.comparingInt(LessonHistorySummaryDto::getBestScore)
                    .reversed()
                    .thenComparing(byLatestDesc);
            case "lowest_score" -> Comparator.comparingInt(LessonHistorySummaryDto::getBestScore)
                    .thenComparing(byLatestDesc);
            default -> byLatestDesc;
        };
    }
}
