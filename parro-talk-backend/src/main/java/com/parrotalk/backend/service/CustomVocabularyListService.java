package com.parrotalk.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.CustomListQuestionProperties;
import com.parrotalk.backend.constant.UserNotificationType;
import com.parrotalk.backend.constant.VocabularyCrawlStatus;
import com.parrotalk.backend.constant.VocabularyListStatus;
import com.parrotalk.backend.constant.VocabularyListVisibility;
import com.parrotalk.backend.dto.vocablist.AddVocabularyListItemRequest;
import com.parrotalk.backend.dto.vocablist.CreateVocabularyListRequest;
import com.parrotalk.backend.dto.vocablist.CustomListGenerationStatusDto;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeQuestionDto;
import com.parrotalk.backend.dto.vocablist.GenerateMoreQuestionsRequest;
import com.parrotalk.backend.dto.vocablist.ShareVocabularyListRequest;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerRequest;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerResponse;
import com.parrotalk.backend.dto.vocablist.UpdateVocabularyListItemSelectionsRequest;
import com.parrotalk.backend.dto.vocablist.VocabularyListDetailDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListSummaryDto;
import com.parrotalk.backend.entity.GrammarMultipleChoiceQuestion;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.SenseAntonym;
import com.parrotalk.backend.entity.SenseCollocation;
import com.parrotalk.backend.entity.SenseSynonym;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.UserVocabularyListProgress;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularyListShare;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.GrammarMultipleChoiceQuestionRepository;
import com.parrotalk.backend.repository.UserRepository;
import com.parrotalk.backend.repository.UserVocabularyListProgressRepository;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularyListShareRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import com.parrotalk.backend.service.CustomListQuestionBatchService.CoverageSummary;
import com.parrotalk.backend.service.CustomListQuestionQuotaService.GenerationJobSnapshot;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * Service managing user custom vocabulary lists, item curation/selection, sharing, cloning,
 * AI question generation controls, SRS summary reporting, and learner mastery progress.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
public class CustomVocabularyListService {

    /** Source options for adding words to a custom list */
    private static final String SOURCE_DB_EXISTING = "DB_EXISTING";
    private static final String SOURCE_EXTERNAL_CRAWL = "EXTERNAL_CRAWL";

    /** Share role, category filters, and defaults */
    private static final String ROLE_VIEWER = "VIEWER";
    private static final String CATEGORY_ALL = "ALL";
    private static final String DEFAULT_DATA_SOURCE = "IMPORT_JSON";
    private static final String DEFAULT_QUESTION_CATEGORY = "GRAMMAR_PATTERN";
    private static final String DEFAULT_GENERATION_SOURCE = "PIPELINE_BATCH";
    private static final String GENERATION_SOURCE_MORE_AI = "USER_LIST_MORE_AI";
    private static final String MASTERY_NEW = "NEW";
    private static final String SHARE_TOKEN_PREFIX = "pt_";
    private static final String ACCENT_UK = "UK";
    private static final String ACCENT_US = "US";
    private static final int SEARCH_PAGE_SIZE = 10;
    private static final int MAX_PRACTICE_LIMIT = 100;
    private static final int DEFAULT_MORE_QUESTIONS_COUNT = 3;

    /** Repository for custom vocabulary lists */
    private final VocabularyListRepository listRepository;

    /** Repository for items within custom vocabulary lists */
    private final VocabularyListItemRepository itemRepository;

    /** Repository for user-to-user list sharing records */
    private final VocabularyListShareRepository shareRepository;

    /** Repository for learner practice progress per list item */
    private final UserVocabularyListProgressRepository progressRepository;

    /** Repository for dictionary vocabularies */
    private final VocabularyRepository vocabularyRepository;

    /** Repository for generated grammar/vocabulary multiple-choice questions */
    private final GrammarMultipleChoiceQuestionRepository mcqRepository;

    /** Repository for user lookups when sharing lists */
    private final UserRepository userRepository;

    /** RabbitMQ producer dispatching asynchronous external vocabulary crawl jobs */
    private final VocabCrawlTaskProducer crawlTaskProducer;

    /** Batch AI question generation service */
    private final CustomListQuestionBatchService questionBatchService;

    /** User notification service */
    private final UserNotificationService notificationService;

    /** Read-only transactional delegate for preloading ownership/sense IDs off AI calls */
    private final CustomVocabularyListReadService readService;

    /** Shared Spring Jackson object mapper */
    private final ObjectMapper objectMapper;

    /** Optional TTS pronunciation URL resolver */
    @Nullable
    private final WritingTtsService writingTtsService;

    private final CustomListSrsService srsService;
    private final CustomListQuestionQuotaService quotaService;
    private final CustomListQuestionProperties questionProperties;
    @Nullable
    private final CustomListPracticeService practiceService;

    @Autowired
    public CustomVocabularyListService(
            VocabularyListRepository listRepository,
            VocabularyListItemRepository itemRepository,
            VocabularyListShareRepository shareRepository,
            UserVocabularyListProgressRepository progressRepository,
            VocabularyRepository vocabularyRepository,
            GrammarMultipleChoiceQuestionRepository mcqRepository,
            UserRepository userRepository,
            VocabCrawlTaskProducer crawlTaskProducer,
            CustomListQuestionBatchService questionBatchService,
            UserNotificationService notificationService,
            CustomVocabularyListReadService readService,
            ObjectMapper objectMapper,
            @Autowired(required = false) @Nullable WritingTtsService writingTtsService,
            CustomListSrsService srsService,
            CustomListQuestionQuotaService quotaService,
            CustomListQuestionProperties questionProperties,
            CustomListPracticeService practiceService) {
        this.listRepository = listRepository;
        this.itemRepository = itemRepository;
        this.shareRepository = shareRepository;
        this.progressRepository = progressRepository;
        this.vocabularyRepository = vocabularyRepository;
        this.mcqRepository = mcqRepository;
        this.userRepository = userRepository;
        this.crawlTaskProducer = crawlTaskProducer;
        this.questionBatchService = questionBatchService;
        this.notificationService = notificationService;
        this.readService = readService;
        this.objectMapper = objectMapper;
        this.writingTtsService = writingTtsService;
        this.srsService = srsService != null ? srsService : new CustomListSrsService();
        this.questionProperties = questionProperties != null ? questionProperties : new CustomListQuestionProperties();
        this.quotaService = quotaService != null
                ? quotaService
                : new CustomListQuestionQuotaService(this.questionProperties, objectMapper, null);
        this.practiceService = practiceService;
    }

    /**
     * Backward-compatible constructor for tests not injecting SRS/quota/practice beans directly.
     */
    public CustomVocabularyListService(
            VocabularyListRepository listRepository,
            VocabularyListItemRepository itemRepository,
            VocabularyListShareRepository shareRepository,
            UserVocabularyListProgressRepository progressRepository,
            VocabularyRepository vocabularyRepository,
            GrammarMultipleChoiceQuestionRepository mcqRepository,
            UserRepository userRepository,
            VocabCrawlTaskProducer crawlTaskProducer,
            CustomListQuestionBatchService questionBatchService,
            UserNotificationService notificationService,
            CustomVocabularyListReadService readService,
            ObjectMapper objectMapper,
            @Nullable WritingTtsService writingTtsService) {
        this(
                listRepository,
                itemRepository,
                shareRepository,
                progressRepository,
                vocabularyRepository,
                mcqRepository,
                userRepository,
                crawlTaskProducer,
                questionBatchService,
                notificationService,
                readService,
                objectMapper,
                writingTtsService,
                new CustomListSrsService(),
                new CustomListQuestionQuotaService(new CustomListQuestionProperties(), objectMapper, null),
                new CustomListQuestionProperties(),
                null
        );
    }

