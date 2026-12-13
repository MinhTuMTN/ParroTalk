package com.parrotalk.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingSessionStatus;
import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import com.parrotalk.backend.dto.reading.ReadingSessionResponseDto;
import com.parrotalk.backend.dto.reading.ReadingSessionSummaryDto;
import com.parrotalk.backend.dto.reading.ReadingStartSessionRequestDto;
import com.parrotalk.backend.entity.ReadingSession;
import com.parrotalk.backend.entity.ReadingTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.mapper.ReadingTestMapper;
import com.parrotalk.backend.repository.ReadingSessionRepository;
import com.parrotalk.backend.repository.ReadingTestRepository;
import com.parrotalk.backend.service.UserLearningActivityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for reading session deduplication and active-session lookup in {@link ReadingService}.
 */
@ExtendWith(MockitoExtension.class)
class ReadingServiceSessionDedupTest {

    @Mock
    private ReadingTestRepository readingTestRepository;

    @Mock
    private ReadingSessionRepository readingSessionRepository;

    @Mock
    private ReadingDocumentExtractor documentExtractor;

    @Mock
    private ReadingParserAiService parserAiService;

    @Mock
    private ReadingParsedStructureValidator structureValidator;

    @Mock
    private ReadingAnswerGrader answerGrader;

    @Mock
    private UserLearningActivityService learningActivityService;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private ReadingTestMapper readingTestMapper;

    private ReadingService readingService;

    private User user;
    private ReadingTest test;

    @BeforeEach
    void setUp() {
        readingService = new ReadingService(
                readingTestRepository,
                readingSessionRepository,
                documentExtractor,
                parserAiService,
                structureValidator,
                answerGrader,
                learningActivityService,
                new ObjectMapper(),
                transactionTemplate,
                readingTestMapper
        );

        user = User.builder()
                .id(UUID.randomUUID())
                .email("learner@example.com")
                .role(Role.USER)
                .build();

        test = ReadingTest.builder()
                .id(UUID.randomUUID())
                .title("Cambridge 18 Test 1")
                .testType(ReadingTestType.ACADEMIC)
                .visibility(ReadingTestVisibility.PUBLIC)
                .status(ReadingTestStatus.READY)
                .passageCount(2)
                .totalQuestions(26)
                .passagesJson("""
                        [
                          {"passageNumber": 1, "title": "Passage 1", "paragraphs": []},
                          {"passageNumber": 2, "title": "Passage 2", "paragraphs": []}
                        ]
                        """)
                .questionGroupsJson("""
                        [
                          {
                            "groupId": "g1",
                            "passageNumber": 1,
                            "startQuestion": 1,
                            "endQuestion": 2,
                            "questions": [
                              {"questionNumber": 1, "prompt": "Q1"},
                              {"questionNumber": 2, "prompt": "Q2"}
                            ]
                          },
                          {
                            "groupId": "g2",
                            "passageNumber": 2,
                            "startQuestion": 3,
                            "endQuestion": 5,
                            "questions": [
                              {"questionNumber": 3, "prompt": "Q3"},
                              {"questionNumber": 4, "prompt": "Q4"},
                              {"questionNumber": 5, "prompt": "Q5"}
                            ]
                          }
                        ]
                        """)
                .answerKeyJson("[]")
                .build();
    }

