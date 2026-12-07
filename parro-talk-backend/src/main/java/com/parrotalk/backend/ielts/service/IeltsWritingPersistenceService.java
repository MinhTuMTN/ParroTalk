package com.parrotalk.backend.ielts.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.ielts.IeltsCriterion;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.constant.ielts.IeltsTestMode;
import com.parrotalk.backend.constant.ielts.IeltsTestStatus;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.ielts.IeltsAnalyticsDto;
import com.parrotalk.backend.dto.ielts.IeltsAnalyticsDto.TrendPointDto;
import com.parrotalk.backend.dto.ielts.IeltsGradingResultDto;
import com.parrotalk.backend.dto.ielts.IeltsNlpDossierDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptCoachingDto;
import com.parrotalk.backend.dto.ielts.IeltsPromptCreateRequest;
import com.parrotalk.backend.dto.ielts.IeltsPromptDto;
import com.parrotalk.backend.dto.ielts.IeltsQuotaStatusDto;
import com.parrotalk.backend.dto.ielts.IeltsStartTestRequest;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionDetailDto;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionDetailDto.BandDeltaDto;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionDetailDto.RevisionNodeDto;
import com.parrotalk.backend.dto.ielts.IeltsSubmissionSummaryDto;
import com.parrotalk.backend.dto.ielts.IeltsTestResponseDto;
import com.parrotalk.backend.dto.ielts.IeltsVisualDataSpecDto;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.entity.IeltsWritingSubmission;
import com.parrotalk.backend.entity.IeltsWritingTest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.UserSettings;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.IeltsWritingPromptRepository;
import com.parrotalk.backend.repository.IeltsWritingSubmissionRepository;
import com.parrotalk.backend.repository.IeltsWritingTestRepository;
import com.parrotalk.backend.repository.UserSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Isolates all transactional database reads and writes for IELTS Writing aggregates
 * from LanguageTool and Anthropic HTTP calls.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class IeltsWritingPersistenceService {

    private static final int MAX_PAGE_SIZE = 50;

    private final IeltsWritingPromptRepository promptRepository;
    private final IeltsWritingTestRepository testRepository;
    private final IeltsWritingSubmissionRepository submissionRepository;
    private final UserSettingsRepository userSettingsRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<IeltsPromptDto> listVisiblePrompts(
            UUID userId,
            @Nullable IeltsPromptSource source,
            @Nullable IeltsModule module,
            @Nullable IeltsTaskType taskType,
            @Nullable IeltsQuestionType questionType,
            @Nullable String search,
            int page,
            int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        String pattern = buildLikePattern(search);
        Page<IeltsWritingPrompt> result = promptRepository.findVisiblePrompts(
                userId, source, module, taskType, questionType, pattern, pageable);
        return PageResponse.<IeltsPromptDto>builder()
                .content(result.getContent().stream().map(this::toPromptDto).toList())
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();
    }

    @Transactional(readOnly = true)
    public IeltsPromptDto getVisiblePromptDto(UUID promptId, UUID userId) {
        IeltsWritingPrompt prompt = loadVisiblePromptEntity(promptId, userId);
        return toPromptDto(prompt);
    }

    @Transactional(readOnly = true)
    public IeltsWritingPrompt loadVisiblePromptEntity(UUID promptId, UUID userId) {
        IeltsWritingPrompt prompt = promptRepository.findById(promptId)
                .orElseThrow(() -> new ParroTalkException(
                        ErrorCode.IELTS_PROMPT_NOT_FOUND.getMessage(),
                        ErrorCode.IELTS_PROMPT_NOT_FOUND.name(),
                        ErrorCode.IELTS_PROMPT_NOT_FOUND.getHttpStatus()));
        boolean isOwner = prompt.getCreatedByUser() != null && prompt.getCreatedByUser().getId().equals(userId);
        boolean isPublicCurated = prompt.getSource() == IeltsPromptSource.CURATED && Boolean.TRUE.equals(prompt.getIsPublished());
        if (!isPublicCurated && !isOwner) {
            throw new ParroTalkException(
                    ErrorCode.IELTS_PROMPT_NOT_FOUND.getMessage(),
                    ErrorCode.IELTS_PROMPT_NOT_FOUND.name(),
                    ErrorCode.IELTS_PROMPT_NOT_FOUND.getHttpStatus());
        }
        return prompt;
    }

    @Transactional
    public IeltsPromptDto createCustomPrompt(IeltsPromptCreateRequest request, User user) {
        validatePromptTypeCombination(request.getModule(), request.getTaskType(), request.getQuestionType());
        IeltsWritingPrompt prompt = IeltsWritingPrompt.builder()
                .slug(null)
                .module(request.getModule())
                .taskType(request.getTaskType())
                .questionType(request.getQuestionType())
                .title(request.getTitle().trim())
                .topic(StringUtils.defaultIfBlank(request.getTopic(), "Custom Topic").trim())
                .promptText(request.getPromptText().trim())
                .bulletPointsJson(writeJsonNullable(request.getBulletPoints()))
                .expectedTone(StringUtils.trimToNull(request.getExpectedTone()))
                .imageUrl(StringUtils.trimToNull(request.getImageUrl()))
                .chartConfigJson(StringUtils.trimToNull(request.getChartConfigJson()))
                .visualDataSpecJson(writeJsonNullable(request.getVisualDataSpec()))
                .minWords(request.getTaskType().getMinWords())
                .recommendedMinutes(request.getTaskType().getRecommendedMinutes())
                .source(IeltsPromptSource.USER_CUSTOM)
                .createdByUser(user)
                .isPublished(Boolean.FALSE)
                .difficultyBand(StringUtils.trimToNull(request.getDifficultyBand()))
                .build();
        return toPromptDto(promptRepository.save(prompt));
    }

    @Transactional(readOnly = true)
    public Optional<IeltsPromptCoachingDto> findCachedCoaching(UUID promptId, UUID userId, String feedbackLanguage) {
        IeltsWritingPrompt prompt = loadVisiblePromptEntity(promptId, userId);
        if (StringUtils.isBlank(prompt.getCoachingCacheJson())) {
            return Optional.empty();
        }
        try {
            Map<String, IeltsPromptCoachingDto> byLang = objectMapper.readValue(
                    prompt.getCoachingCacheJson(), new TypeReference<>() {});
            IeltsPromptCoachingDto hit = byLang.get(feedbackLanguage);
            return Optional.ofNullable(hit);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    @Transactional
    public void saveCoachingCache(UUID promptId, String feedbackLanguage, IeltsPromptCoachingDto coaching) {
        promptRepository.findById(promptId).ifPresent(prompt -> {
            Map<String, IeltsPromptCoachingDto> byLang = new LinkedHashMap<>();
            if (StringUtils.isNotBlank(prompt.getCoachingCacheJson())) {
                try {
                    byLang = objectMapper.readValue(prompt.getCoachingCacheJson(), new TypeReference<>() {});
                } catch (Exception ignored) {
                }
            }
            byLang.put(feedbackLanguage, coaching);
            prompt.setCoachingCacheJson(writeJsonNullable(byLang));
            promptRepository.save(prompt);
        });
    }

    @Transactional
    public IeltsTestResponseDto createTestAndInitialSubmissions(IeltsStartTestRequest request, User user, String feedbackLanguage) {
        if (request.getTestMode() == IeltsTestMode.SINGLE_TASK) {
            UUID targetPromptId = request.getPromptId() != null
                    ? request.getPromptId()
                    : (request.getTask1PromptId() != null ? request.getTask1PromptId() : request.getTask2PromptId());
            if (targetPromptId == null) {
                throw new ParroTalkException(
                        "Vui lòng chọn đề bài IELTS Writing.",
                        ErrorCode.VALIDATION_ERROR.name(),
                        HttpStatus.BAD_REQUEST);
            }
            IeltsWritingPrompt prompt = loadVisiblePromptEntity(targetPromptId, user.getId());
            Integer timeLimit = request.getPracticeMode() == IeltsPracticeMode.STRICT_EXAM
                    ? prompt.getRecommendedMinutes() * 60
                    : null;

            IeltsWritingTest test = testRepository.save(IeltsWritingTest.builder()
                    .user(user)
                    .module(prompt.getModule())
                    .testMode(IeltsTestMode.SINGLE_TASK)
                    .practiceMode(request.getPracticeMode())
                    .status(IeltsTestStatus.IN_PROGRESS)
                    .timeLimitSeconds(timeLimit)
                    .build());

            IeltsWritingSubmission sub = submissionRepository.save(IeltsWritingSubmission.builder()
                    .user(user)
                    .test(test)
                    .prompt(prompt)
                    .revisionNumber(1)
                    .practiceMode(request.getPracticeMode())
                    .feedbackLanguage(feedbackLanguage)
                    .essayText("")
                    .status(IeltsSubmissionStatus.DRAFT)
                    .build());

            return toTestResponseDto(test, List.of(sub));
        }

        // FULL_TEST (60 minutes -> Task 1 + Task 2)
        IeltsWritingPrompt task1Prompt = resolvePromptOrDefault(
                request.getTask1PromptId(), user.getId(), request.getModule(), IeltsTaskType.TASK_1);
        IeltsWritingPrompt task2Prompt = resolvePromptOrDefault(
                request.getTask2PromptId(), user.getId(), request.getModule(), IeltsTaskType.TASK_2);

        if (task1Prompt.getTaskType() != IeltsTaskType.TASK_1 || task2Prompt.getTaskType() != IeltsTaskType.TASK_2) {
            throw new ParroTalkException(
                    "Full Test yêu cầu 1 đề Task 1 và 1 đề Task 2.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        IeltsWritingTest test = testRepository.save(IeltsWritingTest.builder()
                .user(user)
                .module(request.getModule())
                .testMode(IeltsTestMode.FULL_TEST)
                .practiceMode(request.getPracticeMode())
                .status(IeltsTestStatus.IN_PROGRESS)
                .timeLimitSeconds(request.getPracticeMode() == IeltsPracticeMode.STRICT_EXAM ? 3600 : null)
                .build());

        IeltsWritingSubmission sub1 = submissionRepository.save(IeltsWritingSubmission.builder()
                .user(user)
                .test(test)
                .prompt(task1Prompt)
                .revisionNumber(1)
                .practiceMode(request.getPracticeMode())
                .feedbackLanguage(feedbackLanguage)
                .essayText("")
                .status(IeltsSubmissionStatus.DRAFT)
                .build());

        IeltsWritingSubmission sub2 = submissionRepository.save(IeltsWritingSubmission.builder()
                .user(user)
                .test(test)
                .prompt(task2Prompt)
                .revisionNumber(1)
                .practiceMode(request.getPracticeMode())
                .feedbackLanguage(feedbackLanguage)
                .essayText("")
                .status(IeltsSubmissionStatus.DRAFT)
                .build());

        return toTestResponseDto(test, List.of(sub1, sub2));
    }

    @Transactional(readOnly = true)
    public IeltsTestResponseDto getTestDetail(UUID testId, UUID userId) {
        IeltsWritingTest test = testRepository.findByIdAndUserId(testId, userId)
                .orElseThrow(() -> new ParroTalkException(
                        ErrorCode.IELTS_TEST_NOT_FOUND.getMessage(),
                        ErrorCode.IELTS_TEST_NOT_FOUND.name(),
                        ErrorCode.IELTS_TEST_NOT_FOUND.getHttpStatus()));
        List<IeltsWritingSubmission> subs = submissionRepository.findByTestIdOrderByCreatedAtAsc(testId);
        return toTestResponseDto(test, subs);
    }

    @Transactional
    public IeltsSubmissionDetailDto saveDraft(
            UUID submissionId,
            UUID userId,
            String essayText,
            Integer timeSpentSeconds,
            Integer testElapsedSeconds) {
        IeltsWritingSubmission sub = loadOwnedSubmission(submissionId, userId);
        if (sub.getStatus() == IeltsSubmissionStatus.GRADED) {
            throw new ParroTalkException(
                    "Bài viết đã được chấm điểm. Hãy tạo bản viết lại (Revise) để chỉnh sửa.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        String safeText = essayText == null ? "" : essayText;
        sub.setEssayText(safeText);
        sub.setWordCount(countBasicWords(safeText));
        if (timeSpentSeconds != null && timeSpentSeconds >= 0) {
            sub.setTimeSpentSeconds(timeSpentSeconds);
        }
        submissionRepository.save(sub);

        if (sub.getTest() != null && testElapsedSeconds != null && testElapsedSeconds >= 0) {
            sub.getTest().setElapsedSeconds(testElapsedSeconds);
            testRepository.save(sub.getTest());
        }
        return toSubmissionDetailDto(sub, List.of(sub), null);
    }

    @Transactional(readOnly = true)
    public GradingPrepContext loadGradingContext(UUID submissionId, UUID userId) {
        IeltsWritingSubmission sub = loadOwnedSubmission(submissionId, userId);
        IeltsWritingPrompt prompt = sub.getPrompt();
        IeltsVisualDataSpecDto visualSpec = parseVisualDataSpec(prompt.getVisualDataSpecJson());
        return new GradingPrepContext(
                sub.getId(),
                sub.getTest() != null ? sub.getTest().getId() : null,
                prompt,
                sub.getEssayText(),
                visualSpec,
                sub.getFeedbackLanguage(),
                sub.getStatus(),
                sub.getContentHash());
    }

    @Transactional(readOnly = true)
    public Optional<IeltsWritingSubmission> findDedupGradedSubmission(
            UUID userId,
            UUID promptId,
            String contentHash) {
        return submissionRepository.findFirstByUserIdAndPromptIdAndContentHashAndStatusOrderByGradedAtDesc(
                userId, promptId, contentHash, IeltsSubmissionStatus.GRADED);
    }

    @Transactional
    public IeltsSubmissionDetailDto applyCachedGrading(
            UUID targetSubmissionId,
            UUID userId,
            UUID cachedSourceId,
            String essayText,
            Integer timeSpentSeconds,
            String feedbackLanguage,
            String contentHash) {
        IeltsWritingSubmission target = loadOwnedSubmission(targetSubmissionId, userId);
        IeltsWritingSubmission cached = loadOwnedSubmission(cachedSourceId, userId);

        target.setEssayText(essayText);
        target.setContentHash(contentHash);
        target.setFeedbackLanguage(feedbackLanguage);
        if (timeSpentSeconds != null && timeSpentSeconds >= 0) {
            target.setTimeSpentSeconds(timeSpentSeconds);
        }
        target.setWordCount(cached.getWordCount());
        target.setNetWordCount(cached.getNetWordCount());
        target.setTaTrBand(cached.getTaTrBand());
        target.setCcBand(cached.getCcBand());
        target.setLrBand(cached.getLrBand());
        target.setGraBand(cached.getGraBand());
        target.setOverallBand(cached.getOverallBand());
        target.setNlpMetricsJson(cached.getNlpMetricsJson());
        target.setGradingResultJson(cached.getGradingResultJson());
        target.setModelUsed(cached.getModelUsed());
        target.setStatus(IeltsSubmissionStatus.GRADED);
        if (!Boolean.TRUE.equals(target.getBilledToQuota())) {
            target.setBilledToQuota(Boolean.FALSE);
        }
        target.setGradedAt(LocalDateTime.now(clock));
        IeltsWritingSubmission saved = submissionRepository.save(target);

        refreshParentTestScoresIfApplicable(saved.getTest());
        return buildSubmissionDetailWithRevisions(saved);
    }

    @Transactional
    public IeltsSubmissionDetailDto saveGradedSubmission(
            UUID submissionId,
            UUID userId,
            String essayText,
            Integer timeSpentSeconds,
            String feedbackLanguage,
            String contentHash,
            IeltsNlpDossierDto dossier,
            IeltsGradingResultDto result,
            String modelUsed,
            boolean billedToQuota) {
        IeltsWritingSubmission sub = loadOwnedSubmission(submissionId, userId);
        sub.setEssayText(essayText);
        sub.setContentHash(contentHash);
        sub.setFeedbackLanguage(feedbackLanguage);
        if (timeSpentSeconds != null && timeSpentSeconds >= 0) {
            sub.setTimeSpentSeconds(timeSpentSeconds);
        }
        sub.setWordCount(dossier.getRawWordCount());
        sub.setNetWordCount(dossier.getNetWordCount());
        sub.setTaTrBand(result.getTaTrBand());
        sub.setCcBand(result.getCcBand());
        sub.setLrBand(result.getLrBand());
        sub.setGraBand(result.getGraBand());
        sub.setOverallBand(result.getOverallBand());
        sub.setNlpMetricsJson(writeJsonNullable(dossier));
        sub.setGradingResultJson(writeJsonNullable(result));
        sub.setModelUsed(modelUsed);
        sub.setStatus(IeltsSubmissionStatus.GRADED);
        sub.setBilledToQuota(billedToQuota);
        sub.setGradedAt(LocalDateTime.now(clock));
        IeltsWritingSubmission saved = submissionRepository.save(sub);

        refreshParentTestScoresIfApplicable(saved.getTest());
        return buildSubmissionDetailWithRevisions(saved);
    }

    @Transactional
    public void markGradingFailed(UUID submissionId, UUID userId) {
        submissionRepository.findByIdAndUserId(submissionId, userId).ifPresent(sub -> {
            if (sub.getStatus() != IeltsSubmissionStatus.GRADED) {
                sub.setStatus(IeltsSubmissionStatus.FAILED);
                submissionRepository.save(sub);
            }
        });
    }

    @Transactional
    public IeltsTestResponseDto updateTestElapsedAndFinalize(UUID testId, UUID userId, Integer elapsedSeconds) {
        IeltsWritingTest test = testRepository.findByIdAndUserId(testId, userId)
                .orElseThrow(() -> new ParroTalkException(
                        ErrorCode.IELTS_TEST_NOT_FOUND.getMessage(),
                        ErrorCode.IELTS_TEST_NOT_FOUND.name(),
                        ErrorCode.IELTS_TEST_NOT_FOUND.getHttpStatus()));
        if (elapsedSeconds != null && elapsedSeconds >= 0) {
            test.setElapsedSeconds(elapsedSeconds);
        }
        refreshParentTestScoresIfApplicable(test);
        List<IeltsWritingSubmission> subs = submissionRepository.findByTestIdOrderByCreatedAtAsc(testId);
        return toTestResponseDto(test, subs);
    }

    @Transactional
    public IeltsSubmissionDetailDto createRevision(UUID parentSubmissionId, User user) {
        IeltsWritingSubmission parent = loadOwnedSubmission(parentSubmissionId, user.getId());
        List<IeltsWritingSubmission> siblings = submissionRepository.findByUserIdAndPromptIdOrderByCreatedAtAsc(
                user.getId(), parent.getPrompt().getId());
        int maxRevInChain = Math.max(parent.getRevisionNumber(),
                siblings.stream()
                        .filter(s -> isSameChain(parent, s, siblings))
                        .mapToInt(IeltsWritingSubmission::getRevisionNumber)
                        .max()
                        .orElse(parent.getRevisionNumber()));

        IeltsWritingSubmission revision = submissionRepository.save(IeltsWritingSubmission.builder()
                .user(user)
                .test(null)
                .prompt(parent.getPrompt())
                .parentSubmissionId(parent.getId())
                .revisionNumber(maxRevInChain + 1)
                .practiceMode(IeltsPracticeMode.PRACTICE)
                .feedbackLanguage(parent.getFeedbackLanguage())
                .essayText(parent.getEssayText())
                .wordCount(parent.getWordCount())
                .status(IeltsSubmissionStatus.DRAFT)
                .build());
        return buildSubmissionDetailWithRevisions(revision);
    }

    @Transactional(readOnly = true)
    public PageResponse<IeltsSubmissionSummaryDto> listUserSubmissions(
            UUID userId,
            @Nullable IeltsModule module,
            @Nullable IeltsTaskType taskType,
            @Nullable IeltsSubmissionStatus status,
            int page,
            int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE));
        Page<IeltsWritingSubmission> result = submissionRepository.findUserSubmissions(
                userId, module, taskType, status, pageable);
        return PageResponse.<IeltsSubmissionSummaryDto>builder()
                .content(result.getContent().stream().map(this::toSubmissionSummaryDto).toList())
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();
    }

    @Transactional(readOnly = true)
    public IeltsSubmissionDetailDto getSubmissionDetail(UUID submissionId, UUID userId) {
        IeltsWritingSubmission sub = loadOwnedSubmission(submissionId, userId);
        return buildSubmissionDetailWithRevisions(sub);
    }

    @Transactional(readOnly = true)
    public IeltsAnalyticsDto getUserAnalytics(UUID userId, IeltsQuotaStatusDto quota) {
        List<IeltsWritingSubmission> graded = submissionRepository.findByUserIdAndStatusOrderByGradedAtAsc(
                userId, IeltsSubmissionStatus.GRADED);

        if (graded.isEmpty()) {
            return IeltsAnalyticsDto.builder()
                    .totalGradedSubmissions(0)
                    .quota(quota)
                    .trend(List.of())
                    .build();
        }

        double sumOverall = 0.0;
        double bestOverall = 0.0;
        double sumTa = 0.0;
        double sumCc = 0.0;
        double sumLr = 0.0;
        double sumGra = 0.0;
        int count = 0;

        List<TrendPointDto> trend = new ArrayList<>(graded.size());
        for (IeltsWritingSubmission s : graded) {
            if (s.getOverallBand() == null || s.getTaTrBand() == null) {
                continue;
            }
            count++;
            sumOverall += s.getOverallBand();
            bestOverall = Math.max(bestOverall, s.getOverallBand());
            sumTa += s.getTaTrBand();
            sumCc += s.getCcBand();
            sumLr += s.getLrBand();
            sumGra += s.getGraBand();

            trend.add(TrendPointDto.builder()
                    .submissionId(s.getId())
                    .promptTitle(s.getPrompt().getTitle())
                    .taskType(s.getPrompt().getTaskType())
                    .overallBand(s.getOverallBand())
                    .taTrBand(s.getTaTrBand())
                    .ccBand(s.getCcBand())
                    .lrBand(s.getLrBand())
                    .graBand(s.getGraBand())
                    .gradedAt(s.getGradedAt())
                    .build());
        }

        if (count == 0) {
            return IeltsAnalyticsDto.builder().totalGradedSubmissions(0).quota(quota).trend(List.of()).build();
        }

        double avgTa = round2(sumTa / count);
        double avgCc = round2(sumCc / count);
        double avgLr = round2(sumLr / count);
        double avgGra = round2(sumGra / count);

        IeltsCriterion weakest = IeltsCriterion.TA_TR;
        double minVal = avgTa;
        if (avgCc < minVal) { minVal = avgCc; weakest = IeltsCriterion.CC; }
        if (avgLr < minVal) { minVal = avgLr; weakest = IeltsCriterion.LR; }
        if (avgGra < minVal) { weakest = IeltsCriterion.GRA; }

        return IeltsAnalyticsDto.builder()
                .totalGradedSubmissions(count)
                .averageOverallBand(round2(sumOverall / count))
                .bestOverallBand(bestOverall)
                .averageTaTrBand(avgTa)
                .averageCcBand(avgCc)
                .averageLrBand(avgLr)
                .averageGraBand(avgGra)
                .weakestCriterion(weakest)
                .quota(quota)
                .trend(trend)
                .build();
    }

    @Transactional(readOnly = true)
    public String resolveUserUiLanguage(UUID userId) {
        if (userId == null) return "vi";
        return userSettingsRepository.findByUserId(userId)
                .map(UserSettings::getUiLanguage)
                .map(lang -> lang != null && lang.toLowerCase(Locale.ROOT).startsWith("en") ? "en" : "vi")
                .orElse("vi");
    }

    private void refreshParentTestScoresIfApplicable(@Nullable IeltsWritingTest test) {
        if (test == null) {
            return;
        }
        List<IeltsWritingSubmission> subs = submissionRepository.findByTestIdOrderByCreatedAtAsc(test.getId());
        if (test.getTestMode() == IeltsTestMode.SINGLE_TASK) {
            subs.stream()
                    .filter(s -> s.getStatus() == IeltsSubmissionStatus.GRADED && s.getOverallBand() != null)
                    .findFirst()
                    .ifPresent(s -> {
                        if (s.getPrompt().getTaskType() == IeltsTaskType.TASK_1) {
                            test.setTask1Band(s.getOverallBand());
                        } else {
                            test.setTask2Band(s.getOverallBand());
                        }
                        test.setOverallWritingBand(s.getOverallBand());
                        test.setStatus(IeltsTestStatus.GRADED);
                        test.setCompletedAt(LocalDateTime.now(clock));
                        testRepository.save(test);
                    });
            return;
        }

        IeltsWritingSubmission t1Sub = subs.stream()
                .filter(s -> s.getPrompt().getTaskType() == IeltsTaskType.TASK_1
                        && s.getStatus() == IeltsSubmissionStatus.GRADED
                        && s.getOverallBand() != null)
                .findFirst().orElse(null);
        IeltsWritingSubmission t2Sub = subs.stream()
                .filter(s -> s.getPrompt().getTaskType() == IeltsTaskType.TASK_2
                        && s.getStatus() == IeltsSubmissionStatus.GRADED
                        && s.getOverallBand() != null)
                .findFirst().orElse(null);

        Double t1Band = t1Sub != null ? t1Sub.getOverallBand() : null;
        Double t2Band = t2Sub != null ? t2Sub.getOverallBand() : null;

        test.setTask1Band(t1Band);
        test.setTask2Band(t2Band);
        if (t1Sub != null && t2Sub != null) {
            double overallWritingBand;
            if (t1Sub.getTaTrBand() != null && t1Sub.getCcBand() != null
                    && t1Sub.getLrBand() != null && t1Sub.getGraBand() != null
                    && t2Sub.getTaTrBand() != null && t2Sub.getCcBand() != null
                    && t2Sub.getLrBand() != null && t2Sub.getGraBand() != null) {
                overallWritingBand = IeltsBandCalibrationEngine.calculateFullTestBandFromCriteria(
                        t1Sub.getTaTrBand(), t1Sub.getCcBand(), t1Sub.getLrBand(), t1Sub.getGraBand(),
                        t2Sub.getTaTrBand(), t2Sub.getCcBand(), t2Sub.getLrBand(), t2Sub.getGraBand());
            } else {
                overallWritingBand = IeltsBandCalibrationEngine.calculateFullTestBand(t1Band, t2Band);
            }
            test.setOverallWritingBand(overallWritingBand);
            test.setStatus(IeltsTestStatus.GRADED);
            if (test.getCompletedAt() == null) {
                test.setCompletedAt(LocalDateTime.now(clock));
            }
        }
        testRepository.save(test);
    }

    private IeltsWritingPrompt resolvePromptOrDefault(
            @Nullable UUID requestedId,
            UUID userId,
            IeltsModule module,
            IeltsTaskType taskType) {
        if (requestedId != null) {
            return loadVisiblePromptEntity(requestedId, userId);
        }
        Page<IeltsWritingPrompt> candidates = promptRepository.findVisiblePrompts(
                userId, IeltsPromptSource.CURATED, module, taskType, null, "", PageRequest.of(0, 10));
        if (!candidates.isEmpty()) {
            return candidates.getContent().get(0);
        }
        if (taskType == IeltsTaskType.TASK_2) {
            Page<IeltsWritingPrompt> anyTask2 = promptRepository.findVisiblePrompts(
                    userId, IeltsPromptSource.CURATED, null, IeltsTaskType.TASK_2, null, "", PageRequest.of(0, 10));
            if (!anyTask2.isEmpty()) {
                return anyTask2.getContent().get(0);
            }
        }
        throw new ParroTalkException(
                ErrorCode.IELTS_PROMPT_NOT_FOUND.getMessage(),
                ErrorCode.IELTS_PROMPT_NOT_FOUND.name(),
                ErrorCode.IELTS_PROMPT_NOT_FOUND.getHttpStatus());
    }

    private IeltsWritingSubmission loadOwnedSubmission(UUID submissionId, UUID userId) {
        return submissionRepository.findByIdAndUserId(submissionId, userId)
                .orElseThrow(() -> new ParroTalkException(
                        ErrorCode.IELTS_SUBMISSION_NOT_FOUND.getMessage(),
                        ErrorCode.IELTS_SUBMISSION_NOT_FOUND.name(),
                        ErrorCode.IELTS_SUBMISSION_NOT_FOUND.getHttpStatus()));
    }

    private IeltsSubmissionDetailDto buildSubmissionDetailWithRevisions(IeltsWritingSubmission sub) {
        List<IeltsWritingSubmission> allForPrompt = submissionRepository.findByUserIdAndPromptIdOrderByCreatedAtAsc(
                sub.getUser().getId(), sub.getPrompt().getId());
        List<IeltsWritingSubmission> chain = allForPrompt.stream()
                .filter(candidate -> isSameChain(sub, candidate, allForPrompt))
                .sorted(Comparator.comparingInt(IeltsWritingSubmission::getRevisionNumber))
                .toList();
        if (chain.isEmpty()) {
            chain = List.of(sub);
        }

        BandDeltaDto delta = null;
        if (sub.getParentSubmissionId() != null && sub.getStatus() == IeltsSubmissionStatus.GRADED && sub.getOverallBand() != null) {
            IeltsWritingSubmission parent = allForPrompt.stream()
                    .filter(p -> p.getId().equals(sub.getParentSubmissionId()))
                    .findFirst().orElse(null);
            if (parent != null && parent.getStatus() == IeltsSubmissionStatus.GRADED && parent.getOverallBand() != null) {
                delta = BandDeltaDto.builder()
                        .overallDelta(round1(sub.getOverallBand() - parent.getOverallBand()))
                        .taTrDelta(sub.getTaTrBand() - parent.getTaTrBand())
                        .ccDelta(sub.getCcBand() - parent.getCcBand())
                        .lrDelta(sub.getLrBand() - parent.getLrBand())
                        .graDelta(sub.getGraBand() - parent.getGraBand())
                        .build();
            }
        }
        return toSubmissionDetailDto(sub, chain, delta);
    }

    private boolean isSameChain(IeltsWritingSubmission a, IeltsWritingSubmission b, List<IeltsWritingSubmission> pool) {
        return findRootId(a, pool).equals(findRootId(b, pool));
    }

    private UUID findRootId(IeltsWritingSubmission node, List<IeltsWritingSubmission> pool) {
        Map<UUID, IeltsWritingSubmission> byId = new HashMap<>(pool.size());
        for (IeltsWritingSubmission s : pool) {
            byId.put(s.getId(), s);
        }
        UUID currentId = node.getId();
        Set<UUID> visited = new HashSet<>();
        while (currentId != null && visited.add(currentId)) {
            IeltsWritingSubmission cur = byId.get(currentId);
            if (cur == null || cur.getParentSubmissionId() == null) {
                return currentId;
            }
            currentId = cur.getParentSubmissionId();
        }
        return node.getId();
    }

    public IeltsPromptDto toPromptDto(IeltsWritingPrompt prompt) {
        return IeltsPromptDto.builder()
                .id(prompt.getId())
                .slug(prompt.getSlug())
                .module(prompt.getModule())
                .taskType(prompt.getTaskType())
                .questionType(prompt.getQuestionType())
                .title(prompt.getTitle())
                .topic(prompt.getTopic())
                .promptText(prompt.getPromptText())
                .bulletPoints(parseStringList(prompt.getBulletPointsJson()))
                .expectedTone(prompt.getExpectedTone())
                .imageUrl(prompt.getImageUrl())
                .chartConfig(parseJsonNode(prompt.getChartConfigJson()))
                .visualDataSpec(parseVisualDataSpec(prompt.getVisualDataSpecJson()))
                .minWords(prompt.getMinWords() != null ? prompt.getMinWords() : prompt.getTaskType().getMinWords())
                .recommendedMinutes(prompt.getRecommendedMinutes() != null ? prompt.getRecommendedMinutes() : prompt.getTaskType().getRecommendedMinutes())
                .source(prompt.getSource())
                .published(Boolean.TRUE.equals(prompt.getIsPublished()))
                .difficultyBand(prompt.getDifficultyBand())
                .hasCoachingCache(StringUtils.isNotBlank(prompt.getCoachingCacheJson()))
                .createdAt(prompt.getCreatedAt())
                .build();
    }

    private IeltsTestResponseDto toTestResponseDto(IeltsWritingTest test, List<IeltsWritingSubmission> subs) {
        List<IeltsSubmissionDetailDto> subDtos = subs.stream()
                .map(this::buildSubmissionDetailWithRevisions)
                .toList();
        return IeltsTestResponseDto.builder()
                .id(test.getId())
                .module(test.getModule())
                .testMode(test.getTestMode())
                .practiceMode(test.getPracticeMode())
                .status(test.getStatus())
                .timeLimitSeconds(test.getTimeLimitSeconds())
                .elapsedSeconds(test.getElapsedSeconds() != null ? test.getElapsedSeconds() : 0)
                .task1Band(test.getTask1Band())
                .task2Band(test.getTask2Band())
                .overallWritingBand(test.getOverallWritingBand())
                .completedAt(test.getCompletedAt())
                .createdAt(test.getCreatedAt())
                .submissions(subDtos)
                .build();
    }

    private IeltsSubmissionSummaryDto toSubmissionSummaryDto(IeltsWritingSubmission s) {
        return IeltsSubmissionSummaryDto.builder()
                .id(s.getId())
                .testId(s.getTest() != null ? s.getTest().getId() : null)
                .promptId(s.getPrompt().getId())
                .promptTitle(s.getPrompt().getTitle())
                .module(s.getPrompt().getModule())
                .taskType(s.getPrompt().getTaskType())
                .questionType(s.getPrompt().getQuestionType())
                .practiceMode(s.getPracticeMode())
                .status(s.getStatus())
                .revisionNumber(s.getRevisionNumber() != null ? s.getRevisionNumber() : 1)
                .parentSubmissionId(s.getParentSubmissionId())
                .wordCount(s.getWordCount() != null ? s.getWordCount() : 0)
                .netWordCount(s.getNetWordCount() != null ? s.getNetWordCount() : 0)
                .taTrBand(s.getTaTrBand())
                .ccBand(s.getCcBand())
                .lrBand(s.getLrBand())
                .graBand(s.getGraBand())
                .overallBand(s.getOverallBand())
                .modelUsed(s.getModelUsed())
                .gradedAt(s.getGradedAt())
                .createdAt(s.getCreatedAt())
                .build();
    }

    private IeltsSubmissionDetailDto toSubmissionDetailDto(
            IeltsWritingSubmission s,
            List<IeltsWritingSubmission> chain,
            @Nullable BandDeltaDto delta) {
        List<RevisionNodeDto> revNodes = chain.stream()
                .map(c -> RevisionNodeDto.builder()
                        .id(c.getId())
                        .revisionNumber(c.getRevisionNumber() != null ? c.getRevisionNumber() : 1)
                        .status(c.getStatus())
                        .overallBand(c.getOverallBand())
                        .taTrBand(c.getTaTrBand())
                        .ccBand(c.getCcBand())
                        .lrBand(c.getLrBand())
                        .graBand(c.getGraBand())
                        .gradedAt(c.getGradedAt())
                        .createdAt(c.getCreatedAt())
                        .build())
                .toList();

        return IeltsSubmissionDetailDto.builder()
                .id(s.getId())
                .testId(s.getTest() != null ? s.getTest().getId() : null)
                .prompt(toPromptDto(s.getPrompt()))
                .parentSubmissionId(s.getParentSubmissionId())
                .revisionNumber(s.getRevisionNumber() != null ? s.getRevisionNumber() : 1)
                .practiceMode(s.getPracticeMode())
                .feedbackLanguage(s.getFeedbackLanguage())
                .essayText(s.getEssayText())
                .status(s.getStatus())
                .wordCount(s.getWordCount() != null ? s.getWordCount() : 0)
                .netWordCount(s.getNetWordCount() != null ? s.getNetWordCount() : 0)
                .timeSpentSeconds(s.getTimeSpentSeconds() != null ? s.getTimeSpentSeconds() : 0)
                .taTrBand(s.getTaTrBand())
                .ccBand(s.getCcBand())
                .lrBand(s.getLrBand())
                .graBand(s.getGraBand())
                .overallBand(s.getOverallBand())
                .nlpDossier(parseNlpDossier(s.getNlpMetricsJson()))
                .gradingResult(parseGradingResult(s.getGradingResultJson()))
                .modelUsed(s.getModelUsed())
                .billedToQuota(Boolean.TRUE.equals(s.getBilledToQuota()))
                .gradedAt(s.getGradedAt())
                .createdAt(s.getCreatedAt())
                .updatedAt(s.getUpdatedAt())
                .revisions(revNodes)
                .bandDeltaVsParent(delta)
                .build();
    }

    public static void validatePromptTypeCombination(IeltsModule module, IeltsTaskType taskType, IeltsQuestionType questionType) {
        if (module == null || taskType == null || questionType == null) {
            throw new ParroTalkException("Thiếu module, taskType hoặc questionType.", ErrorCode.VALIDATION_ERROR.name(), HttpStatus.BAD_REQUEST);
        }
        if (!questionType.isValidFor(module, taskType)) {
            throw new ParroTalkException(
                    "Loại câu hỏi " + questionType + " không hợp lệ cho " + module + " " + taskType + ".",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
    }

    public static String buildLikePattern(@Nullable String search) {
        if (StringUtils.isBlank(search)) {
            return "";
        }
        return "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
    }

    public IeltsVisualDataSpecDto parseVisualDataSpec(@Nullable String json) {
        if (StringUtils.isBlank(json)) return null;
        try {
            return objectMapper.readValue(json, IeltsVisualDataSpecDto.class);
        } catch (Exception e) {
            return null;
        }
    }

    private IeltsNlpDossierDto parseNlpDossier(@Nullable String json) {
        if (StringUtils.isBlank(json)) return null;
        try {
            return objectMapper.readValue(json, IeltsNlpDossierDto.class);
        } catch (Exception e) {
            return null;
        }
    }

    private IeltsGradingResultDto parseGradingResult(@Nullable String json) {
        if (StringUtils.isBlank(json)) return null;
        try {
            return objectMapper.readValue(json, IeltsGradingResultDto.class);
        } catch (Exception e) {
            return null;
        }
    }

    private JsonNode parseJsonNode(@Nullable String json) {
        if (StringUtils.isBlank(json)) return null;
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> parseStringList(@Nullable String json) {
        if (StringUtils.isBlank(json)) return Collections.emptyList();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    public String writeJsonNullable(@Nullable Object value) {
        if (value == null) return null;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    private static int countBasicWords(String text) {
        if (StringUtils.isBlank(text)) return 0;
        return text.trim().split("\\s+").length;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    public record GradingPrepContext(
            UUID submissionId,
            @Nullable UUID testId,
            IeltsWritingPrompt prompt,
            String savedEssayText,
            @Nullable IeltsVisualDataSpecDto visualSpec,
            String savedFeedbackLanguage,
            IeltsSubmissionStatus status,
            @Nullable String currentContentHash) {}
}
