package com.parrotalk.backend.service;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.constant.MediaType;
import com.parrotalk.backend.constant.SourceType;
import com.parrotalk.backend.dto.LessonHistoryDetailResponse;
import com.parrotalk.backend.dto.LessonHistorySummaryDto;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.UserLessonAnswerDetail;
import com.parrotalk.backend.entity.UserLessonHistory;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.UserLessonAnswerDetailRepository;
import com.parrotalk.backend.repository.UserLessonHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LessonHistoryServiceTest {

    @Mock
    private UserLessonHistoryRepository historyRepository;

    @Mock
    private UserLessonAnswerDetailRepository answerDetailRepository;

    @InjectMocks
    private LessonHistoryService lessonHistoryService;

    private UUID userId;
    private User user;
    private Lesson lessonA;
    private Lesson lessonB;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        user = User.builder().id(userId).email("learner@example.com").build();

        lessonA = Lesson.builder()
                .id(UUID.randomUUID())
                .title("BBC 6 Minute English - AI Future")
                .program("6 Minute English")
                .source("BBC")
                .fileUrl("https://cdn.example.com/a.mp3")
                .thumbnailUrl("https://cdn.example.com/a.jpg")
                .duration(360)
                .sourceType(SourceType.CLOUDINARY)
                .mediaType(MediaType.AUDIO)
                .build();

        lessonB = Lesson.builder()
                .id(UUID.randomUUID())
                .title("TED Talk - Habit Building")
                .program("TED Talks")
                .source("TED")
                .fileUrl("https://youtube.com/watch?v=abc123")
                .duration(600)
                .sourceType(SourceType.YOUTUBE)
                .mediaType(MediaType.VIDEO)
                .build();
    }

    @Test
    void getGroupedHistory_groupsByLessonAndSortsCorrectly() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 13, 10, 0);

        UserLessonHistory aLatest = buildHistory(lessonA, DictationMode.FULL, 85, now);
        UserLessonHistory aOlder = buildHistory(lessonA, DictationMode.MEDIUM, 95, now.minusDays(1));
        UserLessonHistory bOnly = buildHistory(lessonB, DictationMode.FULL, 72, now.minusHours(2));

        when(historyRepository.findAllByUserIdWithLesson(userId, null))
                .thenReturn(List.of(aLatest, bOnly, aOlder));

        PageResponse<LessonHistorySummaryDto> latestPage = lessonHistoryService.getGroupedHistory(
                userId, null, null, "latest", 0, 12);

        assertThat(latestPage.getTotalElements()).isEqualTo(2);
        assertThat(latestPage.getContent()).hasSize(2);

        LessonHistorySummaryDto first = latestPage.getContent().get(0);
        assertThat(first.getLessonId()).isEqualTo(lessonA.getId());
        assertThat(first.getAttemptCount()).isEqualTo(2);
        assertThat(first.getBestScore()).isEqualTo(95);
        assertThat(first.getLatestScore()).isEqualTo(85);
        assertThat(first.getLatestHistoryId()).isEqualTo(aLatest.getHistoryId());
        assertThat(first.getModesPracticed()).containsExactly(DictationMode.FULL, DictationMode.MEDIUM);

        PageResponse<LessonHistorySummaryDto> lowestPage = lessonHistoryService.getGroupedHistory(
                userId, null, null, "lowest_score", 0, 12);
        assertThat(lowestPage.getContent().get(0).getLessonId()).isEqualTo(lessonB.getId());
        assertThat(lowestPage.getContent().get(1).getLessonId()).isEqualTo(lessonA.getId());

        PageResponse<LessonHistorySummaryDto> filtered = lessonHistoryService.getGroupedHistory(
                userId, "ted", null, "latest", 0, 12);
        assertThat(filtered.getTotalElements()).isEqualTo(1);
        assertThat(filtered.getContent().get(0).getLessonId()).isEqualTo(lessonB.getId());
    }

    @Test
    void getLessonHistoryDetail_returnsAttemptsAndOrderedAnswers() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 13, 10, 0);
        UserLessonHistory latest = buildHistory(lessonA, DictationMode.FULL, 92, now);
        UserLessonHistory older = buildHistory(lessonA, DictationMode.MEDIUM, 80, now.minusDays(1));

        TranscriptionSegment seg1 = TranscriptionSegment.builder()
                .id(UUID.randomUUID())
                .lesson(lessonA)
                .displayOrder(0)
                .startTime(0.0)
                .endTime(3.2)
                .text("Hello everyone.")
                .build();
        TranscriptionSegment seg2 = TranscriptionSegment.builder()
                .id(UUID.randomUUID())
                .lesson(lessonA)
                .displayOrder(1)
                .startTime(3.2)
                .endTime(6.8)
                .text("Welcome back to six minute English.")
                .build();

        UserLessonAnswerDetail d1 = UserLessonAnswerDetail.builder()
                .id(UUID.randomUUID())
                .history(latest)
                .segment(seg1)
                .userAnswer("Hello everyone")
                .score(100)
                .build();
        UserLessonAnswerDetail d2 = UserLessonAnswerDetail.builder()
                .id(UUID.randomUUID())
                .history(latest)
                .segment(seg2)
                .userAnswer("Welcome back to 6 minute English")
                .score(84)
                .build();

        when(historyRepository.findAllByUserIdAndLessonIdWithLesson(userId, lessonA.getId()))
                .thenReturn(List.of(latest, older));
        when(answerDetailRepository.findByHistoryIdWithSegmentOrderByDisplayOrderAsc(latest.getHistoryId()))
                .thenReturn(List.of(d1, d2));

        LessonHistoryDetailResponse detail = lessonHistoryService.getLessonHistoryDetail(
                userId, lessonA.getId(), null);

        assertThat(detail.getSelectedAttemptId()).isEqualTo(latest.getHistoryId());
        assertThat(detail.getLesson().getTitle()).isEqualTo(lessonA.getTitle());
        assertThat(detail.getAttempts()).hasSize(2);
        assertThat(detail.getAttempts().get(0).getAttemptNumber()).isEqualTo(2);
        assertThat(detail.getAttempts().get(1).getAttemptNumber()).isEqualTo(1);
        assertThat(detail.getAnswers()).hasSize(2);
        assertThat(detail.getAnswers().get(0).getReferenceText()).isEqualTo("Hello everyone.");
        assertThat(detail.getAnswers().get(1).getScore()).isEqualTo(84);
    }

    @Test
    void getLessonHistoryDetail_throwsNotFoundWhenNoHistory() {
        when(historyRepository.findAllByUserIdAndLessonIdWithLesson(userId, lessonA.getId()))
                .thenReturn(List.of());

        assertThatThrownBy(() -> lessonHistoryService.getLessonHistoryDetail(userId, lessonA.getId(), null))
                .isInstanceOf(ParroTalkException.class)
                .extracting("httpStatusCode")
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteHistoryAttempt_deletesOwnedAttemptAndRejectsMissing() {
        UserLessonHistory attempt = buildHistory(lessonA, DictationMode.FULL, 88, LocalDateTime.now());
        when(historyRepository.findByHistoryIdAndUser_Id(attempt.getHistoryId(), userId))
                .thenReturn(Optional.of(attempt));

        lessonHistoryService.deleteHistoryAttempt(userId, attempt.getHistoryId());
        verify(historyRepository).delete(attempt);

        UUID unknownId = UUID.randomUUID();
        when(historyRepository.findByHistoryIdAndUser_Id(unknownId, userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> lessonHistoryService.deleteHistoryAttempt(userId, unknownId))
                .isInstanceOf(ParroTalkException.class)
                .extracting("httpStatusCode")
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private UserLessonHistory buildHistory(Lesson lesson, DictationMode mode, int score, LocalDateTime createdAt) {
        UserLessonHistory history = UserLessonHistory.builder()
                .historyId(UUID.randomUUID())
                .user(user)
                .lesson(lesson)
                .dictationMode(mode)
                .overallScore(score)
                .totalTimeSpent(0)
                .build();
        history.setCreatedAt(createdAt);
        return history;
    }
}