    /**
     * Creates a new custom vocabulary list owned by the authenticated user.
     *
     * @param user    authenticated owner
     * @param request list creation payload
     * @return created list summary DTO
     */
    @Transactional
    public VocabularyListSummaryDto createList(User user, CreateVocabularyListRequest request) {
        requireUser(user);
        VocabularyListVisibility visibility = VocabularyListVisibility.PRIVATE;
        if (StringUtils.isNotBlank(request.visibility())) {
            try {
                visibility = VocabularyListVisibility.valueOf(request.visibility().trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // Default to PRIVATE when an unsupported visibility string is provided
            }
        }

        VocabularyList list = VocabularyList.builder()
                .owner(user)
                .title(request.title().trim())
                .description(request.description() != null ? request.description().trim() : null)
                .targetCefr(request.targetCefr() != null ? request.targetCefr().trim() : null)
                .visibility(visibility)
                .status(VocabularyListStatus.DRAFT)
                .shareToken(generateShareToken())
                .build();

        VocabularyList saved = listRepository.save(list);
        return toSummaryDto(saved, user, 0);
    }

    /**
     * Returns all vocabulary lists owned by the user with batch-counted item totals.
     *
     * @param user authenticated user
     * @return list summaries ordered newest first
     */
    @Transactional(readOnly = true)
    public List<VocabularyListSummaryDto> getMyLists(User user) {
        requireUser(user);
        List<VocabularyList> myLists = listRepository.findByOwnerIdOrderByCreatedAtDesc(user.getId());
        return mapListsWithBatchCounts(myLists, user);
    }

    /**
     * Returns all vocabulary lists shared directly with the user.
     *
     * @param user authenticated user
     * @return shared list summaries ordered newest first
     */
    @Transactional(readOnly = true)
    public List<VocabularyListSummaryDto> getSharedWithMeLists(User user) {
        requireUser(user);
        List<VocabularyListShare> shares = shareRepository.findBySharedWithUserIdOrderByCreatedAtDesc(user.getId());
        List<VocabularyList> sharedLists = shares.stream()
                .map(VocabularyListShare::getVocabularyList)
                .filter(Objects::nonNull)
                .toList();
        return mapListsWithBatchCounts(sharedLists, user);
    }

    /**
     * Returns both owned lists and shared-with-me lists in one payload using batch item counts.
     *
     * @param user authenticated user
     * @return map containing {@code myLists} and {@code sharedWithMe}
     */
    @Transactional(readOnly = true)
    public Map<String, List<VocabularyListSummaryDto>> getMyAndSharedLists(User user) {
        requireUser(user);
        List<VocabularyList> myLists = listRepository.findByOwnerIdOrderByCreatedAtDesc(user.getId());
        List<VocabularyList> sharedLists = shareRepository.findBySharedWithUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(VocabularyListShare::getVocabularyList)
                .filter(Objects::nonNull)
                .toList();

        List<VocabularyList> combined = new ArrayList<>(myLists.size() + sharedLists.size());
        combined.addAll(myLists);
        combined.addAll(sharedLists);
        Map<UUID, ListSummaryMetrics> metricsByList = loadSummaryMetrics(combined, user);

        List<VocabularyListSummaryDto> myDtos = myLists.stream()
                .map(l -> toSummaryDto(l, user, metricsByList.get(l.getId())))
                .toList();
        List<VocabularyListSummaryDto> sharedDtos = sharedLists.stream()
                .map(l -> toSummaryDto(l, user, metricsByList.get(l.getId())))
                .toList();

        return Map.of(
                "myLists", myDtos,
                "sharedWithMe", sharedDtos
        );
    }

    /**
     * Retrieves detailed items, shared users, MCQ counts, and learner SM-2 progress for an accessible list.
     *
     * @param user       authenticated user
     * @param listId     list UUID
     * @param shareToken optional share token
     * @return detailed list DTO
     */
    @Transactional(readOnly = true)
    public VocabularyListDetailDto getListDetail(User user, UUID listId, @Nullable String shareToken) {
        requireUser(user);
        VocabularyList list = findAccessibleList(user, listId, shareToken);
        List<VocabularyListItem> items = itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);
        List<VocabularyListShare> shares = shareRepository.findByVocabularyListIdOrderByCreatedAtDesc(listId);
        List<UserVocabularyListProgress> progresses = progressRepository.findByUserIdAndVocabularyListId(user.getId(), listId);

        Map<UUID, UserVocabularyListProgress> progressByItemId = new HashMap<>();
        for (UserVocabularyListProgress p : progresses) {
            if (p.getListItem() != null && p.getListItem().getId() != null) {
                progressByItemId.put(p.getListItem().getId(), p);
            }
        }

        Map<UUID, Long> mcqCounts = preloadMcqCountsForItems(items);
        List<VocabularyListItemDto> itemDtos = items.stream()
                .map(item -> toItemDto(item, progressByItemId.get(item.getId()), mcqCounts))
                .toList();

        LocalDateTime now = LocalDateTime.now();
        int playableCount = 0;
        int dueCount = 0;
        int newCount = 0;
        int learningCount = 0;
        int reviewingCount = 0;
        int masteredCount = 0;
        for (VocabularyListItem item : items) {
            if (item.getCrawlStatus() == VocabularyCrawlStatus.FAILED) {
                continue;
            }
            playableCount++;
            UserVocabularyListProgress p = progressByItemId.get(item.getId());
            if (srsService.isDue(p, now)) {
                dueCount++;
            }
            String mastery = p != null && p.getMasteryLevel() != null ? p.getMasteryLevel() : MASTERY_NEW;
            switch (mastery) {
                case CustomListSrsService.MASTERY_MASTERED -> masteredCount++;
                case CustomListSrsService.MASTERY_REVIEWING -> reviewingCount++;
                case CustomListSrsService.MASTERY_LEARNING -> learningCount++;
                default -> newCount++;
            }
        }
        int masteryPercent = playableCount == 0 ? 0 : (int) Math.round((masteredCount * 100.0) / playableCount);

        List<VocabularyListDetailDto.SharedUserDto> sharedUserDtos = shares.stream()
                .filter(s -> s.getSharedWithUser() != null)
                .map(s -> new VocabularyListDetailDto.SharedUserDto(
                        s.getSharedWithUser().getId(),
                        s.getSharedWithUser().getEmail(),
                        s.getSharedWithUser().getDisplayUsername(),
                        s.getSharedWithUser().getFullName(),
                        s.getRole()
                ))
                .toList();

        boolean isOwner = list.getOwner() != null && user.getId().equals(list.getOwner().getId());
        return new VocabularyListDetailDto(
                list.getId(),
                list.getTitle(),
                list.getDescription(),
                list.getTargetCefr(),
                list.getVisibility().name(),
                list.getStatus().name(),
                isOwner || list.getVisibility() == VocabularyListVisibility.SHARED_LINK ? list.getShareToken() : null,
                list.getClonedFromListId(),
                list.getOwner() != null ? list.getOwner().getFullName() : "",
                isOwner,
                sharedUserDtos,
                itemDtos,
                list.getCreatedAt(),
                list.getUpdatedAt(),
                dueCount,
                newCount,
                learningCount,
                reviewingCount,
                masteredCount,
                masteryPercent
        );
    }

    /**
     * Searches existing dictionary entries by normalized word prefix.
     *
     * @param query search prefix
     * @return up to 10 matching vocabulary items mapped to {@link VocabularyListItemDto}
     */
    @Transactional(readOnly = true)
    public List<VocabularyListItemDto> searchWords(@Nullable String query) {
        if (StringUtils.isBlank(query)) {
            return List.of();
        }
        String cleanQuery = query.trim().toLowerCase(Locale.ROOT);
        Pageable pageable = PageRequest.of(0, SEARCH_PAGE_SIZE);
        Page<Vocabulary> page = vocabularyRepository.findByNormalizedWordStartingWith(cleanQuery, pageable);

        List<Vocabulary> vocabs = page.getContent();
        Map<UUID, Long> mcqCounts = preloadMcqCounts(vocabs);

        return vocabs.stream()
                .map(v -> {
                    VocabularyListItem mockItem = VocabularyListItem.builder()
                            .id(UUID.randomUUID())
                            .vocabulary(v)
                            .rawWord(v.getWord())
                            .normalizedWord(v.getNormalizedWord())
                            .sourceOption(SOURCE_DB_EXISTING)
                            .crawlStatus(VocabularyCrawlStatus.COMPLETED)
                            .build();
                    return toItemDto(mockItem, null, mcqCounts);
                })
                .toList();
    }

