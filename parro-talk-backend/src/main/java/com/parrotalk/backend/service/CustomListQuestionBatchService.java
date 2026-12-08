package com.parrotalk.backend.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.ai.AiFeature;
import com.parrotalk.backend.ai.AiUsageContext;
import com.parrotalk.backend.config.CustomListQuestionProperties;
import com.parrotalk.backend.constant.McqQuestionCategory;
import com.parrotalk.backend.constant.QuestionGenerationSource;
import com.parrotalk.backend.constant.UserNotificationType;
import com.parrotalk.backend.constant.VocabularyListStatus;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.entity.GrammarMultipleChoiceQuestion;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.SenseAntonym;
import com.parrotalk.backend.entity.SenseCollocation;
import com.parrotalk.backend.entity.SenseSynonym;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.GrammarMultipleChoiceQuestionRepository;
import com.parrotalk.backend.repository.IdiomRepository;
import com.parrotalk.backend.repository.PhrasalVerbRepository;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularySenseRepository;
import com.parrotalk.backend.service.CustomListQuestionQuotaService.GenerationJobSnapshot;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Generates contextual multiple-choice questions for Custom Vocabulary Lists using
 * multi-target AI batching, strict post-validation, configurable concurrency/throttling,
 * daily user quota protection, and short-lived database transactions kept strictly outside LLM calls.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
public class CustomListQuestionBatchService {

    private static final Pattern BLANK_RUNS_PATTERN = Pattern.compile("_{3,}");
    private static final Set<String> VALID_CEFR = Set.of("A1", "A2", "B1", "B2", "C1", "C2");
    private static final Set<McqQuestionCategory> BLANK_CATEGORIES = EnumSet.of(
            McqQuestionCategory.CONTEXTUAL_CLOZE,
            McqQuestionCategory.COLLOCATION_PREPOSITION,
            McqQuestionCategory.WORD_FORM,
            McqQuestionCategory.GRAMMAR_PATTERN,
            McqQuestionCategory.IDIOM_PHRASAL_VERB
    );

    private static final String MCQ_SYSTEM_PROMPT = """
            You are a senior Cambridge English assessment designer creating high-quality 4-option multiple-choice questions for Vietnamese learners.
            You may receive ONE or MULTIPLE targets in a single request. Every target has an explicit `targetId`.
            For EACH target, generate the exact `Requested Count` of questions covering the `Requested Categories`.

            Follow the requested question categories strictly:
            - CONTEXTUAL_CLOZE: Fill the blank (`____`) in a natural, context-rich sentence testing the exact target sense.
            - CONFUSING_NUANCE: Test subtle lexical distinction against 3 near-synonyms or related words (prefer `Related Words` provided when natural).
            - WORD_FORM: Test morphological word family (noun/verb/adjective/adverb forms from `Word Forms`).
            - GRAMMAR_PATTERN: Test grammatical structure tied to the word's part of speech (verb patterns to-V/V-ing, prepositions, countability, complementation).
            - COLLOCATION_PREPOSITION: Test natural collocation or preposition pairing.
            - SYNONYM_IN_CONTEXT: Present a full sentence with the target word highlighted as **word**, and ask which option is CLOSEST in meaning in that context.
            - ANTONYM_IN_CONTEXT: Present a full sentence with the target word highlighted as **word**, and ask which option is OPPOSITE in meaning in that context.
            - IDIOM_PHRASAL_VERB: Test the target idiom or phrasal verb in realistic communication (blank `____` completion or contextual meaning).

            Critical Quality & Anti-Spoiler Rules:
            1. Each question MUST include `targetId` matching one of the input targets exactly.
            2. Each question MUST have `options` as an array of 4 DISTINCT, non-empty strings, and `correctAnswer` MUST exactly match one of the 4 options.
            3. For any blank-style question (`CONTEXTUAL_CLOZE`, `COLLOCATION_PREPOSITION`, `WORD_FORM`, `GRAMMAR_PATTERN`, or blanked `IDIOM_PHRASAL_VERB`):
               - `questionText` MUST contain `____` (4 underscores).
               - NEVER include or reveal `correctAnswer` inside `questionText` (no `(target: ...)`, no hint in parentheses, no repeated answer word).
            4. `difficulty` MUST be one of: A1, A2, B1, B2, C1, C2.
            5. Provide clear `explanationEn` and natural Vietnamese `explanationVn` explaining why the correct answer fits and why distractors do not.
            6. NEVER duplicate any sentence from `EXISTING QUESTIONS`.
            7. Output ONLY valid JSON matching `{ "questions": [ ... ] }` with NO markdown fences.
            """;

    @Lazy
    @Autowired
    private CustomListQuestionBatchService self;

    private final AiCoreClient aiCoreClient;
    private final GrammarMultipleChoiceQuestionRepository mcqRepository;
    private final VocabularyListRepository listRepository;
    private final VocabularyListItemRepository listItemRepository;
    private final VocabularySenseRepository senseRepository;
    private final IdiomRepository idiomRepository;
    private final PhrasalVerbRepository phrasalVerbRepository;
    private final UserNotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final CustomListQuestionProperties properties;
    private final CustomListQuestionQuotaService quotaService;
    private final ExecutorService batchExecutor;

    @Autowired
    public CustomListQuestionBatchService(
            AiCoreClient aiCoreClient,
            GrammarMultipleChoiceQuestionRepository mcqRepository,
            VocabularyListRepository listRepository,
            VocabularyListItemRepository listItemRepository,
            VocabularySenseRepository senseRepository,
            IdiomRepository idiomRepository,
            PhrasalVerbRepository phrasalVerbRepository,
            UserNotificationService notificationService,
            ObjectMapper objectMapper,
            CustomListQuestionProperties properties,
            CustomListQuestionQuotaService quotaService) {
        this.aiCoreClient = aiCoreClient;
        this.mcqRepository = mcqRepository;
        this.listRepository = listRepository;
        this.listItemRepository = listItemRepository;
        this.senseRepository = senseRepository;
        this.idiomRepository = idiomRepository;
        this.phrasalVerbRepository = phrasalVerbRepository;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
        this.properties = properties != null ? properties : new CustomListQuestionProperties();
        this.quotaService = quotaService != null
                ? quotaService
                : new CustomListQuestionQuotaService(this.properties, objectMapper, null);
        this.batchExecutor = createBatchExecutor(this.properties.effectiveMaxConcurrency());
    }

    /**
     * Convenience constructor for tests using default properties and in-memory quota fallback.
     */
    public CustomListQuestionBatchService(
            AiCoreClient aiCoreClient,
            GrammarMultipleChoiceQuestionRepository mcqRepository,
            VocabularyListRepository listRepository,
            VocabularyListItemRepository listItemRepository,
            VocabularySenseRepository senseRepository,
            IdiomRepository idiomRepository,
            PhrasalVerbRepository phrasalVerbRepository,
            UserNotificationService notificationService,
            ObjectMapper objectMapper) {
        this(
                aiCoreClient,
                mcqRepository,
                listRepository,
                listItemRepository,
                senseRepository,
                idiomRepository,
                phrasalVerbRepository,
                notificationService,
                objectMapper,
                new CustomListQuestionProperties(),
                new CustomListQuestionQuotaService(new CustomListQuestionProperties(), objectMapper, null)
        );
    }

