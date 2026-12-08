package com.parrotalk.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.McqQuestionCategory;
import com.parrotalk.backend.constant.Sm2Rating;
import com.parrotalk.backend.constant.VocabularyCrawlStatus;
import com.parrotalk.backend.constant.VocabularyListVisibility;
import com.parrotalk.backend.dto.vocablist.CompleteCustomListSessionRequest;
import com.parrotalk.backend.dto.vocablist.CompleteCustomListSessionResponse;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeCardDto;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeCardDto.FlashcardBackDto;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeSessionDto;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerRequest;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerResponse;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto.CollocationItemDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto.ExampleItemDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto.RelatedWordItemDto;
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
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.GrammarMultipleChoiceQuestionRepository;
import com.parrotalk.backend.repository.IdiomRepository;
import com.parrotalk.backend.repository.PhrasalVerbRepository;
import com.parrotalk.backend.repository.UserVocabularyListProgressRepository;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularyListShareRepository;
import com.parrotalk.backend.repository.VocabularySenseRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Hybrid SRS practice engine for Custom Vocabulary Lists supporting 0-AI deterministic modes
 * (Flashcard, Type Word, Listen & Type, Example Cloze, Deterministic MCQ), AI-bank contextual modes,
 * adaptive Smart Mix, server-side grading with SM-2 updates, and study streak integration.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
public class CustomListPracticeService {

    public static final String MODE_SMART_MIX = "SMART_MIX";
    public static final String MODE_FLASHCARD = "FLASHCARD";
    public static final String MODE_MULTIPLE_CHOICE = "MULTIPLE_CHOICE";
    public static final String MODE_FILL_BLANK = "FILL_BLANK";
    public static final String MODE_TYPE_WORD = "TYPE_WORD";
    public static final String MODE_LISTEN_TYPE = "LISTEN_TYPE";

    public static final String SOURCE_AI_BANK = "AI_BANK";
    public static final String SOURCE_DETERMINISTIC = "DETERMINISTIC";

    public static final String SUBTYPE_DEF_TO_WORD = "DEF_TO_WORD";
    public static final String SUBTYPE_WORD_TO_DEF = "WORD_TO_DEF";
    public static final String SUBTYPE_EXAMPLE_CLOZE = "EXAMPLE_CLOZE";
    public static final String SUBTYPE_TYPE_WORD = "TYPE_WORD";
    public static final String SUBTYPE_LISTEN_TYPE = "LISTEN_TYPE";
    public static final String SUBTYPE_FLASHCARD = "FLASHCARD";

    private static final String DETERMINISTIC_GENERATION_SOURCE = "DETERMINISTIC_CURATED";
    private static final Set<McqQuestionCategory> LEXICAL_BLANK_CATEGORIES = EnumSet.of(
            McqQuestionCategory.CONTEXTUAL_CLOZE,
            McqQuestionCategory.WORD_FORM,
            McqQuestionCategory.IDIOM_PHRASAL_VERB
    );
    private static final Pattern TRAILING_PUNCTUATION = Pattern.compile("[.,!?;:]+$");

    private final VocabularyListRepository listRepository;
    private final VocabularyListItemRepository itemRepository;
    private final VocabularyListShareRepository shareRepository;
    private final UserVocabularyListProgressRepository progressRepository;
    private final GrammarMultipleChoiceQuestionRepository mcqRepository;
    private final VocabularySenseRepository senseRepository;
    private final IdiomRepository idiomRepository;
    private final PhrasalVerbRepository phrasalVerbRepository;
    private final CustomListSrsService srsService;
    private final ObjectMapper objectMapper;
    @Nullable
    private final WritingTtsService writingTtsService;
    @Nullable
    private final UserLearningActivityService userLearningActivityService;

    @Autowired
    public CustomListPracticeService(
            VocabularyListRepository listRepository,
            VocabularyListItemRepository itemRepository,
            VocabularyListShareRepository shareRepository,
            UserVocabularyListProgressRepository progressRepository,
            GrammarMultipleChoiceQuestionRepository mcqRepository,
            VocabularySenseRepository senseRepository,
            IdiomRepository idiomRepository,
            PhrasalVerbRepository phrasalVerbRepository,
            CustomListSrsService srsService,
            ObjectMapper objectMapper,
            @Autowired(required = false) @Nullable WritingTtsService writingTtsService,
            @Autowired(required = false) @Nullable UserLearningActivityService userLearningActivityService) {
        this.listRepository = listRepository;
        this.itemRepository = itemRepository;
        this.shareRepository = shareRepository;
        this.progressRepository = progressRepository;
        this.mcqRepository = mcqRepository;
        this.senseRepository = senseRepository;
        this.idiomRepository = idiomRepository;
        this.phrasalVerbRepository = phrasalVerbRepository;
        this.srsService = srsService;
        this.objectMapper = objectMapper;
        this.writingTtsService = writingTtsService;
        this.userLearningActivityService = userLearningActivityService;
    }

    private record TargetView(
            String kind,
            UUID senseId,
            UUID idiomId,
            UUID phrasalVerbId,
            UUID vocabularyId,
            String displayTarget,
            String headword,
            List<String> wordForms,
            String partOfSpeech,
            String cefrLevel,
            String definitionEn,
            String definitionVn,
            String usageContextVn,
            List<ExampleItemDto> examples,
            List<CollocationItemDto> collocations,
            List<RelatedWordItemDto> synonyms,
            List<RelatedWordItemDto> antonyms,
            List<RelatedWordItemDto> relatedWords,
            String phoneticUk,
            String phoneticUs,
            String audioUkUrl,
            String audioUsUrl
    ) {}

    private record BlankMaskResult(String maskedSentence, String matchedForm) {}

    private record ResolvedPronunciation(
            @Nullable String phoneticUk,
            @Nullable String phoneticUs,
            @Nullable String audioUkUrl,
            @Nullable String audioUsUrl
    ) {}

    @Transactional(readOnly = true)
    public CustomListPracticeSessionDto buildPracticeSession(
            User user,
            UUID listId,
            @Nullable String shareToken,
            @Nullable String rawMode,
            @Nullable String categoryFilter,
            boolean dueOnly,
            int limit) {
        requireUser(user);
        VocabularyList list = findAccessibleList(user, listId, shareToken);
        List<VocabularyListItem> rawItems =
                itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);

        List<VocabularyListItem> playableItems = rawItems.stream()
                .filter(it -> it.getVocabulary() != null && it.getCrawlStatus() != VocabularyCrawlStatus.FAILED)
                .toList();

        List<UserVocabularyListProgress> progresses =
                progressRepository.findByUserIdAndVocabularyListId(user.getId(), listId);
        Map<UUID, UserVocabularyListProgress> progressByItemId = new HashMap<>();
        for (UserVocabularyListProgress p : progresses) {
            if (p.getListItem() != null && p.getListItem().getId() != null) {
                progressByItemId.put(p.getListItem().getId(), p);
            }
        }

        LocalDateTime now = LocalDateTime.now();
        int totalItems = playableItems.size();
        int dueCount = 0;
        int newCount = 0;
        int learningCount = 0;
        int reviewingCount = 0;
        int masteredCount = 0;

        for (VocabularyListItem item : playableItems) {
            UserVocabularyListProgress p = progressByItemId.get(item.getId());
            if (srsService.isDue(p, now)) {
                dueCount++;
            }
            String mastery = p != null && p.getMasteryLevel() != null ? p.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;
            switch (mastery) {
                case CustomListSrsService.MASTERY_MASTERED -> masteredCount++;
                case CustomListSrsService.MASTERY_REVIEWING -> reviewingCount++;
                case CustomListSrsService.MASTERY_LEARNING -> learningCount++;
                default -> newCount++;
            }
        }
        int masteryPercent = totalItems == 0 ? 0 : (int) Math.round((masteredCount * 100.0) / totalItems);

        // Preload AI questions scoped to selected non-duplicate targets
        Set<UUID> allSenseIds = new LinkedHashSet<>();
        Set<UUID> allIdiomIds = new LinkedHashSet<>();
        Set<UUID> allPvIds = new LinkedHashSet<>();
        Map<UUID, List<TargetView>> targetsByItemId = new HashMap<>();
        List<TargetView> allListTargets = new ArrayList<>();