    /**
     * Adds one or more words to an owned vocabulary list using batch DB lookups and dispatches
     * external crawl jobs only after the surrounding transaction commits.
     *
     * @param user    authenticated owner
     * @param listId  target list UUID
     * @param request words and source option request
     * @return added or updated list items
     */
    @Transactional
    public List<VocabularyListItemDto> addWordsToList(User user, UUID listId, AddVocabularyListItemRequest request) {
        requireUser(user);
        VocabularyList list = requireOwnedList(user, listId);

        String option = StringUtils.isNotBlank(request.sourceOption())
                ? request.sourceOption().trim().toUpperCase(Locale.ROOT)
                : SOURCE_DB_EXISTING;
        boolean forceExternalCrawl = SOURCE_EXTERNAL_CRAWL.equals(option);

        List<String> wordsToAdd = new ArrayList<>(request.resolveWords());
        if (wordsToAdd.isEmpty() && request.vocabularyId() != null) {
            vocabularyRepository.findById(request.vocabularyId())
                    .ifPresent(v -> wordsToAdd.add(v.getWord()));
        }
        if (wordsToAdd.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách từ không được để trống");
        }

        // Collect clean input words and batch-load existing list items + dictionary matches before looping
        List<String> cleanWords = wordsToAdd.stream()
                .filter(StringUtils::isNotBlank)
                .map(String::trim)
                .toList();
        if (cleanWords.isEmpty()) {
            return List.of();
        }

        List<String> normalizedWords = cleanWords.stream()
                .map(w -> w.toLowerCase(Locale.ROOT))
                .distinct()
                .toList();

        Map<String, VocabularyListItem> existingByWord = new HashMap<>();
        for (VocabularyListItem existing : itemRepository.findByVocabularyListIdAndNormalizedWordIn(listId, normalizedWords)) {
            if (existing.getNormalizedWord() != null) {
                existingByWord.put(existing.getNormalizedWord().toLowerCase(Locale.ROOT), existing);
            }
        }

        Map<String, Vocabulary> dbVocabByWord = new HashMap<>();
        if (!forceExternalCrawl) {
            for (Vocabulary vocab : vocabularyRepository.findByNormalizedWordIn(normalizedWords)) {
                if (vocab.getNormalizedWord() != null) {
                    dbVocabByWord.put(vocab.getNormalizedWord().toLowerCase(Locale.ROOT), vocab);
                }
            }
        }

        List<VocabularyListItem> resultItems = new ArrayList<>();
        List<Runnable> afterCommitCrawlTasks = new ArrayList<>();

        for (String cleanWord : cleanWords) {
            String normalizedWord = cleanWord.toLowerCase(Locale.ROOT);
            VocabularyListItem existingItem = existingByWord.get(normalizedWord);
            if (existingItem != null) {
                if (forceExternalCrawl) {
                    existingItem.setSourceOption(SOURCE_EXTERNAL_CRAWL);
                    existingItem.setCrawlStatus(VocabularyCrawlStatus.PENDING_CRAWL);
                    existingItem = itemRepository.save(existingItem);
                    final UUID existingItemId = existingItem.getId();
                    final UUID uid = user.getId();
                    afterCommitCrawlTasks.add(() -> crawlTaskProducer.sendCrawlTask(listId, existingItemId, uid, cleanWord));
                }
                resultItems.add(existingItem);
                continue;
            }

            Vocabulary vocab = forceExternalCrawl ? null : dbVocabByWord.get(normalizedWord);
            if (vocab != null) {
                VocabularyListItem item = VocabularyListItem.builder()
                        .vocabularyList(list)
                        .vocabulary(vocab)
                        .rawWord(cleanWord)
                        .normalizedWord(normalizedWord)
                        .sourceOption(SOURCE_DB_EXISTING)
                        .crawlStatus(VocabularyCrawlStatus.COMPLETED)
                        .userNote(request.userNote())
                        .build();
                item.setSelectedSenseIds(VocabularyEnrichmentAiService.selectDefaultSenseIds(vocab.getSenses()));
                item.setSelectedIdiomIds(vocab.getIdioms().stream().map(Idiom::getId).filter(Objects::nonNull).toList());
                item.setSelectedPhrasalVerbIds(
                        vocab.getPhrasalVerbs().stream().map(PhrasalVerb::getId).filter(Objects::nonNull).toList());

                VocabularyListItem savedItem = itemRepository.save(item);
                existingByWord.put(normalizedWord, savedItem);
                resultItems.add(savedItem);
            } else {
                VocabularyListItem item = VocabularyListItem.builder()
                        .vocabularyList(list)
                        .rawWord(cleanWord)
                        .normalizedWord(normalizedWord)
                        .sourceOption(SOURCE_EXTERNAL_CRAWL)
                        .crawlStatus(VocabularyCrawlStatus.PENDING_CRAWL)
                        .userNote(request.userNote())
                        .build();
                VocabularyListItem savedItem = itemRepository.save(item);
                existingByWord.put(normalizedWord, savedItem);
                final UUID savedItemId = savedItem.getId();
                final UUID uid = user.getId();
                afterCommitCrawlTasks.add(() -> crawlTaskProducer.sendCrawlTask(listId, savedItemId, uid, cleanWord));
                resultItems.add(savedItem);
            }
        }

        registerAfterCommitTasks(afterCommitCrawlTasks);

        Map<UUID, Long> mcqCounts = preloadMcqCountsForItems(resultItems);
        return resultItems.stream()
                .map(item -> toItemDto(item, null, mcqCounts))
                .toList();
    }

    /**
     * Updates selected senses, idioms, phrasal verbs, and user note for an owned list item.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param itemId  list item UUID
     * @param request selection update payload
     * @return updated item DTO
     */
    @Transactional
    public VocabularyListItemDto updateItemSelections(
            User user,
            UUID listId,
            UUID itemId,
            UpdateVocabularyListItemSelectionsRequest request) {
        requireUser(user);
        requireOwnedList(user, listId);
        VocabularyListItem item = itemRepository.findById(itemId)
                .filter(i -> i.getVocabularyList() != null && listId.equals(i.getVocabularyList().getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "List item not found"));

        Vocabulary vocab = item.getVocabulary();
        if (request.selectedSenseIds() != null) {
            if (vocab != null) {
                Set<UUID> validSenseIds = vocab.getSenses().stream()
                        .map(VocabularySense::getId)
                        .collect(Collectors.toSet());
                item.setSelectedSenseIds(request.selectedSenseIds().stream().filter(validSenseIds::contains).toList());
            } else {
                item.setSelectedSenseIds(List.of());
            }
        }
        if (request.selectedIdiomIds() != null) {
            if (vocab != null) {
                Set<UUID> validIdiomIds = vocab.getIdioms().stream()
                        .map(Idiom::getId)
                        .collect(Collectors.toSet());
                item.setSelectedIdiomIds(request.selectedIdiomIds().stream().filter(validIdiomIds::contains).toList());
            } else {
                item.setSelectedIdiomIds(List.of());
            }
        }
        if (request.selectedPhrasalVerbIds() != null) {
            if (vocab != null) {
                Set<UUID> validPvIds = vocab.getPhrasalVerbs().stream()
                        .map(PhrasalVerb::getId)
                        .collect(Collectors.toSet());
                item.setSelectedPhrasalVerbIds(
                        request.selectedPhrasalVerbIds().stream().filter(validPvIds::contains).toList());
            } else {
                item.setSelectedPhrasalVerbIds(List.of());
            }
        }
        if (request.userNote() != null) {
            item.setUserNote(request.userNote());
        }

        VocabularyListItem saved = itemRepository.save(item);
        Map<UUID, Long> mcqCounts = preloadMcqCountsForItems(List.of(saved));
        return toItemDto(saved, null, mcqCounts);
    }

    /**
     * Deletes an item from an owned vocabulary list.
     *
     * @param user   authenticated owner
     * @param listId list UUID
     * @param itemId list item UUID
     */
    @Transactional
    public void deleteListItem(User user, UUID listId, UUID itemId) {
        requireUser(user);
        requireOwnedList(user, listId);
        VocabularyListItem item = itemRepository.findById(itemId)
                .filter(i -> i.getVocabularyList() != null && listId.equals(i.getVocabularyList().getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "List item not found"));
        itemRepository.delete(item);
    }

    /**
     * Shares a vocabulary list via public share link and/or direct user invitation.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param request sharing options and optional target email/username
     * @return sharing state metadata map
     */
    @Transactional
    public Map<String, Object> shareList(User user, UUID listId, ShareVocabularyListRequest request) {
        requireUser(user);
        VocabularyList list = requireOwnedList(user, listId);

        if (Boolean.TRUE.equals(request.enableShareLink())) {
            list.setVisibility(VocabularyListVisibility.SHARED_LINK);
            if (StringUtils.isBlank(list.getShareToken())) {
                list.setShareToken(generateShareToken());
            }
            listRepository.save(list);
        }

        String targetKey = request.resolveTarget();
        if (StringUtils.isNotBlank(targetKey)) {
            User targetUser = userRepository.findByEmailIgnoreCase(targetKey)
                    .or(() -> userRepository.findByDisplayUsernameIgnoreCase(targetKey))
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Không tìm thấy người dùng: " + targetKey));

            if (!targetUser.getId().equals(user.getId())
                    && !shareRepository.existsByVocabularyListIdAndSharedWithUserId(listId, targetUser.getId())) {
                VocabularyListShare share = VocabularyListShare.builder()
                        .vocabularyList(list)
                        .sharedWithUser(targetUser)
                        .grantedByUser(user)
                        .role(ROLE_VIEWER)
                        .build();
                shareRepository.save(share);

                notificationService.notifyUser(
                        targetUser,
                        UserNotificationType.LIST_SHARED_WITH_YOU,
                        user.getFullName() + " đã chia sẻ danh sách từ vựng với bạn",
                        "Bạn đã được cấp quyền xem và luyện tập danh sách '" + list.getTitle() + "'.",
                        list.getId(),
                        Map.of("listId", list.getId().toString(), "title", list.getTitle())
                );
            }
        }

        return Map.of(
                "listId", list.getId(),
                "visibility", list.getVisibility().name(),
                "shareToken", StringUtils.defaultString(list.getShareToken())
        );
    }