    private static ExecutorService createBatchExecutor(int maxConcurrency) {
        AtomicInteger threadCounter = new AtomicInteger(1);
        return Executors.newFixedThreadPool(Math.max(1, maxConcurrency), runnable -> {
            Thread t = new Thread(runnable, "custom-list-qbatch-" + threadCounter.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    public void shutdownExecutor() {
        batchExecutor.shutdown();
    }

    private CustomListQuestionBatchService proxy() {
        return self != null ? self : this;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AiMcqItem {
        private String targetId;
        private String questionCategory;
        private String grammarTopic;
        private String difficulty;
        private String questionText;
        private List<String> options;
        private String correctAnswer;
        private String completedSentence;
        private String explanationEn;
        private String explanationVn;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AiMcqBatchResponse {
        private List<AiMcqItem> questions;
    }

    public enum TargetType {
        SENSE,
        IDIOM,
        PHRASAL_VERB
    }

    public record RelatedWordInfo(String word, String meaningVn) {}

    public record ExampleInfo(String en, String vn) {}

    public record QuestionTargetSnapshot(
            String targetId,
            UUID rawTargetId,
            TargetType targetType,
            UUID vocabularyId,
            String headword,
            String displayTarget,
            List<String> wordForms,
            String partOfSpeech,
            String cefrLevel,
            String definitionEn,
            String definitionVn,
            String usageContextVn,
            List<ExampleInfo> examples,
            List<String> synonyms,
            List<String> antonyms,
            List<String> collocations,
            List<RelatedWordInfo> relatedWords,
            long existingCount,
            int neededCount,
            int maxCap,
            List<String> existingSentences,
            Set<McqQuestionCategory> coveredCategories
    ) {}

    public record CoverageSummary(
            int totalSelectedTargets,
            int coveredTargets,
            int remainingTargets,
            long totalAiQuestions,
            int coveragePercent
    ) {}

    public record FinalizeLoadResult(
            String listTitle,
            String listCefr,
            List<QuestionTargetSnapshot> pendingTargets,
            CoverageSummary initialCoverage
    ) {}

    private record ValidatedChunkResult(
            List<GrammarMultipleChoiceQuestion> entities,
            String providerModel
    ) {}

    public Set<McqQuestionCategory> determineRequiredCategories(VocabularySense sense) {
        Set<McqQuestionCategory> categories = new LinkedHashSet<>();
        categories.add(McqQuestionCategory.CONTEXTUAL_CLOZE);
        categories.add(McqQuestionCategory.CONFUSING_NUANCE);
        categories.add(McqQuestionCategory.WORD_FORM);
        categories.add(McqQuestionCategory.GRAMMAR_PATTERN);

        if (sense.getCollocations() != null && !sense.getCollocations().isEmpty()) {
            categories.add(McqQuestionCategory.COLLOCATION_PREPOSITION);
        }
        if (sense.getSynonyms() != null && !sense.getSynonyms().isEmpty()) {
            categories.add(McqQuestionCategory.SYNONYM_IN_CONTEXT);
        }
        if (sense.getAntonyms() != null && !sense.getAntonyms().isEmpty()) {
            categories.add(McqQuestionCategory.ANTONYM_IN_CONTEXT);
        }
        return categories;
    }

    public List<McqQuestionCategory> determineTargetCategories(QuestionTargetSnapshot target, int needed) {
        if (target.targetType() != TargetType.SENSE) {
            return List.of(McqQuestionCategory.IDIOM_PHRASAL_VERB);
        }

        List<McqQuestionCategory> prioritized = new ArrayList<>();
        prioritized.add(McqQuestionCategory.CONTEXTUAL_CLOZE);
        prioritized.add(McqQuestionCategory.CONFUSING_NUANCE);
        if (!target.collocations().isEmpty()) {
            prioritized.add(McqQuestionCategory.COLLOCATION_PREPOSITION);
        }
        if (target.wordForms().size() >= 2) {
            prioritized.add(McqQuestionCategory.WORD_FORM);
        }
        if (!target.synonyms().isEmpty()) {
            prioritized.add(McqQuestionCategory.SYNONYM_IN_CONTEXT);
        }
        if (!target.antonyms().isEmpty()) {
            prioritized.add(McqQuestionCategory.ANTONYM_IN_CONTEXT);
        }
        prioritized.add(McqQuestionCategory.GRAMMAR_PATTERN);
        if (!prioritized.contains(McqQuestionCategory.WORD_FORM)) {
            prioritized.add(McqQuestionCategory.WORD_FORM);
        }

        Set<McqQuestionCategory> covered = target.coveredCategories() != null ? target.coveredCategories() : Set.of();
        List<McqQuestionCategory> selected = new ArrayList<>();
        for (McqQuestionCategory cat : prioritized) {
            if (!covered.contains(cat)) {
                selected.add(cat);
                if (selected.size() >= needed) {
                    return selected;
                }
            }
        }
        for (McqQuestionCategory cat : prioritized) {
            if (!selected.contains(cat)) {
                selected.add(cat);
                if (selected.size() >= needed) {
                    return selected;
                }
            }
        }
        return selected;
    }

    public void triggerFinalizeBatchAsync(UUID listId, UUID userId) {
        triggerFinalizeBatchAsync(listId, userId, (String) null);
    }

    public void triggerFinalizeBatchAsync(UUID listId, UUID userId, boolean lockAlreadyAcquired) {
        triggerFinalizeBatchAsync(listId, userId, lockAlreadyAcquired ? "" : null);
    }

    public void triggerFinalizeBatchAsync(UUID listId, UUID userId, @Nullable String preAcquiredLockToken) {
        CompletableFuture.runAsync(() -> executeFinalizeBatchSync(listId, userId, preAcquiredLockToken), batchExecutor)
                .exceptionally(ex -> {
                    log.error("Unhandled async error finalizing custom list {}: {}", listId, ex.getMessage(), ex);
                    quotaService.releaseListLock(listId, preAcquiredLockToken);
                    return null;
                });
    }

    public int runFinalizeBatchSync(UUID listId, UUID userId) {
        return executeFinalizeBatchSync(listId, userId, (String) null);
    }

    public int executeFinalizeBatchSync(UUID listId, UUID userId, boolean lockAlreadyAcquired) {
        return executeFinalizeBatchSync(listId, userId, lockAlreadyAcquired ? "" : null);
    }

    public int executeFinalizeBatchSync(UUID listId, UUID userId, @Nullable String preAcquiredLockToken) {
        try (var ignored = AiUsageContext.open(userId, AiFeature.CUSTOM_LIST_QUESTION_BATCH)) {
            return doRunFinalizeBatchSync(listId, userId, preAcquiredLockToken);
        }
    }

    private int doRunFinalizeBatchSync(UUID listId, UUID userId, @Nullable String preAcquiredLockToken) {
        String activeLockToken = preAcquiredLockToken != null
                ? preAcquiredLockToken
                : quotaService.tryAcquireListLockWithToken(listId);
        if (activeLockToken == null) {
            log.info("Skipping duplicate finalize trigger for list {} (lock held)", listId);
            return 0;
        }

        LocalDateTime startedAt = LocalDateTime.now();
        try {
            FinalizeLoadResult loaded = proxy().loadPendingTargetsAndMarkGenerating(listId, false);
            if (loaded == null) {
                return 0;
            }

            List<QuestionTargetSnapshot> pending = loaded.pendingTargets();
            if (pending.isEmpty()) {
                proxy().completeFinalizeStatusAndNotify(listId, 0, false, loaded.initialCoverage(), startedAt, null, null);
                return 0;
            }

            int targetsPerCall = properties.effectiveTargetsPerCall();
            int maxCallsPerTrigger = properties.effectiveMaxCallsPerTrigger();
            List<List<QuestionTargetSnapshot>> allChunks = partitionTargets(pending, targetsPerCall);
            List<List<QuestionTargetSnapshot>> scheduledChunks = allChunks.subList(
                    0, Math.min(allChunks.size(), maxCallsPerTrigger));

            int plannedCalls = scheduledChunks.size();
            int plannedTargets = scheduledChunks.stream().mapToInt(List::size).sum();

            quotaService.saveJobSnapshot(listId, GenerationJobSnapshot.builder()
                    .state("RUNNING")
                    .plannedCalls(plannedCalls)
                    .completedCalls(0)
                    .plannedTargets(plannedTargets)
                    .processedTargets(0)
                    .generatedCount(0)
                    .message("Đang chuẩn bị tạo câu hỏi AI cho " + plannedTargets + " mục...")
                    .startedAt(startedAt)
                    .build());

            BatchExecutionOutcome outcome = executeScheduledChunks(
                    listId,
                    userId,
                    scheduledChunks,
                    QuestionGenerationSource.USER_LIST_FINALIZE_AI,
                    startedAt,
                    plannedCalls,
                    plannedTargets
            );

            CoverageSummary afterCoverage = proxy().computeCoverage(listId);
            proxy().completeFinalizeStatusAndNotify(
                    listId,
                    outcome.totalGenerated(),
                    outcome.hadError(),
                    afterCoverage,
                    startedAt,
                    outcome.lastProviderModel(),
                    outcome.lastError()
            );
            return outcome.totalGenerated();
        } finally {
            quotaService.releaseListLock(listId, activeLockToken);
        }
    }

    private record BatchExecutionOutcome(
            int totalGenerated,
            boolean hadError,
            String lastProviderModel,
            String lastError
    ) {}

    private BatchExecutionOutcome executeScheduledChunks(
            UUID listId,
            UUID userId,
            List<List<QuestionTargetSnapshot>> scheduledChunks,
            QuestionGenerationSource generationSource,
            LocalDateTime startedAt,
            int plannedCalls,
            int plannedTargets) {
        int maxConcurrency = properties.effectiveMaxConcurrency();
        if (maxConcurrency <= 1 || scheduledChunks.size() <= 1) {
            return executeChunksSequentially(
                    listId, userId, scheduledChunks, generationSource, startedAt, plannedCalls, plannedTargets);
        }
        return executeChunksConcurrently(
                listId, userId, scheduledChunks, generationSource, startedAt, plannedCalls, plannedTargets, maxConcurrency);
    }

    private BatchExecutionOutcome executeChunksSequentially(
            UUID listId,
            UUID userId,
            List<List<QuestionTargetSnapshot>> scheduledChunks,
            QuestionGenerationSource generationSource,
            LocalDateTime startedAt,
            int plannedCalls,
            int plannedTargets) {
        int totalGenerated = 0;
        boolean hadError = false;
        int consecutiveFailures = 0;
        int completedCalls = 0;
        int processedTargets = 0;
        String lastProviderModel = null;
        String lastError = null;
        int abortThreshold = properties.effectiveConsecutiveFailuresToAbort();
        long delayMs = properties.effectiveDelayBetweenCallsMs();

        for (int i = 0; i < scheduledChunks.size(); i++) {
            List<QuestionTargetSnapshot> chunk = scheduledChunks.get(i);
            if (!quotaService.tryConsumeDailyCall(userId)) {
                hadError = true;
                lastError = "Đã đạt hạn mức lượt gọi AI trong ngày (" + properties.effectiveDailyCallLimit() + " lượt/ngày).";
                break;
            }

            try {
                ValidatedChunkResult chunkResult = invokeAiForChunk(chunk, generationSource, listId, userId);
                if (chunkResult.entities().isEmpty()) {
                    quotaService.refundDailyCall(userId);
                } else {
                    int savedCount = proxy().persistValidatedQuestions(chunkResult.entities());
                    totalGenerated += savedCount;
                }
                lastProviderModel = chunkResult.providerModel();
                consecutiveFailures = 0;
            } catch (Exception ex) {
                quotaService.refundDailyCall(userId);
                hadError = true;
                consecutiveFailures++;
                lastError = ex.getMessage();
                log.warn("Chunk {}/{} failed for list {}: {}", i + 1, scheduledChunks.size(), listId, ex.getMessage());
            }

            completedCalls++;
            processedTargets += chunk.size();

            quotaService.saveJobSnapshot(listId, GenerationJobSnapshot.builder()
                    .state("RUNNING")
                    .plannedCalls(plannedCalls)
                    .completedCalls(completedCalls)
                    .plannedTargets(plannedTargets)
                    .processedTargets(processedTargets)
                    .generatedCount(totalGenerated)
                    .lastProviderModel(lastProviderModel)
                    .message("Đã xử lý " + processedTargets + "/" + plannedTargets + " mục (tạo " + totalGenerated + " câu hỏi)...")
                    .lastError(lastError)
                    .startedAt(startedAt)
                    .build());

            if (consecutiveFailures >= abortThreshold) {
                log.warn("Aborting remaining chunks for list {} after {} consecutive AI failures.",
                        listId, consecutiveFailures);
                break;
            }

            if (i + 1 < scheduledChunks.size() && delayMs > 0L) {
                pauseBetweenBatchCalls(delayMs);
            }
        }

        return new BatchExecutionOutcome(totalGenerated, hadError, lastProviderModel, lastError);
    }

    private BatchExecutionOutcome executeChunksConcurrently(
            UUID listId,
            UUID userId,
            List<List<QuestionTargetSnapshot>> scheduledChunks,
            QuestionGenerationSource generationSource,
            LocalDateTime startedAt,
            int plannedCalls,
            int plannedTargets,
            int maxConcurrency) {
        Semaphore concurrencySemaphore = new Semaphore(maxConcurrency);
        AtomicInteger totalGenerated = new AtomicInteger(0);
        AtomicInteger completedCalls = new AtomicInteger(0);
        AtomicInteger processedTargets = new AtomicInteger(0);
        AtomicInteger consecutiveFailures = new AtomicInteger(0);
        final int abortThreshold = properties.effectiveConsecutiveFailuresToAbort();
        final long delayMs = properties.effectiveDelayBetweenCallsMs();
        final boolean[] hadError = {false};
        final String[] lastProviderModel = {null};
        final String[] lastError = {null};
        final Object stateLock = new Object();

        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (int i = 0; i < scheduledChunks.size(); i++) {
            List<QuestionTargetSnapshot> chunk = scheduledChunks.get(i);
            final int chunkIndex = i;
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                if (consecutiveFailures.get() >= abortThreshold) {
                    return;
                }
                if (chunkIndex > 0 && delayMs > 0L) {
                    pauseBetweenBatchCalls(Math.min(delayMs, chunkIndex * 1000L));
                }
                if (!quotaService.tryConsumeDailyCall(userId)) {
                    synchronized (stateLock) {
                        hadError[0] = true;
                        lastError[0] = "Đã đạt hạn mức lượt gọi AI trong ngày.";
                    }
                    return;
                }
                boolean acquired = false;
                try {
                    concurrencySemaphore.acquire();
                    acquired = true;
                    if (consecutiveFailures.get() >= abortThreshold) {
                        quotaService.refundDailyCall(userId);
                        return;
                    }
                    ValidatedChunkResult chunkResult = invokeAiForChunk(chunk, generationSource, listId, userId);
                    if (chunkResult.entities().isEmpty()) {
                        quotaService.refundDailyCall(userId);
                    } else {
                        int savedCount = proxy().persistValidatedQuestions(chunkResult.entities());
                        totalGenerated.addAndGet(savedCount);
                    }
                    consecutiveFailures.set(0);
                    synchronized (stateLock) {
                        lastProviderModel[0] = chunkResult.providerModel();
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    quotaService.refundDailyCall(userId);
                } catch (Exception ex) {
                    quotaService.refundDailyCall(userId);
                    consecutiveFailures.incrementAndGet();
                    synchronized (stateLock) {
                        hadError[0] = true;
                        lastError[0] = ex.getMessage();
                    }
                } finally {
                    if (acquired) {
                        concurrencySemaphore.release();
                    }
                    int doneCalls = completedCalls.incrementAndGet();
                    int doneTargets = processedTargets.addAndGet(chunk.size());
                    String providerSnapshot;
                    String errSnapshot;
                    synchronized (stateLock) {
                        providerSnapshot = lastProviderModel[0];
                        errSnapshot = lastError[0];
                    }
                    quotaService.saveJobSnapshot(listId, GenerationJobSnapshot.builder()
                            .state("RUNNING")
                            .plannedCalls(plannedCalls)
                            .completedCalls(doneCalls)
                            .plannedTargets(plannedTargets)
                            .processedTargets(doneTargets)
                            .generatedCount(totalGenerated.get())
                            .lastProviderModel(providerSnapshot)
                            .message("Đã xử lý " + doneTargets + "/" + plannedTargets + " mục...")
                            .lastError(errSnapshot)
                            .startedAt(startedAt)
                            .build());
                }
            }, batchExecutor);
            futures.add(future);
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        return new BatchExecutionOutcome(totalGenerated.get(), hadError[0], lastProviderModel[0], lastError[0]);
    }

    private void pauseBetweenBatchCalls(long delayMs) {
        if (delayMs <= 0L) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    @Transactional
    @Nullable
    public FinalizeLoadResult loadPendingTargetsAndMarkGenerating(UUID listId, boolean ignoreMinThreshold) {
        VocabularyList list = listRepository.findById(listId).orElse(null);
        if (list == null) {
            return null;
        }
        list.setStatus(VocabularyListStatus.GENERATING_QUESTIONS);
        listRepository.save(list);

        List<VocabularyListItem> items = listItemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);
        return buildTargetSnapshots(list, items, ignoreMinThreshold);
    }

    @Transactional(readOnly = true)
    public CoverageSummary computeCoverage(UUID listId) {
        List<VocabularyListItem> items = listItemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);
        return computeCoverageForItems(items);
    }

    @Transactional(readOnly = true)
    public CoverageSummary computeCoverageForItems(Collection<VocabularyListItem> items) {
        if (items == null || items.isEmpty()) {
            return new CoverageSummary(0, 0, 0, 0L, 100);
        }
        Set<UUID> senseIds = new LinkedHashSet<>();
        Set<UUID> idiomIds = new LinkedHashSet<>();
        Set<UUID> pvIds = new LinkedHashSet<>();

        for (VocabularyListItem item : items) {
            Set<UUID> duplicateIds = collectDuplicateSenseIds(item.getVocabulary());
            for (UUID sId : item.getSelectedSenseIds()) {
                if (!duplicateIds.contains(sId)) {
                    senseIds.add(sId);
                }
            }
            idiomIds.addAll(item.getSelectedIdiomIds());
            pvIds.addAll(item.getSelectedPhrasalVerbIds());
        }

        Map<UUID, Long> senseCounts = loadGroupedCounts(senseIds, TargetType.SENSE);
        Map<UUID, Long> idiomCounts = loadGroupedCounts(idiomIds, TargetType.IDIOM);
        Map<UUID, Long> pvCounts = loadGroupedCounts(pvIds, TargetType.PHRASAL_VERB);

        int minSense = properties.effectiveMinQuestionsPerSense();
        int minPhrase = properties.effectiveMinQuestionsPerPhrase();
        int totalTargets = senseIds.size() + idiomIds.size() + pvIds.size();
        int coveredTargets = 0;
        long totalAiQuestions = 0L;

        for (UUID id : senseIds) {
            long count = senseCounts.getOrDefault(id, 0L);
            totalAiQuestions += count;
            if (count >= minSense) {
                coveredTargets++;
            }
        }
        for (UUID id : idiomIds) {
            long count = idiomCounts.getOrDefault(id, 0L);
            totalAiQuestions += count;
            if (count >= minPhrase) {
                coveredTargets++;
            }
        }
        for (UUID id : pvIds) {
            long count = pvCounts.getOrDefault(id, 0L);
            totalAiQuestions += count;
            if (count >= minPhrase) {
                coveredTargets++;
            }
        }

        int remaining = Math.max(0, totalTargets - coveredTargets);
        int coveragePercent = totalTargets == 0 ? 100 : (int) Math.round((coveredTargets * 100.0) / totalTargets);
        return new CoverageSummary(totalTargets, coveredTargets, remaining, totalAiQuestions, coveragePercent);
    }

    private FinalizeLoadResult buildTargetSnapshots(
            VocabularyList list,
            List<VocabularyListItem> items,
            boolean ignoreMinThreshold) {
        Set<UUID> senseIds = new LinkedHashSet<>();
        Set<UUID> idiomIds = new LinkedHashSet<>();
        Set<UUID> pvIds = new LinkedHashSet<>();

        for (VocabularyListItem item : items) {
            Set<UUID> duplicateIds = collectDuplicateSenseIds(item.getVocabulary());
            for (UUID sId : item.getSelectedSenseIds()) {
                if (!duplicateIds.contains(sId)) {
                    senseIds.add(sId);
                }
            }
            idiomIds.addAll(item.getSelectedIdiomIds());
            pvIds.addAll(item.getSelectedPhrasalVerbIds());
        }

        Map<UUID, Long> senseCounts = loadGroupedCounts(senseIds, TargetType.SENSE);
        Map<UUID, Long> idiomCounts = loadGroupedCounts(idiomIds, TargetType.IDIOM);
        Map<UUID, Long> pvCounts = loadGroupedCounts(pvIds, TargetType.PHRASAL_VERB);

        int minSense = properties.effectiveMinQuestionsPerSense();
        int minPhrase = properties.effectiveMinQuestionsPerPhrase();
        int maxSense = properties.effectiveMaxQuestionsPerSense();
        int maxPhrase = properties.effectiveMaxQuestionsPerPhrase();

        List<UUID> pendingSenseIds = new ArrayList<>();
        List<UUID> pendingIdiomIds = new ArrayList<>();
        List<UUID> pendingPvIds = new ArrayList<>();

        int coveredTargets = 0;
        long totalAiQuestions = 0L;
        for (UUID id : senseIds) {
            long c = senseCounts.getOrDefault(id, 0L);
            totalAiQuestions += c;
            if (c >= minSense) {
                coveredTargets++;
            }
            if (ignoreMinThreshold ? c < maxSense : c < minSense) {
                pendingSenseIds.add(id);
            }
        }
        for (UUID id : idiomIds) {
            long c = idiomCounts.getOrDefault(id, 0L);
            totalAiQuestions += c;
            if (c >= minPhrase) {
                coveredTargets++;
            }
            if (ignoreMinThreshold ? c < maxPhrase : c < minPhrase) {
                pendingIdiomIds.add(id);
            }
        }
        for (UUID id : pvIds) {
            long c = pvCounts.getOrDefault(id, 0L);
            totalAiQuestions += c;
            if (c >= minPhrase) {
                coveredTargets++;
            }
            if (ignoreMinThreshold ? c < maxPhrase : c < minPhrase) {
                pendingPvIds.add(id);
            }
        }

        int totalTargets = senseIds.size() + idiomIds.size() + pvIds.size();
        CoverageSummary coverage = new CoverageSummary(
                totalTargets,
                coveredTargets,
                Math.max(0, totalTargets - coveredTargets),
                totalAiQuestions,
                totalTargets == 0 ? 100 : (int) Math.round((coveredTargets * 100.0) / totalTargets)
        );

        int maxTargetsToLoad = properties.effectiveTargetsPerCall() * properties.effectiveMaxCallsPerTrigger();
        List<UUID> cappedSenseIds = pendingSenseIds.subList(0, Math.min(pendingSenseIds.size(), maxTargetsToLoad));
        int remainingCap = Math.max(0, maxTargetsToLoad - cappedSenseIds.size());
        List<UUID> cappedIdiomIds = pendingIdiomIds.subList(0, Math.min(pendingIdiomIds.size(), remainingCap));
        remainingCap = Math.max(0, remainingCap - cappedIdiomIds.size());
        List<UUID> cappedPvIds = pendingPvIds.subList(0, Math.min(pendingPvIds.size(), remainingCap));

        List<QuestionTargetSnapshot> pendingTargets = new ArrayList<>();
        String fallbackCefr = resolveDifficulty(list.getTargetCefr(), "B1");

        if (!cappedSenseIds.isEmpty()) {
            Map<UUID, List<GrammarMultipleChoiceQuestion>> existingBySense = groupQuestionsByTarget(
                    mcqRepository.findBySenseIdIn(cappedSenseIds), TargetType.SENSE);
            Map<UUID, VocabularySense> loadedSenses = new LinkedHashMap<>();
            for (VocabularySense s : senseRepository.findAllById(cappedSenseIds)) {
                loadedSenses.put(s.getId(), s);
            }
            for (UUID sId : cappedSenseIds) {
                VocabularySense sense = loadedSenses.get(sId);
                if (sense == null) {
                    sense = senseRepository.findById(sId).orElse(null);
                }
                if (sense == null || sense.getDuplicateOfSenseId() != null) {
                    continue;
                }
                long existingCount = senseCounts.getOrDefault(sId, 0L);
                int needed = ignoreMinThreshold
                        ? (int) Math.min(2, maxSense - existingCount)
                        : (int) Math.max(1, minSense - existingCount);
                if (needed > 0) {
                    pendingTargets.add(toSenseSnapshot(sense, fallbackCefr, existingCount, needed, maxSense,
                            existingBySense.getOrDefault(sId, List.of())));
                }
            }
        }

        if (!cappedIdiomIds.isEmpty()) {
            Map<UUID, List<GrammarMultipleChoiceQuestion>> existingByIdiom = groupQuestionsByTarget(
                    mcqRepository.findByIdiomIdIn(cappedIdiomIds), TargetType.IDIOM);
            Map<UUID, Idiom> loadedIdioms = new LinkedHashMap<>();
            for (Idiom idm : idiomRepository.findAllById(cappedIdiomIds)) {
                loadedIdioms.put(idm.getId(), idm);
            }
            for (UUID idmId : cappedIdiomIds) {
                Idiom idiom = loadedIdioms.get(idmId);
                if (idiom == null) {
                    idiom = idiomRepository.findById(idmId).orElse(null);
                }
                if (idiom == null) {
                    continue;
                }
                long existingCount = idiomCounts.getOrDefault(idmId, 0L);
                int needed = ignoreMinThreshold
                        ? (int) Math.min(2, maxPhrase - existingCount)
                        : (int) Math.max(1, minPhrase - existingCount);
                if (needed > 0) {
                    pendingTargets.add(toIdiomSnapshot(idiom, fallbackCefr, existingCount, needed, maxPhrase,
                            existingByIdiom.getOrDefault(idmId, List.of())));
                }
            }
        }

        if (!cappedPvIds.isEmpty()) {
            Map<UUID, List<GrammarMultipleChoiceQuestion>> existingByPv = groupQuestionsByTarget(
                    mcqRepository.findByPhrasalVerbIdIn(cappedPvIds), TargetType.PHRASAL_VERB);
            Map<UUID, PhrasalVerb> loadedPvs = new LinkedHashMap<>();
            for (PhrasalVerb pv : phrasalVerbRepository.findAllById(cappedPvIds)) {
                loadedPvs.put(pv.getId(), pv);
            }
            for (UUID pvId : cappedPvIds) {
                PhrasalVerb pv = loadedPvs.get(pvId);
                if (pv == null) {
                    pv = phrasalVerbRepository.findById(pvId).orElse(null);
                }
                if (pv == null) {
                    continue;
                }
                long existingCount = pvCounts.getOrDefault(pvId, 0L);
                int needed = ignoreMinThreshold
                        ? (int) Math.min(2, maxPhrase - existingCount)
                        : (int) Math.max(1, minPhrase - existingCount);
                if (needed > 0) {
                    pendingTargets.add(toPhrasalVerbSnapshot(pv, fallbackCefr, existingCount, needed, maxPhrase,
                            existingByPv.getOrDefault(pvId, List.of())));
                }
            }
        }

        return new FinalizeLoadResult(list.getTitle(), fallbackCefr, pendingTargets, coverage);
    }

    @Transactional
    public void completeFinalizeStatusAndNotify(
            UUID listId,
            int totalGenerated,
            boolean hadError,
            CoverageSummary coverage,
            LocalDateTime startedAt,
            @Nullable String lastProviderModel,
            @Nullable String lastError) {
        VocabularyList list = listRepository.findById(listId).orElse(null);
        if (list == null) {
            return;
        }
        boolean failedCompletely = hadError && totalGenerated == 0 && coverage.remainingTargets() > 0;
        list.setStatus(failedCompletely ? VocabularyListStatus.PARTIAL_ERROR : VocabularyListStatus.ACTIVE);
        listRepository.save(list);

        String jobState = failedCompletely
                ? "FAILED"
                : (coverage.remainingTargets() == 0 ? "COMPLETED" : "PARTIAL");

        String message;
        if (failedCompletely) {
            message = "Tạo câu hỏi AI tạm thất bại (" + StringUtils.defaultIfBlank(lastError, "AI bận") + "). Bạn vẫn có thể ôn tập bằng kho từ điển 0-AI.";
        } else if (coverage.remainingTargets() == 0) {
            message = "Đã hoàn tất bộ câu hỏi AI cho toàn bộ danh sách (tạo mới " + totalGenerated + " câu hỏi).";
        } else {
            message = "Đã tạo " + totalGenerated + " câu hỏi AI. Còn " + coverage.remainingTargets()
                    + " mục chưa đủ câu hỏi — bấm để tạo tiếp hoặc luyện ngay với chế độ 0-AI.";
        }

        GenerationJobSnapshot existingSnap = quotaService.getJobSnapshot(listId);
        quotaService.saveJobSnapshot(listId, GenerationJobSnapshot.builder()
                .state(jobState)
                .plannedCalls(existingSnap != null ? existingSnap.getPlannedCalls() : 1)
                .completedCalls(existingSnap != null ? existingSnap.getCompletedCalls() : (totalGenerated > 0 ? 1 : 0))
                .plannedTargets(existingSnap != null ? existingSnap.getPlannedTargets() : 0)
                .processedTargets(existingSnap != null ? existingSnap.getProcessedTargets() : 0)
                .generatedCount(totalGenerated)
                .lastProviderModel(lastProviderModel)
                .message(message)
                .lastError(lastError)
                .startedAt(startedAt)
                .finishedAt(LocalDateTime.now())
                .build());

        if (list.getOwner() != null && (totalGenerated > 0 || coverage.remainingTargets() == 0)) {
            notificationService.notifyUser(
                    list.getOwner(),
                    UserNotificationType.LIST_QUESTIONS_READY,
                    "Bộ câu hỏi cho danh sách '" + list.getTitle() + "' đã cập nhật!",
                    message,
                    list.getId(),
                    Map.of(
                            "listId", list.getId().toString(),
                            "generatedCount", totalGenerated,
                            "remainingTargets", coverage.remainingTargets(),
                            "hadError", hadError,
                            "generationSource", QuestionGenerationSource.USER_LIST_FINALIZE_AI.name()
                    )
            );
        }
    }

    public int generateMoreForSenseSync(UUID listId, UUID userId, UUID senseId, int count) {
        QuestionTargetSnapshot snapshot = proxy().loadSingleSenseSnapshotForMore(listId, senseId, count);
        return executeSingleTargetMore(listId, userId, snapshot);
    }

    public int generateMoreForIdiomSync(UUID listId, UUID userId, UUID idiomId, int count) {
        QuestionTargetSnapshot snapshot = proxy().loadSingleIdiomSnapshotForMore(listId, idiomId, count);
        return executeSingleTargetMore(listId, userId, snapshot);
    }

    public int generateMoreForPhrasalVerbSync(UUID listId, UUID userId, UUID pvId, int count) {
        QuestionTargetSnapshot snapshot = proxy().loadSinglePhrasalVerbSnapshotForMore(listId, pvId, count);
        return executeSingleTargetMore(listId, userId, snapshot);
    }

    public int runGenerateMoreBulkSync(UUID listId, UUID userId) {
        String lockToken = quotaService.tryAcquireListLockWithToken(listId);
        if (lockToken == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Danh sách đang có tiến trình tạo câu hỏi AI khác.");
        }
        LocalDateTime startedAt = LocalDateTime.now();
        try (var ignored = AiUsageContext.open(userId, AiFeature.CUSTOM_LIST_QUESTION_BATCH)) {
            FinalizeLoadResult loaded = proxy().loadPendingTargetsAndMarkGenerating(listId, true);
            if (loaded == null || loaded.pendingTargets().isEmpty()) {
                return 0;
            }
            List<List<QuestionTargetSnapshot>> chunks = partitionTargets(
                    loaded.pendingTargets(), properties.effectiveTargetsPerCall());
            List<List<QuestionTargetSnapshot>> scheduled = chunks.subList(
                    0, Math.min(chunks.size(), properties.effectiveMaxCallsPerTrigger()));
            int plannedCalls = scheduled.size();
            int plannedTargets = scheduled.stream().mapToInt(List::size).sum();

            BatchExecutionOutcome outcome = executeScheduledChunks(
                    listId,
                    userId,
                    scheduled,
                    QuestionGenerationSource.USER_LIST_MORE_AI,
                    startedAt,
                    plannedCalls,
                    plannedTargets
            );
            CoverageSummary after = proxy().computeCoverage(listId);
            proxy().completeFinalizeStatusAndNotify(
                    listId, outcome.totalGenerated(), outcome.hadError(), after,
                    startedAt, outcome.lastProviderModel(), outcome.lastError());
            return outcome.totalGenerated();
        } finally {
            quotaService.releaseListLock(listId, lockToken);
        }
    }

    private int executeSingleTargetMore(UUID listId, UUID userId, @Nullable QuestionTargetSnapshot snapshot) {
        if (snapshot == null) {
            return 0;
        }
        int maxCap = snapshot.maxCap();
        if (snapshot.existingCount() >= maxCap) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mục này đã đạt số câu hỏi AI tối đa (" + maxCap + " câu).");
        }

        String lockToken = listId != null ? quotaService.tryAcquireListLockWithToken(listId) : "";
        if (lockToken == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Danh sách đang có tiến trình tạo câu hỏi AI khác. Vui lòng chờ hoàn tất.");
        }

        try {
            if (!quotaService.tryConsumeDailyCall(userId)) {
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Bạn đã dùng hết hạn mức tạo câu hỏi AI hôm nay (" + properties.effectiveDailyCallLimit() + " lượt/ngày).");
            }

            try (var ignored = AiUsageContext.open(userId, AiFeature.CUSTOM_LIST_QUESTION_BATCH)) {
                ValidatedChunkResult result = invokeAiForChunk(
                        List.of(snapshot), QuestionGenerationSource.USER_LIST_MORE_AI, listId, userId);
                if (result.entities().isEmpty()) {
                    quotaService.refundDailyCall(userId);
                    return 0;
                }
                return proxy().persistValidatedQuestions(result.entities());
            } catch (ResponseStatusException rse) {
                throw rse;
            } catch (Exception ex) {
                quotaService.refundDailyCall(userId);
                log.warn("AI generate-more failed for target {}: {}", snapshot.targetId(), ex.getMessage());
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Không thể tạo thêm câu hỏi AI lúc này. Vui lòng thử lại sau.");
            }
        } finally {
            if (listId != null) {
                quotaService.releaseListLock(listId, lockToken);
            }
        }
    }

    @Transactional(readOnly = true)
    @Nullable
    public QuestionTargetSnapshot loadSingleSenseSnapshotForMore(UUID listId, UUID senseId, int count) {
        VocabularySense sense = senseRepository.findById(senseId).orElse(null);
        if (sense == null) {
            return null;
        }
        if (sense.getDuplicateOfSenseId() != null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Nét nghĩa này là bản trùng lặp, không cần tạo câu hỏi AI riêng.");
        }
        VocabularyList list = listId != null ? listRepository.findById(listId).orElse(null) : null;
        String fallbackCefr = resolveDifficulty(list != null ? list.getTargetCefr() : null, "B1");
        List<GrammarMultipleChoiceQuestion> existing = mcqRepository.findBySenseIdIn(List.of(senseId));
        long existingCount = existing.size();
        int maxCap = properties.effectiveMaxQuestionsPerSense();
        int remainingRoom = (int) Math.max(0, maxCap - existingCount);
        int bounded = Math.max(1, Math.min(count, Math.max(1, Math.min(6, remainingRoom))));
        return toSenseSnapshot(sense, fallbackCefr, existingCount, bounded, maxCap, existing);
    }

    @Transactional(readOnly = true)
    @Nullable
    public QuestionTargetSnapshot loadSingleIdiomSnapshotForMore(UUID listId, UUID idiomId, int count) {
        Idiom idiom = idiomRepository.findById(idiomId).orElse(null);
        if (idiom == null) {
            return null;
        }
        VocabularyList list = listId != null ? listRepository.findById(listId).orElse(null) : null;
        String fallbackCefr = resolveDifficulty(list != null ? list.getTargetCefr() : null, "B1");
        List<GrammarMultipleChoiceQuestion> existing = mcqRepository.findByIdiomIdIn(List.of(idiomId));
        long existingCount = existing.size();
        int maxCap = properties.effectiveMaxQuestionsPerPhrase();
        int remainingRoom = (int) Math.max(0, maxCap - existingCount);
        int bounded = Math.max(1, Math.min(count, Math.max(1, Math.min(4, remainingRoom))));
        return toIdiomSnapshot(idiom, fallbackCefr, existingCount, bounded, maxCap, existing);
    }

    @Transactional(readOnly = true)
    @Nullable
    public QuestionTargetSnapshot loadSinglePhrasalVerbSnapshotForMore(UUID listId, UUID pvId, int count) {
        PhrasalVerb pv = phrasalVerbRepository.findById(pvId).orElse(null);
        if (pv == null) {
            return null;
        }
        VocabularyList list = listId != null ? listRepository.findById(listId).orElse(null) : null;
        String fallbackCefr = resolveDifficulty(list != null ? list.getTargetCefr() : null, "B1");
        List<GrammarMultipleChoiceQuestion> existing = mcqRepository.findByPhrasalVerbIdIn(List.of(pvId));
        long existingCount = existing.size();
        int maxCap = properties.effectiveMaxQuestionsPerPhrase();
        int remainingRoom = (int) Math.max(0, maxCap - existingCount);
        int bounded = Math.max(1, Math.min(count, Math.max(1, Math.min(4, remainingRoom))));
        return toPhrasalVerbSnapshot(pv, fallbackCefr, existingCount, bounded, maxCap, existing);
    }

    private ValidatedChunkResult invokeAiForChunk(
            List<QuestionTargetSnapshot> chunk,
            QuestionGenerationSource generationSource,
            UUID listId,
            UUID userId) {
        String userPrompt = buildChunkPrompt(chunk);
        List<String> providerOrder = properties.effectiveProviderOrder();

        AiCallResult<AiMcqBatchResponse> callResult = AiUsageContext.withFeature(
                userId,
                AiFeature.CUSTOM_LIST_QUESTION_BATCH,
                () -> aiCoreClient.callAndValidateWithMetadata(
                        providerOrder,
                        MCQ_SYSTEM_PROMPT,
                        userPrompt,
                        AiMcqBatchResponse.class,
                        raw -> {
                            if (raw == null || raw.getQuestions() == null || raw.getQuestions().isEmpty()) {
                                throw new IllegalArgumentException("AI returned empty MCQ batch");
                            }
                            return raw;
                        }
                ));

        List<GrammarMultipleChoiceQuestion> entities = validateAndBuildEntities(
                callResult.data().getQuestions(),
                chunk,
                generationSource,
                callResult.providerModel(),
                listId,
                userId
        );
        return new ValidatedChunkResult(entities, callResult.providerModel());
    }

    private String buildChunkPrompt(List<QuestionTargetSnapshot> chunk) {
        StringBuilder sb = new StringBuilder();
        sb.append("Generate multiple-choice questions for the following ")
                .append(chunk.size())
                .append(chunk.size() == 1 ? " target:\n\n" : " targets:\n\n");

        for (int i = 0; i < chunk.size(); i++) {
            QuestionTargetSnapshot target = chunk.get(i);
            List<McqQuestionCategory> categories = determineTargetCategories(target, target.neededCount());
            sb.append("### Target ").append(i + 1).append('\n');
            sb.append("targetId: ").append(target.targetId()).append('\n');
            sb.append("Target Type: ").append(target.targetType().name()).append('\n');
            if (target.targetType() == TargetType.SENSE) {
                sb.append("Target Word: ").append(target.headword()).append('\n');
                sb.append("Word Forms: ").append(target.wordForms()).append('\n');
                sb.append("Part of Speech: ").append(StringUtils.defaultString(target.partOfSpeech())).append('\n');
            } else {
                sb.append("Target Phrase: ").append(target.displayTarget()).append('\n');
                sb.append("Headword: ").append(target.headword()).append('\n');
            }
            sb.append("CEFR Level: ").append(target.cefrLevel()).append('\n');
            sb.append("Definition (EN): ").append(StringUtils.defaultString(target.definitionEn())).append('\n');
            sb.append("Definition (VN): ").append(StringUtils.defaultString(target.definitionVn())).append('\n');
            if (StringUtils.isNotBlank(target.usageContextVn())) {
                sb.append("Usage Context (VN): ").append(target.usageContextVn()).append('\n');
            }
            if (!target.examples().isEmpty()) {
                sb.append("Examples: ");
                for (int e = 0; e < target.examples().size(); e++) {
                    if (e > 0) sb.append(" | ");
                    sb.append(target.examples().get(e).en());
                }
                sb.append('\n');
            }
            if (!target.collocations().isEmpty()) {
                sb.append("Collocations: ").append(target.collocations()).append('\n');
            }
            if (!target.synonyms().isEmpty()) {
                sb.append("Synonyms: ").append(target.synonyms()).append('\n');
            }
            if (!target.antonyms().isEmpty()) {
                sb.append("Antonyms: ").append(target.antonyms()).append('\n');
            }
            if (!target.relatedWords().isEmpty()) {
                sb.append("Related Words (great for CONFUSING_NUANCE distractors): ")
                        .append(target.relatedWords().stream()
                                .map(rw -> StringUtils.isNotBlank(rw.meaningVn())
                                        ? rw.word() + " (" + rw.meaningVn() + ")"
                                        : rw.word())
                                .toList())
                        .append('\n');
            }
            sb.append("Requested Categories: ").append(categories).append('\n');
            sb.append("Requested Count: ").append(target.neededCount()).append('\n');
            sb.append("EXISTING QUESTIONS (DO NOT DUPLICATE): ").append(target.existingSentences()).append("\n\n");
        }
        return sb.toString();
    }

    private List<GrammarMultipleChoiceQuestion> validateAndBuildEntities(
            List<AiMcqItem> items,
            List<QuestionTargetSnapshot> chunk,
            QuestionGenerationSource generationSource,
            @Nullable String providerModel,
            UUID listId,
            UUID userId) {
        Map<String, QuestionTargetSnapshot> targetsById = new HashMap<>();
        for (QuestionTargetSnapshot t : chunk) {
            targetsById.put(t.targetId().toLowerCase(Locale.ROOT), t);
        }
        QuestionTargetSnapshot singleTargetFallback = chunk.size() == 1 ? chunk.get(0) : null;

        List<GrammarMultipleChoiceQuestion> entities = new ArrayList<>();
        Set<String> seenHashes = new HashSet<>();

        for (AiMcqItem item : items) {
            if (item == null || StringUtils.isBlank(item.getQuestionText())
                    || item.getOptions() == null || item.getOptions().size() < 4
                    || StringUtils.isBlank(item.getCorrectAnswer())) {
                continue;
            }

            QuestionTargetSnapshot target = resolveTarget(item.getTargetId(), targetsById, singleTargetFallback);
            if (target == null) {
                continue;
            }

            List<String> cleanedOptions = cleanDistinctOptions(item.getOptions());
            if (cleanedOptions.size() != 4) {
                continue;
            }

            int correctIdx = findCorrectOptionIndex(cleanedOptions, item.getCorrectAnswer().trim());
            if (correctIdx < 0) {
                continue;
            }
            String canonicalCorrect = cleanedOptions.get(correctIdx);

            String normalizedQuestion = normalizeBlankRuns(item.getQuestionText().trim());
            McqQuestionCategory category = resolveCategory(
                    item.getQuestionCategory(), target.targetType() != TargetType.SENSE);

            if (BLANK_CATEGORIES.contains(category)) {
                boolean isBlankQuestion = normalizedQuestion.contains("____");
                if (category != McqQuestionCategory.IDIOM_PHRASAL_VERB && !isBlankQuestion) {
                    continue;
                }
                if (isBlankQuestion && containsSpoilerWord(normalizedQuestion, canonicalCorrect)) {
                    continue;
                }
            }

            String completed = StringUtils.isNotBlank(item.getCompletedSentence())
                    ? item.getCompletedSentence().trim()
                    : normalizedQuestion.replace("____", canonicalCorrect).trim();

            String contentHash = computeContentHash(completed, canonicalCorrect);
            if (!seenHashes.add(contentHash)) {
                continue;
            }

            String difficulty = resolveDifficulty(item.getDifficulty(), target.cefrLevel());

            try {
                String optionsJson = objectMapper.writeValueAsString(cleanedOptions);
                Vocabulary vocabRef = Vocabulary.builder().id(target.vocabularyId()).build();
                VocabularySense senseRef = target.targetType() == TargetType.SENSE
                        ? VocabularySense.builder().id(target.rawTargetId()).build()
                        : null;
                Idiom idiomRef = target.targetType() == TargetType.IDIOM
                        ? Idiom.builder().id(target.rawTargetId()).build()
                        : null;
                PhrasalVerb pvRef = target.targetType() == TargetType.PHRASAL_VERB
                        ? PhrasalVerb.builder().id(target.rawTargetId()).build()
                        : null;

                GrammarMultipleChoiceQuestion entity = GrammarMultipleChoiceQuestion.builder()
                        .vocabulary(vocabRef)
                        .sense(senseRef)
                        .idiom(idiomRef)
                        .phrasalVerb(pvRef)
                        .grammarTopic(StringUtils.isNotBlank(item.getGrammarTopic())
                                ? item.getGrammarTopic().trim()
                                : category.name().toLowerCase(Locale.ROOT))
                        .questionCategory(category)
                        .generationSource(generationSource)
                        .aiProviderModel(StringUtils.left(StringUtils.trimToNull(providerModel), 100))
                        .difficulty(difficulty)
                        .questionText(normalizedQuestion)
                        .optionsJson(optionsJson)
                        .correctIndex((short) correctIdx)
                        .correctAnswer(canonicalCorrect)
                        .completedSentence(completed)
                        .explanationEn(StringUtils.isNotBlank(item.getExplanationEn())
                                ? item.getExplanationEn().trim()
                                : completed)
                        .explanationVn(StringUtils.defaultString(item.getExplanationVn()).trim())
                        .contentHash(contentHash)
                        .sourceListId(listId)
                        .createdByUserId(userId)
                        .build();

                entities.add(entity);
            } catch (Exception ex) {
                log.warn("Skipping invalid MCQ item for target {}: {}", target.targetId(), ex.getMessage());
            }
        }
        return entities;
    }

    public int persistValidatedQuestions(List<GrammarMultipleChoiceQuestion> entities) {
        if (entities == null || entities.isEmpty()) {
            return 0;
        }
        int savedCount = 0;
        for (GrammarMultipleChoiceQuestion entity : entities) {
            try {
                if (proxy().persistSingleValidatedQuestion(entity)) {
                    savedCount++;
                }
            } catch (DataIntegrityViolationException dive) {
                log.debug("Skipping duplicate/soft-deleted MCQ contentHash {}: {}",
                        entity.getContentHash(), dive.getMessage());
            }
        }
        return savedCount;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean persistSingleValidatedQuestion(GrammarMultipleChoiceQuestion entity) {
        String hash = entity.getContentHash();
        if (mcqRepository.existsByContentHash(hash) || mcqRepository.countAnyByContentHashNative(hash) > 0L) {
            return false;
        }
        attachManagedReferences(entity);
        mcqRepository.save(entity);
        return true;
    }

    private void attachManagedReferences(GrammarMultipleChoiceQuestion entity) {
        if (entity.getSense() != null && entity.getSense().getId() != null) {
            VocabularySense sense = senseRepository.findById(entity.getSense().getId()).orElse(null);
            if (sense != null) {
                entity.setSense(sense);
                if (sense.getVocabulary() != null) {
                    entity.setVocabulary(sense.getVocabulary());
                }
            }
        } else if (entity.getIdiom() != null && entity.getIdiom().getId() != null) {
            Idiom idiom = idiomRepository.findById(entity.getIdiom().getId()).orElse(null);
            if (idiom != null) {
                entity.setIdiom(idiom);
                if (idiom.getVocabulary() != null) {
                    entity.setVocabulary(idiom.getVocabulary());
                }
            }
        } else if (entity.getPhrasalVerb() != null && entity.getPhrasalVerb().getId() != null) {
            PhrasalVerb pv = phrasalVerbRepository.findById(entity.getPhrasalVerb().getId()).orElse(null);
            if (pv != null) {
                entity.setPhrasalVerb(pv);
                if (pv.getVocabulary() != null) {
                    entity.setVocabulary(pv.getVocabulary());
                }
            }
        }
    }

    @Nullable
    private QuestionTargetSnapshot resolveTarget(
            @Nullable String rawTargetId,
            Map<String, QuestionTargetSnapshot> targetsById,
            @Nullable QuestionTargetSnapshot singleTargetFallback) {
        if (StringUtils.isNotBlank(rawTargetId)) {
            QuestionTargetSnapshot match = targetsById.get(rawTargetId.trim().toLowerCase(Locale.ROOT));
            if (match != null) {
                return match;
            }
        }
        return singleTargetFallback;
    }

    private static List<String> cleanDistinctOptions(List<String> rawOptions) {
        List<String> distinct = new ArrayList<>(4);
        Set<String> seenLower = new HashSet<>();
        for (String opt : rawOptions) {
            if (StringUtils.isBlank(opt)) {
                continue;
            }
            String trimmed = opt.trim();
            if (seenLower.add(trimmed.toLowerCase(Locale.ROOT))) {
                distinct.add(trimmed);
            }
            if (distinct.size() == 4) {
                break;
            }
        }
        return distinct;
    }

    private static int findCorrectOptionIndex(List<String> options, String correctAnswer) {
        int exactIdx = options.indexOf(correctAnswer);
        if (exactIdx >= 0) {
            return exactIdx;
        }
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).equalsIgnoreCase(correctAnswer)) {
                return i;
            }
        }
        return -1;
    }

    private static String normalizeBlankRuns(String questionText) {
        return BLANK_RUNS_PATTERN.matcher(questionText).replaceAll("____");
    }

    static boolean containsSpoilerWord(String questionText, String answer) {
        if (StringUtils.isBlank(questionText) || StringUtils.isBlank(answer)) {
            return false;
        }
        Pattern spoilerPattern = Pattern.compile(
                "(?i)(?<!\\w)" + Pattern.quote(answer.trim()) + "(?!\\w)");
        return spoilerPattern.matcher(questionText).find();
    }

    private QuestionTargetSnapshot toSenseSnapshot(
            VocabularySense sense,
            String fallbackCefr,
            long existingCount,
            int neededCount,
            int maxCap,
            List<GrammarMultipleChoiceQuestion> existingQuestions) {
        Vocabulary vocab = sense.getVocabulary();
        List<String> wordForms = extractWordForms(vocab);
        List<ExampleInfo> examples = extractSenseExamples(sense);
        List<String> syns = sense.getSynonyms() != null
                ? sense.getSynonyms().stream().map(SenseSynonym::getSynonymWord).filter(StringUtils::isNotBlank).toList()
                : List.of();
        List<String> ants = sense.getAntonyms() != null
                ? sense.getAntonyms().stream().map(SenseAntonym::getAntonymWord).filter(StringUtils::isNotBlank).toList()
                : List.of();
        List<String> cols = sense.getCollocations() != null
                ? sense.getCollocations().stream().map(SenseCollocation::getCollocationWord).filter(StringUtils::isNotBlank).toList()
                : List.of();
        List<RelatedWordInfo> related = extractRelatedWords(sense);

        return new QuestionTargetSnapshot(
                sense.getId().toString(),
                sense.getId(),
                TargetType.SENSE,
                vocab != null ? vocab.getId() : null,
                vocab != null ? vocab.getWord() : "",
                vocab != null ? vocab.getWord() : "",
                wordForms,
                sense.getPartOfSpeech(),
                resolveDifficulty(sense.getCefrLevel(), fallbackCefr),
                sense.getDefinitionEn(),
                sense.getDefinitionVn(),
                sense.getUsageContextVn(),
                examples,
                syns,
                ants,
                cols,
                related,
                existingCount,
                neededCount,
                maxCap,
                extractExistingSentences(existingQuestions),
                extractCoveredCategories(existingQuestions)
        );
    }

    private QuestionTargetSnapshot toIdiomSnapshot(
            Idiom idiom,
            String fallbackCefr,
            long existingCount,
            int neededCount,
            int maxCap,
            List<GrammarMultipleChoiceQuestion> existingQuestions) {
        Vocabulary vocab = idiom.getVocabulary();
        List<ExampleInfo> examples = StringUtils.isNotBlank(idiom.getExample())
                ? List.of(new ExampleInfo(idiom.getExample().trim(), StringUtils.trimToNull(idiom.getExampleVn())))
                : List.of();

        return new QuestionTargetSnapshot(
                idiom.getId().toString(),
                idiom.getId(),
                TargetType.IDIOM,
                vocab != null ? vocab.getId() : null,
                vocab != null ? vocab.getWord() : "",
                idiom.getPhrase(),
                List.of(),
                "idiom",
                fallbackCefr,
                idiom.getDefinition(),
                idiom.getDefinitionVn(),
                idiom.getUsageContextVn(),
                examples,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                existingCount,
                neededCount,
                maxCap,
                extractExistingSentences(existingQuestions),
                extractCoveredCategories(existingQuestions)
        );
    }

    private QuestionTargetSnapshot toPhrasalVerbSnapshot(
            PhrasalVerb pv,
            String fallbackCefr,
            long existingCount,
            int neededCount,
            int maxCap,
            List<GrammarMultipleChoiceQuestion> existingQuestions) {
        Vocabulary vocab = pv.getVocabulary();
        List<ExampleInfo> examples = StringUtils.isNotBlank(pv.getExample())
                ? List.of(new ExampleInfo(pv.getExample().trim(), StringUtils.trimToNull(pv.getExampleVn())))
                : List.of();

        return new QuestionTargetSnapshot(
                pv.getId().toString(),
                pv.getId(),
                TargetType.PHRASAL_VERB,
                vocab != null ? vocab.getId() : null,
                vocab != null ? vocab.getWord() : "",
                pv.getPhrase(),
                List.of(),
                "phrasal verb",
                fallbackCefr,
                pv.getDefinition(),
                pv.getDefinitionVn(),
                pv.getUsageContextVn(),
                examples,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                existingCount,
                neededCount,
                maxCap,
                extractExistingSentences(existingQuestions),
                extractCoveredCategories(existingQuestions)
        );
    }

    private List<String> extractWordForms(@Nullable Vocabulary vocab) {
        if (vocab == null) {
            return List.of();
        }
        if (vocab.getWordForms() != null && !vocab.getWordForms().isEmpty()) {
            return vocab.getWordForms().stream().filter(StringUtils::isNotBlank).distinct().toList();
        }
        if (StringUtils.isNotBlank(vocab.getWordFormsJson())) {
            try {
                List<String> parsed = objectMapper.readValue(
                        vocab.getWordFormsJson(), new TypeReference<List<String>>() {});
                return parsed.stream().filter(StringUtils::isNotBlank).distinct().toList();
            } catch (Exception ignored) {
                // ignore malformed legacy word_forms_json
            }
        }
        return List.of();
    }

    private static List<ExampleInfo> extractSenseExamples(VocabularySense sense) {
        List<ExampleInfo> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (StringUtils.isNotBlank(sense.getExampleEn())) {
            String en = sense.getExampleEn().trim();
            seen.add(en.toLowerCase(Locale.ROOT));
            result.add(new ExampleInfo(en, StringUtils.trimToNull(sense.getExampleVn())));
        }
        if (sense.getExtraExamples() != null) {
            for (Map<String, String> ex : sense.getExtraExamples()) {
                if (ex == null || StringUtils.isBlank(ex.get("en"))) {
                    continue;
                }
                String en = ex.get("en").trim();
                if (seen.add(en.toLowerCase(Locale.ROOT))) {
                    result.add(new ExampleInfo(en, StringUtils.trimToNull(ex.get("vn"))));
                }
                if (result.size() >= 2) {
                    break;
                }
            }
        }
        return result;
    }

    private static List<RelatedWordInfo> extractRelatedWords(VocabularySense sense) {
        if (sense.getRelatedWords() == null || sense.getRelatedWords().isEmpty()) {
            return List.of();
        }
        List<RelatedWordInfo> list = new ArrayList<>();
        for (Map<String, String> rw : sense.getRelatedWords()) {
            if (rw == null || StringUtils.isBlank(rw.get("word"))) {
                continue;
            }
            list.add(new RelatedWordInfo(rw.get("word").trim(), StringUtils.trimToNull(rw.get("meaningVn"))));
            if (list.size() >= 5) {
                break;
            }
        }
        return list;
    }

    private static List<String> extractExistingSentences(List<GrammarMultipleChoiceQuestion> existing) {
        return existing.stream()
                .map(GrammarMultipleChoiceQuestion::getCompletedSentence)
                .filter(StringUtils::isNotBlank)
                .limit(12)
                .toList();
    }

    private static Set<McqQuestionCategory> extractCoveredCategories(List<GrammarMultipleChoiceQuestion> existing) {
        Set<McqQuestionCategory> cats = EnumSet.noneOf(McqQuestionCategory.class);
        for (GrammarMultipleChoiceQuestion q : existing) {
            if (q.getQuestionCategory() != null) {
                cats.add(q.getQuestionCategory());
            }
        }
        return cats;
    }

    private static Set<UUID> collectDuplicateSenseIds(@Nullable Vocabulary vocab) {
        if (vocab == null || vocab.getSenses() == null) {
            return Set.of();
        }
        Set<UUID> duplicates = new HashSet<>();
        for (VocabularySense s : vocab.getSenses()) {
            if (s.getId() != null && s.getDuplicateOfSenseId() != null) {
                duplicates.add(s.getId());
            }
        }
        return duplicates;
    }

    private Map<UUID, Long> loadGroupedCounts(Set<UUID> ids, TargetType type) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = switch (type) {
            case SENSE -> mcqRepository.countGroupedBySenseIdIn(ids);
            case IDIOM -> mcqRepository.countGroupedByIdiomIdIn(ids);
            case PHRASAL_VERB -> mcqRepository.countGroupedByPhrasalVerbIdIn(ids);
        };
        Map<UUID, Long> map = new HashMap<>();
        if (rows != null) {
            for (Object[] row : rows) {
                if (row != null && row.length >= 2 && row[0] instanceof UUID id && row[1] instanceof Number num) {
                    map.put(id, num.longValue());
                }
            }
        }
        return map;
    }

    private static Map<UUID, List<GrammarMultipleChoiceQuestion>> groupQuestionsByTarget(
            List<GrammarMultipleChoiceQuestion> questions, TargetType type) {
        Map<UUID, List<GrammarMultipleChoiceQuestion>> map = new HashMap<>();
        if (questions == null) {
            return map;
        }
        for (GrammarMultipleChoiceQuestion q : questions) {
            UUID key = switch (type) {
                case SENSE -> q.getSense() != null ? q.getSense().getId() : null;
                case IDIOM -> q.getIdiom() != null ? q.getIdiom().getId() : null;
                case PHRASAL_VERB -> q.getPhrasalVerb() != null ? q.getPhrasalVerb().getId() : null;
            };
            if (key != null) {
                map.computeIfAbsent(key, k -> new ArrayList<>()).add(q);
            }
        }
        return map;
    }

    private static List<List<QuestionTargetSnapshot>> partitionTargets(
            List<QuestionTargetSnapshot> items, int chunkSize) {
        List<List<QuestionTargetSnapshot>> partitions = new ArrayList<>();
        for (int i = 0; i < items.size(); i += chunkSize) {
            partitions.add(items.subList(i, Math.min(i + chunkSize, items.size())));
        }
        return partitions;
    }

    private static McqQuestionCategory resolveCategory(@Nullable String raw, boolean isPhrase) {
        if (isPhrase) {
            return McqQuestionCategory.IDIOM_PHRASAL_VERB;
        }
        if (StringUtils.isNotBlank(raw)) {
            try {
                return McqQuestionCategory.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // fall back to CONTEXTUAL_CLOZE
            }
        }
        return McqQuestionCategory.CONTEXTUAL_CLOZE;
    }

    private static String resolveDifficulty(@Nullable String raw, @Nullable String fallbackCefr) {
        if (StringUtils.isNotBlank(raw) && VALID_CEFR.contains(raw.trim().toUpperCase(Locale.ROOT))) {
            return raw.trim().toUpperCase(Locale.ROOT);
        }
        if (StringUtils.isNotBlank(fallbackCefr) && VALID_CEFR.contains(fallbackCefr.trim().toUpperCase(Locale.ROOT))) {
            return fallbackCefr.trim().toUpperCase(Locale.ROOT);
        }
        return "B1";
    }

    public static String computeContentHash(String completedSentence, String correctAnswer) {
        try {
            String payload = completedSentence.trim().toLowerCase(Locale.ROOT)
                    + "::" + correctAnswer.trim().toLowerCase(Locale.ROOT);
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }
}