        for (VocabularyListItem item : playableItems) {
            List<TargetView> itemTargets = resolveItemTargets(item, list.getTargetCefr());
            targetsByItemId.put(item.getId(), itemTargets);
            allListTargets.addAll(itemTargets);
            for (TargetView tv : itemTargets) {
                if (tv.senseId() != null) allSenseIds.add(tv.senseId());
                if (tv.idiomId() != null) allIdiomIds.add(tv.idiomId());
                if (tv.phrasalVerbId() != null) allPvIds.add(tv.phrasalVerbId());
            }
        }

        Map<UUID, List<GrammarMultipleChoiceQuestion>> aiByTargetId = new HashMap<>();
        Set<UUID> uniqueQuestionIds = new HashSet<>();
        Set<String> availableCategoryNames = new LinkedHashSet<>();

        if (!allSenseIds.isEmpty()) {
            for (GrammarMultipleChoiceQuestion q : mcqRepository.findBySenseIdIn(allSenseIds)) {
                if (q.getSense() != null && q.getSense().getId() != null) {
                    aiByTargetId.computeIfAbsent(q.getSense().getId(), k -> new ArrayList<>()).add(q);
                    if (q.getId() != null) uniqueQuestionIds.add(q.getId());
                    if (q.getQuestionCategory() != null) availableCategoryNames.add(q.getQuestionCategory().name());
                }
            }
        }
        if (!allIdiomIds.isEmpty()) {
            for (GrammarMultipleChoiceQuestion q : mcqRepository.findByIdiomIdIn(allIdiomIds)) {
                if (q.getIdiom() != null && q.getIdiom().getId() != null) {
                    aiByTargetId.computeIfAbsent(q.getIdiom().getId(), k -> new ArrayList<>()).add(q);
                    if (q.getId() != null) uniqueQuestionIds.add(q.getId());
                    if (q.getQuestionCategory() != null) availableCategoryNames.add(q.getQuestionCategory().name());
                }
            }
        }
        if (!allPvIds.isEmpty()) {
            for (GrammarMultipleChoiceQuestion q : mcqRepository.findByPhrasalVerbIdIn(allPvIds)) {
                if (q.getPhrasalVerb() != null && q.getPhrasalVerb().getId() != null) {
                    aiByTargetId.computeIfAbsent(q.getPhrasalVerb().getId(), k -> new ArrayList<>()).add(q);
                    if (q.getId() != null) uniqueQuestionIds.add(q.getId());
                    if (q.getQuestionCategory() != null) availableCategoryNames.add(q.getQuestionCategory().name());
                }
            }
        }

        String mode = normalizeMode(rawMode);
        int boundedLimit = Math.max(1, Math.min(limit, 50));

        List<VocabularyListItem> filteredItems = dueOnly
                ? playableItems.stream().filter(it -> srsService.isDue(progressByItemId.get(it.getId()), now)).toList()
                : playableItems;

        List<VocabularyListItem> prioritized = new ArrayList<>(filteredItems);
        // Shuffle first so items in equal urgency buckets rotate naturally across sessions
        Collections.shuffle(prioritized);
        prioritized.sort(Comparator
                .comparingInt((VocabularyListItem it) -> urgencyBucket(progressByItemId.get(it.getId()), now))
                .thenComparing(it -> {
                    UserVocabularyListProgress p = progressByItemId.get(it.getId());
                    return p != null && p.getNextReviewAt() != null ? p.getNextReviewAt() : LocalDateTime.MAX;
                })
                .thenComparingInt(it -> it.getDisplayOrder() != null ? it.getDisplayOrder() : 0));

        List<CustomListPracticeCardDto> cards = new ArrayList<>();
        boolean hasCategoryFilter = StringUtils.isNotBlank(categoryFilter) && !"ALL".equalsIgnoreCase(categoryFilter);

        if (hasCategoryFilter && MODE_MULTIPLE_CHOICE.equals(mode)) {
            for (VocabularyListItem item : prioritized) {
                List<TargetView> itemTargets = targetsByItemId.getOrDefault(item.getId(), List.of());
                UserVocabularyListProgress progress = progressByItemId.get(item.getId());
                for (TargetView target : itemTargets) {
                    List<GrammarMultipleChoiceQuestion> matching = getAiQuestionsForTarget(target, aiByTargetId).stream()
                            .filter(q -> q.getQuestionCategory() != null
                                    && categoryFilter.equalsIgnoreCase(q.getQuestionCategory().name()))
                            .toList();
                    if (!matching.isEmpty()) {
                        GrammarMultipleChoiceQuestion chosen = matching.get(ThreadLocalRandom.current().nextInt(matching.size()));
                        CustomListPracticeCardDto card = buildAiMcqCard(item, target, chosen, progress);
                        if (card != null) {
                            cards.add(card);
                            if (cards.size() >= boundedLimit) break;
                        }
                    }
                }
                if (cards.size() >= boundedLimit) break;
            }
        } else {
            int maxCards = Math.min(boundedLimit, prioritized.size());
            for (int i = 0; i < maxCards; i++) {
                VocabularyListItem item = prioritized.get(i);
                UserVocabularyListProgress progress = progressByItemId.get(item.getId());
                List<TargetView> itemTargets = targetsByItemId.getOrDefault(item.getId(), List.of());
                if (itemTargets.isEmpty()) {
                    continue;
                }
                TargetView target = pickTargetForSession(itemTargets, aiByTargetId, mode);
                String desiredCardType = resolveDesiredCardType(mode, progress, i);
                CustomListPracticeCardDto card = buildCardForTarget(
                        item, target, desiredCardType, aiByTargetId, allListTargets, progress, i);
                if (card != null) {
                    cards.add(card);
                }
            }
        }

