package com.parrotalk.backend.service;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.VocabularyCrawlStatus;
import com.parrotalk.backend.constant.VocabularyListStatus;
import com.parrotalk.backend.constant.VocabularyListVisibility;
import com.parrotalk.backend.constant.VocabularyLookupStreamConstants;
import com.parrotalk.backend.dto.lookup.CrawlResponse;
import com.parrotalk.backend.dto.lookup.CurationResult;
import com.parrotalk.backend.dto.lookup.LookupProgressEvent;
import com.parrotalk.backend.dto.lookup.PronunciationSummary;
import com.parrotalk.backend.dto.lookup.RateLimitResult;
import com.parrotalk.backend.dto.lookup.ResolvedDbMatch;
import com.parrotalk.backend.dto.lookup.ResolvedTargetList;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyRequest;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyResponse;
import com.parrotalk.backend.dto.lookup.SharedLookupResult;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.SenseAntonym;
import com.parrotalk.backend.entity.SenseCollocation;
import com.parrotalk.backend.entity.SenseSynonym;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.RateLimitExceededException;
import com.parrotalk.backend.exception.VocabularyNotFoundException;
import com.parrotalk.backend.ratelimit.VocabularyLookupRateLimiter;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import com.parrotalk.backend.util.WordNormalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates interactive vocabulary lookup across curated database cache hits,
 * in-place AI curation for raw database entries, and external dictionary crawling
 * with single-flight deduplication, plus saving looked-up words to user lists.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VocabularyLookupService {

    /** Default title for automatically created user vocabulary lists */
    public static final String DEFAULT_LIST_TITLE = "Từ vựng của tôi";

    /** Fallback data source label when none is stored */
    private static final String DEFAULT_DATA_SOURCE = "IMPORT_JSON";

    /** Source option identifier for items saved via interactive lookup */
    private static final String SOURCE_OPTION_LOOKUP_CURATED = "LOOKUP_CURATED";

    /** Initial mastery status for newly saved vocabulary list items */
    private static final String DEFAULT_MASTERY_STATUS = "NEW";

    /** Repository for vocabulary entries */
    private final VocabularyRepository vocabularyRepository;

    /** Repository for user vocabulary lists */
    private final VocabularyListRepository listRepository;

    /** Repository for user vocabulary list items */
    private final VocabularyListItemRepository itemRepository;

    /** Synchronous HTTP client for the external vocabulary crawler */
    private final VocabCrawlerHttpClient crawlerHttpClient;

    /** Service for AI-curating raw or crawled vocabulary entries */
    private final VocabularyLookupCurationService curationService;

    /** Per-user rate limiter for cache-miss vocabulary lookups */
    private final VocabularyLookupRateLimiter rateLimiter;

    /** TTS service used to resolve playable pronunciation audio URLs */
    private final WritingTtsService writingTtsService;

    /** Normalizer and validator for lookup word inputs */
    private final WordNormalizer wordNormalizer;

    /** Transactional read-only helper service for DB matching and DTO mapping */
    private final VocabularyLookupReadService lookupReadService;

    /** Active single-flight lookup operations keyed by canonical lookup key */
    private final ConcurrentHashMap<String, InFlightEntry> inFlightLookups =
            new ConcurrentHashMap<>();

    /**
     * Looks up a vocabulary word synchronously without streaming progress callbacks.
     *
     * @param rawWord         raw word submitted by the user
     * @param requestedListId optional vocabulary list ID to check membership
     * @param user            authenticated user
     * @return full lookup response payload
     */
    public VocabularyLookupResponse lookup(
            String rawWord,
            @Nullable UUID requestedListId,
            User user) {
        return lookup(rawWord, requestedListId, user, null);
    }

    /**
     * Looks up a vocabulary word across DB cache, in-place AI curation, and external dictionary crawling,
     * coalescing concurrent cache misses via single-flight deduplication.
     *
     * @param rawWord          raw word submitted by the user
     * @param requestedListId  optional vocabulary list ID to check membership
     * @param user             authenticated user
     * @param progressConsumer optional callback receiving lookup progress events
     * @return full lookup response payload
     */
    public VocabularyLookupResponse lookup(
            String rawWord,
            @Nullable UUID requestedListId,
            User user,
            @Nullable Consumer<LookupProgressEvent> progressConsumer) {

        String normalized = wordNormalizer.normalizeAndValidate(rawWord);

        emitProgress(
                progressConsumer,
                VocabularyLookupStreamConstants.STEP_LOOKUP_DB,
                VocabularyLookupStreamConstants.MSG_LOOKUP_DB);

        // Check database cache first (exact match -> possessive strip -> word-form alias)
        Optional<ResolvedDbMatch> cachedVocabularyMatch = lookupReadService.resolveInDatabase(normalized);
        if (cachedVocabularyMatch.isPresent() && cachedVocabularyMatch.get().aiCurated()) {
            ResolvedDbMatch match = cachedVocabularyMatch.get();
            VocabularyLookupResponse response = lookupReadService.loadAndMapResponse(
                    match.vocabularyId(), match.matchedFrom(), null, requestedListId, user);
            emitProgress(
                    progressConsumer,
                    VocabularyLookupStreamConstants.STEP_DONE,
                    VocabularyLookupStreamConstants.MSG_DONE);
            return response;
        }

        // Note: cachedVocabularyMatch can still be present here when the DB row exists but is not yet AI-curated.
        // Keying by canonical normalizedWord coalesces concurrent requests for inflected forms (e.g. "stories" and "story").
        String singleFlightKey = cachedVocabularyMatch.map(m -> "vocab:" + m.normalizedWord())
                .orElse("word:" + normalized);

        // Coalesced single-flight waiters do not double-burn user quota
        if (!inFlightLookups.containsKey(singleFlightKey)) {
            RateLimitResult rl = rateLimiter.tryConsume(user.getId());
            if (!rl.allowed()) {
                throw new RateLimitExceededException(
                        rl.retryAfterSeconds(),
                        "You have looked up too many new words. Please try again in " + rl.retryAfterSeconds() + " seconds.");
            }
        }

        SharedLookupResult sharedResult = executeSingleFlight(singleFlightKey, progressConsumer, broadcast -> {
            // Double-check DB in case an earlier flight just finished
            Optional<ResolvedDbMatch> recheck = lookupReadService.resolveInDatabase(normalized);
            if (recheck.isPresent()) {
                ResolvedDbMatch match = recheck.get();
                if (match.aiCurated()) {
                    return SharedLookupResult.found(match.vocabularyId(), match.matchedFrom(), true, null);
                }
                // Existing raw DB entry: curate in-place with a single LLM call
                broadcast.accept(
                        VocabularyLookupStreamConstants.STEP_CURATING_AI,
                        VocabularyLookupStreamConstants.MSG_CURATING_AI);
                CurationResult curated = curationService.curateExistingVocabulary(match.vocabularyId());
                return SharedLookupResult.found(curated.vocabularyId(), match.matchedFrom(), curated.aiCurated(), curated.notice());
            }

            // Cache miss: crawl external dictionary, then curate with a single LLM call if found
            broadcast.accept(
                    VocabularyLookupStreamConstants.STEP_CRAWLING,
                    VocabularyLookupStreamConstants.MSG_CRAWLING);
            CrawlResponse crawlResponse;
            try {
                crawlResponse = crawlerHttpClient.crawlWord(normalized);
            } catch (RuntimeException ex) {
                return SharedLookupResult.error(ErrorCode.VOCABULARY_CRAWLER_UNAVAILABLE.getMessage());
            }

            if (crawlResponse.isNotFound()) {
                List<String> suggestions = lookupReadService.findSuggestions(normalized);
                return SharedLookupResult.notFound(suggestions);
            }
            if (!crawlResponse.isSuccess()) {
                String errMsg = StringUtils.defaultIfBlank(
                        crawlResponse.error(),
                        ErrorCode.VOCABULARY_CRAWL_FAILED.getMessage());
                return SharedLookupResult.error(errMsg);
            }

            broadcast.accept(
                    VocabularyLookupStreamConstants.STEP_CURATING_AI,
                    VocabularyLookupStreamConstants.MSG_CURATING_AI);
            CurationResult curated = curationService.curateAndPersistCrawledWord(normalized, crawlResponse);
            return SharedLookupResult.found(curated.vocabularyId(), null, curated.aiCurated(), curated.notice());
        });

        return switch (sharedResult.status()) {
            case FOUND -> {
                VocabularyLookupResponse response = lookupReadService.loadAndMapResponse(
                        sharedResult.vocabularyId(),
                        sharedResult.matchedFrom(),
                        sharedResult.notice(),
                        requestedListId,
                        user);
                emitProgress(
                        progressConsumer,
                        VocabularyLookupStreamConstants.STEP_DONE,
                        VocabularyLookupStreamConstants.MSG_DONE);
                yield response;
            }
            case NOT_FOUND -> throw new VocabularyNotFoundException(
                    rawWord,
                    sharedResult.suggestions(),
                    ErrorCode.VOCABULARY_NOT_FOUND.getMessage());
            case ERROR -> throw new ParroTalkException(
                    StringUtils.defaultIfBlank(sharedResult.errorMessage(), ErrorCode.VOCABULARY_LOOKUP_ERROR.getMessage()),
                    ErrorCode.VOCABULARY_LOOKUP_ERROR.name(),
                    ErrorCode.VOCABULARY_LOOKUP_ERROR.getHttpStatus());
        };
    }

    /**
     * Saves or upserts a looked-up vocabulary item into an owned list (or default {@code "Từ vựng của tôi"}).
     * Never triggers MCQ question batch generation.
     *
     * @param user    authenticated user
     * @param request save vocabulary request payload
     * @return saved item and target list metadata
     */
    @Transactional
    public SaveLookupVocabularyResponse saveLookedUpVocabulary(User user, SaveLookupVocabularyRequest request) {
        if (request == null || request.vocabularyId() == null) {
            throw new ParroTalkException(
                    "vocabularyId is required",
                    ErrorCode.VALIDATION_ERROR.name(),
                    HttpStatus.BAD_REQUEST);
        }

        // Load target vocabulary graph and collect valid child IDs for ownership validation
        Vocabulary vocab = vocabularyRepository.findByIdWithGraph(request.vocabularyId())
                .orElseThrow(() -> new ParroTalkException(
                        ErrorCode.VOCABULARY_NOT_FOUND.getMessage(),
                        ErrorCode.VOCABULARY_NOT_FOUND.name(),
                        ErrorCode.VOCABULARY_NOT_FOUND.getHttpStatus()));

        Set<UUID> validSenseIds = vocab.getSenses().stream()
                .map(VocabularySense::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> validIdiomIds = vocab.getIdioms().stream()
                .map(Idiom::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> validPvIds = vocab.getPhrasalVerbs().stream()
                .map(PhrasalVerb::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // Validate and deduplicate selected items, requiring at least one selection
        List<UUID> selectedSenses = validateAndDeduplicateIds(request.selectedSenseIds(), validSenseIds, "selectedSenseIds");
        List<UUID> selectedIdioms = validateAndDeduplicateIds(request.selectedIdiomIds(), validIdiomIds, "selectedIdiomIds");
        List<UUID> selectedPvs = validateAndDeduplicateIds(request.selectedPhrasalVerbIds(), validPvIds, "selectedPhrasalVerbIds");

        if (selectedSenses.isEmpty() && selectedIdioms.isEmpty() && selectedPvs.isEmpty()) {
            throw new ParroTalkException(
                    ErrorCode.VOCABULARY_SAVE_SELECTION_REQUIRED.getMessage(),
                    ErrorCode.VALIDATION_ERROR.name(),
                    ErrorCode.VOCABULARY_SAVE_SELECTION_REQUIRED.getHttpStatus());
        }

        // Resolve target list and upsert the item by (listId, normalizedWord)
        ResolvedTargetList resolvedList = resolveOrCreateTargetList(user, request.listId(), request.newListTitle());
        VocabularyList targetList = resolvedList.list();

        Optional<VocabularyListItem> existingItemOpt = itemRepository
                .findByVocabularyListIdAndNormalizedWord(targetList.getId(), vocab.getNormalizedWord());
        boolean updatedExistingItem = existingItemOpt.isPresent();
        VocabularyListItem item = existingItemOpt.orElseGet(() -> VocabularyListItem.builder()
                .vocabularyList(targetList)
                .normalizedWord(vocab.getNormalizedWord())
                .build());

        item.setVocabulary(vocab);
        item.setRawWord(vocab.getWord());
        item.setSourceOption(SOURCE_OPTION_LOOKUP_CURATED);
        item.setCrawlStatus(VocabularyCrawlStatus.COMPLETED);
        item.setCrawlErrorMessage(null);
        item.setSelectedSenseIds(selectedSenses);
        item.setSelectedIdiomIds(selectedIdioms);
        item.setSelectedPhrasalVerbIds(selectedPvs);
        item.setUserNote(StringUtils.trimToNull(request.userNote()));

        VocabularyListItem savedItem = itemRepository.save(item);
        VocabularyListItemDto itemDto = mapSavedItemToDto(savedItem, vocab);
        int selectedCount = selectedSenses.size() + selectedIdioms.size() + selectedPvs.size();
        return new SaveLookupVocabularyResponse(
                targetList.getId(),
                targetList.getTitle(),
                resolvedList.createdNewList(),
                updatedExistingItem,
                selectedCount,
                itemDto
        );
    }

    /**
     * Resolves an existing owned target list or creates a new/default list for saving vocabulary.
     *
     * @param user            authenticated user
     * @param requestedListId optional existing list ID
     * @param newListTitle    optional title for a newly created list
     * @return resolved {@link ResolvedTargetList}
     */
    private ResolvedTargetList resolveOrCreateTargetList(User user, @Nullable UUID requestedListId, @Nullable String newListTitle) {
        // Case 1: Explicit target list ID provided -> verify existence and ownership
        if (requestedListId != null) {
            VocabularyList existing = listRepository.findById(requestedListId)
                    .orElseThrow(() -> new ParroTalkException(
                            ErrorCode.VOCABULARY_LIST_NOT_FOUND.getMessage(),
                            ErrorCode.VOCABULARY_LIST_NOT_FOUND.name(),
                            ErrorCode.VOCABULARY_LIST_NOT_FOUND.getHttpStatus()));
            if (existing.getOwner() == null || !user.getId().equals(existing.getOwner().getId())) {
                throw new ParroTalkException(
                        ErrorCode.VOCABULARY_LIST_FORBIDDEN.getMessage(),
                        ErrorCode.VOCABULARY_LIST_FORBIDDEN.name(),
                        ErrorCode.VOCABULARY_LIST_FORBIDDEN.getHttpStatus());
            }
            return new ResolvedTargetList(existing, false);
        }

        // Case 2: New list title provided -> create a private list on the fly
        if (StringUtils.isNotBlank(newListTitle)) {
            VocabularyList created = VocabularyList.builder()
                    .owner(user)
                    .title(newListTitle.trim())
                    .visibility(VocabularyListVisibility.PRIVATE)
                    .status(VocabularyListStatus.DRAFT)
                    .shareToken(generateShareToken())
                    .build();
            return new ResolvedTargetList(listRepository.save(created), true);
        }

        // Case 3: No list specified -> reuse user's default list or create one
        List<VocabularyList> myLists = listRepository.findByOwnerIdOrderByCreatedAtDesc(user.getId());
        for (VocabularyList list : myLists) {
            if (list.getTitle() != null && DEFAULT_LIST_TITLE.equalsIgnoreCase(list.getTitle().trim())) {
                return new ResolvedTargetList(list, false);
            }
        }

        VocabularyList defaultList = VocabularyList.builder()
                .owner(user)
                .title(DEFAULT_LIST_TITLE)
                .visibility(VocabularyListVisibility.PRIVATE)
                .status(VocabularyListStatus.DRAFT)
                .shareToken(generateShareToken())
                .build();
        return new ResolvedTargetList(listRepository.save(defaultList), true);
    }

    /**
     * Validates that all requested UUIDs belong to {@code validIds} and removes duplicates while preserving order.
     *
     * @param requested requested item UUIDs
     * @param validIds  set of valid UUIDs belonging to the target vocabulary
     * @param fieldName request field name for error reporting
     * @return deduplicated list of validated UUIDs
     */
    private static List<UUID> validateAndDeduplicateIds(
            @Nullable List<UUID> requested,
            Set<UUID> validIds,
            String fieldName) {
        if (requested == null || requested.isEmpty()) {
            return List.of();
        }
        Set<UUID> deduped = new LinkedHashSet<>();
        for (UUID id : requested) {
            if (id == null) {
                continue;
            }
            if (!validIds.contains(id)) {
                throw new ParroTalkException(
                        "Invalid ID in " + fieldName + ": " + id + " does not belong to target vocabulary.",
                        ErrorCode.VALIDATION_ERROR.name(),
                        HttpStatus.BAD_REQUEST);
            }
            deduped.add(id);
        }
        return new ArrayList<>(deduped);
    }

    /**
     * Maps a saved {@link VocabularyListItem} and its {@link Vocabulary} into a {@link VocabularyListItemDto}.
     *
     * @param item  persisted vocabulary list item
     * @param vocab associated vocabulary entity
     * @return mapped {@link VocabularyListItemDto}
     */
    private VocabularyListItemDto mapSavedItemToDto(VocabularyListItem item, Vocabulary vocab) {
        List<VocabularyListItemDto.SenseOptionDto> senses = vocab.getSenses().stream()
                .map(s -> new VocabularyListItemDto.SenseOptionDto(
                        s.getId(),
                        s.getPartOfSpeech(),
                        s.getCefrLevel(),
                        s.getDefinitionEn(),
                        s.getDefinitionVn(),
                        s.getExampleEn(),
                        s.getExampleVn(),
                        s.getSynonyms().stream().map(SenseSynonym::getSynonymWord).toList(),
                        s.getAntonyms().stream().map(SenseAntonym::getAntonymWord).toList(),
                        s.getCollocations().stream().map(SenseCollocation::getCollocationWord).toList(),
                        s.getTopic() != null ? s.getTopic().getName() : null,
                        s.getDataSource() != null ? s.getDataSource().name() : DEFAULT_DATA_SOURCE,
                        0L,
                        Boolean.TRUE.equals(s.getIsRecommended()),
                        s.getUsageContextVn(),
                        s.getExtraExamples() != null
                                ? s.getExtraExamples().stream()
                                        .filter(Objects::nonNull)
                                        .map(ex -> new VocabularyListItemDto.ExampleItemDto(ex.get("en"), ex.get("vn")))
                                        .filter(ex -> StringUtils.isNotBlank(ex.en()))
                                        .toList()
                                : List.of(),
                        s.getCollocations().stream()
                                .map(c -> new VocabularyListItemDto.CollocationItemDto(c.getCollocationWord(), c.getCollocationVn()))
                                .toList(),
                        s.getSynonyms().stream()
                                .map(syn -> new VocabularyListItemDto.RelatedWordItemDto(syn.getSynonymWord(), syn.getSynonymVn()))
                                .toList(),
                        s.getAntonyms().stream()
                                .map(ant -> new VocabularyListItemDto.RelatedWordItemDto(ant.getAntonymWord(), ant.getAntonymVn()))
                                .toList()
                ))
                .toList();

        List<VocabularyListItemDto.PhraseOptionDto> idioms = vocab.getIdioms().stream()
                .map(idm -> new VocabularyListItemDto.PhraseOptionDto(
                        idm.getId(),
                        idm.getPhrase(),
                        idm.getDefinition(),
                        idm.getDefinitionVn(),
                        idm.getExample(),
                        idm.getExampleVn(),
                        idm.getDataSource() != null ? idm.getDataSource().name() : DEFAULT_DATA_SOURCE,
                        0L,
                        Boolean.TRUE.equals(idm.getIsRecommended()),
                        idm.getUsageContextVn()
                ))
                .toList();

        List<VocabularyListItemDto.PhraseOptionDto> pvs = vocab.getPhrasalVerbs().stream()
                .map(pv -> new VocabularyListItemDto.PhraseOptionDto(
                        pv.getId(),
                        pv.getPhrase(),
                        pv.getDefinition(),
                        pv.getDefinitionVn(),
                        pv.getExample(),
                        pv.getExampleVn(),
                        pv.getDataSource() != null ? pv.getDataSource().name() : DEFAULT_DATA_SOURCE,
                        0L,
                        Boolean.TRUE.equals(pv.getIsRecommended()),
                        pv.getUsageContextVn()
                ))
                .toList();

        PronunciationSummary pronSummary = resolvePronunciationSummary(vocab);
        return new VocabularyListItemDto(
                item.getId(),
                vocab.getId(),
                item.getRawWord(),
                item.getNormalizedWord(),
                vocab.getCommonMeaningVn(),
                vocab.getDataSource() != null ? vocab.getDataSource().name() : null,
                item.getSourceOption(),
                item.getCrawlStatus().name(),
                item.getCrawlErrorMessage(),
                item.getUserNote(),
                item.getSelectedSenseIds(),
                item.getSelectedIdiomIds(),
                item.getSelectedPhrasalVerbIds(),
                senses,
                idioms,
                pvs,
                DEFAULT_MASTERY_STATUS,
                0,
                0,
                pronSummary.phoneticUk(),
                pronSummary.phoneticUs(),
                pronSummary.audioUkUrl(),
                pronSummary.audioUsUrl()
        );
    }

    /**
     * Resolves UK/US IPA phonetics and playable audio URLs for the given vocabulary.
     *
     * @param vocab vocabulary entity
     * @return resolved {@link PronunciationSummary}
     */
    private PronunciationSummary resolvePronunciationSummary(@Nullable Vocabulary vocab) {
        if (vocab == null) {
            return new PronunciationSummary(null, null, null, null);
        }
        String phoneticUk = null;
        String phoneticUs = null;
        String audioUkUrl = null;
        String audioUsUrl = null;
        // Extract UK/US IPA and audio URLs from stored pronunciations
        if (vocab.getPronunciations() != null) {
            for (VocabularyPronunciation p : vocab.getPronunciations()) {
                if (p.getAccent() == null) {
                    continue;
                }
                String accent = p.getAccent().trim().toUpperCase(Locale.ROOT);
                if ("UK".equals(accent) || "GB".equals(accent) || "EN-GB".equals(accent) || "EN_GB".equals(accent)) {
                    if (phoneticUk == null && StringUtils.isNotBlank(p.getIpa())) {
                        phoneticUk = p.getIpa().trim();
                    }
                    if (audioUkUrl == null) {
                        audioUkUrl = writingTtsService.resolvePronunciationAudioUrl(vocab.getWord(), "UK", p.getAudioUrl());
                    }
                } else if ("US".equals(accent) || "EN-US".equals(accent) || "EN_US".equals(accent)) {
                    if (phoneticUs == null && StringUtils.isNotBlank(p.getIpa())) {
                        phoneticUs = p.getIpa().trim();
                    }
                    if (audioUsUrl == null) {
                        audioUsUrl = writingTtsService.resolvePronunciationAudioUrl(vocab.getWord(), "US", p.getAudioUrl());
                    }
                }
            }
        }

        // Fall back to synthesized TTS endpoints if either accent audio is still missing
        if (StringUtils.isNotBlank(vocab.getWord())) {
            if (audioUkUrl == null) {
                audioUkUrl = writingTtsService.resolvePronunciationAudioUrl(vocab.getWord(), "UK", null);
            }
            if (audioUsUrl == null) {
                audioUsUrl = writingTtsService.resolvePronunciationAudioUrl(vocab.getWord(), "US", null);
            }
        }
        return new PronunciationSummary(phoneticUk, phoneticUs, audioUkUrl, audioUsUrl);
    }

    /**
     * Coalesces concurrent lookup requests for the same normalized key into a single in-flight execution.
     *
     * @param key              canonical single-flight key
     * @param progressConsumer optional progress listener
     * @param work             lookup execution supplier receiving a progress broadcast callback
     * @return shared lookup result
     */
    private SharedLookupResult executeSingleFlight(
            String key,
            @Nullable Consumer<LookupProgressEvent> progressConsumer,
            Function<BiConsumer<String, String>, SharedLookupResult> work) {
        InFlightEntry newEntry = new InFlightEntry();
        InFlightEntry existingEntry = inFlightLookups.putIfAbsent(key, newEntry);
        if (existingEntry != null) {
            existingEntry.registerListener(progressConsumer);
            try {
                return existingEntry.future.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return SharedLookupResult.error(ErrorCode.VOCABULARY_LOOKUP_ERROR.getMessage());
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                log.warn("Coalesced single-flight lookup failed for key '{}': {}", key,
                        cause != null ? cause.getMessage() : e.getMessage(), cause);
                return SharedLookupResult.error(ErrorCode.VOCABULARY_LOOKUP_ERROR.getMessage());
            }
        }

        newEntry.registerListener(progressConsumer);
        try {
            SharedLookupResult result = work.apply(newEntry::broadcast);
            newEntry.future.complete(result);
            return result;
        } catch (Throwable t) {
            newEntry.future.completeExceptionally(t);
            if (t instanceof RuntimeException re) {
                throw re;
            }
            if (t instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Lookup failed", t);
        } finally {
            inFlightLookups.remove(key, newEntry);
        }
    }

    /**
     * Tracks an active single-flight lookup future and broadcasts progress events to coalesced listeners.
     *
     * @author MinhTuMTN
     */
    private static final class InFlightEntry {
        /** Future completed with the shared lookup result */
        private final CompletableFuture<SharedLookupResult> future = new CompletableFuture<>();

        /** Registered progress listeners for coalesced callers */
        private final CopyOnWriteArrayList<Consumer<LookupProgressEvent>> listeners = new CopyOnWriteArrayList<>();

        /** Most recent progress event replayed to late-joining callers */
        private volatile LookupProgressEvent latestEvent;

        /**
         * Registers a progress listener and replays the latest progress event if available.
         *
         * @param listener optional progress consumer
         */
        void registerListener(@Nullable Consumer<LookupProgressEvent> listener) {
            if (listener == null) {
                return;
            }
            listeners.add(listener);
            LookupProgressEvent current = latestEvent;
            if (current != null) {
                emitProgress(listener, current.step(), current.message());
            }
        }

        /**
         * Broadcasts a progress event to all registered listeners.
         *
         * @param step    stage identifier
         * @param message localized progress message
         */
        void broadcast(String step, String message) {
            LookupProgressEvent event = new LookupProgressEvent(step, message);
            this.latestEvent = event;
            for (Consumer<LookupProgressEvent> listener : listeners) {
                emitProgress(listener, step, message);
            }
        }
    }

    /**
     * Safely emits a progress event to a listener without propagating callback exceptions.
     *
     * @param consumer optional progress listener
     * @param step     stage identifier
     * @param message  localized progress message
     */
    private static void emitProgress(@Nullable Consumer<LookupProgressEvent> consumer, String step, String message) {
        if (consumer != null) {
            try {
                consumer.accept(new LookupProgressEvent(step, message));
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Generates a random share token for newly created private vocabulary lists.
     *
     * @return generated share token string
     */
    private static String generateShareToken() {
        return "pt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }
}