    /**
     * Clones an accessible vocabulary list into a private copy owned by the current user.
     *
     * @param user         authenticated user cloning the list
     * @param sourceListId source list UUID
     * @param shareToken   optional share token
     * @return newly created cloned list detail DTO
     */
    @Transactional
    public VocabularyListDetailDto cloneList(User user, UUID sourceListId, @Nullable String shareToken) {
        requireUser(user);
        VocabularyList sourceList = findAccessibleList(user, sourceListId, shareToken);
        List<VocabularyListItem> sourceItems =
                itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(sourceListId);

        VocabularyList clonedList = VocabularyList.builder()
                .owner(user)
                .title(sourceList.getTitle() + " (Bản sao)")
                .description(sourceList.getDescription())
                .targetCefr(sourceList.getTargetCefr())
                .visibility(VocabularyListVisibility.PRIVATE)
                .status(VocabularyListStatus.ACTIVE)
                .shareToken(generateShareToken())
                .clonedFromListId(sourceList.getId())
                .build();
        clonedList = listRepository.save(clonedList);

        List<VocabularyListItem> clonedItems = new ArrayList<>(sourceItems.size());
        for (VocabularyListItem src : sourceItems) {
            VocabularyListItem copy = VocabularyListItem.builder()
                    .vocabularyList(clonedList)
                    .vocabulary(src.getVocabulary())
                    .rawWord(src.getRawWord())
                    .normalizedWord(src.getNormalizedWord())
                    .sourceOption(src.getSourceOption())
                    .crawlStatus(src.getCrawlStatus())
                    .userNote(src.getUserNote())
                    .displayOrder(src.getDisplayOrder())
                    .selectedSenseIdsJson(src.getSelectedSenseIdsJson())
                    .selectedIdiomIdsJson(src.getSelectedIdiomIdsJson())
                    .selectedPhrasalVerbIdsJson(src.getSelectedPhrasalVerbIdsJson())
                    .build();
            clonedItems.add(copy);
        }
        itemRepository.saveAll(clonedItems);

        Map<UUID, Long> mcqCounts = preloadMcqCountsForItems(clonedItems);
        return new VocabularyListDetailDto(
                clonedList.getId(),
                clonedList.getTitle(),
                clonedList.getDescription(),
                clonedList.getTargetCefr(),
                clonedList.getVisibility().name(),
                clonedList.getStatus().name(),
                clonedList.getShareToken(),
                clonedList.getClonedFromListId(),
                user.getFullName(),
                true,
                List.of(),
                clonedItems.stream().map(i -> toItemDto(i, null, mcqCounts)).toList(),
                clonedList.getCreatedAt(),
                clonedList.getUpdatedAt()
        );
    }

    /**
     * Marks the list as {@link VocabularyListStatus#GENERATING_QUESTIONS} and dispatches background
     * single-call/batched AI question generation after enforcing single-flight lock, cooldown, and daily quota.
     *
     * @param user   authenticated owner
     * @param listId list UUID
     * @return status response map
     */
    @Transactional
    public Map<String, Object> finalizeAndGenerateQuestions(User user, UUID listId) {
        requireUser(user);
        VocabularyList list = requireOwnedList(user, listId);

        CoverageSummary coverage = questionBatchService.computeCoverage(listId);
        if (coverage != null && coverage.totalSelectedTargets() > 0 && coverage.remainingTargets() == 0) {
            if (list.getStatus() != VocabularyListStatus.ACTIVE) {
                list.setStatus(VocabularyListStatus.ACTIVE);
                listRepository.save(list);
            }
            return Map.of(
                    "listId", listId,
                    "status", VocabularyListStatus.ACTIVE.name(),
                    "remainingTargets", 0,
                    "message", "Tất cả nét nghĩa và cụm từ trong danh sách đã có đủ câu hỏi AI."
            );
        }

        if (quotaService.isListLocked(listId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Danh sách đang có tiến trình tạo câu hỏi AI đang chạy.");
        }

        long cooldownRemaining = quotaService.getCooldownRemainingSeconds(user.getId(), listId);
        if (cooldownRemaining > 0L) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Vui lòng chờ " + cooldownRemaining + " giây trước khi tạo lượt tiếp theo.");
        }

        if (quotaService.getDailyCallsRemaining(user.getId()) <= 0) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đã dùng hết hạn mức lượt gọi AI hôm nay ("
                            + questionProperties.effectiveDailyCallLimit() + " lượt/ngày).");
        }

        String lockToken = quotaService.tryAcquireListLockWithToken(listId);
        if (lockToken == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Danh sách đang có tiến trình tạo câu hỏi AI đang chạy.");
        }
        quotaService.tryAcquireCooldown(user.getId(), listId);

        list.setStatus(VocabularyListStatus.GENERATING_QUESTIONS);
        listRepository.save(list);