    @Test
    void startSession_whenNoActiveSession_createsNewSession() {
        when(readingTestRepository.findById(test.getId())).thenReturn(Optional.of(test));
        when(readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                test.getId(), user.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(false);
        when(readingSessionRepository.saveAndFlush(any(ReadingSession.class))).thenAnswer(inv -> {
            ReadingSession s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        ReadingStartSessionRequestDto req = ReadingStartSessionRequestDto.builder()
                .testId(test.getId())
                .mode(ReadingPracticeMode.EXAM)
                .build();

        ReadingSessionResponseDto response = readingService.startSession(req, user);

        assertThat(response.getSessionId()).isNotNull();
        assertThat(response.getTestId()).isEqualTo(test.getId());
        assertThat(response.getStatus()).isEqualTo(ReadingSessionStatus.IN_PROGRESS);
        verify(readingSessionRepository, never()).hardDeleteInProgressByUserIdAndTestId(any(), any());
        verify(readingSessionRepository).saveAndFlush(any(ReadingSession.class));
    }

    @Test
    void startSession_whenActiveSessionExistsAndReplaceExistingIsNull_throwsConflict() {
        when(readingTestRepository.findById(test.getId())).thenReturn(Optional.of(test));
        when(readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                test.getId(), user.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(true);

        ReadingStartSessionRequestDto req = ReadingStartSessionRequestDto.builder()
                .testId(test.getId())
                .mode(ReadingPracticeMode.EXAM)
                .build();

        assertThatThrownBy(() -> readingService.startSession(req, user))
                .isInstanceOf(ParroTalkException.class)
                .satisfies(ex -> {
                    ParroTalkException pte = (ParroTalkException) ex;
                    assertThat(pte.getErrorCode()).isEqualTo(ErrorCode.READING_ACTIVE_SESSION_EXISTS.name());
                    assertThat(pte.getHttpStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                });

        verify(readingSessionRepository, never()).hardDeleteInProgressByUserIdAndTestId(any(), any());
        verify(readingSessionRepository, never()).saveAndFlush(any());
    }

    @Test
    void startSession_whenActiveSessionExistsAndReplaceExistingIsFalse_throwsConflict() {
        when(readingTestRepository.findById(test.getId())).thenReturn(Optional.of(test));
        when(readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                test.getId(), user.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(true);

        ReadingStartSessionRequestDto req = ReadingStartSessionRequestDto.builder()
                .testId(test.getId())
                .mode(ReadingPracticeMode.DICTIONARY)
                .replaceExisting(false)
                .build();

        assertThatThrownBy(() -> readingService.startSession(req, user))
                .isInstanceOf(ParroTalkException.class)
                .satisfies(ex -> {
                    ParroTalkException pte = (ParroTalkException) ex;
                    assertThat(pte.getErrorCode()).isEqualTo(ErrorCode.READING_ACTIVE_SESSION_EXISTS.name());
                    assertThat(pte.getHttpStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                });

        verify(readingSessionRepository, never()).hardDeleteInProgressByUserIdAndTestId(any(), any());
        verify(readingSessionRepository, never()).saveAndFlush(any());
    }

    @Test
    void startSession_whenPendingReviewAndActiveSessionConflict_keepsStatusPendingReview() {
        test.setOwner(user);
        test.setStatus(ReadingTestStatus.PENDING_REVIEW);

        when(readingTestRepository.findById(test.getId())).thenReturn(Optional.of(test));
        when(readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                test.getId(), user.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(true);

        ReadingStartSessionRequestDto req = ReadingStartSessionRequestDto.builder()
                .testId(test.getId())
                .mode(ReadingPracticeMode.EXAM)
                .replaceExisting(false)
                .build();

        assertThatThrownBy(() -> readingService.startSession(req, user))
                .isInstanceOf(ParroTalkException.class)
                .satisfies(ex -> {
                    ParroTalkException pte = (ParroTalkException) ex;
                    assertThat(pte.getErrorCode()).isEqualTo(ErrorCode.READING_ACTIVE_SESSION_EXISTS.name());
                    assertThat(pte.getHttpStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                });

        assertThat(test.getStatus()).isEqualTo(ReadingTestStatus.PENDING_REVIEW);
        verify(readingTestRepository, never()).save(any());
        verify(readingSessionRepository, never()).saveAndFlush(any());
    }

    @Test
    void startSession_whenActiveSessionExistsAndReplaceExistingIsTrue_deletesOldBeforeSavingNew() {
        when(readingTestRepository.findById(test.getId())).thenReturn(Optional.of(test));
        when(readingSessionRepository.saveAndFlush(any(ReadingSession.class))).thenAnswer(inv -> {
            ReadingSession s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        ReadingStartSessionRequestDto req = ReadingStartSessionRequestDto.builder()
                .testId(test.getId())
                .mode(ReadingPracticeMode.EXAM)
                .replaceExisting(true)
                .build();

        ReadingSessionResponseDto response = readingService.startSession(req, user);

        assertThat(response.getSessionId()).isNotNull();
        InOrder inOrder = inOrder(readingSessionRepository);
        inOrder.verify(readingSessionRepository).hardDeleteInProgressByUserIdAndTestId(user.getId(), test.getId());
        inOrder.verify(readingSessionRepository).saveAndFlush(any(ReadingSession.class));
        verify(readingSessionRepository, never()).existsByTestIdAndUserIdAndStatus(any(), any(), any());
    }

    @Test
    void startSession_whenConcurrentUniqueConstraintViolation_throwsConflict() {
        when(readingTestRepository.findById(test.getId())).thenReturn(Optional.of(test));
        when(readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                test.getId(), user.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(false);
        when(readingSessionRepository.saveAndFlush(any(ReadingSession.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "could not execute statement",
                        new RuntimeException("ERROR: duplicate key value violates unique constraint \"uq_reading_sessions_user_test_in_progress\"")));

        ReadingStartSessionRequestDto req = ReadingStartSessionRequestDto.builder()
                .testId(test.getId())
                .mode(ReadingPracticeMode.EXAM)
                .build();

        assertThatThrownBy(() -> readingService.startSession(req, user))
                .isInstanceOf(ParroTalkException.class)
                .satisfies(ex -> {
                    ParroTalkException pte = (ParroTalkException) ex;
                    assertThat(pte.getErrorCode()).isEqualTo(ErrorCode.READING_ACTIVE_SESSION_EXISTS.name());
                    assertThat(pte.getHttpStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                });
    }

    @Test
    void startSession_whenUnrelatedDataIntegrityViolation_rethrowsOriginal() {
        when(readingTestRepository.findById(test.getId())).thenReturn(Optional.of(test));
        when(readingSessionRepository.existsByTestIdAndUserIdAndStatus(
                test.getId(), user.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(false);
        DataIntegrityViolationException other = new DataIntegrityViolationException("fk_other_constraint");
        when(readingSessionRepository.saveAndFlush(any(ReadingSession.class))).thenThrow(other);

        ReadingStartSessionRequestDto req = ReadingStartSessionRequestDto.builder()
                .testId(test.getId())
                .mode(ReadingPracticeMode.EXAM)
                .build();

        assertThatThrownBy(() -> readingService.startSession(req, user))
                .isSameAs(other);
    }

    @Test
    void getActiveSessionForTest_returnsSummaryWithAnsweredCountAndSelectedTotalQuestions() {
        ReadingSession active = ReadingSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .test(test)
                .mode(ReadingPracticeMode.DICTIONARY)
                .timerMode(ReadingTimerMode.COUNTUP)
                .selectedPassagesJson("[1]")
                .elapsedSeconds(120)
                .status(ReadingSessionStatus.IN_PROGRESS)
                .userAnswersJson("{\"1\": \"TRUE\", \"2\": \"   \", \"3\": \"\"}")
                .totalQuestions(null)
                .build();
        active.setUpdatedAt(LocalDateTime.now());

        when(readingSessionRepository.findFirstByUserIdAndTestIdAndStatusOrderByUpdatedAtDesc(
                user.getId(), test.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(Optional.of(active));

        ReadingSessionSummaryDto summary = readingService.getActiveSessionForTest(test.getId(), user);

        assertThat(summary).isNotNull();
        assertThat(summary.getSessionId()).isEqualTo(active.getId());
        assertThat(summary.getAnsweredCount()).isEqualTo(1);
        assertThat(summary.getTotalQuestions()).isEqualTo(2);
    }

    @Test
    void getActiveSessionForTest_whenNoneExists_returnsNull() {
        when(readingSessionRepository.findFirstByUserIdAndTestIdAndStatusOrderByUpdatedAtDesc(
                user.getId(), test.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(Optional.empty());

        ReadingSessionSummaryDto summary = readingService.getActiveSessionForTest(test.getId(), user);

        assertThat(summary).isNull();
    }

    @Test
    void listActiveSessions_returnsAllInProgressSessionsWithAnsweredCountAndFallbackTotalQuestions() {
        ReadingTest fallbackTest = ReadingTest.builder()
                .id(UUID.randomUUID())
                .title("Fallback Test")
                .testType(ReadingTestType.GENERAL_TRAINING)
                .totalQuestions(40)
                .questionGroupsJson("[]")
                .build();

        ReadingSession s1 = ReadingSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .test(test)
                .mode(ReadingPracticeMode.EXAM)
                .timerMode(ReadingTimerMode.COUNTDOWN)
                .selectedPassagesJson("[1,2]")
                .status(ReadingSessionStatus.IN_PROGRESS)
                .userAnswersJson("{\"1\": \"A\", \"2\": \"B\", \"3\": \" \"}")
                .totalQuestions(null)
                .build();

        ReadingSession s2 = ReadingSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .test(fallbackTest)
                .mode(ReadingPracticeMode.DICTIONARY)
                .timerMode(ReadingTimerMode.COUNTUP)
                .selectedPassagesJson("[1]")
                .status(ReadingSessionStatus.IN_PROGRESS)
                .userAnswersJson("{}")
                .totalQuestions(null)
                .build();

        when(readingSessionRepository.findByUserIdAndStatusOrderByUpdatedAtDesc(
                user.getId(), ReadingSessionStatus.IN_PROGRESS))
                .thenReturn(List.of(s1, s2));

        List<ReadingSessionSummaryDto> result = readingService.listActiveSessions(user);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getAnsweredCount()).isEqualTo(2);
        assertThat(result.get(0).getTotalQuestions()).isEqualTo(5);
        assertThat(result.get(1).getAnsweredCount()).isEqualTo(0);
        assertThat(result.get(1).getTotalQuestions()).isEqualTo(40);
    }
}
