package com.parrotalk.backend.service;

import com.parrotalk.backend.constant.DifficultyScale;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.WritingAssessmentCriterion;
import com.parrotalk.backend.constant.WritingItemValidationStatus;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.writing.DraftReviewContext;
import com.parrotalk.backend.dto.writing.GrammarIssueDto;
import com.parrotalk.backend.dto.writing.GrammarValidationResultDto;
import com.parrotalk.backend.dto.writing.MergedTerms;
import com.parrotalk.backend.dto.writing.WritingAnalyzeRequestDto;
import com.parrotalk.backend.dto.writing.WritingAssessmentCriterionDto;
import com.parrotalk.backend.dto.writing.WritingSessionResponseDto;
import com.parrotalk.backend.dto.writing.WritingSessionSummaryDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.service.WritingAssistantAiService.AiCriterionAssessment;
import com.parrotalk.backend.service.WritingAssistantAiService.AiDraftIssue;
import com.parrotalk.backend.service.WritingAssistantAiService.AiDraftReviewPayload;
import com.parrotalk.backend.service.WritingAssistantAiService.AiUsedItemEvaluation;
import com.parrotalk.backend.service.WritingAssistantAiService.AiWritingAnalysisPayload;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Core service orchestrating Writing Assistant analysis, AI draft review, deterministic validation merging,
 * and TTS prewarming while keeping AI calls outside DB transactions via {@link WritingSessionPersistenceService}.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class WritingAssistantService {

    /** Accepted CEFR proficiency levels */
    private static final Set<String> VALID_CEFR_LEVELS = Set.of("A1", "A2", "B1", "B2", "C1", "C2");

    /** Accepted IELTS band scores */
    private static final Set<String> VALID_IELTS_BANDS =
            Set.of("4.0", "4.5", "5.0", "5.5", "6.0", "6.5", "7.0", "7.5", "8.0");

    /** Review source tags and issue types */
    private static final String REVIEW_SOURCE_RULE_ONLY = "RULE_ONLY";
    private static final String REVIEW_SOURCE_AI = "AI";
    private static final String ISSUE_TYPE_GRAMMAR = "GRAMMAR";
    private static final String ISSUE_TYPE_SPELLING = "SPELLING";
    private static final String ISSUE_TYPE_WORD_CHOICE = "WORD_CHOICE";
    private static final String ISSUE_TYPE_PUNCTUATION = "PUNCTUATION";
    private static final String RULE_ID_TERMINAL_PUNCTUATION = "TERMINAL_PUNCTUATION";
    private static final String RULE_ID_REPEATED_WORD = "REPEATED_WORD";
    private static final String AI_RULE_PREFIX = "AI_";

    /** AI client service for Writing Assistant prompts */
    private final WritingAssistantAiService aiService;

    /** Transactional persistence and DTO-mapping delegate */
    private final WritingSessionPersistenceService persistenceService;

    /** Deterministic grammar and lexical validation service */
    private final GrammarValidationService grammarValidationService;

    /** Optional background Edge-TTS prewarm service */
    @Nullable
    private final TtsPrewarmService ttsPrewarmService;

    /**
     * Analyzes the learner's idea with a single AI request (or serves from existing session cache),
     * persists the session and dictionary links via {@link WritingSessionPersistenceService}, and triggers
     * optional TTS prewarming outside DB transactions.
     *
     * @param request writing analysis request payload
     * @param user    authenticated user
     * @return analyzed or cached {@link WritingSessionResponseDto}
     */
    public WritingSessionResponseDto analyzeAndSave(WritingAnalyzeRequestDto request, User user) {
        long startNs = System.nanoTime();
        if (user == null || user.getId() == null) {
            throw new ParroTalkException(
                    ErrorCode.UNAUTHORIZED.getMessage(),
                    ErrorCode.UNAUTHORIZED.name(),
                    ErrorCode.UNAUTHORIZED.getHttpStatus());
        }

        String normalizedLevel = normalizeAndValidateLevel(request.getScaleType(), request.getTargetLevel());
        String trimmedInput = request.getInputText().trim();

        // 1. Fast path: return previously persisted session for the identical input + scale + level + mode
        Optional<WritingSessionResponseDto> cachedOpt = persistenceService.findCachedSessionDto(
                user.getId(), trimmedInput, request.getScaleType(), normalizedLevel, request.getMode());
        if (cachedOpt.isPresent()) {
            long cachedMs = (System.nanoTime() - startNs) / 1_000_000;
            log.info("Served cached WritingSession {} for user {} in {} ms",
                    cachedOpt.get().getId(), user.getId(), cachedMs);
            return cachedOpt.get();
        }

        // 2. Call AI outside DB transactions so Hikari connections are never held during network I/O
        long aiStartNs = System.nanoTime();
        AiWritingAnalysisPayload aiPayload;
        try {
            aiPayload = aiService.analyzeIdea(trimmedInput, request.getMode(), request.getScaleType(), normalizedLevel);
        } catch (Exception e) {
            log.error("Writing Assistant AI analysis failed for user {}: {}", user.getId(), e.getMessage(), e);
            throw new ParroTalkException(
                    ErrorCode.WRITING_AI_ANALYSIS_FAILED.getMessage(),
                    ErrorCode.WRITING_AI_ANALYSIS_FAILED.name(),
                    ErrorCode.WRITING_AI_ANALYSIS_FAILED.getHttpStatus());
        }
        long aiElapsedMs = (System.nanoTime() - aiStartNs) / 1_000_000;

        // 3. Persist and link dictionary entries in a bounded DB transaction
        long dbStartNs = System.nanoTime();
        WritingSessionResponseDto responseDto = persistenceService.persistAnalyzedSession(
                user, trimmedInput, request.getMode(), request.getScaleType(), normalizedLevel, aiPayload);
        long dbElapsedMs = (System.nanoTime() - dbStartNs) / 1_000_000;
        long totalMs = (System.nanoTime() - startNs) / 1_000_000;
        log.info("Writing Assistant analysis completed in {} ms (AI: {} ms, DB: {} ms)",
                totalMs, aiElapsedMs, dbElapsedMs);

        if (ttsPrewarmService != null) {
            ttsPrewarmService.prewarmSession(responseDto);
        }

        return responseDto;
    }

    /**
     * Returns paginated session summaries for the authenticated user.
     *
     * @param user authenticated user
     * @param page zero-based page index
     * @param size page size
     * @return paginated session summaries
     */
    public PageResponse<WritingSessionSummaryDto> getUserSessions(User user, int page, int size) {
        return persistenceService.getUserSessions(user, page, size);
    }

    /**
     * Retrieves a specific {@link WritingSessionResponseDto} owned by the user, reusing persisted
     * draft validation when available instead of invoking AI on read.
     *
     * @param sessionId session UUID
     * @param user      authenticated user
     * @return session detail DTO
     */
    public WritingSessionResponseDto getSessionDetail(UUID sessionId, User user) {
        return persistenceService.getSessionDetail(sessionId, user);
    }

    /**
     * Saves and validates the learner's drafted sentence for a session using deterministic rules
     * plus AI draft review, keeping database transactions short and off the AI network call.
     *
     * @param sessionId session UUID
     * @param userDraft learner's draft sentence
     * @param user      authenticated user
     * @return updated session DTO with merged draft validation
     */
    public WritingSessionResponseDto updateUserDraft(UUID sessionId, @Nullable String userDraft, User user) {
        String normalizedDraft = userDraft == null ? "" : userDraft.trim();

        DraftReviewContext context = persistenceService.loadDraftReviewContext(sessionId, user);

        GrammarValidationResultDto ruleResult =
                grammarValidationService.validateUserDraft(normalizedDraft, context.suggestedTerms());

        AiDraftReviewPayload aiReview = null;
        boolean aiUnavailable = false;
        // Invoke AI draft review only when deterministic length/safety rules did not reject the draft
        if (ruleResult.getStatus() != WritingItemValidationStatus.REJECTED && StringUtils.isNotBlank(normalizedDraft)) {
            try {
                aiReview = aiService.reviewDraft(
                        normalizedDraft,
                        context.coreIdeaSummaryVn(),
                        context.scaleType(),
                        context.targetLevel(),
                        context.suggestedTerms()
                );
                if (aiReview == null) {
                    aiUnavailable = true;
                }
            } catch (Exception e) {
                aiUnavailable = true;
                log.warn("AI draft review unavailable for session {}, falling back to rule validation: {}",
                        sessionId, e.getMessage());
            }
        }

        GrammarValidationResultDto validation =
                mergeDraftValidation(normalizedDraft, ruleResult, aiReview, context.suggestedTerms(), aiUnavailable);

        return persistenceService.saveDraftReview(sessionId, user, normalizedDraft, validation);
    }

    /**
     * Soft-deletes a session owned by the user.
     *
     * @param sessionId session UUID
     * @param user      authenticated user
     */
    public void deleteSession(UUID sessionId, User user) {
        persistenceService.deleteSession(sessionId, user);
    }

    /**
     * Validates and normalizes the target level against the selected proficiency scale.
     *
     * @param scaleType   CEFR or IELTS scale
     * @param targetLevel raw target level input
     * @return normalized uppercase level string
     */
    private String normalizeAndValidateLevel(@Nullable DifficultyScale scaleType, @Nullable String targetLevel) {
        if (scaleType == null || StringUtils.isBlank(targetLevel)) {
            throw new ParroTalkException(
                    "Vui lòng chọn thang trình độ (CEFR hoặc IELTS) và mức độ cụ thể.",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        String normalized = targetLevel.trim().toUpperCase(Locale.ROOT);
        if (scaleType == DifficultyScale.CEFR) {
            if (!VALID_CEFR_LEVELS.contains(normalized)) {
                throw new ParroTalkException(
                        "Trình độ CEFR không hợp lệ. Chỉ chấp nhận: A1, A2, B1, B2, C1, C2.",
                        ErrorCode.VALIDATION_ERROR.name(),
                        HttpStatus.BAD_REQUEST);
            }
            return normalized;
        }
        if (!VALID_IELTS_BANDS.contains(normalized)) {
            throw new ParroTalkException(
                    "Trình độ IELTS không hợp lệ. Chỉ chấp nhận từ 4.0 đến 8.0 (bước 0.5).",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    /**
     * Merges deterministic rule-based validation results with optional AI review feedback.
     *
     * @param draft          trimmed learner draft
     * @param ruleResult     deterministic rule validation result
     * @param aiReview       optional AI draft review payload
     * @param suggestedTerms suggested vocabulary/patterns from the session
     * @param aiUnavailable  whether AI review was attempted and failed/unavailable
     * @return merged {@link GrammarValidationResultDto}
     */
    private GrammarValidationResultDto mergeDraftValidation(
            String draft,
            GrammarValidationResultDto ruleResult,
            @Nullable AiDraftReviewPayload aiReview,
            List<String> suggestedTerms,
            boolean aiUnavailable) {
        if (aiReview == null) {
            List<GrammarIssueDto> ruleIssues = ruleResult.getIssues() != null
                    ? new ArrayList<>(ruleResult.getIssues())
                    : new ArrayList<>();
            String baseSummary = StringUtils.defaultString(ruleResult.getSummaryVn());
            String finalSummary = aiUnavailable && StringUtils.isNotBlank(draft)
                    ? (StringUtils.isBlank(baseSummary)
                            ? "AI review unavailable."
                            : baseSummary + " (AI review unavailable.)")
                    : baseSummary;

            return GrammarValidationResultDto.builder()
                    .valid(ruleResult.isValid())
                    .status(ruleResult.getStatus())
                    .summaryVn(finalSummary)
                    .issues(ruleIssues)
                    .correctedSentence(ruleResult.getCorrectedSentence())
                    .usedTerms(ruleResult.getUsedTerms())
                    .missingTerms(ruleResult.getMissingTerms())
                    .score(ruleResult.getScore())
                    .assessmentCriteria(null)
                    .aiReviewed(false)
                    .reviewSource(REVIEW_SOURCE_RULE_ONLY)
                    .build();
        }

        List<GrammarIssueDto> aiIssues = new ArrayList<>();
        if (aiReview.getIssues() != null) {
            for (AiDraftIssue aiIssue : aiReview.getIssues()) {
                if (aiIssue == null) {
                    continue;
                }
                int[] span = locateAiIssueSpan(draft, aiIssue.getOriginal(), aiIssues);
                String issueType = normalizeAiIssueType(aiIssue.getType());
                String explanation = StringUtils.isNotBlank(aiIssue.getExplanationVn())
                        ? aiIssue.getExplanationVn().trim()
                        : "Cần chỉnh sửa ngữ pháp hoặc diễn đạt cho tự nhiên hơn.";
                List<String> replacements = StringUtils.isNotBlank(aiIssue.getSuggestion())
                        ? List.of(aiIssue.getSuggestion().trim())
                        : List.of();

                aiIssues.add(GrammarIssueDto.builder()
                        .ruleId(AI_RULE_PREFIX + issueType)
                        .type(issueType)
                        .message(StringUtils.isNotBlank(aiIssue.getOriginal())
                                ? aiIssue.getOriginal().trim()
                                : explanation)
                        .messageVn(explanation)
                        .offset(span[0])
                        .length(span[1])
                        .replacements(replacements)
                        .build());
            }
        }

        List<GrammarIssueDto> mergedIssues = new ArrayList<>(aiIssues);
        if (ruleResult.getIssues() != null) {
            for (GrammarIssueDto ruleIssue : ruleResult.getIssues()) {
                // Only deduplicate deterministic rule issues against located AI issues (never against each other)
                if (!overlapsExistingIssue(ruleIssue, aiIssues, draft.length())) {
                    mergedIssues.add(ruleIssue);
                }
            }
        }

        boolean hasBlockingIssue = mergedIssues.stream()
                .anyMatch(issue -> ISSUE_TYPE_GRAMMAR.equalsIgnoreCase(issue.getType())
                        || ISSUE_TYPE_SPELLING.equalsIgnoreCase(issue.getType()));
        boolean rejectedByLength = ruleResult.getStatus() == WritingItemValidationStatus.REJECTED;
        boolean valid = !rejectedByLength && !hasBlockingIssue;
        WritingItemValidationStatus status = rejectedByLength
                ? WritingItemValidationStatus.REJECTED
                : (valid ? WritingItemValidationStatus.APPROVED : WritingItemValidationStatus.NEEDS_REVIEW);

        MergedTerms mergedTerms = mergeUsedAndMissingTerms(
                suggestedTerms, ruleResult, aiReview.getUsedItems());

        String summaryVn = StringUtils.isNotBlank(aiReview.getOverallVn())
                ? aiReview.getOverallVn().trim()
                : ruleResult.getSummaryVn();

        String correctedSentence = StringUtils.isNotBlank(aiReview.getCorrectedSentence())
                ? aiReview.getCorrectedSentence().trim()
                : (valid ? draft : null);

        List<WritingAssessmentCriterionDto> mappedCriteria = mapAssessmentCriteria(aiReview.getAssessmentCriteria());
        Integer overallScore = mappedCriteria != null && !mappedCriteria.isEmpty()
                ? (int) Math.round(mappedCriteria.stream()
                        .mapToInt(WritingAssessmentCriterionDto::getScore)
                        .average()
                        .orElse(0.0))
                : aiReview.getScore();

        return GrammarValidationResultDto.builder()
                .valid(valid)
                .status(status)
                .summaryVn(summaryVn)
                .issues(mergedIssues)
                .correctedSentence(correctedSentence)
                .usedTerms(mergedTerms.usedTerms())
                .missingTerms(mergedTerms.missingTerms())
                .score(overallScore)
                .assessmentCriteria(mappedCriteria)
                .aiReviewed(true)
                .reviewSource(REVIEW_SOURCE_AI)
                .build();
    }

    /**
     * Maps AI criterion assessment entries into weighted DTO items.
     *
     * @param aiCriteria raw criterion assessments from AI
     * @return mapped DTO list or {@code null} if none are valid
     */
    @Nullable
    private List<WritingAssessmentCriterionDto> mapAssessmentCriteria(
            @Nullable List<AiCriterionAssessment> aiCriteria) {
        if (aiCriteria == null || aiCriteria.isEmpty()) {
            return null;
        }
        List<WritingAssessmentCriterionDto> mapped = new ArrayList<>(aiCriteria.size());
        for (AiCriterionAssessment item : aiCriteria) {
            if (item == null || item.getScore() == null) {
                continue;
            }
            WritingAssessmentCriterion criterion = WritingAssessmentCriterion.fromString(item.getCriterion());
            mapped.add(WritingAssessmentCriterionDto.builder()
                    .criterion(criterion)
                    .nameEn(criterion.getNameEn())
                    .labelVn(criterion.getLabelVn())
                    .score(item.getScore())
                    .weight(criterion.getDefaultWeight())
                    .feedbackVn(item.getFeedbackVn() != null ? item.getFeedbackVn().trim() : "")
                    .build());
        }
        return mapped.isEmpty() ? null : mapped;
    }

    /**
     * Normalizes an AI issue category to one of the supported enum-like issue type strings.
     *
     * @param type raw issue type from AI
     * @return normalized issue type
     */
    private String normalizeAiIssueType(@Nullable String type) {
        if (StringUtils.isBlank(type)) {
            return ISSUE_TYPE_GRAMMAR;
        }
        String normalized = type.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case ISSUE_TYPE_GRAMMAR, ISSUE_TYPE_SPELLING, ISSUE_TYPE_WORD_CHOICE, ISSUE_TYPE_PUNCTUATION -> normalized;
            default -> ISSUE_TYPE_GRAMMAR;
        };
    }

    /**
     * Locates the character offset and length of an AI-flagged snippet within the learner's draft.
     *
     * @param draft         full draft text
     * @param original      snippet quoted by AI
     * @param alreadyMapped previously mapped AI issues to avoid overlapping spans
     * @return two-element array {@code [offset, length]}
     */
    private int[] locateAiIssueSpan(
            String draft,
            @Nullable String original,
            List<GrammarIssueDto> alreadyMapped) {
        if (StringUtils.isBlank(draft) || StringUtils.isBlank(original)) {
            return new int[]{0, 0};
        }
        String needle = original.trim();
        int idx = findNextNonCollidingOccurrence(draft, needle, alreadyMapped, false);
        if (idx < 0) {
            idx = findNextNonCollidingOccurrence(draft, needle, alreadyMapped, true);
        }
        if (idx >= 0) {
            return new int[]{idx, Math.min(needle.length(), draft.length() - idx)};
        }
        return new int[]{0, 0};
    }

    /**
     * Finds the first occurrence of {@code needle} that does not overlap already mapped issues,
     * falling back to the first match if all occurrences overlap.
     *
     * @param haystack      draft text
     * @param needle        target snippet
     * @param alreadyMapped previously located issues
     * @param ignoreCase    whether to match case-insensitively
     * @return character index or {@code -1} if not found
     */
    private int findNextNonCollidingOccurrence(
            String haystack,
            String needle,
            List<GrammarIssueDto> alreadyMapped,
            boolean ignoreCase) {
        String source = ignoreCase ? haystack.toLowerCase(Locale.ROOT) : haystack;
        String target = ignoreCase ? needle.toLowerCase(Locale.ROOT) : needle;
        int fromIndex = 0;
        int firstMatch = -1;
        while (fromIndex <= source.length() - target.length()) {
            int found = source.indexOf(target, fromIndex);
            if (found < 0) {
                break;
            }
            if (firstMatch < 0) {
                firstMatch = found;
            }
            int end = found + target.length();
            boolean overlaps = false;
            for (GrammarIssueDto existing : alreadyMapped) {
                int exStart = existing.getOffset();
                int exEnd = exStart + existing.getLength();
                if (found < exEnd && exStart < end) {
                    overlaps = true;
                    break;
                }
            }
            if (!overlaps) {
                return found;
            }
            fromIndex = found + 1;
        }
        return firstMatch;
    }

    /**
     * Checks whether a deterministic rule issue overlaps any located AI issue of a compatible type.
     *
     * @param ruleIssue      deterministic rule issue
     * @param existingIssues located AI issues
     * @param draftLength    length of the draft text
     * @return {@code true} if the rule issue should be suppressed as duplicate
     */
    private boolean overlapsExistingIssue(
            GrammarIssueDto ruleIssue,
            List<GrammarIssueDto> existingIssues,
            int draftLength) {
        int rStart = ruleIssue.getOffset();
        int rEnd = rStart + Math.max(1, ruleIssue.getLength());
        for (GrammarIssueDto existing : existingIssues) {
            // Unlocated AI diagnostics (length <= 0) carry draft-level guidance without an exact span
            if (existing.getLength() <= 0) {
                continue;
            }
            if (RULE_ID_TERMINAL_PUNCTUATION.equals(ruleIssue.getRuleId())
                    && ISSUE_TYPE_PUNCTUATION.equalsIgnoreCase(existing.getType())
                    && existing.getOffset() + existing.getLength() >= Math.max(0, draftLength - 2)) {
                return true;
            }
            int eStart = existing.getOffset();
            int eEnd = eStart + Math.max(1, existing.getLength());
            if (rStart < eEnd && eStart < rEnd
                    && (existing.getType() == null
                    || ruleIssue.getType() == null
                    || existing.getType().equalsIgnoreCase(ruleIssue.getType())
                    || RULE_ID_REPEATED_WORD.equals(ruleIssue.getRuleId()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Merges suggested terms detected by deterministic rules and AI evaluation into used vs missing lists.
     *
     * @param suggestedTerms suggested terms from the session
     * @param ruleResult     deterministic rule result
     * @param aiUsedItems    optional AI evaluation of used items
     * @return {@link MergedTerms} partition
     */
    private MergedTerms mergeUsedAndMissingTerms(
            @Nullable List<String> suggestedTerms,
            GrammarValidationResultDto ruleResult,
            @Nullable List<AiUsedItemEvaluation> aiUsedItems) {
        Set<String> usedLower = new LinkedHashSet<>();
        if (ruleResult.getUsedTerms() != null) {
            for (String term : ruleResult.getUsedTerms()) {
                if (StringUtils.isNotBlank(term)) {
                    usedLower.add(term.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        if (aiUsedItems != null) {
            for (AiUsedItemEvaluation eval : aiUsedItems) {
                if (eval != null && StringUtils.isNotBlank(eval.getText()) && Boolean.TRUE.equals(eval.getUsed())) {
                    usedLower.add(eval.getText().trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        List<String> usedTerms = new ArrayList<>();
        List<String> missingTerms = new ArrayList<>();
        Set<String> seenSuggested = new LinkedHashSet<>();
        if (suggestedTerms != null) {
            for (String rawTerm : suggestedTerms) {
                if (StringUtils.isBlank(rawTerm)) {
                    continue;
                }
                String trimmed = rawTerm.trim();
                String lower = trimmed.toLowerCase(Locale.ROOT);
                if (!seenSuggested.add(lower)) {
                    continue;
                }
                if (usedLower.contains(lower)) {
                    usedTerms.add(trimmed);
                } else {
                    missingTerms.add(trimmed);
                }
            }
        }
        return new MergedTerms(usedTerms, missingTerms);
    }
}