        final UUID ownerId = user.getId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        quotaService.releaseListLock(listId, lockToken);
                    }
                }
            });
        }
        try {
            registerAfterCommitTasks(List.of(() -> questionBatchService.triggerFinalizeBatchAsync(listId, ownerId, lockToken)));
        } catch (RuntimeException ex) {
            quotaService.releaseListLock(listId, lockToken);
            throw ex;
        }

        return Map.of(
                "listId", listId,
                "status", VocabularyListStatus.GENERATING_QUESTIONS.name(),
                "message", "Đang tạo câu hỏi AI (tối đa " + questionProperties.effectiveMaxCallsPerTrigger()
                        + " lượt gọi AI cho " + (questionProperties.effectiveTargetsPerCall()
                        * questionProperties.effectiveMaxCallsPerTrigger()) + " mục). Bạn vẫn có thể luyện ngay bằng 0-AI."
        );
    }

    /**
     * Returns live AI generation job state, coverage metrics, cooldown, and daily user quota.
     */
    @Transactional(readOnly = true)
    public CustomListGenerationStatusDto getGenerationStatus(
            User user, UUID listId, @Nullable String shareToken) {
        requireUser(user);
        VocabularyList list = findAccessibleList(user, listId, shareToken);
        CoverageSummary coverage = questionBatchService.computeCoverage(listId);
        if (coverage == null) {
            coverage = new CoverageSummary(0, 0, 0, 0L, 100);
        }

        int dailyUsed = quotaService.getDailyCallsUsed(user.getId());
        int dailyLimit = questionProperties.effectiveDailyCallLimit();
        int dailyRemaining = Math.max(0, dailyLimit - dailyUsed);
        long cooldownRemaining = quotaService.getCooldownRemainingSeconds(user.getId(), listId);
        boolean locked = quotaService.isListLocked(listId);
        GenerationJobSnapshot snap = quotaService.getJobSnapshot(listId);

        boolean running = locked || (snap != null && "RUNNING".equals(snap.getState()));
        String jobState = snap != null && snap.getState() != null
                ? snap.getState()
                : (locked ? "RUNNING" : "IDLE");

        int targetsPerCall = questionProperties.effectiveTargetsPerCall();
        int maxCalls = questionProperties.effectiveMaxCallsPerTrigger();

        return CustomListGenerationStatusDto.builder()
                .listId(list.getId())
                .listStatus(list.getStatus().name())
                .totalSelectedTargets(coverage.totalSelectedTargets())
                .coveredTargets(coverage.coveredTargets())
                .remainingTargets(coverage.remainingTargets())
                .totalAiQuestions(coverage.totalAiQuestions())
                .coveragePercent(coverage.coveragePercent())
                .minQuestionsPerSense(questionProperties.effectiveMinQuestionsPerSense())
                .minQuestionsPerPhrase(questionProperties.effectiveMinQuestionsPerPhrase())
                .maxQuestionsPerSense(questionProperties.effectiveMaxQuestionsPerSense())
                .maxQuestionsPerPhrase(questionProperties.effectiveMaxQuestionsPerPhrase())
                .targetsPerCall(targetsPerCall)
                .maxCallsPerTrigger(maxCalls)
                .maxTargetsPerTrigger(targetsPerCall * maxCalls)
                .dailyCallsUsed(dailyUsed)
                .dailyCallsLimit(dailyLimit)
                .dailyCallsRemaining(dailyRemaining)
                .cooldownRemainingSeconds(cooldownRemaining)
                .running(running)
                .jobState(jobState)
                .plannedCalls(snap != null ? snap.getPlannedCalls() : 0)
                .completedCalls(snap != null ? snap.getCompletedCalls() : 0)
                .plannedTargets(snap != null ? snap.getPlannedTargets() : 0)
                .processedTargets(snap != null ? snap.getProcessedTargets() : 0)
                .lastRunGeneratedCount(snap != null ? snap.getGeneratedCount() : 0)
                .lastProviderModel(snap != null ? snap.getLastProviderModel() : null)
                .message(snap != null ? snap.getMessage() : null)
                .lastError(snap != null ? snap.getLastError() : null)
                .startedAt(snap != null ? snap.getStartedAt() : null)
                .finishedAt(snap != null ? snap.getFinishedAt() : null)
                .build();
    }

    /**
     * Generates additional AI practice questions synchronously outside DB transactions so Hikari
     * connections are never held during external LLM calls.
     *
     * @param user    authenticated owner
     * @param listId  list UUID
     * @param request generation parameters
     * @return generation summary map
     */
    public Map<String, Object> generateMoreQuestions(
            User user,
            UUID listId,
            GenerateMoreQuestionsRequest request) {
        readService.resolveOwnedSenseIdsForGeneration(user, listId, request);
        long cooldownRemaining = quotaService.getCooldownRemainingSeconds(user.getId(), listId);
        if (cooldownRemaining > 0L) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Vui lòng chờ " + cooldownRemaining + " giây trước khi tạo thêm câu hỏi AI.");
        }
        if (quotaService.getDailyCallsRemaining(user.getId()) <= 0) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đã dùng hết hạn mức tạo câu hỏi AI hôm nay ("
                            + questionProperties.effectiveDailyCallLimit() + " lượt/ngày).");
        }

        int count = request.count() != null ? request.count() : DEFAULT_MORE_QUESTIONS_COUNT;
        int generated;

        if (request.senseId() != null) {
            generated = questionBatchService.generateMoreForSenseSync(
                    listId, user.getId(), request.senseId(), count);
        } else if (request.idiomId() != null) {
            generated = questionBatchService.generateMoreForIdiomSync(
                    listId, user.getId(), request.idiomId(), count);
        } else if (request.phrasalVerbId() != null) {
            generated = questionBatchService.generateMoreForPhrasalVerbSync(
                    listId, user.getId(), request.phrasalVerbId(), count);
        } else {
            generated = questionBatchService.runGenerateMoreBulkSync(listId, user.getId());
        }

        quotaService.tryAcquireCooldown(user.getId(), listId);

        return Map.of(
                "listId", listId,
                "generatedCount", generated,
                "generationSource", GENERATION_SOURCE_MORE_AI
        );
    }

    /**
     * Fetches randomized practice MCQs scoped to the selected senses/idioms/phrasal verbs in a list.
     *
     * @param user       authenticated user
     * @param listId     list UUID
     * @param shareToken optional share token
     * @param category   optional question category filter
     * @param limit      maximum questions to return (clamped to 1..100)
     * @return list of practice question DTOs
     */
    @Transactional(readOnly = true)
    public List<CustomListPracticeQuestionDto> getPracticeQuestions(
            User user,
            UUID listId,
            @Nullable String shareToken,
            @Nullable String category,
            int limit) {
        requireUser(user);
        findAccessibleList(user, listId, shareToken);
        List<VocabularyListItem> items = itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);

        Set<UUID> senseIds = new LinkedHashSet<>();
        Set<UUID> idiomIds = new LinkedHashSet<>();
        Set<UUID> pvIds = new LinkedHashSet<>();
        for (VocabularyListItem item : items) {
            senseIds.addAll(item.getSelectedSenseIds());
            idiomIds.addAll(item.getSelectedIdiomIds());
            pvIds.addAll(item.getSelectedPhrasalVerbIds());
        }

        List<GrammarMultipleChoiceQuestion> allQuestions = new ArrayList<>();
        if (!senseIds.isEmpty()) {
            allQuestions.addAll(mcqRepository.findBySenseIdIn(senseIds));
        }
        if (!idiomIds.isEmpty()) {
            allQuestions.addAll(mcqRepository.findByIdiomIdIn(idiomIds));
        }
        if (!pvIds.isEmpty()) {
            allQuestions.addAll(mcqRepository.findByPhrasalVerbIdIn(pvIds));
        }

        if (StringUtils.isNotBlank(category) && !CATEGORY_ALL.equalsIgnoreCase(category)) {
            allQuestions = allQuestions.stream()
                    .filter(q -> q.getQuestionCategory() != null
                            && category.equalsIgnoreCase(q.getQuestionCategory().name()))
                    .toList();
        }

        List<GrammarMultipleChoiceQuestion> shuffled = new ArrayList<>(allQuestions);
        Collections.shuffle(shuffled);
        int bounded = Math.max(1, Math.min(limit, MAX_PRACTICE_LIMIT));

        return shuffled.stream()
                .limit(bounded)
                .map(this::toPracticeQuestionDto)
                .toList();
    }

    /**
     * Records a practice answer without an explicit share token.
     *
     * @param user    authenticated learner
     * @param listId  list UUID
     * @param request answer submission payload
     * @return graded answer feedback and updated SM-2 progress
     */
    @Transactional
    public SubmitCustomListAnswerResponse recordAnswerProgress(
            User user, UUID listId, SubmitCustomListAnswerRequest request) {
        return recordAnswerProgress(user, listId, null, request);
    }

    /**
     * Grades a practice answer on the server and updates the learner's SM-2 SRS progress.
     *
     * @param user       authenticated learner
     * @param listId     list UUID
     * @param shareToken optional share token
     * @param request    answer submission payload
     * @return graded answer feedback and updated SM-2 progress
     */
    @Transactional
    public SubmitCustomListAnswerResponse recordAnswerProgress(
            User user,
            UUID listId,
            @Nullable String shareToken,
            SubmitCustomListAnswerRequest request) {
        if (practiceService != null) {
            return practiceService.gradeAndRecordAnswer(user, listId, shareToken, request);
        }

        requireUser(user);
        VocabularyList list = findAccessibleList(user, listId, shareToken);
        VocabularyListItem item = resolveAnsweredListItem(listId, request);
        LocalDateTime now = LocalDateTime.now();
        boolean isCorrect = request.resolvedIsCorrectFallback();

        if (item == null) {
            return SubmitCustomListAnswerResponse.builder()
                    .isCorrect(isCorrect)
                    .masteryLevel(MASTERY_NEW)
                    .easeFactor(2.5)
                    .nextReviewLabel("Chưa lên lịch")
                    .srsUpdated(false)
                    .build();
        }

        boolean retryAttempt = Boolean.TRUE.equals(request.retryAttempt());
        Optional<UserVocabularyListProgress> existingOpt =
                progressRepository.findByUserIdAndListItemId(user.getId(), item.getId());
        if (existingOpt.isEmpty() && !retryAttempt) {
            int revived = progressRepository.reviveSoftDeletedByUserIdAndListItemId(user.getId(), item.getId());
            if (revived > 0) {
                existingOpt = progressRepository.findByUserIdAndListItemId(user.getId(), item.getId());
            }
        }
        UserVocabularyListProgress progress = existingOpt.orElseGet(() -> UserVocabularyListProgress.builder()
                .user(user)
                .vocabularyList(list)
                .listItem(item)
                .masteryLevel(MASTERY_NEW)
                .correctCount(0)
                .wrongCount(0)
                .easeFactor(2.5)
                .intervalDays(0)
                .repetitions(0)
                .lapses(0)
                .build());

        boolean srsUpdated = false;
        if (!retryAttempt) {
            var rating = srsService.resolveRating(
                    request.selfRating(), isCorrect, Boolean.TRUE.equals(request.usedHint()));
            srsService.applyReview(progress, rating, now);
            UserVocabularyListProgress saved = progressRepository.save(progress);
            if (saved != null) {
                progress = saved;
            }
            srsUpdated = true;
        }

        return SubmitCustomListAnswerResponse.builder()
                .isCorrect(isCorrect)
                .listItemId(item.getId())
                .targetWord(item.getRawWord())
                .correctAnswer(item.getRawWord())
                .masteryLevel(progress.getMasteryLevel())
                .easeFactor(progress.getEaseFactor() != null ? progress.getEaseFactor() : 2.5)
                .intervalDays(progress.getIntervalDays() != null ? progress.getIntervalDays() : 0)
                .repetitions(progress.getRepetitions() != null ? progress.getRepetitions() : 0)
                .lapses(progress.getLapses() != null ? progress.getLapses() : 0)
                .correctCount(progress.getCorrectCount())
                .wrongCount(progress.getWrongCount())
                .nextReviewAt(progress.getNextReviewAt())
                .nextReviewLabel(srsService.formatNextReviewLabel(progress, now))
                .srsUpdated(srsUpdated)
                .build();
    }

    private record ListSummaryMetrics(
            int wordCount,
            int dueCount,
            int newCount,
            int masteredCount,
            int masteryPercent,
            int coveredTargetCount,
            int totalTargetCount
    ) {}

    /**
     * Maps a list of {@link VocabularyList} entities to summaries with batch-loaded SRS and AI coverage metrics.
     */
    private List<VocabularyListSummaryDto> mapListsWithBatchCounts(List<VocabularyList> lists, User currentUser) {
        if (lists.isEmpty()) {
            return List.of();
        }
        Map<UUID, ListSummaryMetrics> metricsByList = loadSummaryMetrics(lists, currentUser);
        return lists.stream()
                .map(l -> toSummaryDto(l, currentUser, metricsByList.get(l.getId())))
                .toList();
    }

    private Map<UUID, ListSummaryMetrics> loadSummaryMetrics(List<VocabularyList> lists, User currentUser) {
        Map<UUID, Integer> itemCounts = loadItemCountsByListId(lists);
        Set<UUID> listIds = lists.stream()
                .map(VocabularyList::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (listIds.isEmpty()) {
            return Map.of();
        }

        List<VocabularyListItem> allItems = itemRepository.findByVocabularyListIdIn(listIds);
        List<UserVocabularyListProgress> allProgress =
                progressRepository.findByUserIdAndVocabularyListIdIn(currentUser.getId(), listIds);

        Map<UUID, List<VocabularyListItem>> itemsByList = new HashMap<>();
        if (allItems != null) {
            for (VocabularyListItem it : allItems) {
                if (it.getVocabularyList() != null && it.getVocabularyList().getId() != null) {
                    itemsByList.computeIfAbsent(it.getVocabularyList().getId(), k -> new ArrayList<>()).add(it);
                }
            }
        }

        Map<UUID, UserVocabularyListProgress> progressByItemId = new HashMap<>();
        if (allProgress != null) {
            for (UserVocabularyListProgress p : allProgress) {
                if (p.getListItem() != null && p.getListItem().getId() != null) {
                    progressByItemId.put(p.getListItem().getId(), p);
                }
            }
        }

        Set<UUID> allSenseIds = new HashSet<>();
        Set<UUID> allIdiomIds = new HashSet<>();
        Set<UUID> allPvIds = new HashSet<>();
        if (allItems != null) {
            for (VocabularyListItem it : allItems) {
                Set<UUID> duplicateSenses = collectDuplicateSenseIdsForSummary(it.getVocabulary());
                for (UUID sId : it.getSelectedSenseIds()) {
                    if (!duplicateSenses.contains(sId)) {
                        allSenseIds.add(sId);
                    }
                }
                allIdiomIds.addAll(it.getSelectedIdiomIds());
                allPvIds.addAll(it.getSelectedPhrasalVerbIds());
            }
        }

        Map<UUID, Long> mcqCounts = new HashMap<>();
        if (!allSenseIds.isEmpty()) {
            accumulateGroupedCounts(mcqRepository.countGroupedBySenseIdIn(allSenseIds), mcqCounts);
        }
        if (!allIdiomIds.isEmpty()) {
            accumulateGroupedCounts(mcqRepository.countGroupedByIdiomIdIn(allIdiomIds), mcqCounts);
        }
        if (!allPvIds.isEmpty()) {
            accumulateGroupedCounts(mcqRepository.countGroupedByPhrasalVerbIdIn(allPvIds), mcqCounts);
        }

        LocalDateTime now = LocalDateTime.now();
        int minSense = questionProperties.effectiveMinQuestionsPerSense();
        int minPhrase = questionProperties.effectiveMinQuestionsPerPhrase();
        Map<UUID, ListSummaryMetrics> result = new HashMap<>();

        for (VocabularyList l : lists) {
            UUID lid = l.getId();
            if (lid == null) continue;
            List<VocabularyListItem> listItems = itemsByList.getOrDefault(lid, List.of());
            int wordCount = Math.max(itemCounts.getOrDefault(lid, 0), listItems.size());

            if (listItems.isEmpty()) {
                result.put(lid, new ListSummaryMetrics(wordCount, 0, wordCount, 0, 0, 0, 0));
                continue;
            }

            int playableCount = 0;
            int dueCount = 0;
            int newCount = 0;
            int masteredCount = 0;
            Set<UUID> listSenses = new LinkedHashSet<>();
            Set<UUID> listIdioms = new LinkedHashSet<>();
            Set<UUID> listPvs = new LinkedHashSet<>();

            for (VocabularyListItem it : listItems) {
                if (it.getCrawlStatus() != VocabularyCrawlStatus.FAILED) {
                    playableCount++;
                    UserVocabularyListProgress p = progressByItemId.get(it.getId());
                    if (srsService.isDue(p, now)) {
                        dueCount++;
                    }
                    String mastery = p != null && p.getMasteryLevel() != null ? p.getMasteryLevel() : MASTERY_NEW;
                    if (CustomListSrsService.MASTERY_MASTERED.equals(mastery)) {
                        masteredCount++;
                    } else if (MASTERY_NEW.equals(mastery)) {
                        newCount++;
                    }
                }
                Set<UUID> duplicateSenses = collectDuplicateSenseIdsForSummary(it.getVocabulary());
                for (UUID sId : it.getSelectedSenseIds()) {
                    if (!duplicateSenses.contains(sId)) {
                        listSenses.add(sId);
                    }
                }
                listIdioms.addAll(it.getSelectedIdiomIds());
                listPvs.addAll(it.getSelectedPhrasalVerbIds());
            }

            int totalTargets = listSenses.size() + listIdioms.size() + listPvs.size();
            int coveredTargets = 0;
            for (UUID sId : listSenses) {
                if (mcqCounts.getOrDefault(sId, 0L) >= minSense) coveredTargets++;
            }
            for (UUID iId : listIdioms) {
                if (mcqCounts.getOrDefault(iId, 0L) >= minPhrase) coveredTargets++;
            }
            for (UUID pId : listPvs) {
                if (mcqCounts.getOrDefault(pId, 0L) >= minPhrase) coveredTargets++;
            }

            int denom = playableCount > 0 ? playableCount : wordCount;
            int masteryPercent = denom == 0 ? 0 : (int) Math.round((masteredCount * 100.0) / denom);
            result.put(lid, new ListSummaryMetrics(
                    wordCount, dueCount, newCount, masteredCount, masteryPercent, coveredTargets, totalTargets));
        }

        return result;
    }

    private static Set<UUID> collectDuplicateSenseIdsForSummary(@Nullable Vocabulary vocab) {
        if (vocab == null || vocab.getSenses() == null) {
            return Set.of();
        }
        Set<UUID> dupes = new HashSet<>();
        for (VocabularySense s : vocab.getSenses()) {
            if (s.getId() != null && s.getDuplicateOfSenseId() != null) {
                dupes.add(s.getId());
            }
        }
        return dupes;
    }

    /**
     * Batch-loads item counts for all provided lists in a single aggregate repository query.
     *
     * @param lists target vocabulary lists
     * @return map of {@code listId -> itemCount}
     */
    private Map<UUID, Integer> loadItemCountsByListId(List<VocabularyList> lists) {
        Set<UUID> listIds = lists.stream()
                .map(VocabularyList::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (listIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> counts = new HashMap<>();
        for (Object[] row : itemRepository.countGroupedByVocabularyListIdIn(listIds)) {
            if (row[0] != null && row[1] != null) {
                counts.put((UUID) row[0], ((Number) row[1]).intValue());
            }
        }
        return counts;
    }

    /**
     * Preloads grouped MCQ counts across all vocabularies referenced by the given list items.
     *
     * @param items list items
     * @return map of {@code senseOrPhraseId -> questionCount}
     */
    private Map<UUID, Long> preloadMcqCountsForItems(List<VocabularyListItem> items) {
        List<Vocabulary> vocabs = items.stream()
                .map(VocabularyListItem::getVocabulary)
                .filter(Objects::nonNull)
                .toList();
        return preloadMcqCounts(vocabs);
    }

    /**
     * Batch-loads MCQ counts grouped by sense ID, idiom ID, and phrasal verb ID to prevent N+1 queries.
     *
     * @param vocabs collection of vocabularies
     * @return map of {@code targetId -> questionCount}
     */
    private Map<UUID, Long> preloadMcqCounts(Collection<Vocabulary> vocabs) {
        if (vocabs.isEmpty()) {
            return Map.of();
        }
        Set<UUID> allSenseIds = new HashSet<>();
        Set<UUID> allIdiomIds = new HashSet<>();
        Set<UUID> allPvIds = new HashSet<>();
        for (Vocabulary vocab : vocabs) {
            if (vocab.getSenses() != null) {
                for (VocabularySense s : vocab.getSenses()) {
                    if (s.getId() != null) {
                        allSenseIds.add(s.getId());
                    }
                }
            }
            if (vocab.getIdioms() != null) {
                for (Idiom idm : vocab.getIdioms()) {
                    if (idm.getId() != null) {
                        allIdiomIds.add(idm.getId());
                    }
                }
            }
            if (vocab.getPhrasalVerbs() != null) {
                for (PhrasalVerb pv : vocab.getPhrasalVerbs()) {
                    if (pv.getId() != null) {
                        allPvIds.add(pv.getId());
                    }
                }
            }
        }

        Map<UUID, Long> mcqCounts = new HashMap<>();
        if (!allSenseIds.isEmpty()) {
            accumulateGroupedCounts(mcqRepository.countGroupedBySenseIdIn(allSenseIds), mcqCounts);
        }
        if (!allIdiomIds.isEmpty()) {
            accumulateGroupedCounts(mcqRepository.countGroupedByIdiomIdIn(allIdiomIds), mcqCounts);
        }
        if (!allPvIds.isEmpty()) {
            accumulateGroupedCounts(mcqRepository.countGroupedByPhrasalVerbIdIn(allPvIds), mcqCounts);
        }
        return mcqCounts;
    }

    /**
     * Accumulates {@code [UUID, Number]} aggregate query rows into {@code target}.
     *
     * @param rows   repository aggregate query result rows
     * @param target destination count map
     */
    private void accumulateGroupedCounts(List<Object[]> rows, Map<UUID, Long> target) {
        for (Object[] row : rows) {
            if (row[0] != null && row[1] != null) {
                target.put((UUID) row[0], ((Number) row[1]).longValue());
            }
        }
    }

    /**
     * Registers runnables to run strictly after the active DB transaction commits, or runs them
     * immediately when no transaction synchronization is active (e.g. unit tests).
     *
     * @param tasks tasks to execute post-commit
     */
    private void registerAfterCommitTasks(List<Runnable> tasks) {
        if (tasks.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    tasks.forEach(Runnable::run);
                }
            });
        } else {
            tasks.forEach(Runnable::run);
        }
    }

    /**
     * Resolves the {@link VocabularyListItem} referenced either directly or indirectly by question ID.
     *
     * @param listId  vocabulary list UUID
     * @param request answer submission payload
     * @return matching list item or {@code null}
     */
    @Nullable
    private VocabularyListItem resolveAnsweredListItem(UUID listId, SubmitCustomListAnswerRequest request) {
        if (request.listItemId() != null) {
            VocabularyListItem direct = itemRepository.findById(request.listItemId())
                    .filter(i -> i.getVocabularyList() != null && listId.equals(i.getVocabularyList().getId()))
                    .orElse(null);
            if (direct != null) {
                return direct;
            }
        }
        if (request.questionId() == null) {
            return null;
        }
        GrammarMultipleChoiceQuestion question = mcqRepository.findById(request.questionId()).orElse(null);
        if (question == null) {
            return null;
        }
        List<VocabularyListItem> items = itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);
        for (VocabularyListItem it : items) {
            if (question.getSense() != null && it.getSelectedSenseIds() != null
                    && it.getSelectedSenseIds().contains(question.getSense().getId())) {
                return it;
            }
            if (question.getIdiom() != null && it.getSelectedIdiomIds() != null
                    && it.getSelectedIdiomIds().contains(question.getIdiom().getId())) {
                return it;
            }
            if (question.getPhrasalVerb() != null && it.getSelectedPhrasalVerbIds() != null
                    && it.getSelectedPhrasalVerbIds().contains(question.getPhrasalVerb().getId())) {
                return it;
            }
            if (question.getVocabulary() != null && it.getVocabulary() != null
                    && question.getVocabulary().getId().equals(it.getVocabulary().getId())) {
                return it;
            }
        }
        return null;
    }

    /**
     * Loads a {@link VocabularyList} and verifies read access for the user via ownership, visibility,
     * share token, or explicit sharing entry.
     *
     * @param user       authenticated user
     * @param listId     list UUID
     * @param shareToken optional share token
     * @return accessible {@link VocabularyList}
     */
    private VocabularyList findAccessibleList(User user, UUID listId, @Nullable String shareToken) {
        VocabularyList list = listRepository.findById(listId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Danh sách không tồn tại"));

        if (list.getOwner() != null && user.getId().equals(list.getOwner().getId())) {
            return list;
        }
        if (list.getVisibility() == VocabularyListVisibility.PUBLIC) {
            return list;
        }
        if (list.getVisibility() == VocabularyListVisibility.SHARED_LINK
                && StringUtils.isNotBlank(shareToken)
                && shareToken.equals(list.getShareToken())) {
            return list;
        }
        if (shareRepository.existsByVocabularyListIdAndSharedWithUserId(listId, user.getId())) {
            return list;
        }

        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập danh sách từ vựng này");
    }

    /**
     * Loads a {@link VocabularyList} and enforces strict owner authorization.
     *
     * @param user   authenticated user
     * @param listId list UUID
     * @return owned {@link VocabularyList}
     */
    private VocabularyList requireOwnedList(User user, UUID listId) {
        VocabularyList list = listRepository.findById(listId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Danh sách không tồn tại"));
        if (list.getOwner() == null || !user.getId().equals(list.getOwner().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ chủ sở hữu mới có quyền chỉnh sửa danh sách");
        }
        return list;
    }

    /**
     * Validates that the authenticated user principal and ID are present.
     *
     * @param user authenticated user principal
     */
    private static void requireUser(@Nullable User user) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập");
        }
    }

    /**
     * Generates a random URL-safe share token prefixed with {@link #SHARE_TOKEN_PREFIX}.
     *
     * @return generated share token
     */
    private static String generateShareToken() {
        return SHARE_TOKEN_PREFIX + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }

    /**
     * Maps a {@link VocabularyList} and precomputed item metrics to a summary DTO.
     */
    private VocabularyListSummaryDto toSummaryDto(
            VocabularyList list,
            User currentUser,
            @Nullable ListSummaryMetrics metrics) {
        boolean isOwner = list.getOwner() != null && currentUser.getId().equals(list.getOwner().getId());
        int wordCount = metrics != null ? metrics.wordCount() : 0;
        return new VocabularyListSummaryDto(
                list.getId(),
                list.getTitle(),
                list.getDescription(),
                list.getTargetCefr(),
                list.getVisibility().name(),
                list.getStatus().name(),
                isOwner ? list.getShareToken() : null,
                list.getOwner() != null ? list.getOwner().getFullName() : "",
                isOwner,
                wordCount,
                list.getCreatedAt(),
                list.getUpdatedAt(),
                metrics != null ? metrics.dueCount() : 0,
                metrics != null ? metrics.newCount() : wordCount,
                metrics != null ? metrics.masteredCount() : 0,
                metrics != null ? metrics.masteryPercent() : 0,
                metrics != null ? metrics.coveredTargetCount() : 0,
                metrics != null ? metrics.totalTargetCount() : 0
        );
    }

    private VocabularyListSummaryDto toSummaryDto(VocabularyList list, User currentUser, int wordCount) {
        return toSummaryDto(list, currentUser,
                new ListSummaryMetrics(wordCount, 0, wordCount, 0, 0, 0, 0));
    }

    /**
     * Maps a {@link VocabularyListItem}, learner SM-2 progress, and preloaded MCQ counts into a rich DTO.
     */
    private VocabularyListItemDto toItemDto(
            VocabularyListItem item,
            @Nullable UserVocabularyListProgress progress,
            Map<UUID, Long> mcqCounts) {
        Vocabulary vocab = item.getVocabulary();
        List<VocabularyListItemDto.SenseOptionDto> senses = new ArrayList<>();
        List<VocabularyListItemDto.PhraseOptionDto> idioms = new ArrayList<>();
        List<VocabularyListItemDto.PhraseOptionDto> pvs = new ArrayList<>();

        if (vocab != null) {
            for (VocabularySense s : vocab.getSenses()) {
                if (s.getDuplicateOfSenseId() == null) {
                    senses.add(toSenseOptionDto(s, mcqCounts));
                }
            }
            for (Idiom idm : vocab.getIdioms()) {
                long qCount = idm.getId() != null ? mcqCounts.getOrDefault(idm.getId(), 0L) : 0L;
                idioms.add(VocabularyListItemDto.PhraseOptionDto.builder()
                        .id(idm.getId())
                        .phrase(idm.getPhrase())
                        .definitionEn(idm.getDefinition())
                        .definitionVn(idm.getDefinitionVn())
                        .exampleEn(idm.getExample())
                        .exampleVn(idm.getExampleVn())
                        .dataSource(idm.getDataSource() != null ? idm.getDataSource().name() : DEFAULT_DATA_SOURCE)
                        .questionCount(qCount)
                        .recommended(Boolean.TRUE.equals(idm.getIsRecommended()))
                        .usageContextVn(idm.getUsageContextVn())
                        .build());
            }
            for (PhrasalVerb pv : vocab.getPhrasalVerbs()) {
                long qCount = pv.getId() != null ? mcqCounts.getOrDefault(pv.getId(), 0L) : 0L;
                pvs.add(VocabularyListItemDto.PhraseOptionDto.builder()
                        .id(pv.getId())
                        .phrase(pv.getPhrase())
                        .definitionEn(pv.getDefinition())
                        .definitionVn(pv.getDefinitionVn())
                        .exampleEn(pv.getExample())
                        .exampleVn(pv.getExampleVn())
                        .dataSource(pv.getDataSource() != null ? pv.getDataSource().name() : DEFAULT_DATA_SOURCE)
                        .questionCount(qCount)
                        .recommended(Boolean.TRUE.equals(pv.getIsRecommended()))
                        .usageContextVn(pv.getUsageContextVn())
                        .build());
            }
        }

        String phoneticUk = null;
        String phoneticUs = null;
        String audioUkUrl = null;
        String audioUsUrl = null;
        if (vocab != null) {
            if (vocab.getPronunciations() != null) {
                for (VocabularyPronunciation p : vocab.getPronunciations()) {
                    if (p.getAccent() == null) {
                        continue;
                    }
                    String accent = p.getAccent().trim().toUpperCase(Locale.ROOT);
                    if (ACCENT_UK.equals(accent) || "GB".equals(accent)
                            || "EN-GB".equals(accent) || "EN_GB".equals(accent)) {
                        if (phoneticUk == null && StringUtils.isNotBlank(p.getIpa())) {
                            phoneticUk = p.getIpa().trim();
                        }
                        if (audioUkUrl == null) {
                            audioUkUrl = resolveAudioUrl(vocab.getWord(), ACCENT_UK, p.getAudioUrl());
                        }
                    } else if (ACCENT_US.equals(accent) || "EN-US".equals(accent) || "EN_US".equals(accent)) {
                        if (phoneticUs == null && StringUtils.isNotBlank(p.getIpa())) {
                            phoneticUs = p.getIpa().trim();
                        }
                        if (audioUsUrl == null) {
                            audioUsUrl = resolveAudioUrl(vocab.getWord(), ACCENT_US, p.getAudioUrl());
                        }
                    }
                }
            }
            if (StringUtils.isNotBlank(vocab.getWord())) {
                if (audioUkUrl == null) {
                    audioUkUrl = resolveAudioUrl(vocab.getWord(), ACCENT_UK, null);
                }
                if (audioUsUrl == null) {
                    audioUsUrl = resolveAudioUrl(vocab.getWord(), ACCENT_US, null);
                }
            }
        }

        LocalDateTime now = LocalDateTime.now();
        return VocabularyListItemDto.builder()
                .id(item.getId())
                .vocabularyId(vocab != null ? vocab.getId() : null)
                .rawWord(item.getRawWord())
                .normalizedWord(item.getNormalizedWord())
                .commonMeaningVn(vocab != null ? vocab.getCommonMeaningVn() : null)
                .dataSource(vocab != null && vocab.getDataSource() != null ? vocab.getDataSource().name() : null)
                .sourceOption(item.getSourceOption())
                .crawlStatus(item.getCrawlStatus().name())
                .crawlErrorMessage(item.getCrawlErrorMessage())
                .userNote(item.getUserNote())
                .selectedSenseIds(item.getSelectedSenseIds())
                .selectedIdiomIds(item.getSelectedIdiomIds())
                .selectedPhrasalVerbIds(item.getSelectedPhrasalVerbIds())
                .availableSenses(senses)
                .availableIdioms(idioms)
                .availablePhrasalVerbs(pvs)
                .masteryLevel(progress != null ? progress.getMasteryLevel() : MASTERY_NEW)
                .correctCount(progress != null ? progress.getCorrectCount() : 0)
                .wrongCount(progress != null ? progress.getWrongCount() : 0)
                .phoneticUk(phoneticUk)
                .phoneticUs(phoneticUs)
                .audioUkUrl(audioUkUrl)
                .audioUsUrl(audioUsUrl)
                .easeFactor(progress != null && progress.getEaseFactor() != null ? progress.getEaseFactor() : 2.5)
                .intervalDays(progress != null && progress.getIntervalDays() != null ? progress.getIntervalDays() : 0)
                .repetitions(progress != null && progress.getRepetitions() != null ? progress.getRepetitions() : 0)
                .lapses(progress != null && progress.getLapses() != null ? progress.getLapses() : 0)
                .nextReviewAt(progress != null ? progress.getNextReviewAt() : null)
                .isDue(srsService.isDue(progress, now))
                .build();
    }

    /**
     * Maps a {@link VocabularySense} and preloaded MCQ count into a {@link VocabularyListItemDto.SenseOptionDto}.
     */
    private VocabularyListItemDto.SenseOptionDto toSenseOptionDto(VocabularySense s, Map<UUID, Long> mcqCounts) {
        long qCount = s.getId() != null ? mcqCounts.getOrDefault(s.getId(), 0L) : 0L;
        List<VocabularyListItemDto.ExampleItemDto> extraExamples = s.getExtraExamples() != null
                ? s.getExtraExamples().stream()
                        .filter(Objects::nonNull)
                        .map(ex -> new VocabularyListItemDto.ExampleItemDto(ex.get("en"), ex.get("vn")))
                        .filter(ex -> StringUtils.isNotBlank(ex.en()))
                        .toList()
                : List.of();
        List<VocabularyListItemDto.CollocationItemDto> collocationItems = s.getCollocations() != null
                ? s.getCollocations().stream()
                        .map(col -> new VocabularyListItemDto.CollocationItemDto(
                                col.getCollocationWord(), col.getCollocationVn()))
                        .toList()
                : List.of();
        List<VocabularyListItemDto.RelatedWordItemDto> synonymItems = s.getSynonyms() != null
                ? s.getSynonyms().stream()
                        .map(syn -> new VocabularyListItemDto.RelatedWordItemDto(
                                syn.getSynonymWord(), syn.getSynonymVn()))
                        .toList()
                : List.of();
        List<VocabularyListItemDto.RelatedWordItemDto> antonymItems = s.getAntonyms() != null
                ? s.getAntonyms().stream()
                        .map(ant -> new VocabularyListItemDto.RelatedWordItemDto(
                                ant.getAntonymWord(), ant.getAntonymVn()))
                        .toList()
                : List.of();
        List<VocabularyListItemDto.RelatedWordItemDto> relatedWords = s.getRelatedWords() != null
                ? s.getRelatedWords().stream()
                        .filter(Objects::nonNull)
                        .map(rw -> new VocabularyListItemDto.RelatedWordItemDto(
                                rw.get("word"), rw.get("meaningVn")))
                        .filter(rw -> StringUtils.isNotBlank(rw.word()))
                        .toList()
                : List.of();

        return VocabularyListItemDto.SenseOptionDto.builder()
                .id(s.getId())
                .partOfSpeech(s.getPartOfSpeech())
                .cefrLevel(s.getCefrLevel())
                .definitionEn(s.getDefinitionEn())
                .definitionVn(s.getDefinitionVn())
                .exampleEn(s.getExampleEn())
                .exampleVn(s.getExampleVn())
                .synonyms(s.getSynonyms() != null
                        ? s.getSynonyms().stream().map(SenseSynonym::getSynonymWord).toList()
                        : List.of())
                .antonyms(s.getAntonyms() != null
                        ? s.getAntonyms().stream().map(SenseAntonym::getAntonymWord).toList()
                        : List.of())
                .collocations(s.getCollocations() != null
                        ? s.getCollocations().stream().map(SenseCollocation::getCollocationWord).toList()
                        : List.of())
                .topic(s.getTopic() != null ? s.getTopic().getName() : null)
                .dataSource(s.getDataSource() != null ? s.getDataSource().name() : DEFAULT_DATA_SOURCE)
                .questionCount(qCount)
                .recommended(Boolean.TRUE.equals(s.getIsRecommended()))
                .usageContextVn(s.getUsageContextVn())
                .examples(extraExamples)
                .collocationItems(collocationItems)
                .synonymItems(synonymItems)
                .antonymItems(antonymItems)
                .relatedWords(relatedWords)
                .build();
    }

    /**
     * Resolves a safe pronunciation audio URL, delegating to {@link WritingTtsService} when configured.
     *
     * @param word           target word
     * @param accent         pronunciation accent
     * @param storedAudioUrl stored external audio URL
     * @return resolved safe audio URL or {@code null}
     */
    @Nullable
    private String resolveAudioUrl(String word, String accent, @Nullable String storedAudioUrl) {
        if (writingTtsService != null) {
            return writingTtsService.resolvePronunciationAudioUrl(word, accent, storedAudioUrl);
        }
        return WritingTtsService.isBlockedExternalAudioUrl(storedAudioUrl) ? null : storedAudioUrl;
    }

    /**
     * Maps a {@link GrammarMultipleChoiceQuestion} entity into a practice question DTO.
     *
     * @param q MCQ entity
     * @return mapped practice question DTO
     */
    private CustomListPracticeQuestionDto toPracticeQuestionDto(GrammarMultipleChoiceQuestion q) {
        List<String> options = List.of();
        try {
            options = objectMapper.readValue(q.getOptionsJson(), new TypeReference<List<String>>() {});
        } catch (Exception ignored) {
            // Fall back to empty options list when stored JSON is malformed
        }
        return new CustomListPracticeQuestionDto(
                q.getId(),
                q.getVocabulary() != null ? q.getVocabulary().getId() : null,
                q.getSense() != null ? q.getSense().getId() : null,
                q.getIdiom() != null ? q.getIdiom().getId() : null,
                q.getPhrasalVerb() != null ? q.getPhrasalVerb().getId() : null,
                q.getVocabulary() != null ? q.getVocabulary().getWord() : "",
                q.getQuestionCategory() != null ? q.getQuestionCategory().name() : DEFAULT_QUESTION_CATEGORY,
                q.getGrammarTopic(),
                q.getGenerationSource() != null ? q.getGenerationSource().name() : DEFAULT_GENERATION_SOURCE,
                q.getDifficulty(),
                q.getQuestionText(),
                options,
                q.getCorrectIndex() != null ? q.getCorrectIndex() : 0,
                q.getCorrectAnswer(),
                q.getCompletedSentence(),
                q.getExplanationEn(),
                q.getExplanationVn()
        );
    }
}