        return CustomListPracticeSessionDto.builder()
                .listId(list.getId())
                .listTitle(list.getTitle())
                .mode(mode)
                .dueOnly(dueOnly)
                .totalItems(totalItems)
                .dueCount(dueCount)
                .newCount(newCount)
                .learningCount(learningCount)
                .reviewingCount(reviewingCount)
                .masteredCount(masteredCount)
                .masteryPercent(masteryPercent)
                .aiQuestionCount(uniqueQuestionIds.size())
                .availableCategories(new ArrayList<>(availableCategoryNames))
                .cards(cards)
                .build();
    }

    @Transactional
    public SubmitCustomListAnswerResponse gradeAndRecordAnswer(
            User user,
            UUID listId,
            @Nullable String shareToken,
            SubmitCustomListAnswerRequest request) {
        requireUser(user);
        VocabularyList list = findAccessibleList(user, listId, shareToken);
        LocalDateTime now = LocalDateTime.now();

        GrammarMultipleChoiceQuestion mcq = request.questionId() != null
                ? mcqRepository.findById(request.questionId()).orElse(null)
                : null;
        VocabularyListItem item = resolveListItem(listId, request, mcq);

        String cardType = StringUtils.trimToEmpty(request.cardType()).toUpperCase(Locale.ROOT);
        String subtype = StringUtils.trimToEmpty(request.deterministicSubtype()).toUpperCase(Locale.ROOT);
        boolean usedHint = Boolean.TRUE.equals(request.usedHint());
        boolean retryAttempt = Boolean.TRUE.equals(request.retryAttempt());

        boolean isCorrect;
        Sm2Rating rating;
        String targetWord = "";
        String correctAnswer = "";
        String completedSentence = null;
        String explanationEn = null;
        String explanationVn = null;
        String usageContextVn = null;
        String userNote = item != null ? item.getUserNote() : null;
        ResolvedPronunciation pronunciation = new ResolvedPronunciation(null, null, null, null);

        if (mcq != null) {
            targetWord = resolveTargetWordFromMcq(mcq, item);
            correctAnswer = StringUtils.defaultString(mcq.getCorrectAnswer());
            completedSentence = mcq.getCompletedSentence();
            explanationEn = mcq.getExplanationEn();
            explanationVn = mcq.getExplanationVn();
            usageContextVn = mcq.getSense() != null ? mcq.getSense().getUsageContextVn()
                    : (mcq.getIdiom() != null ? mcq.getIdiom().getUsageContextVn()
                    : (mcq.getPhrasalVerb() != null ? mcq.getPhrasalVerb().getUsageContextVn() : null));
            pronunciation = resolvePronunciation(
                    mcq.getVocabulary() != null ? mcq.getVocabulary() : (item != null ? item.getVocabulary() : null),
                    targetWord);

            if (StringUtils.isNotBlank(request.userAnswer())) {
                isCorrect = normalizeAnswer(request.userAnswer()).equals(normalizeAnswer(correctAnswer));
            } else {
                isCorrect = request.resolvedIsCorrectFallback();
            }
            rating = srsService.resolveRating(request.selfRating(), isCorrect, usedHint);
        } else {
            TargetView targetView = resolveTargetViewForAnswer(request, item);
            targetWord = targetView != null ? targetView.displayTarget()
                    : (item != null ? StringUtils.defaultString(item.getRawWord()) : "");
            if (targetView != null) {
                pronunciation = new ResolvedPronunciation(
                        targetView.phoneticUk(), targetView.phoneticUs(),
                        targetView.audioUkUrl(), targetView.audioUsUrl());
                usageContextVn = targetView.usageContextVn();
                explanationEn = targetView.definitionEn();
                explanationVn = targetView.definitionVn();
                if (!targetView.examples().isEmpty()) {
                    completedSentence = targetView.examples().get(0).en();
                }
            }

            if (MODE_FLASHCARD.equals(cardType) || SUBTYPE_FLASHCARD.equals(subtype)) {
                rating = srsService.resolveRating(request.selfRating(), true, false);
                isCorrect = rating != Sm2Rating.AGAIN;
                correctAnswer = targetWord;
            } else if (SUBTYPE_WORD_TO_DEF.equals(subtype) && targetView != null) {
                correctAnswer = StringUtils.defaultIfBlank(targetView.definitionVn(), targetView.definitionEn());
                isCorrect = StringUtils.isNotBlank(request.userAnswer())
                        && normalizeAnswer(request.userAnswer()).equals(normalizeAnswer(correctAnswer));
                rating = srsService.resolveRating(request.selfRating(), isCorrect, usedHint);
            } else if (SUBTYPE_EXAMPLE_CLOZE.equals(subtype) || MODE_FILL_BLANK.equals(cardType)) {
                Set<String> acceptable = new LinkedHashSet<>();
                if (StringUtils.isNotBlank(targetWord)) acceptable.add(targetWord);
                if (targetView != null) {
                    if (StringUtils.isNotBlank(targetView.headword())) acceptable.add(targetView.headword());
                    acceptable.addAll(targetView.wordForms());
                }
                String userNorm = normalizeAnswer(request.userAnswer());
                String matched = null;
                for (String candidate : acceptable) {
                    if (StringUtils.isNotBlank(candidate) && normalizeAnswer(candidate).equals(userNorm)) {
                        matched = candidate;
                        break;
                    }
                }
                isCorrect = matched != null;
                correctAnswer = matched != null ? matched : resolveExampleCorrectForm(targetView, targetWord);
                rating = srsService.resolveRating(request.selfRating(), isCorrect, usedHint);
            } else if (StringUtils.isNotBlank(request.userAnswer())) {
                Set<String> acceptable = new LinkedHashSet<>();
                if (StringUtils.isNotBlank(targetWord)) acceptable.add(targetWord);
                if (targetView != null && StringUtils.isNotBlank(targetView.headword())) {
                    acceptable.add(targetView.headword());
                }
                String userNorm = normalizeAnswer(request.userAnswer());
                isCorrect = acceptable.stream()
                        .filter(StringUtils::isNotBlank)
                        .anyMatch(acc -> normalizeAnswer(acc).equals(userNorm));
                correctAnswer = targetWord;
                rating = srsService.resolveRating(request.selfRating(), isCorrect, usedHint);
            } else {
                isCorrect = request.resolvedIsCorrectFallback();
                correctAnswer = targetWord;
                rating = srsService.resolveRating(request.selfRating(), isCorrect, usedHint);
            }
        }

        UserVocabularyListProgress progress = null;
        boolean srsUpdated = false;
        if (item != null) {
            final VocabularyListItem targetItem = item;
            Optional<UserVocabularyListProgress> existingOpt =
                    progressRepository.findByUserIdAndListItemId(user.getId(), targetItem.getId());
            if (existingOpt.isEmpty() && !retryAttempt) {
                int revived = progressRepository.reviveSoftDeletedByUserIdAndListItemId(user.getId(), targetItem.getId());
                if (revived > 0) {
                    existingOpt = progressRepository.findByUserIdAndListItemId(user.getId(), targetItem.getId());
                }
            }
            progress = existingOpt.orElseGet(() -> UserVocabularyListProgress.builder()
                    .user(user)
                    .vocabularyList(list)
                    .listItem(targetItem)
                    .masteryLevel(CustomListSrsService.MASTERY_NEW)
                    .correctCount(0)
                    .wrongCount(0)
                    .easeFactor(2.5)
                    .intervalDays(0)
                    .repetitions(0)
                    .lapses(0)
                    .build());
            if (!retryAttempt) {
                srsService.applyReview(progress, rating, now);
                UserVocabularyListProgress saved = progressRepository.save(progress);
                if (saved != null) {
                    progress = saved;
                }
                srsUpdated = true;
            }
        }

        return SubmitCustomListAnswerResponse.builder()
                .isCorrect(isCorrect)
                .listItemId(item != null ? item.getId() : null)
                .targetWord(targetWord)
                .correctAnswer(correctAnswer)
                .completedSentence(completedSentence)
                .explanationEn(explanationEn)
                .explanationVn(explanationVn)
                .usageContextVn(usageContextVn)
                .userNote(userNote)
                .phoneticUk(pronunciation.phoneticUk())
                .phoneticUs(pronunciation.phoneticUs())
                .audioUkUrl(pronunciation.audioUkUrl())
                .audioUsUrl(pronunciation.audioUsUrl())
                .masteryLevel(progress != null ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW)
                .easeFactor(progress != null && progress.getEaseFactor() != null ? progress.getEaseFactor() : 2.5)
                .intervalDays(progress != null && progress.getIntervalDays() != null ? progress.getIntervalDays() : 0)
                .repetitions(progress != null && progress.getRepetitions() != null ? progress.getRepetitions() : 0)
                .lapses(progress != null && progress.getLapses() != null ? progress.getLapses() : 0)
                .correctCount(progress != null && progress.getCorrectCount() != null ? progress.getCorrectCount() : 0)
                .wrongCount(progress != null && progress.getWrongCount() != null ? progress.getWrongCount() : 0)
                .nextReviewAt(progress != null ? progress.getNextReviewAt() : null)
                .nextReviewLabel(srsService.formatNextReviewLabel(progress, now))
                .srsUpdated(srsUpdated)
                .build();
    }

    @Transactional
    public CompleteCustomListSessionResponse completePracticeSession(
            User user,
            UUID listId,
            @Nullable String shareToken,
            CompleteCustomListSessionRequest request) {
        requireUser(user);
        findAccessibleList(user, listId, shareToken);

        int total = Math.max(0, request.totalAnswered());
        int correct = Math.max(0, Math.min(total, request.correctCount()));
        boolean streakUpdated = false;
        if (total > 0 && userLearningActivityService != null) {
            userLearningActivityService.recordStudyDay(user.getId());
            streakUpdated = true;
        }
        int accuracy = total == 0 ? 0 : (int) Math.round((correct * 100.0) / total);
        return new CompleteCustomListSessionResponse(streakUpdated, total, correct, accuracy);
    }

    private CustomListPracticeCardDto buildCardForTarget(
            VocabularyListItem item,
            TargetView target,
            String desiredCardType,
            Map<UUID, List<GrammarMultipleChoiceQuestion>> aiByTargetId,
            List<TargetView> allListTargets,
            @Nullable UserVocabularyListProgress progress,
            int index) {
        return switch (desiredCardType) {
            case MODE_FLASHCARD -> buildFlashcardCard(item, target, progress);
            case MODE_MULTIPLE_CHOICE -> buildMcqOrFallback(item, target, aiByTargetId, allListTargets, progress, index);
            case MODE_FILL_BLANK -> buildFillBlankOrFallback(item, target, aiByTargetId, progress);
            case MODE_LISTEN_TYPE -> buildListenTypeCard(item, target, progress);
            case MODE_TYPE_WORD -> buildTypeWordCard(item, target, progress);
            default -> buildFlashcardCard(item, target, progress);
        };
    }

    private CustomListPracticeCardDto buildMcqOrFallback(
            VocabularyListItem item,
            TargetView target,
            Map<UUID, List<GrammarMultipleChoiceQuestion>> aiByTargetId,
            List<TargetView> allListTargets,
            @Nullable UserVocabularyListProgress progress,
            int index) {
        List<GrammarMultipleChoiceQuestion> aiList = getAiQuestionsForTarget(target, aiByTargetId);
        if (!aiList.isEmpty()) {
            GrammarMultipleChoiceQuestion chosen = aiList.get(ThreadLocalRandom.current().nextInt(aiList.size()));
            CustomListPracticeCardDto aiCard = buildAiMcqCard(item, target, chosen, progress);
            if (aiCard != null) {
                return aiCard;
            }
        }
        CustomListPracticeCardDto deterministicMcq = buildDeterministicMcqCard(
                item, target, allListTargets, progress, index % 2 == 1);
        if (deterministicMcq != null) {
            return deterministicMcq;
        }
        return buildTypeWordCard(item, target, progress);
    }

    private CustomListPracticeCardDto buildFillBlankOrFallback(
            VocabularyListItem item,
            TargetView target,
            Map<UUID, List<GrammarMultipleChoiceQuestion>> aiByTargetId,
            @Nullable UserVocabularyListProgress progress) {
        List<GrammarMultipleChoiceQuestion> blankAi = getAiQuestionsForTarget(target, aiByTargetId).stream()
                .filter(q -> isEligibleAiFillBlankQuestion(q, target))
                .toList();
        if (!blankAi.isEmpty()) {
            GrammarMultipleChoiceQuestion q = blankAi.get(ThreadLocalRandom.current().nextInt(blankAi.size()));
            String mastery = progress != null && progress.getMasteryLevel() != null
                    ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;
            return CustomListPracticeCardDto.builder()
                    .cardId("ai-fb-" + q.getId())
                    .listItemId(item.getId())
                    .vocabularyId(target.vocabularyId())
                    .senseId(target.senseId())
                    .idiomId(target.idiomId())
                    .phrasalVerbId(target.phrasalVerbId())
                    .mcqQuestionId(q.getId())
                    .cardType(MODE_FILL_BLANK)
                    .source(SOURCE_AI_BANK)
                    .questionCategory(q.getQuestionCategory() != null ? q.getQuestionCategory().name() : null)
                    .generationSource(q.getGenerationSource() != null ? q.getGenerationSource().name() : null)
                    .difficulty(q.getDifficulty())
                    .partOfSpeech(target.partOfSpeech())
                    .promptText(q.getQuestionText())
                    .promptMeaningVn(target.definitionVn())
                    .promptMeaningEn(target.definitionEn())
                    .options(List.of())
                    .maskedWordHint(maskWordHint(q.getCorrectAnswer()))
                    .usageContextVn(target.usageContextVn())
                    .userNote(item.getUserNote())
                    .masteryLevel(mastery)
                    .build();
        }

        for (ExampleItemDto ex : target.examples()) {
            BlankMaskResult masked = blankOutTargetInSentence(ex.en(), target.displayTarget(), target.headword(), target.wordForms());
            if (masked != null) {
                String mastery = progress != null && progress.getMasteryLevel() != null
                        ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;
                return CustomListPracticeCardDto.builder()
                        .cardId("det-fb-" + item.getId() + "-" + targetKey(target))
                        .listItemId(item.getId())
                        .vocabularyId(target.vocabularyId())
                        .senseId(target.senseId())
                        .idiomId(target.idiomId())
                        .phrasalVerbId(target.phrasalVerbId())
                        .cardType(MODE_FILL_BLANK)
                        .source(SOURCE_DETERMINISTIC)
                        .deterministicSubtype(SUBTYPE_EXAMPLE_CLOZE)
                        .questionCategory(McqQuestionCategory.CONTEXTUAL_CLOZE.name())
                        .generationSource(DETERMINISTIC_GENERATION_SOURCE)
                        .difficulty(target.cefrLevel())
                        .partOfSpeech(target.partOfSpeech())
                        .promptText(masked.maskedSentence())
                        .promptMeaningVn(StringUtils.defaultIfBlank(ex.vn(), target.definitionVn()))
                        .promptMeaningEn(target.definitionEn())
                        .options(List.of())
                        .maskedWordHint(maskWordHint(masked.matchedForm()))
                        .usageContextVn(target.usageContextVn())
                        .userNote(item.getUserNote())
                        .masteryLevel(mastery)
                        .build();
            }
        }

        return buildTypeWordCard(item, target, progress);
    }

    @Nullable
    private CustomListPracticeCardDto buildAiMcqCard(
            VocabularyListItem item,
            TargetView target,
            GrammarMultipleChoiceQuestion q,
            @Nullable UserVocabularyListProgress progress) {
        List<String> options = parseOptions(q.getOptionsJson());
        if (options.size() < 2) {
            return null;
        }
        List<String> shuffledOptions = new ArrayList<>(options);
        Collections.shuffle(shuffledOptions);

        String mastery = progress != null && progress.getMasteryLevel() != null
                ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;
        return CustomListPracticeCardDto.builder()
                .cardId("ai-mcq-" + q.getId())
                .listItemId(item.getId())
                .vocabularyId(target.vocabularyId())
                .senseId(target.senseId())
                .idiomId(target.idiomId())
                .phrasalVerbId(target.phrasalVerbId())
                .mcqQuestionId(q.getId())
                .cardType(MODE_MULTIPLE_CHOICE)
                .source(SOURCE_AI_BANK)
                .questionCategory(q.getQuestionCategory() != null ? q.getQuestionCategory().name() : null)
                .generationSource(q.getGenerationSource() != null ? q.getGenerationSource().name() : null)
                .difficulty(q.getDifficulty())
                .partOfSpeech(target.partOfSpeech())
                .promptText(q.getQuestionText())
                .options(shuffledOptions)
                .usageContextVn(target.usageContextVn())
                .userNote(item.getUserNote())
                .masteryLevel(mastery)
                .build();
    }

    @Nullable
    private CustomListPracticeCardDto buildDeterministicMcqCard(
            VocabularyListItem item,
            TargetView target,
            List<TargetView> allListTargets,
            @Nullable UserVocabularyListProgress progress,
            boolean preferWordToDef) {
        if (preferWordToDef) {
            CustomListPracticeCardDto wordToDef = buildWordToDefMcq(item, target, allListTargets, progress);
            if (wordToDef != null) return wordToDef;
            return buildDefToWordMcq(item, target, allListTargets, progress);
        }
        CustomListPracticeCardDto defToWord = buildDefToWordMcq(item, target, allListTargets, progress);
        if (defToWord != null) return defToWord;
        return buildWordToDefMcq(item, target, allListTargets, progress);
    }

    @Nullable
    private CustomListPracticeCardDto buildDefToWordMcq(
            VocabularyListItem item,
            TargetView target,
            List<TargetView> allListTargets,
            @Nullable UserVocabularyListProgress progress) {
        String answer = target.displayTarget();
        if (StringUtils.isBlank(answer)) {
            return null;
        }
        List<String> distractors = new ArrayList<>();
        Set<String> usedLower = new HashSet<>();
        usedLower.add(answer.trim().toLowerCase(Locale.ROOT));
        if (StringUtils.isNotBlank(target.headword())) {
            usedLower.add(target.headword().trim().toLowerCase(Locale.ROOT));
        }

        for (RelatedWordItemDto rw : target.relatedWords()) {
            addDistractorIfNew(rw.word(), usedLower, distractors);
            if (distractors.size() >= 3) break;
        }
        if (distractors.size() < 3) {
            List<TargetView> shuffledPool = new ArrayList<>(allListTargets);
            Collections.shuffle(shuffledPool);
            for (TargetView other : shuffledPool) {
                addDistractorIfNew(other.displayTarget(), usedLower, distractors);
                if (distractors.size() >= 3) break;
            }
        }
        if (distractors.size() < 3) {
            for (RelatedWordItemDto syn : target.synonyms()) {
                addDistractorIfNew(syn.word(), usedLower, distractors);
                if (distractors.size() >= 3) break;
            }
        }
        if (distractors.size() < 3) {
            for (RelatedWordItemDto ant : target.antonyms()) {
                addDistractorIfNew(ant.word(), usedLower, distractors);
                if (distractors.size() >= 3) break;
            }
        }
        if (distractors.size() < 3) {
            return null;
        }

        List<String> options = new ArrayList<>(4);
        options.add(answer);
        options.addAll(distractors.subList(0, 3));
        Collections.shuffle(options);

        String prompt = StringUtils.isNotBlank(target.definitionEn())
                ? "Từ hoặc cụm từ nào khớp với định nghĩa: \"" + target.definitionEn() + "\"?"
                : "Chọn từ mang nghĩa: \"" + StringUtils.defaultString(target.definitionVn()) + "\"";
        String mastery = progress != null && progress.getMasteryLevel() != null
                ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;

        return CustomListPracticeCardDto.builder()
                .cardId("det-mcq-d2w-" + item.getId() + "-" + targetKey(target))
                .listItemId(item.getId())
                .vocabularyId(target.vocabularyId())
                .senseId(target.senseId())
                .idiomId(target.idiomId())
                .phrasalVerbId(target.phrasalVerbId())
                .cardType(MODE_MULTIPLE_CHOICE)
                .source(SOURCE_DETERMINISTIC)
                .deterministicSubtype(SUBTYPE_DEF_TO_WORD)
                .questionCategory("DEFINITION_MATCH")
                .generationSource(DETERMINISTIC_GENERATION_SOURCE)
                .difficulty(target.cefrLevel())
                .partOfSpeech(target.partOfSpeech())
                .promptText(prompt)
                .promptMeaningVn(target.definitionVn())
                .promptMeaningEn(target.definitionEn())
                .options(options)
                .usageContextVn(target.usageContextVn())
                .userNote(item.getUserNote())
                .masteryLevel(mastery)
                .build();
    }

    @Nullable
    private CustomListPracticeCardDto buildWordToDefMcq(
            VocabularyListItem item,
            TargetView target,
            List<TargetView> allListTargets,
            @Nullable UserVocabularyListProgress progress) {
        String correctDef = StringUtils.defaultIfBlank(target.definitionVn(), target.definitionEn());
        if (StringUtils.isBlank(correctDef)) {
            return null;
        }
        List<String> distractors = new ArrayList<>();
        Set<String> usedLower = new HashSet<>();
        usedLower.add(correctDef.trim().toLowerCase(Locale.ROOT));

        List<TargetView> shuffledPool = new ArrayList<>(allListTargets);
        Collections.shuffle(shuffledPool);
        for (TargetView other : shuffledPool) {
            if (Objects.equals(other.vocabularyId(), target.vocabularyId())) {
                continue;
            }
            String candDef = StringUtils.defaultIfBlank(other.definitionVn(), other.definitionEn());
            addDistractorIfNew(candDef, usedLower, distractors);
            if (distractors.size() >= 3) break;
        }
        if (distractors.size() < 3) {
            return null;
        }

        List<String> options = new ArrayList<>(4);
        options.add(correctDef);
        options.addAll(distractors.subList(0, 3));
        Collections.shuffle(options);

        String posLabel = StringUtils.isNotBlank(target.partOfSpeech()) ? " (" + target.partOfSpeech() + ")" : "";
        String mastery = progress != null && progress.getMasteryLevel() != null
                ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;

        return CustomListPracticeCardDto.builder()
                .cardId("det-mcq-w2d-" + item.getId() + "-" + targetKey(target))
                .listItemId(item.getId())
                .vocabularyId(target.vocabularyId())
                .senseId(target.senseId())
                .idiomId(target.idiomId())
                .phrasalVerbId(target.phrasalVerbId())
                .cardType(MODE_MULTIPLE_CHOICE)
                .source(SOURCE_DETERMINISTIC)
                .deterministicSubtype(SUBTYPE_WORD_TO_DEF)
                .questionCategory("DEFINITION_MATCH")
                .generationSource(DETERMINISTIC_GENERATION_SOURCE)
                .difficulty(target.cefrLevel())
                .partOfSpeech(target.partOfSpeech())
                .phoneticUk(target.phoneticUk())
                .phoneticUs(target.phoneticUs())
                .audioUkUrl(target.audioUkUrl())
                .audioUsUrl(target.audioUsUrl())
                .promptText("Nghĩa đúng nhất của \"" + target.displayTarget() + "\"" + posLabel + " là gì?")
                .options(options)
                .usageContextVn(target.usageContextVn())
                .userNote(item.getUserNote())
                .masteryLevel(mastery)
                .build();
    }

    private CustomListPracticeCardDto buildTypeWordCard(
            VocabularyListItem item,
            TargetView target,
            @Nullable UserVocabularyListProgress progress) {
        String maskedExample = firstMaskedExample(target);
        String mastery = progress != null && progress.getMasteryLevel() != null
                ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;

        return CustomListPracticeCardDto.builder()
                .cardId("det-tw-" + item.getId() + "-" + targetKey(target))
                .listItemId(item.getId())
                .vocabularyId(target.vocabularyId())
                .senseId(target.senseId())
                .idiomId(target.idiomId())
                .phrasalVerbId(target.phrasalVerbId())
                .cardType(MODE_TYPE_WORD)
                .source(SOURCE_DETERMINISTIC)
                .deterministicSubtype(SUBTYPE_TYPE_WORD)
                .generationSource(DETERMINISTIC_GENERATION_SOURCE)
                .difficulty(target.cefrLevel())
                .partOfSpeech(target.partOfSpeech())
                .promptText(StringUtils.defaultIfBlank(target.definitionEn(), target.definitionVn()))
                .promptMeaningVn(target.definitionVn())
                .promptMeaningEn(target.definitionEn())
                .options(List.of())
                .maskedWordHint(maskWordHint(target.displayTarget()))
                .exampleHintEn(maskedExample)
                .usageContextVn(target.usageContextVn())
                .userNote(item.getUserNote())
                .masteryLevel(mastery)
                .build();
    }

    private CustomListPracticeCardDto buildListenTypeCard(
            VocabularyListItem item,
            TargetView target,
            @Nullable UserVocabularyListProgress progress) {
        if (StringUtils.isBlank(target.audioUkUrl()) && StringUtils.isBlank(target.audioUsUrl())) {
            return buildTypeWordCard(item, target, progress);
        }
        String maskedExample = firstMaskedExample(target);
        String mastery = progress != null && progress.getMasteryLevel() != null
                ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;

        return CustomListPracticeCardDto.builder()
                .cardId("det-lt-" + item.getId() + "-" + targetKey(target))
                .listItemId(item.getId())
                .vocabularyId(target.vocabularyId())
                .senseId(target.senseId())
                .idiomId(target.idiomId())
                .phrasalVerbId(target.phrasalVerbId())
                .cardType(MODE_LISTEN_TYPE)
                .source(SOURCE_DETERMINISTIC)
                .deterministicSubtype(SUBTYPE_LISTEN_TYPE)
                .generationSource(DETERMINISTIC_GENERATION_SOURCE)
                .difficulty(target.cefrLevel())
                .partOfSpeech(target.partOfSpeech())
                .audioUkUrl(target.audioUkUrl())
                .audioUsUrl(target.audioUsUrl())
                .promptText("Nghe phát âm và gõ lại chính xác từ / cụm từ vừa nghe")
                .promptMeaningVn(target.definitionVn())
                .promptMeaningEn(target.definitionEn())
                .options(List.of())
                .maskedWordHint(maskWordHint(target.displayTarget()))
                .exampleHintEn(maskedExample)
                .usageContextVn(target.usageContextVn())
                .userNote(item.getUserNote())
                .masteryLevel(mastery)
                .build();
    }

    private CustomListPracticeCardDto buildFlashcardCard(
            VocabularyListItem item,
            TargetView target,
            @Nullable UserVocabularyListProgress progress) {
        String mastery = progress != null && progress.getMasteryLevel() != null
                ? progress.getMasteryLevel() : CustomListSrsService.MASTERY_NEW;
        ExampleItemDto primaryEx = target.examples().isEmpty() ? null : target.examples().get(0);
        List<ExampleItemDto> extraEx = target.examples().size() > 1
                ? target.examples().subList(1, target.examples().size())
                : List.of();

        FlashcardBackDto back = FlashcardBackDto.builder()
                .targetWord(target.displayTarget())
                .definitionEn(target.definitionEn())
                .definitionVn(target.definitionVn())
                .exampleEn(primaryEx != null ? primaryEx.en() : null)
                .exampleVn(primaryEx != null ? primaryEx.vn() : null)
                .extraExamples(extraEx)
                .usageContextVn(target.usageContextVn())
                .collocations(target.collocations())
                .synonyms(target.synonyms())
                .antonyms(target.antonyms())
                .relatedWords(target.relatedWords())
                .userNote(item.getUserNote())
                .projectedIntervals(srsService.projectIntervals(progress))
                .build();

        return CustomListPracticeCardDto.builder()
                .cardId("det-fc-" + item.getId() + "-" + targetKey(target))
                .listItemId(item.getId())
                .vocabularyId(target.vocabularyId())
                .senseId(target.senseId())
                .idiomId(target.idiomId())
                .phrasalVerbId(target.phrasalVerbId())
                .cardType(MODE_FLASHCARD)
                .source(SOURCE_DETERMINISTIC)
                .deterministicSubtype(SUBTYPE_FLASHCARD)
                .generationSource(DETERMINISTIC_GENERATION_SOURCE)
                .difficulty(target.cefrLevel())
                .partOfSpeech(target.partOfSpeech())
                .phoneticUk(target.phoneticUk())
                .phoneticUs(target.phoneticUs())
                .audioUkUrl(target.audioUkUrl())
                .audioUsUrl(target.audioUsUrl())
                .promptText(target.displayTarget())
                .options(List.of())
                .userNote(item.getUserNote())
                .masteryLevel(mastery)
                .flashcardBack(back)
                .build();
    }

    private List<TargetView> resolveItemTargets(VocabularyListItem item, @Nullable String listCefr) {
        Vocabulary vocab = item.getVocabulary();
        if (vocab == null) {
            return List.of();
        }
        ResolvedPronunciation pron = resolvePronunciation(vocab, vocab.getWord());
        List<String> wordForms = vocab.getWordForms() != null ? vocab.getWordForms() : List.of();
        String fallbackCefr = StringUtils.defaultIfBlank(listCefr, "B1");

        Map<UUID, VocabularySense> senseMap = new LinkedHashMap<>();
        if (vocab.getSenses() != null) {
            for (VocabularySense s : vocab.getSenses()) {
                if (s.getId() != null && s.getDuplicateOfSenseId() == null) {
                    senseMap.put(s.getId(), s);
                }
            }
        }
        Map<UUID, Idiom> idiomMap = new LinkedHashMap<>();
        if (vocab.getIdioms() != null) {
            for (Idiom idm : vocab.getIdioms()) {
                if (idm.getId() != null) idiomMap.put(idm.getId(), idm);
            }
        }
        Map<UUID, PhrasalVerb> pvMap = new LinkedHashMap<>();
        if (vocab.getPhrasalVerbs() != null) {
            for (PhrasalVerb pv : vocab.getPhrasalVerbs()) {
                if (pv.getId() != null) pvMap.put(pv.getId(), pv);
            }
        }

        List<TargetView> targets = new ArrayList<>();
        for (UUID sId : item.getSelectedSenseIds()) {
            VocabularySense s = senseMap.get(sId);
            if (s != null) {
                targets.add(toTargetView(vocab, s, wordForms, pron, fallbackCefr));
            }
        }
        for (UUID idmId : item.getSelectedIdiomIds()) {
            Idiom idm = idiomMap.get(idmId);
            if (idm != null) {
                targets.add(toTargetView(vocab, idm, fallbackCefr));
            }
        }
        for (UUID pvId : item.getSelectedPhrasalVerbIds()) {
            PhrasalVerb pv = pvMap.get(pvId);
            if (pv != null) {
                targets.add(toTargetView(vocab, pv, fallbackCefr));
            }
        }

        // Graceful fallback if user hasn't picked a sense yet
        if (targets.isEmpty() && !senseMap.isEmpty()) {
            VocabularySense first = senseMap.values().iterator().next();
            targets.add(toTargetView(vocab, first, wordForms, pron, fallbackCefr));
        } else if (targets.isEmpty()) {
            targets.add(new TargetView(
                    "VOCAB", null, null, null, vocab.getId(),
                    vocab.getWord(), vocab.getWord(), wordForms,
                    null, fallbackCefr,
                    null, vocab.getCommonMeaningVn(), null,
                    List.of(), List.of(), List.of(), List.of(), List.of(),
                    pron.phoneticUk(), pron.phoneticUs(), pron.audioUkUrl(), pron.audioUsUrl()
            ));
        }
        return targets;
    }

    private TargetView toTargetView(
            Vocabulary vocab,
            VocabularySense s,
            List<String> wordForms,
            ResolvedPronunciation pron,
            String fallbackCefr) {
        List<ExampleItemDto> examples = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (StringUtils.isNotBlank(s.getExampleEn())) {
            seen.add(s.getExampleEn().trim().toLowerCase(Locale.ROOT));
            examples.add(new ExampleItemDto(s.getExampleEn().trim(), StringUtils.trimToNull(s.getExampleVn())));
        }
        if (s.getExtraExamples() != null) {
            for (Map<String, String> ex : s.getExtraExamples()) {
                if (ex == null || StringUtils.isBlank(ex.get("en"))) continue;
                String en = ex.get("en").trim();
                if (seen.add(en.toLowerCase(Locale.ROOT))) {
                    examples.add(new ExampleItemDto(en, StringUtils.trimToNull(ex.get("vn"))));
                }
            }
        }

        List<CollocationItemDto> cols = s.getCollocations() != null
                ? s.getCollocations().stream()
                        .map(c -> new CollocationItemDto(c.getCollocationWord(), c.getCollocationVn()))
                        .toList()
                : List.of();
        List<RelatedWordItemDto> syns = s.getSynonyms() != null
                ? s.getSynonyms().stream()
                        .map(syn -> new RelatedWordItemDto(syn.getSynonymWord(), syn.getSynonymVn()))
                        .toList()
                : List.of();
        List<RelatedWordItemDto> ants = s.getAntonyms() != null
                ? s.getAntonyms().stream()
                        .map(ant -> new RelatedWordItemDto(ant.getAntonymWord(), ant.getAntonymVn()))
                        .toList()
                : List.of();
        List<RelatedWordItemDto> related = s.getRelatedWords() != null
                ? s.getRelatedWords().stream()
                        .filter(Objects::nonNull)
                        .map(rw -> new RelatedWordItemDto(rw.get("word"), rw.get("meaningVn")))
                        .filter(rw -> StringUtils.isNotBlank(rw.word()))
                        .toList()
                : List.of();

        return new TargetView(
                "SENSE",
                s.getId(), null, null, vocab.getId(),
                vocab.getWord(), vocab.getWord(), wordForms,
                s.getPartOfSpeech(),
                StringUtils.defaultIfBlank(s.getCefrLevel(), fallbackCefr),
                s.getDefinitionEn(),
                StringUtils.defaultIfBlank(s.getDefinitionVn(), vocab.getCommonMeaningVn()),
                s.getUsageContextVn(),
                examples, cols, syns, ants, related,
                pron.phoneticUk(), pron.phoneticUs(), pron.audioUkUrl(), pron.audioUsUrl()
        );
    }

    private TargetView toTargetView(Vocabulary vocab, Idiom idm, String fallbackCefr) {
        ResolvedPronunciation pron = resolvePronunciation(null, idm.getPhrase());
        List<ExampleItemDto> examples = StringUtils.isNotBlank(idm.getExample())
                ? List.of(new ExampleItemDto(idm.getExample().trim(), StringUtils.trimToNull(idm.getExampleVn())))
                : List.of();
        return new TargetView(
                "IDIOM", null, idm.getId(), null, vocab.getId(),
                idm.getPhrase(), vocab.getWord(), List.of(),
                "idiom", fallbackCefr,
                idm.getDefinition(), idm.getDefinitionVn(), idm.getUsageContextVn(),
                examples, List.of(), List.of(), List.of(), List.of(),
                null, null, pron.audioUkUrl(), pron.audioUsUrl()
        );
    }

    private TargetView toTargetView(Vocabulary vocab, PhrasalVerb pv, String fallbackCefr) {
        ResolvedPronunciation pron = resolvePronunciation(null, pv.getPhrase());
        List<ExampleItemDto> examples = StringUtils.isNotBlank(pv.getExample())
                ? List.of(new ExampleItemDto(pv.getExample().trim(), StringUtils.trimToNull(pv.getExampleVn())))
                : List.of();
        return new TargetView(
                "PHRASAL_VERB", null, null, pv.getId(), vocab.getId(),
                pv.getPhrase(), vocab.getWord(), List.of(),
                "phrasal verb", fallbackCefr,
                pv.getDefinition(), pv.getDefinitionVn(), pv.getUsageContextVn(),
                examples, List.of(), List.of(), List.of(), List.of(),
                null, null, pron.audioUkUrl(), pron.audioUsUrl()
        );
    }

    @Nullable
    private TargetView resolveTargetViewForAnswer(
            SubmitCustomListAnswerRequest request,
            @Nullable VocabularyListItem item) {
        Vocabulary vocab = item != null ? item.getVocabulary() : null;
        if (request.senseId() != null) {
            VocabularySense s = senseRepository.findById(request.senseId()).orElse(null);
            if (s != null) {
                Vocabulary v = s.getVocabulary() != null ? s.getVocabulary() : vocab;
                ResolvedPronunciation pron = resolvePronunciation(v, v != null ? v.getWord() : "");
                return toTargetView(v, s, v != null && v.getWordForms() != null ? v.getWordForms() : List.of(), pron, "B1");
            }
        }
        if (request.idiomId() != null) {
            Idiom idm = idiomRepository.findById(request.idiomId()).orElse(null);
            if (idm != null) {
                Vocabulary v = idm.getVocabulary() != null ? idm.getVocabulary() : vocab;
                return toTargetView(v, idm, "B1");
            }
        }
        if (request.phrasalVerbId() != null) {
            PhrasalVerb pv = phrasalVerbRepository.findById(request.phrasalVerbId()).orElse(null);
            if (pv != null) {
                Vocabulary v = pv.getVocabulary() != null ? pv.getVocabulary() : vocab;
                return toTargetView(v, pv, "B1");
            }
        }
        if (item != null && vocab != null) {
            List<TargetView> views = resolveItemTargets(item, null);
            return views.isEmpty() ? null : views.get(0);
        }
        return null;
    }

    @Nullable
    private VocabularyListItem resolveListItem(
            UUID listId,
            SubmitCustomListAnswerRequest request,
            @Nullable GrammarMultipleChoiceQuestion mcq) {
        if (request.listItemId() != null) {
            VocabularyListItem direct = itemRepository.findById(request.listItemId())
                    .filter(i -> i.getVocabularyList() != null && listId.equals(i.getVocabularyList().getId()))
                    .orElse(null);
            if (direct != null) {
                return direct;
            }
        }
        List<VocabularyListItem> items = itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);
        UUID senseId = request.senseId() != null ? request.senseId() : (mcq != null && mcq.getSense() != null ? mcq.getSense().getId() : null);
        UUID idiomId = request.idiomId() != null ? request.idiomId() : (mcq != null && mcq.getIdiom() != null ? mcq.getIdiom().getId() : null);
        UUID pvId = request.phrasalVerbId() != null ? request.phrasalVerbId() : (mcq != null && mcq.getPhrasalVerb() != null ? mcq.getPhrasalVerb().getId() : null);
        UUID vocabId = mcq != null && mcq.getVocabulary() != null ? mcq.getVocabulary().getId() : null;

        for (VocabularyListItem it : items) {
            if (senseId != null && it.getSelectedSenseIds().contains(senseId)) return it;
            if (idiomId != null && it.getSelectedIdiomIds().contains(idiomId)) return it;
            if (pvId != null && it.getSelectedPhrasalVerbIds().contains(pvId)) return it;
            if (vocabId != null && it.getVocabulary() != null && vocabId.equals(it.getVocabulary().getId())) return it;
        }
        return null;
    }

    private ResolvedPronunciation resolvePronunciation(@Nullable Vocabulary vocab, @Nullable String textFallback) {
        String ukIpa = null;
        String usIpa = null;
        String ukUrl = null;
        String usUrl = null;
        String word = vocab != null && StringUtils.isNotBlank(vocab.getWord()) ? vocab.getWord() : textFallback;

        if (vocab != null && vocab.getPronunciations() != null) {
            for (VocabularyPronunciation p : vocab.getPronunciations()) {
                if (p.getAccent() == null) continue;
                String accent = p.getAccent().trim().toUpperCase(Locale.ROOT);
                if ("UK".equals(accent) || "GB".equals(accent) || "EN-GB".equals(accent) || "EN_GB".equals(accent)) {
                    if (ukIpa == null && StringUtils.isNotBlank(p.getIpa())) ukIpa = p.getIpa().trim();
                    if (ukUrl == null) ukUrl = resolveSafeAudio(word, "UK", p.getAudioUrl());
                } else if ("US".equals(accent) || "EN-US".equals(accent) || "EN_US".equals(accent)) {
                    if (usIpa == null && StringUtils.isNotBlank(p.getIpa())) usIpa = p.getIpa().trim();
                    if (usUrl == null) usUrl = resolveSafeAudio(word, "US", p.getAudioUrl());
                }
            }
        }
        if (StringUtils.isNotBlank(word)) {
            if (ukUrl == null) ukUrl = resolveSafeAudio(word, "UK", null);
            if (usUrl == null) usUrl = resolveSafeAudio(word, "US", null);
        }
        return new ResolvedPronunciation(ukIpa, usIpa, ukUrl, usUrl);
    }

    @Nullable
    private String resolveSafeAudio(@Nullable String text, String accent, @Nullable String storedUrl) {
        if (StringUtils.isBlank(text) && StringUtils.isBlank(storedUrl)) {
            return null;
        }
        if (writingTtsService != null) {
            return writingTtsService.resolvePronunciationAudioUrl(text, accent, storedUrl);
        }
        if (StringUtils.isNotBlank(storedUrl) && !WritingTtsService.isBlockedExternalAudioUrl(storedUrl)) {
            return storedUrl.trim();
        }
        if (StringUtils.isNotBlank(text)) {
            String normalizedAccent = "UK".equalsIgnoreCase(accent) ? "UK" : "US";
            return "/api/writing/tts?text="
                    + URLEncoder.encode(text.trim(), StandardCharsets.UTF_8)
                    + "&accent="
                    + normalizedAccent;
        }
        return null;
    }

    private static boolean isEligibleAiFillBlankQuestion(GrammarMultipleChoiceQuestion q, TargetView target) {
        if (q.getQuestionCategory() == null || !LEXICAL_BLANK_CATEGORIES.contains(q.getQuestionCategory())) {
            return false;
        }
        String qText = q.getQuestionText();
        String correct = q.getCorrectAnswer();
        if (!StringUtils.contains(qText, "____") || StringUtils.isBlank(correct)) {
            return false;
        }
        if (CustomListQuestionBatchService.containsSpoilerWord(qText, correct)
                || CustomListQuestionBatchService.containsSpoilerWord(qText, target.displayTarget())) {
            return false;
        }
        String normAns = normalizeAnswer(correct);
        if (normAns.isEmpty()) {
            return false;
        }
        if (normAns.equals(normalizeAnswer(target.displayTarget()))
                || normAns.equals(normalizeAnswer(target.headword()))) {
            return true;
        }
        for (String wf : target.wordForms()) {
            if (StringUtils.isNotBlank(wf) && normAns.equals(normalizeAnswer(wf))) {
                return true;
            }
        }
        if (q.getQuestionCategory() == McqQuestionCategory.WORD_FORM) {
            String normHead = normalizeAnswer(target.headword());
            int minPrefix = Math.min(4, Math.min(normHead.length(), normAns.length()));
            if (minPrefix >= 3 && normAns.regionMatches(0, normHead, 0, minPrefix)) {
                return true;
            }
        }
        if (q.getQuestionCategory() == McqQuestionCategory.IDIOM_PHRASAL_VERB) {
            String normDisplay = normalizeAnswer(target.displayTarget());
            for (String token : normDisplay.split("\\s+")) {
                if (token.length() >= 4 && normAns.contains(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    private TargetView pickTargetForSession(
            List<TargetView> targets,
            Map<UUID, List<GrammarMultipleChoiceQuestion>> aiByTargetId,
            String mode) {
        if (targets.size() == 1) {
            return targets.get(0);
        }
        if (MODE_MULTIPLE_CHOICE.equals(mode) || MODE_FILL_BLANK.equals(mode) || MODE_SMART_MIX.equals(mode)) {
            List<TargetView> withAi = targets.stream()
                    .filter(t -> !getAiQuestionsForTarget(t, aiByTargetId).isEmpty())
                    .toList();
            if (!withAi.isEmpty()) {
                return withAi.get(ThreadLocalRandom.current().nextInt(withAi.size()));
            }
        }
        return targets.get(ThreadLocalRandom.current().nextInt(targets.size()));
    }

    private static List<GrammarMultipleChoiceQuestion> getAiQuestionsForTarget(
            TargetView target,
            Map<UUID, List<GrammarMultipleChoiceQuestion>> aiByTargetId) {
        UUID key = targetKey(target);
        return key != null ? aiByTargetId.getOrDefault(key, List.of()) : List.of();
    }

    @Nullable
    private static UUID targetKey(TargetView target) {
        if (target.senseId() != null) return target.senseId();
        if (target.idiomId() != null) return target.idiomId();
        return target.phrasalVerbId();
    }

    private static String resolveDesiredCardType(
            String mode,
            @Nullable UserVocabularyListProgress progress,
            int index) {
        if (!MODE_SMART_MIX.equals(mode)) {
            return mode;
        }
        if (progress == null || CustomListSrsService.MASTERY_NEW.equals(progress.getMasteryLevel())) {
            return index % 2 == 0 ? MODE_FLASHCARD : MODE_MULTIPLE_CHOICE;
        }
        return switch (progress.getMasteryLevel()) {
            case CustomListSrsService.MASTERY_LEARNING -> index % 2 == 0 ? MODE_MULTIPLE_CHOICE : MODE_FILL_BLANK;
            case CustomListSrsService.MASTERY_REVIEWING -> switch (index % 3) {
                case 0 -> MODE_FILL_BLANK;
                case 1 -> MODE_TYPE_WORD;
                default -> MODE_LISTEN_TYPE;
            };
            case CustomListSrsService.MASTERY_MASTERED -> switch (index % 3) {
                case 0 -> MODE_TYPE_WORD;
                case 1 -> MODE_LISTEN_TYPE;
                default -> MODE_FILL_BLANK;
            };
            default -> MODE_MULTIPLE_CHOICE;
        };
    }

    private int urgencyBucket(@Nullable UserVocabularyListProgress progress, LocalDateTime now) {
        if (srsService.isDue(progress, now)) {
            return 0;
        }
        if (progress == null || CustomListSrsService.MASTERY_NEW.equals(progress.getMasteryLevel())) {
            return 2;
        }
        return switch (progress.getMasteryLevel()) {
            case CustomListSrsService.MASTERY_LEARNING -> 1;
            case CustomListSrsService.MASTERY_REVIEWING -> 3;
            case CustomListSrsService.MASTERY_MASTERED -> 4;
            default -> 2;
        };
    }

    @Nullable
    static BlankMaskResult blankOutTargetInSentence(
            @Nullable String sentence,
            @Nullable String displayTarget,
            @Nullable String headword,
            List<String> wordForms) {
        if (StringUtils.isBlank(sentence)) {
            return null;
        }
        List<String> candidates = new ArrayList<>();
        if (StringUtils.isNotBlank(displayTarget)) candidates.add(displayTarget.trim());
        if (StringUtils.isNotBlank(headword)) candidates.add(headword.trim());
        if (wordForms != null) {
            for (String wf : wordForms) {
                if (StringUtils.isNotBlank(wf)) candidates.add(wf.trim());
            }
        }
        List<String> sortedUnique = candidates.stream()
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();

        for (String candidate : sortedUnique) {
            Pattern p = Pattern.compile("(?i)(?<![\\p{L}\\p{N}_])" + Pattern.quote(candidate) + "(?![\\p{L}\\p{N}_])");
            Matcher m = p.matcher(sentence);
            if (m.find()) {
                String matchedForm = m.group();
                String masked = m.replaceFirst("____");
                return new BlankMaskResult(masked, matchedForm);
            }
        }
        return null;
    }

    @Nullable
    private String firstMaskedExample(TargetView target) {
        for (ExampleItemDto ex : target.examples()) {
            BlankMaskResult masked = blankOutTargetInSentence(
                    ex.en(), target.displayTarget(), target.headword(), target.wordForms());
            if (masked != null) {
                return masked.maskedSentence();
            }
        }
        return null;
    }

    private String resolveExampleCorrectForm(@Nullable TargetView target, String fallback) {
        if (target == null || target.examples().isEmpty()) {
            return fallback;
        }
        for (ExampleItemDto ex : target.examples()) {
            BlankMaskResult masked = blankOutTargetInSentence(
                    ex.en(), target.displayTarget(), target.headword(), target.wordForms());
            if (masked != null) {
                return masked.matchedForm();
            }
        }
        return fallback;
    }

    static String maskWordHint(@Nullable String word) {
        if (StringUtils.isBlank(word)) {
            return "";
        }
        String trimmed = word.trim();
        String[] parts = trimmed.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int p = 0; p < parts.length; p++) {
            if (p > 0) sb.append("  ");
            String part = parts[p];
            if (part.length() <= 1) {
                sb.append(part);
            } else {
                sb.append(part.charAt(0));
                for (int i = 1; i < part.length(); i++) {
                    char ch = part.charAt(i);
                    sb.append(Character.isLetterOrDigit(ch) ? " _" : ch);
                }
            }
        }
        int letterCount = (int) trimmed.chars().filter(Character::isLetter).count();
        return sb + " (" + letterCount + " chữ cái)";
    }

    static String normalizeAnswer(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String collapsed = raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        return TRAILING_PUNCTUATION.matcher(collapsed).replaceAll("").trim();
    }

    private List<String> parseOptions(@Nullable String optionsJson) {
        if (StringUtils.isBlank(optionsJson)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(optionsJson, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private static void addDistractorIfNew(@Nullable String candidate, Set<String> usedLower, List<String> distractors) {
        if (StringUtils.isBlank(candidate)) {
            return;
        }
        String trimmed = candidate.trim();
        if (usedLower.add(trimmed.toLowerCase(Locale.ROOT))) {
            distractors.add(trimmed);
        }
    }

    private String resolveTargetWordFromMcq(GrammarMultipleChoiceQuestion mcq, @Nullable VocabularyListItem item) {
        if (mcq.getIdiom() != null && StringUtils.isNotBlank(mcq.getIdiom().getPhrase())) {
            return mcq.getIdiom().getPhrase();
        }
        if (mcq.getPhrasalVerb() != null && StringUtils.isNotBlank(mcq.getPhrasalVerb().getPhrase())) {
            return mcq.getPhrasalVerb().getPhrase();
        }
        if (mcq.getVocabulary() != null && StringUtils.isNotBlank(mcq.getVocabulary().getWord())) {
            return mcq.getVocabulary().getWord();
        }
        return item != null ? StringUtils.defaultString(item.getRawWord()) : "";
    }

    private static String normalizeMode(@Nullable String rawMode) {
        if (StringUtils.isBlank(rawMode)) {
            return MODE_SMART_MIX;
        }
        String upper = rawMode.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case MODE_FLASHCARD, MODE_MULTIPLE_CHOICE, MODE_FILL_BLANK, MODE_TYPE_WORD, MODE_LISTEN_TYPE -> upper;
            default -> MODE_SMART_MIX;
        };
    }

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

    private static void requireUser(@Nullable User user) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập");
        }
    }
}
