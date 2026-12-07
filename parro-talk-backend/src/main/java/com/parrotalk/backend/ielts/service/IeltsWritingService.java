package com.parrotalk.backend.ielts.service;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.constant.ielts.IeltsTestMode;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.ielts.IeltsAnalyticsDto;
import com.parrotalk.backend.dto.ielts.IeltsChartUploadResponseDto;
import com.parrotalk.backend.dto.ielts.IeltsCompleteTestRequest;
import com.parrotalk.backend.dto.ielts.IeltsGradeSubmissionRequest;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptCoachingDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptCreateRequest;
import com.parrotalk.backend.dto.ielts.IeltsPromptDto;
import com.parrotalk.backend.dto.ielts.IeltsQuotaStatusDto;
import com.parrotalk.backend.dto.ielts.IeltsSaveDraftRequest;
import com.parrotalk.backend.dto.ielts.IeltsStartTestRequest;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionDetailDto;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionSummaryDto;
import com.parrotalk.backend.dto.ielts.IeltsTestResponseDto;
import com.parrotalk.backend.dto.ielts.IeltsVisualDataSpecDto;
import com.parrotalk.backend.dto.ielts.RawIeltsGradingPayload;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.entity.IeltsWritingSubmission;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.ielts.ai.AnthropicIeltsClient;
import com.parrotalk.backend.ielts.nlp.IeltsNlpPreAnalyzer;
import com.parrotalk.backend.ielts.service.IeltsWritingPersistenceService.GradingPrepContext;
import com.parrotalk.backend.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orchestrates IELTS Writing prompt browsing, custom chart uploads + Vision extraction,
 * embedded LanguageTool pre-analysis, single-call Anthropic grading, deterministic band-cap
 * calibration, full-test scoring, and revisions.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class IeltsWritingService {

    private static final long MAX_CHART_IMAGE_BYTES = 10L * 1024L * 1024L;
    private static final Set<String> ALLOWED_IMAGE_MIME = Set.of("image/png", "image/jpeg", "image/jpg", "image/webp");

    private final IeltsWritingPersistenceService persistenceService;
    private final IeltsWritingQuotaService quotaService;
    private final IeltsNlpPreAnalyzer nlpPreAnalyzer;
    private final AnthropicIeltsClient anthropicClient;
    private final IeltsBandCalibrationEngine calibrationEngine;
    private final StorageService storageService;
    private final ConcurrentHashMap<String, Object> coachingLocks = new ConcurrentHashMap<>();

    public PageResponse<IeltsPromptDto> listPrompts(
            User user,
            @Nullable IeltsPromptSource source,
            @Nullable IeltsModule module,
            @Nullable IeltsTaskType taskType,
            @Nullable IeltsQuestionType questionType,
            @Nullable String search,
            int page,
            int size) {
        return persistenceService.listVisiblePrompts(
                requireUser(user).getId(), source, module, taskType, questionType, search, page, size);
    }

    public IeltsPromptDto getPrompt(UUID promptId, User user) {
        return persistenceService.getVisiblePromptDto(promptId, requireUser(user).getId());
    }

    public IeltsPromptDto createCustomPrompt(IeltsPromptCreateRequest request, User user) {
        return persistenceService.createCustomPrompt(request, requireUser(user));
    }

    public IeltsChartUploadResponseDto uploadAndExtractChart(
            MultipartFile file,
            @Nullable String promptText,
            User user) {
        User authUser = requireUser(user);
        validateChartImage(file);
        quotaService.assertAndRecordAuxiliaryCall(authUser);

        String mime = normalizeMime(file.getContentType());
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ParroTalkException(
                    ErrorCode.IELTS_INVALID_IMAGE.getMessage(),
                    ErrorCode.IELTS_INVALID_IMAGE.name(),
                    ErrorCode.IELTS_INVALID_IMAGE.getHttpStatus());
        }

        String publicId = "ielts-charts/" + authUser.getId() + "/" + UUID.randomUUID();
        String imageUrl = storageService.store(file, publicId);

        try {
            AiCallResult<IeltsVisualDataSpecDto> visionResult =
                    anthropicClient.extractChartVisualData(bytes, mime, promptText);
            return IeltsChartUploadResponseDto.builder()
                    .imageUrl(imageUrl)
                    .visualDataSpec(visionResult.data())
                    .visionExtracted(true)
                    .visionNotice("Đã trích xuất số liệu biểu đồ tự động bằng AI Vision.")
                    .build();
        } catch (Exception e) {
            log.warn("Chart Vision extraction failed (image uploaded cleanly to {}): {}", imageUrl, e.getMessage());
            return IeltsChartUploadResponseDto.builder()
                    .imageUrl(imageUrl)
                    .visualDataSpec(null)
                    .visionExtracted(false)
                    .visionNotice("Ảnh đã được tải lên nhưng chưa trích xuất tự động được số liệu (" + e.getMessage() + ").")
                    .build();
        }
    }

    public IeltsPromptCoachingDto getOrGenerateCoaching(UUID promptId, @Nullable String requestedLang, User user) {
        User authUser = requireUser(user);
        String lang = resolveFeedbackLanguage(requestedLang, authUser.getId());

        Optional<IeltsPromptCoachingDto> cached = persistenceService.findCachedCoaching(promptId, authUser.getId(), lang);
        if (cached.isPresent()) {
            return cached.get();
        }

        Object lock = coachingLocks.computeIfAbsent(promptId + ":" + lang, k -> new Object());
        synchronized (lock) {
            Optional<IeltsPromptCoachingDto> doubleChecked =
                    persistenceService.findCachedCoaching(promptId, authUser.getId(), lang);
            if (doubleChecked.isPresent()) {
                return doubleChecked.get();
            }

            IeltsWritingPrompt prompt = persistenceService.loadVisiblePromptEntity(promptId, authUser.getId());
            IeltsVisualDataSpecDto visualSpec = persistenceService.parseVisualDataSpec(prompt.getVisualDataSpecJson());
            quotaService.assertAndRecordAuxiliaryCall(authUser);

            AiCallResult<IeltsPromptCoachingDto> aiResult = anthropicClient.generatePromptCoaching(prompt, visualSpec, lang);
            persistenceService.saveCoachingCache(promptId, lang, aiResult.data());
            return aiResult.data();
        }
    }

    public IeltsTestResponseDto startTest(IeltsStartTestRequest request, User user) {
        User authUser = requireUser(user);
        String lang = resolveFeedbackLanguage(request.getFeedbackLanguage(), authUser.getId());
        return persistenceService.createTestAndInitialSubmissions(request, authUser, lang);
    }

    public IeltsTestResponseDto getTest(UUID testId, User user) {
        return persistenceService.getTestDetail(testId, requireUser(user).getId());
    }

    public IeltsSubmissionDetailDto saveDraft(UUID submissionId, IeltsSaveDraftRequest request, User user) {
        return persistenceService.saveDraft(
                submissionId,
                requireUser(user).getId(),
                request.getEssayText(),
                request.getTimeSpentSeconds(),
                request.getTestElapsedSeconds());
    }

    public IeltsSubmissionDetailDto gradeSubmission(
            UUID submissionId,
            @Nullable IeltsGradeSubmissionRequest request,
            User user) {
        User authUser = requireUser(user);
        GradingPrepContext ctx = persistenceService.loadGradingContext(submissionId, authUser.getId());

        String essayText = (request != null && request.getEssayText() != null)
                ? request.getEssayText().trim()
                : StringUtils.defaultString(ctx.savedEssayText()).trim();
        Integer timeSpent = request != null ? request.getTimeSpentSeconds() : null;
        String requestedLang = request != null ? request.getFeedbackLanguage() : ctx.savedFeedbackLanguage();
        String feedbackLang = resolveFeedbackLanguage(requestedLang, authUser.getId());

        if (StringUtils.isBlank(essayText)) {
            throw new ParroTalkException(
                    "Vui lòng nhập bài viết trước khi nộp chấm điểm.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        String contentHash = quotaService.computeContentHash(ctx.prompt().getId(), essayText, feedbackLang);

        if (ctx.status() == IeltsSubmissionStatus.GRADED) {
            boolean unchangedText = StringUtils.equals(essayText, StringUtils.defaultString(ctx.savedEssayText()).trim());
            boolean unchangedHash = ctx.currentContentHash() == null
                    || StringUtils.equals(contentHash, ctx.currentContentHash());
            if (unchangedText && unchangedHash) {
                return persistenceService.getSubmissionDetail(submissionId, authUser.getId());
            }
            throw new ParroTalkException(
                    "Bài viết đã được chấm điểm. Hãy tạo bản viết lại (Revise) để chấm nội dung mới.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        // 1. Free SHA-256 deduplication cache hit (zero Anthropic token spend, zero quota consumption)
        Optional<IeltsWritingSubmission> dedupHit = persistenceService.findDedupGradedSubmission(
                authUser.getId(), ctx.prompt().getId(), contentHash);
        if (dedupHit.isPresent()) {
            log.info("Serving dedup cached IELTS grading for user {} prompt {} (hash={})",
                    authUser.getId(), ctx.prompt().getId(), contentHash.substring(0, 8));
            return persistenceService.applyCachedGrading(
                    submissionId,
                    authUser.getId(),
                    dedupHit.get().getId(),
                    essayText,
                    timeSpent,
                    feedbackLang,
                    contentHash);
        }

        // 2. Enforce daily credit quota & per-user in-flight lock
        quotaService.assertWithinDailyQuota(authUser);
        quotaService.acquireInFlightLock(authUser.getId());

        try {
            // 3. Embedded LanguageTool + Lexicon/Syntax/Cohesion NLP Pre-Analysis (outside DB tx)
            IeltsNlpDossierDto dossier = nlpPreAnalyzer.analyze(ctx.prompt(), essayText, ctx.visualSpec());

            // 4. Single-call Anthropic grading (outside DB tx)
            AiCallResult<RawIeltsGradingPayload> aiOutcome = anthropicClient.gradeEssay(
                    ctx.prompt(), essayText, ctx.visualSpec(), dossier, feedbackLang);

            // 5. Deterministic IELTS May 2023 Band-Cap & Calibration Engine
            IeltsGradingResultDto calibrated = calibrationEngine.calibrate(
                    ctx.prompt(), essayText, dossier, aiOutcome.data(), feedbackLang);

            // 6. Persist calibrated result and bill 1 daily quota unit
            return persistenceService.saveGradedSubmission(
                    submissionId,
                    authUser.getId(),
                    essayText,
                    timeSpent,
                    feedbackLang,
                    contentHash,
                    dossier,
                    calibrated,
                    aiOutcome.providerModel(),
                    true);
        } catch (ParroTalkException e) {
            persistenceService.markGradingFailed(submissionId, authUser.getId());
            throw e;
        } catch (Exception e) {
            log.error("IELTS grading failed for submission {} user {}: {}", submissionId, authUser.getId(), e.getMessage(), e);
            persistenceService.markGradingFailed(submissionId, authUser.getId());
            throw new ParroTalkException(
                    ErrorCode.IELTS_GRADING_FAILED.getMessage(),
                    ErrorCode.IELTS_GRADING_FAILED.name(),
                    ErrorCode.IELTS_GRADING_FAILED.getHttpStatus());
        } finally {
            quotaService.releaseInFlightLock(authUser.getId());
        }
    }

    public IeltsTestResponseDto completeFullTest(UUID testId, IeltsCompleteTestRequest request, User user) {
        User authUser = requireUser(user);
        IeltsTestResponseDto test = persistenceService.getTestDetail(testId, authUser.getId());
        if (test.getTestMode() != IeltsTestMode.FULL_TEST) {
            throw new ParroTalkException(
                    "Chỉ hỗ trợ nộp bài kết hợp cho chế độ Full Test (Task 1 + Task 2).",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        String feedbackLang = resolveFeedbackLanguage(request.getFeedbackLanguage(), authUser.getId());

        IeltsSubmissionDetailDto task1Sub = test.getSubmissions().stream()
                .filter(s -> s.getPrompt().getTaskType() == IeltsTaskType.TASK_1)
                .findFirst().orElse(null);
        IeltsSubmissionDetailDto task2Sub = test.getSubmissions().stream()
                .filter(s -> s.getPrompt().getTaskType() == IeltsTaskType.TASK_2)
                .findFirst().orElse(null);
        if (task1Sub == null || task2Sub == null) {
            throw new ParroTalkException(
                    "Full Test yêu cầu đầy đủ cả Task 1 và Task 2.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        String t1Text = (request.getTask1EssayText() != null
                ? request.getTask1EssayText()
                : StringUtils.defaultString(task1Sub.getEssayText())).trim();
        String t2Text = (request.getTask2EssayText() != null
                ? request.getTask2EssayText()
                : StringUtils.defaultString(task2Sub.getEssayText())).trim();

        if (StringUtils.isBlank(t1Text) || StringUtils.isBlank(t2Text)) {
            throw new ParroTalkException(
                    "Vui lòng hoàn thành nội dung cả Task 1 và Task 2 trước khi nộp Full Test.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        int billableNeeded = 0;
        for (int i = 0; i < 2; i++) {
            IeltsSubmissionDetailDto sub = i == 0 ? task1Sub : task2Sub;
            String resolvedText = i == 0 ? t1Text : t2Text;
            if (sub.getStatus() == IeltsSubmissionStatus.GRADED) {
                if (!StringUtils.equals(resolvedText, StringUtils.defaultString(sub.getEssayText()).trim())) {
                    throw new ParroTalkException(
                            "Bài viết đã được chấm điểm không thể chỉnh sửa trực tiếp. Hãy tạo bản viết lại (Revise).",
                            ErrorCode.VALIDATION_ERROR.name(),
                            HttpStatus.BAD_REQUEST);
                }
                continue;
            }
            String contentHash = quotaService.computeContentHash(sub.getPrompt().getId(), resolvedText, feedbackLang);
            if (persistenceService.findDedupGradedSubmission(authUser.getId(), sub.getPrompt().getId(), contentHash).isEmpty()) {
                billableNeeded++;
            }
        }

        if (billableNeeded > 0) {
            quotaService.assertWithinDailyQuota(authUser, billableNeeded);
        }

        if (task1Sub.getStatus() != IeltsSubmissionStatus.GRADED) {
            gradeSubmission(task1Sub.getId(), IeltsGradeSubmissionRequest.builder()
                    .essayText(t1Text)
                    .timeSpentSeconds(request.getTask1TimeSpentSeconds())
                    .feedbackLanguage(feedbackLang)
                    .build(), authUser);
        }
        if (task2Sub.getStatus() != IeltsSubmissionStatus.GRADED) {
            gradeSubmission(task2Sub.getId(), IeltsGradeSubmissionRequest.builder()
                    .essayText(t2Text)
                    .timeSpentSeconds(request.getTask2TimeSpentSeconds())
                    .feedbackLanguage(feedbackLang)
                    .build(), authUser);
        }

        return persistenceService.updateTestElapsedAndFinalize(testId, authUser.getId(), request.getTestElapsedSeconds());
    }

    public IeltsSubmissionDetailDto reviseSubmission(UUID submissionId, User user) {
        return persistenceService.createRevision(submissionId, requireUser(user));
    }

    public PageResponse<IeltsSubmissionSummaryDto> listSubmissions(
            User user,
            @Nullable IeltsModule module,
            @Nullable IeltsTaskType taskType,
            @Nullable IeltsSubmissionStatus status,
            int page,
            int size) {
        return persistenceService.listUserSubmissions(requireUser(user).getId(), module, taskType, status, page, size);
    }

    public IeltsSubmissionDetailDto getSubmissionDetail(UUID submissionId, User user) {
        return persistenceService.getSubmissionDetail(submissionId, requireUser(user).getId());
    }

    public IeltsAnalyticsDto getAnalytics(User user) {
        User authUser = requireUser(user);
        IeltsQuotaStatusDto quota = quotaService.getQuotaStatus(authUser);
        return persistenceService.getUserAnalytics(authUser.getId(), quota);
    }

    private String resolveFeedbackLanguage(@Nullable String requestedLang, UUID userId) {
        if (StringUtils.isNotBlank(requestedLang)) {
            return AnthropicIeltsClient.normalizeFeedbackLanguage(requestedLang);
        }
        return persistenceService.resolveUserUiLanguage(userId);
    }

    private void validateChartImage(@Nullable MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_CHART_IMAGE_BYTES) {
            throw new ParroTalkException(
                    ErrorCode.IELTS_INVALID_IMAGE.getMessage(),
                    ErrorCode.IELTS_INVALID_IMAGE.name(),
                    ErrorCode.IELTS_INVALID_IMAGE.getHttpStatus());
        }
        String mime = normalizeMime(file.getContentType());
        if (!ALLOWED_IMAGE_MIME.contains(mime)) {
            throw new ParroTalkException(
                    ErrorCode.IELTS_INVALID_IMAGE.getMessage(),
                    ErrorCode.IELTS_INVALID_IMAGE.name(),
                    ErrorCode.IELTS_INVALID_IMAGE.getHttpStatus());
        }
    }

    private String normalizeMime(@Nullable String contentType) {
        if (contentType == null) return "";
        String lower = contentType.trim().toLowerCase();
        return "image/jpg".equals(lower) ? "image/jpeg" : lower;
    }

    private User requireUser(@Nullable User user) {
        if (user == null || user.getId() == null) {
            throw new ParroTalkException(
                    ErrorCode.UNAUTHORIZED.getMessage(),
                    ErrorCode.UNAUTHORIZED.name(),
                    ErrorCode.UNAUTHORIZED.getHttpStatus());
        }
        return user;
    }
}
