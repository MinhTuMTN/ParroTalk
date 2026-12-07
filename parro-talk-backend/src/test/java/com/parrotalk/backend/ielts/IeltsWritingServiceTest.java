package com.parrotalk.backend.ielts;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.IeltsWritingProperties;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.constant.ielts.IeltsTestMode;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.ielts.IeltsCompleteTestRequest;
import com.parrotalk.backend.dto.ielts.IeltsGradeSubmissionRequest;
import com.parrotalk.backend.dto.ielts.IeltsPromptCoachingDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptUpdateRequest;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionDetailDto;
import com.parrotalk.backend.dto.ielts.IeltsTestResponseDto;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.entity.IeltsWritingSubmission;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.ielts.ai.AnthropicIeltsClient;
import com.parrotalk.backend.ielts.nlp.IeltsNlpPreAnalyzer;
import com.parrotalk.backend.ielts.service.AdminIeltsPromptService;
import com.parrotalk.backend.ielts.service.IeltsBandCalibrationEngine;
import com.parrotalk.backend.ielts.service.IeltsWritingPersistenceService;
import com.parrotalk.backend.ielts.service.IeltsWritingPersistenceService.GradingPrepContext;
import com.parrotalk.backend.ielts.service.IeltsWritingQuotaService;
import com.parrotalk.backend.ielts.service.IeltsWritingService;
import com.parrotalk.backend.repository.IeltsWritingPromptRepository;
import com.parrotalk.backend.repository.IeltsWritingSubmissionRepository;
import com.parrotalk.backend.repository.IeltsWritingTestRepository;
import com.parrotalk.backend.repository.UserSettingsRepository;
import com.parrotalk.backend.service.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IeltsWritingServiceTest {

    private IeltsWritingPersistenceService mockPersistence;
    private IeltsWritingSubmissionRepository submissionRepository;
    private IeltsWritingQuotaService quotaService;
    private IeltsNlpPreAnalyzer nlpPreAnalyzer;
    private AnthropicIeltsClient anthropicClient;
    private IeltsBandCalibrationEngine calibrationEngine;
    private StorageService storageService;
    private IeltsWritingService service;
    private User standardUser;

    @BeforeEach
    void setUp() {
        IeltsWritingProperties props = new IeltsWritingProperties();
        props.getQuota().setUserDailyLimit(5);
        props.getQuota().setProUserDailyLimit(20);
        props.getQuota().setAdminDailyLimit(-1);
        props.getQuota().setTimezone("Asia/Bangkok");

        mockPersistence = mock(IeltsWritingPersistenceService.class);
        submissionRepository = mock(IeltsWritingSubmissionRepository.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-06T08:00:00Z"), ZoneOffset.UTC);
        quotaService = new IeltsWritingQuotaService(props, submissionRepository, fixedClock);
        nlpPreAnalyzer = mock(IeltsNlpPreAnalyzer.class);
        anthropicClient = mock(AnthropicIeltsClient.class);
        calibrationEngine = mock(IeltsBandCalibrationEngine.class);
        storageService = mock(StorageService.class);

        service = new IeltsWritingService(
                mockPersistence,
                quotaService,
                nlpPreAnalyzer,
                anthropicClient,
                calibrationEngine,
                storageService);

        standardUser = User.builder()
                .id(UUID.randomUUID())
                .email("candidate@parrotalk.com")
                .fullName("Candidate")
                .role(Role.USER)
                .enabled(true)
                .build();
    }

    @Test
    void completeFullTestRejectsUpfrontWhenRemainingQuotaInsufficientForTwoBillableTasks() {
        UUID testId = UUID.randomUUID();
        UUID t1PromptId = UUID.randomUUID();
        UUID t2PromptId = UUID.randomUUID();
        UUID t1SubId = UUID.randomUUID();
        UUID t2SubId = UUID.randomUUID();

        IeltsTestResponseDto fullTest = IeltsTestResponseDto.builder()
                .id(testId)
                .module(IeltsModule.ACADEMIC)
                .testMode(IeltsTestMode.FULL_TEST)
                .practiceMode(IeltsPracticeMode.PRACTICE)
                .submissions(List.of(
                        IeltsSubmissionDetailDto.builder()
                                .id(t1SubId)
                                .status(IeltsSubmissionStatus.DRAFT)
                                .prompt(IeltsPromptDto.builder().id(t1PromptId).taskType(IeltsTaskType.TASK_1).build())
                                .build(),
                        IeltsSubmissionDetailDto.builder()
                                .id(t2SubId)
                                .status(IeltsSubmissionStatus.DRAFT)
                                .prompt(IeltsPromptDto.builder().id(t2PromptId).taskType(IeltsTaskType.TASK_2).build())
                                .build()
                ))
                .build();

        when(mockPersistence.getTestDetail(testId, standardUser.getId())).thenReturn(fullTest);
        when(mockPersistence.findDedupGradedSubmission(eq(standardUser.getId()), any(), any()))
                .thenReturn(Optional.empty());
        // Remaining quota is 1 (4 used out of 5), but Full Test requires 2 billable units
        when(submissionRepository.countByUserIdAndBilledToQuotaTrueAndGradedAtGreaterThanEqual(eq(standardUser.getId()), any()))
                .thenReturn(4L);

        IeltsCompleteTestRequest req = IeltsCompleteTestRequest.builder()
                .task1EssayText("Task 1 essay content covering overview and data.")
                .task2EssayText("Task 2 essay content addressing both prompt parts clearly.")
                .feedbackLanguage("en")
                .build();

        assertThrows(RateLimitExceededException.class,
                () -> service.completeFullTest(testId, req, standardUser));

        verifyNoInteractions(nlpPreAnalyzer);
        verifyNoInteractions(anthropicClient);
        verify(mockPersistence, never()).saveGradedSubmission(any(), any(), any(), any(), any(), any(), any(), any(), any(), eq(true));
    }

    @Test
    void gradeSubmissionEnforcesGradedImmutability() {
        UUID submissionId = UUID.randomUUID();
        UUID promptId = UUID.randomUUID();
        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .id(promptId)
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.OPINION)
                .title("Test")
                .promptText("Discuss technology.")
                .build();

        String savedEssay = "Original graded essay.";
        String expectedHash = quotaService.computeContentHash(promptId, savedEssay, "en");
        GradingPrepContext ctx = new GradingPrepContext(
                submissionId,
                null,
                prompt,
                savedEssay,
                null,
                "en",
                IeltsSubmissionStatus.GRADED,
                expectedHash);

        IeltsSubmissionDetailDto existingDetail = IeltsSubmissionDetailDto.builder()
                .id(submissionId)
                .status(IeltsSubmissionStatus.GRADED)
                .overallBand(7.0)
                .essayText(savedEssay)
                .build();

        when(mockPersistence.loadGradingContext(submissionId, standardUser.getId())).thenReturn(ctx);
        when(mockPersistence.getSubmissionDetail(submissionId, standardUser.getId())).thenReturn(existingDetail);

        // Identical resubmission returns existing result idempotently without charging quota or invoking AI
        IeltsSubmissionDetailDto idempotent = service.gradeSubmission(
                submissionId,
                IeltsGradeSubmissionRequest.builder().essayText(savedEssay).feedbackLanguage("en").build(),
                standardUser);
        assertEquals(7.0, idempotent.getOverallBand());
        verifyNoInteractions(nlpPreAnalyzer);
        verifyNoInteractions(anthropicClient);

        // Edited text on already GRADED submission must fail 400 and require revision
        assertThrows(ParroTalkException.class, () -> service.gradeSubmission(
                submissionId,
                IeltsGradeSubmissionRequest.builder().essayText("Edited new essay text.").feedbackLanguage("en").build(),
                standardUser));
    }

    @Test
    void getOrGenerateCoachingSynchronizesConcurrentCallsAndCachesOnce() throws Exception {
        UUID promptId = UUID.randomUUID();
        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .id(promptId)
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.OPINION)
                .title("Education")
                .promptText("Discuss online learning.")
                .build();
        IeltsPromptCoachingDto coaching = IeltsPromptCoachingDto.builder()
                .feedbackLanguage("en")
                .band8ModelEssay("Model Band 8 essay.")
                .build();
        AtomicReference<IeltsPromptCoachingDto> cachedRef = new AtomicReference<>(null);

        when(mockPersistence.loadVisiblePromptEntity(promptId, standardUser.getId())).thenReturn(prompt);
        when(mockPersistence.parseVisualDataSpec(any())).thenReturn(null);
        when(mockPersistence.findCachedCoaching(promptId, standardUser.getId(), "en"))
                .thenAnswer(inv -> Optional.ofNullable(cachedRef.get()));
        when(anthropicClient.generatePromptCoaching(prompt, null, "en"))
                .thenAnswer(inv -> {
                    Thread.sleep(60);
                    return new AiCallResult<>(coaching, "claude-sonnet-test");
                });
        when(submissionRepository.countByUserIdAndBilledToQuotaTrueAndGradedAtGreaterThanEqual(any(), any()))
                .thenReturn(0L);
        org.mockito.Mockito.doAnswer(inv -> {
            cachedRef.set(inv.getArgument(2));
            return null;
        }).when(mockPersistence).saveCoachingCache(eq(promptId), eq("en"), any());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<IeltsPromptCoachingDto> task = () -> service.getOrGenerateCoaching(promptId, "en", standardUser);
            List<Future<IeltsPromptCoachingDto>> futures = pool.invokeAll(List.of(task, task));
            assertEquals("Model Band 8 essay.", futures.get(0).get().getBand8ModelEssay());
            assertEquals("Model Band 8 essay.", futures.get(1).get().getBand8ModelEssay());
            verify(anthropicClient, times(1)).generatePromptCoaching(prompt, null, "en");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void persistenceProtectsGradedDraftPreservesBilledQuotaAndAdminClearsNullableFields() {
        IeltsWritingPromptRepository promptRepo = mock(IeltsWritingPromptRepository.class);
        IeltsWritingTestRepository testRepo = mock(IeltsWritingTestRepository.class);
        IeltsWritingSubmissionRepository subRepo = mock(IeltsWritingSubmissionRepository.class);
        UserSettingsRepository settingsRepo = mock(UserSettingsRepository.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-06T08:00:00Z"), ZoneOffset.UTC);

        IeltsWritingPersistenceService realPersistence = new IeltsWritingPersistenceService(
                promptRepo, testRepo, subRepo, settingsRepo, new ObjectMapper(), clock);

        UUID targetId = UUID.randomUUID();
        UUID cachedId = UUID.randomUUID();
        UUID promptId = UUID.randomUUID();
        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .id(promptId)
                .module(IeltsModule.ACADEMIC)
                .taskType(IeltsTaskType.TASK_2)
                .questionType(IeltsQuestionType.OPINION)
                .title("Prompt")
                .topic("Tech")
                .promptText("Discuss.")
                .source(IeltsPromptSource.CURATED)
                .isPublished(true)
                .build();

        IeltsWritingSubmission billedTarget = IeltsWritingSubmission.builder()
                .id(targetId)
                .user(standardUser)
                .prompt(prompt)
                .practiceMode(IeltsPracticeMode.PRACTICE)
                .status(IeltsSubmissionStatus.DRAFT)
                .billedToQuota(Boolean.TRUE)
                .essayText("")
                .build();
        IeltsWritingSubmission gradedTarget = IeltsWritingSubmission.builder()
                .id(UUID.randomUUID())
                .user(standardUser)
                .prompt(prompt)
                .practiceMode(IeltsPracticeMode.PRACTICE)
                .status(IeltsSubmissionStatus.GRADED)
                .essayText("Already graded")
                .build();
        IeltsWritingSubmission cached = IeltsWritingSubmission.builder()
                .id(cachedId)
                .user(standardUser)
                .prompt(prompt)
                .practiceMode(IeltsPracticeMode.PRACTICE)
                .status(IeltsSubmissionStatus.GRADED)
                .wordCount(260)
                .netWordCount(255)
                .taTrBand(7)
                .ccBand(7)
                .lrBand(7)
                .graBand(7)
                .overallBand(7.0)
                .build();

        when(subRepo.findByIdAndUserId(targetId, standardUser.getId())).thenReturn(Optional.of(billedTarget));
        when(subRepo.findByIdAndUserId(cachedId, standardUser.getId())).thenReturn(Optional.of(cached));
        when(subRepo.findByIdAndUserId(gradedTarget.getId(), standardUser.getId())).thenReturn(Optional.of(gradedTarget));
        when(subRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(subRepo.findByUserIdAndPromptIdOrderByCreatedAtAsc(standardUser.getId(), promptId)).thenReturn(List.of(billedTarget));

        IeltsSubmissionDetailDto cachedRes = realPersistence.applyCachedGrading(
                targetId, standardUser.getId(), cachedId, "Same essay", 100, "en", "hash-1");
        assertTrue(cachedRes.isBilledToQuota(), "applyCachedGrading must never unset an already billed quota flag");

        assertThrows(ParroTalkException.class,
                () -> realPersistence.saveDraft(gradedTarget.getId(), standardUser.getId(), "Overwrite", 10, 10));

        // Admin updatePrompt should clear nullable fields and invalidate coachingCacheJson
        AdminIeltsPromptService adminService = new AdminIeltsPromptService(promptRepo, realPersistence);
        IeltsWritingPrompt existingPrompt = IeltsWritingPrompt.builder()
                .id(promptId)
                .module(IeltsModule.GENERAL_TRAINING)
                .taskType(IeltsTaskType.TASK_1)
                .questionType(IeltsQuestionType.FORMAL_LETTER)
                .title("Letter")
                .topic("Work")
                .promptText("Write a letter.")
                .bulletPointsJson("[\"b1\",\"b2\",\"b3\"]")
                .expectedTone("FORMAL")
                .imageUrl("https://cdn.example/old.png")
                .coachingCacheJson("{\"en\":{}}")
                .source(IeltsPromptSource.CURATED)
                .isPublished(true)
                .build();
        when(promptRepo.findById(promptId)).thenReturn(Optional.of(existingPrompt));
        when(promptRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        IeltsPromptDto updated = adminService.updatePrompt(promptId, IeltsPromptUpdateRequest.builder()
                .module(IeltsModule.GENERAL_TRAINING)
                .taskType(IeltsTaskType.TASK_1)
                .questionType(IeltsQuestionType.INFORMAL_LETTER)
                .expectedTone("")
                .imageUrl("")
                .bulletPoints(null)
                .build());
        assertNull(updated.getExpectedTone());
        assertNull(updated.getImageUrl());
        assertFalse(updated.isHasCoachingCache());
        assertNull(existingPrompt.getCoachingCacheJson());
    }
}
