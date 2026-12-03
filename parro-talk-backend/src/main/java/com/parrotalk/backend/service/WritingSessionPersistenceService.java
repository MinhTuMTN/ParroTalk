package com.parrotalk.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.DifficultyScale;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.WritingItemType;
import com.parrotalk.backend.constant.WritingItemValidationStatus;
import com.parrotalk.backend.constant.WritingMode;
import com.parrotalk.backend.dto.PageResponse;
import com.parrotalk.backend.dto.writing.DictionaryPronunciations;
import com.parrotalk.backend.dto.writing.DraftReviewContext;
import com.parrotalk.backend.dto.writing.GrammarValidationResultDto;
import com.parrotalk.backend.dto.writing.WritingSessionResponseDto;
import com.parrotalk.backend.dto.writing.WritingSessionSummaryDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.entity.WritingGeneratedItem;
import com.parrotalk.backend.entity.WritingSession;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.repository.VocabularyRepository;
import com.parrotalk.backend.repository.WritingSessionRepository;
import com.parrotalk.backend.service.WritingAssistantAiService.AiCompleteSentenceItem;
import com.parrotalk.backend.service.WritingAssistantAiService.AiLexicalItem;
import com.parrotalk.backend.service.WritingAssistantAiService.AiPatternItem;
import com.parrotalk.backend.service.WritingAssistantAiService.AiWritingAnalysisPayload;
import com.parrotalk.backend.util.WordNormalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional persistence and DTO-mapping service for {@link WritingSession} aggregates.
 * Keeps all database reads and writes isolated from AI network I/O in {@link WritingAssistantService}.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class WritingSessionPersistenceService {

    /** Pronunciation accent codes */
    private static final String ACCENT_US = "US";
    private static final String ACCENT_UK = "UK";
    private static final String ACCENT_OTHER = "OTHER";

    /** Default input language and sentence tone fallbacks */
    private static final String DEFAULT_INPUT_LANGUAGE = "VI";
    private static final String DEFAULT_SENTENCE_TONE = "Natural";
    private static final String EMPTY_JSON_OBJECT = "{}";
    private static final int MAX_PAGE_SIZE = 50;

    /** Repository for dictionary vocabulary lookups */
    private final VocabularyRepository vocabularyRepository;

    /** Repository for writing sessions */
    private final WritingSessionRepository sessionRepository;

    /** Utility for normalizing candidate lookup terms */
    private final WordNormalizer wordNormalizer;

    /** Deterministic grammar/term validation service */
    private final GrammarValidationService grammarValidationService;

    /** JSON mapper for persisting serialized AI/validation payloads */
    private final ObjectMapper objectMapper;

    /** TTS endpoint URL builder and external audio URL filter */
    private final WritingTtsService writingTtsService;

    /**
     * Looks up a previously analyzed {@link WritingSession} matching the exact prompt parameters.
     *
     * @param userId          authenticated user ID
     * @param trimmedInput    trimmed user input text
     * @param scaleType       proficiency scale
     * @param normalizedLevel normalized proficiency level
     * @param mode            writing assistant mode
     * @return optional mapped cached {@link WritingSessionResponseDto}
     */
    @Transactional(readOnly = true)
    public Optional<WritingSessionResponseDto> findCachedSessionDto(
            UUID userId,
            String trimmedInput,
            DifficultyScale scaleType,
            String normalizedLevel,
            WritingMode mode) {
        Optional<UUID> cachedIdOpt = sessionRepository.findLatestSessionIdByInputAndLevel(
                userId, trimmedInput, scaleType, normalizedLevel, mode);
        if (cachedIdOpt.isEmpty()) {
            return Optional.empty();
        }
        return sessionRepository.findByIdAndUserId(cachedIdOpt.get(), userId)
                .map(existing -> mapSessionToDto(existing, resolveStoredDraftValidation(existing)));
    }

    /**
     * Persists a newly analyzed {@link WritingSession} and links dictionary vocabulary/sense records in batch.
     *
     * @param user            authenticated user
     * @param trimmedInput    trimmed input text
     * @param mode            writing assistant mode
     * @param scaleType       proficiency scale
     * @param normalizedLevel normalized proficiency level
     * @param aiPayload       structured AI analysis payload
     * @return persisted session response DTO
     */
    @Transactional
    public WritingSessionResponseDto persistAnalyzedSession(
            User user,
            String trimmedInput,
            WritingMode mode,
            DifficultyScale scaleType,
            String normalizedLevel,
            AiWritingAnalysisPayload aiPayload) {
        Map<String, Vocabulary> dictionaryMap = batchLookupVocabularies(aiPayload);

        WritingSession session = WritingSession.builder()
                .user(user)
                .inputText(trimmedInput)
                .inputLanguage(aiPayload.getDetectedLanguage() != null
                        ? aiPayload.getDetectedLanguage()
                        : DEFAULT_INPUT_LANGUAGE)
                .mode(mode)
                .scaleType(scaleType)
                .targetLevel(normalizedLevel)
                .coreIdeaSummaryVn(aiPayload.getCoreIdeaSummaryVn())
                .combinationGuideVn(aiPayload.getCombinationGuideVn())
                .responseJson(serializeJsonSafely(aiPayload))
                .build();

        int order = 0;
        List<WritingGeneratedItem> items = new ArrayList<>();

        for (AiLexicalItem vocabItem : aiPayload.getVocabulary()) {
            String text = vocabItem.resolvedText();
            if (StringUtils.isEmpty(text)) {
                continue;
            }
            items.add(buildLexicalEntity(session, WritingItemType.VOCABULARY, vocabItem, text, dictionaryMap, order++));
        }

        for (AiLexicalItem expr : aiPayload.getExpressions()) {
            String text = expr.resolvedText();
            if (StringUtils.isEmpty(text)) {
                continue;
            }
            items.add(buildLexicalEntity(session, WritingItemType.EXPRESSION, expr, text, dictionaryMap, order++));
        }

        for (AiLexicalItem col : aiPayload.getCollocations()) {
            String text = col.resolvedText();
            if (StringUtils.isEmpty(text)) {
                continue;
            }
            items.add(buildLexicalEntity(session, WritingItemType.COLLOCATION, col, text, dictionaryMap, order++));
        }

        for (AiPatternItem pat : aiPayload.getSentencePatterns()) {
            if (StringUtils.isBlank(pat.getPattern())) {
                continue;
            }
            WritingItemValidationStatus status = grammarValidationService.validateLexicalItem(
                    pat.getPattern(), pat.getMeaningVn());
            items.add(WritingGeneratedItem.builder()
                    .session(session)
                    .itemType(WritingItemType.SENTENCE_PATTERN)
                    .contentEn(pat.getPattern().trim())
                    .meaningVn(pat.getMeaningVn())
                    .explanationVn(pat.getExplanationVn())
                    .usageContextVn(pat.getUsageContextVn())
                    .validationStatus(status)
                    .displayOrder(order++)
                    .build());
        }

        for (AiCompleteSentenceItem sent : aiPayload.getCompleteSentences()) {
            if (StringUtils.isBlank(sent.getSentenceEn())) {
                continue;
            }
            String sentenceText = sent.getSentenceEn().trim();
            GrammarValidationResultDto validation = grammarValidationService.validateSentence(sent.getSentenceEn());
            items.add(WritingGeneratedItem.builder()
                    .session(session)
                    .itemType(WritingItemType.COMPLETE_SENTENCE)
                    .contentEn(sentenceText)
                    .audioUrl(writingTtsService.buildTtsEndpointUrl(sentenceText, ACCENT_US))
                    .partOfSpeech(sent.getTone() != null ? sent.getTone().trim() : DEFAULT_SENTENCE_TONE)
                    .meaningVn(sent.getTranslationVn())
                    .explanationVn(sent.getGrammarBreakdownVn())
                    .usageContextVn(sent.getWhyItWorksVn())
                    .validationStatus(validation.getStatus())
                    .validationNotes(validation.getSummaryVn())
                    .displayOrder(order++)
                    .build());
        }

        session.setGeneratedItems(items);
        WritingSession saved = sessionRepository.save(session);
        return mapSessionToDto(saved, null);
    }

    /**
     * Returns paginated writing session summaries owned by the authenticated user.
     *
     * @param user authenticated user
     * @param page zero-based page index
     * @param size requested page size
     * @return paginated summary response
     */
    @Transactional(readOnly = true)
    public PageResponse<WritingSessionSummaryDto> getUserSessions(User user, int page, int size) {
        if (user == null || user.getId() == null) {
            throw new ParroTalkException(
                    ErrorCode.UNAUTHORIZED.getMessage(),
                    ErrorCode.UNAUTHORIZED.name(),
                    ErrorCode.UNAUTHORIZED.getHttpStatus());
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        Page<WritingSession> sessionPage = sessionRepository.findByUserIdOrderByCreatedAtDesc(
                user.getId(), PageRequest.of(safePage, safeSize));

        List<WritingSessionSummaryDto> content = sessionPage.getContent().stream()
                .map(s -> WritingSessionSummaryDto.builder()
                        .id(s.getId())
                        .inputText(s.getInputText())
                        .inputLanguage(s.getInputLanguage())
                        .mode(s.getMode())
                        .scaleType(s.getScaleType())
                        .targetLevel(s.getTargetLevel())
                        .coreIdeaSummaryVn(s.getCoreIdeaSummaryVn())
                        .hasUserDraft(StringUtils.isNotBlank(s.getUserDraft()))
                        .createdAt(s.getCreatedAt())
                        .build())
                .toList();

        return PageResponse.<WritingSessionSummaryDto>builder()
                .content(content)
                .page(sessionPage.getNumber())
                .size(sessionPage.getSize())
                .totalElements(sessionPage.getTotalElements())
                .totalPages(sessionPage.getTotalPages())
                .build();
    }

    /**
     * Retrieves a specific {@link WritingSession} owned by the user, reusing stored draft validation.
     *
     * @param sessionId session UUID
     * @param user      authenticated user
     * @return full session detail DTO
     */
    @Transactional(readOnly = true)
    public WritingSessionResponseDto getSessionDetail(UUID sessionId, User user) {
        WritingSession session = findOwnedSession(sessionId, user);
        return mapSessionToDto(session, resolveStoredDraftValidation(session));
    }

    /**
     * Loads lightweight session context required to validate and AI-review a learner draft.
     *
     * @param sessionId session UUID
     * @param user      authenticated user
     * @return {@link DraftReviewContext} snapshot
     */
    @Transactional(readOnly = true)
    public DraftReviewContext loadDraftReviewContext(UUID sessionId, User user) {
        WritingSession session = findOwnedSession(sessionId, user);
        return new DraftReviewContext(
                session.getCoreIdeaSummaryVn(),
                session.getScaleType(),
                session.getTargetLevel(),
                extractSuggestedTerms(session)
        );
    }

    /**
     * Persists the updated user draft and merged validation payload onto the owned session.
     *
     * @param sessionId       session UUID
     * @param user            authenticated user
     * @param normalizedDraft trimmed learner draft
     * @param validation      merged validation result
     * @return updated session DTO
     */
    @Transactional
    public WritingSessionResponseDto saveDraftReview(
            UUID sessionId,
            User user,
            String normalizedDraft,
            GrammarValidationResultDto validation) {
        WritingSession session = findOwnedSession(sessionId, user);
        session.setUserDraft(normalizedDraft);
        session.setGrammarCheckJson(serializeJsonSafely(validation));
        WritingSession saved = sessionRepository.save(session);
        return mapSessionToDto(saved, validation);
    }

    /**
     * Soft-deletes a writing session owned by the authenticated user.
     *
     * @param sessionId session UUID
     * @param user      authenticated user
     */
    @Transactional
    public void deleteSession(UUID sessionId, User user) {
        WritingSession session = findOwnedSession(sessionId, user);
        sessionRepository.delete(session);
    }

    /**
     * Loads an owned {@link WritingSession} or throws a localized/standardized exception if unauthorized/missing.
     *
     * @param sessionId session UUID
     * @param user      authenticated user
     * @return owned {@link WritingSession}
     */
    private WritingSession findOwnedSession(UUID sessionId, User user) {
        if (user == null || user.getId() == null) {
            throw new ParroTalkException(
                    ErrorCode.UNAUTHORIZED.getMessage(),
                    ErrorCode.UNAUTHORIZED.name(),
                    ErrorCode.UNAUTHORIZED.getHttpStatus());
        }
        return sessionRepository.findByIdAndUserId(sessionId, user.getId())
                .orElseThrow(() -> new ParroTalkException(
                        ErrorCode.WRITING_SESSION_NOT_FOUND.getMessage(),
                        ErrorCode.WRITING_SESSION_NOT_FOUND.name(),
                        ErrorCode.WRITING_SESSION_NOT_FOUND.getHttpStatus()));
    }

    /**
     * Extracts suggested vocabulary/expression/collocation/pattern terms from a session.
     *
     * @param session writing session entity
     * @return list of non-blank English terms
     */
    private List<String> extractSuggestedTerms(WritingSession session) {
        if (session.getGeneratedItems() == null) {
            return List.of();
        }
        return session.getGeneratedItems().stream()
                .filter(i -> i.getItemType() == WritingItemType.VOCABULARY
                        || i.getItemType() == WritingItemType.EXPRESSION
                        || i.getItemType() == WritingItemType.COLLOCATION
                        || i.getItemType() == WritingItemType.SENTENCE_PATTERN)
                .map(WritingGeneratedItem::getContentEn)
                .filter(StringUtils::isNotBlank)
                .toList();
    }

    /**
     * Batch-looks up dictionary {@link Vocabulary} entries with senses for all lexical items in the AI payload.
     *
     * @param payload AI analysis payload
     * @return map keyed by lowercased normalized word
     */
    private Map<String, Vocabulary> batchLookupVocabularies(AiWritingAnalysisPayload payload) {
        Set<String> normalizedCandidates = new LinkedHashSet<>();
        collectNormalizedCandidates(payload.getVocabulary(), normalizedCandidates);
        collectNormalizedCandidates(payload.getExpressions(), normalizedCandidates);
        collectNormalizedCandidates(payload.getCollocations(), normalizedCandidates);

        if (normalizedCandidates.isEmpty()) {
            return Map.of();
        }

        List<Vocabulary> matchedVocabs = vocabularyRepository.findByNormalizedWordInWithSenses(normalizedCandidates);
        if (matchedVocabs == null || matchedVocabs.isEmpty()) {
            return Map.of();
        }

        Map<String, Vocabulary> result = new HashMap<>();
        for (Vocabulary v : matchedVocabs) {
            if (v.getNormalizedWord() != null) {
                result.put(v.getNormalizedWord().toLowerCase(Locale.ROOT), v);
            }
        }
        return result;
    }

    /**
     * Normalizes candidate texts from a lexical item list into {@code target}.
     *
     * @param items  lexical items from AI
     * @param target destination set of normalized keys
     */
    private void collectNormalizedCandidates(@Nullable List<AiLexicalItem> items, Set<String> target) {
        if (items == null) {
            return;
        }
        for (AiLexicalItem item : items) {
            String normalized = wordNormalizer.normalize(item.resolvedText());
            if (StringUtils.isNotEmpty(normalized)) {
                target.add(normalized);
            }
        }
    }

    /**
     * Builds a {@link WritingGeneratedItem} entity and links dictionary vocabulary, sense, and pronunciations.
     *
     * @param session       parent writing session
     * @param itemType      lexical item category
     * @param item          AI-generated lexical item
     * @param text          resolved English text
     * @param dictionaryMap batch-loaded dictionary vocabularies
     * @param order         display order index
     * @return built {@link WritingGeneratedItem}
     */
    private WritingGeneratedItem buildLexicalEntity(
            WritingSession session,
            WritingItemType itemType,
            AiLexicalItem item,
            String text,
            Map<String, Vocabulary> dictionaryMap,
            int order) {
        String normalized = wordNormalizer.normalize(text);
        Vocabulary linkedVocab = dictionaryMap.get(normalized);
        VocabularySense linkedSense = findBestMatchingSense(linkedVocab, item.getPartOfSpeech());
        WritingItemValidationStatus status = grammarValidationService.validateLexicalItem(text, item.getMeaningVn());

        String phonetic = item.getPhonetic();
        DictionaryPronunciations pron = extractDictionaryPronunciations(linkedVocab);

        // Prefer dictionary US IPA, falling back to AI phonetic or UK/other IPA
        if (StringUtils.isNotBlank(pron.usIpa())) {
            phonetic = pron.usIpa();
        } else if (StringUtils.isBlank(phonetic)) {
            phonetic = StringUtils.isNotBlank(pron.ukIpa()) ? pron.ukIpa() : pron.fallbackIpa();
        }

        // Prefer dictionary audio URLs before falling back to backend TTS synthesis endpoint
        String audioUrl;
        if (StringUtils.isNotBlank(pron.usAudioUrl())) {
            audioUrl = pron.usAudioUrl();
        } else if (StringUtils.isNotBlank(pron.ukAudioUrl())) {
            audioUrl = pron.ukAudioUrl();
        } else {
            audioUrl = pron.fallbackAudioUrl();
        }
        if (StringUtils.isBlank(audioUrl)) {
            audioUrl = writingTtsService.buildTtsEndpointUrl(text, ACCENT_US);
        }

        return WritingGeneratedItem.builder()
                .session(session)
                .itemType(itemType)
                .contentEn(text)
                .normalizedText(normalized)
                .phonetic(phonetic)
                .audioUrl(audioUrl)
                .partOfSpeech(item.getPartOfSpeech())
                .cefrLevel(item.getCefrLevel())
                .meaningVn(item.getMeaningVn())
                .explanationVn(item.getExplanationVn())
                .usageContextVn(item.getUsageContextVn())
                .exampleEn(item.getExampleEn())
                .exampleVn(item.getExampleVn())
                .linkedVocabulary(linkedVocab)
                .linkedSense(linkedSense)
                .validationStatus(status)
                .displayOrder(order)
                .build();
    }

    /**
     * Selects the dictionary sense matching the suggested part of speech, or the first sense as fallback.
     *
     * @param vocab        optional linked vocabulary
     * @param partOfSpeech suggested part of speech
     * @return matching {@link VocabularySense} or {@code null}
     */
    @Nullable
    private VocabularySense findBestMatchingSense(@Nullable Vocabulary vocab, @Nullable String partOfSpeech) {
        if (vocab == null || vocab.getSenses() == null || vocab.getSenses().isEmpty()) {
            return null;
        }
        if (StringUtils.isNotBlank(partOfSpeech)) {
            String targetPos = partOfSpeech.trim().toLowerCase(Locale.ROOT);
            for (VocabularySense sense : vocab.getSenses()) {
                if (sense.getPartOfSpeech() != null
                        && sense.getPartOfSpeech().trim().toLowerCase(Locale.ROOT).contains(targetPos)) {
                    return sense;
                }
            }
        }
        return vocab.getSenses().get(0);
    }

    /**
     * Maps a {@link WritingSession} entity and optional draft validation result into a response DTO.
     *
     * @param session         writing session entity
     * @param draftValidation optional draft validation result
     * @return mapped {@link WritingSessionResponseDto}
     */
    private WritingSessionResponseDto mapSessionToDto(
            WritingSession session,
            @Nullable GrammarValidationResultDto draftValidation) {
        List<WritingSessionResponseDto.WritingLexicalItemDto> vocabulary = new ArrayList<>();
        List<WritingSessionResponseDto.WritingLexicalItemDto> expressions = new ArrayList<>();
        List<WritingSessionResponseDto.WritingLexicalItemDto> collocations = new ArrayList<>();
        List<WritingSessionResponseDto.WritingPatternItemDto> sentencePatterns = new ArrayList<>();
        List<WritingSessionResponseDto.WritingCompleteSentenceDto> completeSentences = new ArrayList<>();

        if (session.getGeneratedItems() != null) {
            for (WritingGeneratedItem item : session.getGeneratedItems()) {
                switch (item.getItemType()) {
                    case VOCABULARY -> vocabulary.add(mapLexicalDto(item));
                    case EXPRESSION -> expressions.add(mapLexicalDto(item));
                    case COLLOCATION -> collocations.add(mapLexicalDto(item));
                    case SENTENCE_PATTERN -> sentencePatterns.add(
                            WritingSessionResponseDto.WritingPatternItemDto.builder()
                                    .id(item.getId())
                                    .pattern(item.getContentEn())
                                    .meaningVn(item.getMeaningVn())
                                    .explanationVn(item.getExplanationVn())
                                    .usageContextVn(item.getUsageContextVn())
                                    .validationStatus(item.getValidationStatus())
                                    .build()
                    );
                    case COMPLETE_SENTENCE -> {
                        String audioUsUrl = StringUtils.isNotBlank(item.getAudioUrl())
                                ? item.getAudioUrl()
                                : writingTtsService.buildTtsEndpointUrl(item.getContentEn(), ACCENT_US);
                        String audioUkUrl = writingTtsService.buildTtsEndpointUrl(item.getContentEn(), ACCENT_UK);
                        completeSentences.add(
                                WritingSessionResponseDto.WritingCompleteSentenceDto.builder()
                                        .id(item.getId())
                                        .tone(item.getPartOfSpeech())
                                        .sentenceEn(item.getContentEn())
                                        .translationVn(item.getMeaningVn())
                                        .grammarBreakdownVn(item.getExplanationVn())
                                        .whyItWorksVn(item.getUsageContextVn())
                                        .audioUsUrl(audioUsUrl)
                                        .audioUkUrl(audioUkUrl)
                                        .validationStatus(item.getValidationStatus())
                                        .grammarCheck(buildPersistedSentenceGrammarCheck(item))
                                        .build()
                        );
                    }
                }
            }
        }

        return WritingSessionResponseDto.builder()
                .id(session.getId())
                .inputText(session.getInputText())
                .inputLanguage(session.getInputLanguage())
                .mode(session.getMode())
                .scaleType(session.getScaleType())
                .targetLevel(session.getTargetLevel())
                .coreIdeaSummaryVn(session.getCoreIdeaSummaryVn())
                .combinationGuideVn(session.getCombinationGuideVn())
                .userDraft(session.getUserDraft())
                .draftValidation(draftValidation)
                .createdAt(session.getCreatedAt())
                .vocabulary(vocabulary)
                .expressions(expressions)
                .collocations(collocations)
                .sentencePatterns(sentencePatterns)
                .completeSentences(completeSentences)
                .build();
    }

    /**
     * Maps a generated lexical item into its response DTO with dictionary links and US/UK TTS URLs.
     *
     * @param item generated lexical item entity
     * @return mapped lexical item DTO
     */
    private WritingSessionResponseDto.WritingLexicalItemDto mapLexicalDto(WritingGeneratedItem item) {
        Vocabulary linkedVocab = item.getLinkedVocabulary();
        VocabularySense linkedSense = item.getLinkedSense();

        DictionaryPronunciations pron = extractDictionaryPronunciations(linkedVocab);

        String phonetic = item.getPhonetic();
        if (StringUtils.isBlank(phonetic)) {
            phonetic = StringUtils.isNotBlank(pron.usIpa())
                    ? pron.usIpa()
                    : (StringUtils.isNotBlank(pron.ukIpa()) ? pron.ukIpa() : pron.fallbackIpa());
        }

        String audioUrl = item.getAudioUrl();
        String audioUsUrl = StringUtils.isNotBlank(pron.usAudioUrl())
                ? pron.usAudioUrl()
                : writingTtsService.buildTtsEndpointUrl(item.getContentEn(), ACCENT_US);
        String audioUkUrl = StringUtils.isNotBlank(pron.ukAudioUrl())
                ? pron.ukAudioUrl()
                : writingTtsService.buildTtsEndpointUrl(item.getContentEn(), ACCENT_UK);
        if (StringUtils.isBlank(audioUrl)) {
            audioUrl = StringUtils.isNotBlank(pron.fallbackAudioUrl())
                    ? pron.fallbackAudioUrl()
                    : (StringUtils.isNotBlank(audioUsUrl) ? audioUsUrl : audioUkUrl);
        }

        String exampleAudioUsUrl = StringUtils.isNotBlank(item.getExampleEn())
                ? writingTtsService.buildTtsEndpointUrl(item.getExampleEn(), ACCENT_US)
                : null;
        String exampleAudioUkUrl = StringUtils.isNotBlank(item.getExampleEn())
                ? writingTtsService.buildTtsEndpointUrl(item.getExampleEn(), ACCENT_UK)
                : null;

        return WritingSessionResponseDto.WritingLexicalItemDto.builder()
                .id(item.getId())
                .itemType(item.getItemType())
                .text(item.getContentEn())
                .normalizedText(item.getNormalizedText())
                .phonetic(phonetic)
                .audioUrl(audioUrl)
                .audioUsUrl(audioUsUrl)
                .audioUkUrl(audioUkUrl)
                .exampleAudioUsUrl(exampleAudioUsUrl)
                .exampleAudioUkUrl(exampleAudioUkUrl)
                .partOfSpeech(item.getPartOfSpeech())
                .cefrLevel(item.getCefrLevel())
                .meaningVn(item.getMeaningVn())
                .explanationVn(item.getExplanationVn())
                .usageContextVn(item.getUsageContextVn())
                .exampleEn(item.getExampleEn())
                .exampleVn(item.getExampleVn())
                .inDictionary(linkedVocab != null)
                .linkedVocabularyId(linkedVocab != null ? linkedVocab.getId() : null)
                .linkedSenseId(linkedSense != null ? linkedSense.getId() : null)
                .dictionaryWord(linkedVocab != null ? linkedVocab.getWord() : null)
                .validationStatus(item.getValidationStatus())
                .build();
    }

    /**
     * Builds a grammar validation summary DTO from a persisted sentence item's validation columns.
     *
     * @param item complete sentence item
     * @return {@link GrammarValidationResultDto}
     */
    private GrammarValidationResultDto buildPersistedSentenceGrammarCheck(WritingGeneratedItem item) {
        WritingItemValidationStatus status = item.getValidationStatus() != null
                ? item.getValidationStatus()
                : WritingItemValidationStatus.APPROVED;
        return GrammarValidationResultDto.builder()
                .valid(status != WritingItemValidationStatus.REJECTED)
                .status(status)
                .summaryVn(item.getValidationNotes())
                .build();
    }

    /**
     * Resolves stored draft validation JSON on read, falling back to deterministic rule validation if absent.
     *
     * @param session writing session entity
     * @return validation result DTO, or {@code null} if no user draft exists
     */
    @Nullable
    private GrammarValidationResultDto resolveStoredDraftValidation(@Nullable WritingSession session) {
        if (session == null || StringUtils.isBlank(session.getUserDraft())) {
            return null;
        }
        GrammarValidationResultDto persisted = deserializeGrammarCheckSafely(session.getGrammarCheckJson());
        if (persisted != null && persisted.getStatus() != null) {
            return persisted;
        }
        return grammarValidationService.validateUserDraft(session.getUserDraft(), extractSuggestedTerms(session));
    }

    /**
     * Extracts US, UK, and fallback IPA/audio URLs from a linked vocabulary while filtering blocked external hosts.
     *
     * @param vocab optional linked vocabulary
     * @return extracted {@link DictionaryPronunciations}
     */
    private DictionaryPronunciations extractDictionaryPronunciations(@Nullable Vocabulary vocab) {
        String usAudioUrl = null;
        String ukAudioUrl = null;
        String fallbackAudioUrl = null;
        String usIpa = null;
        String ukIpa = null;
        String fallbackIpa = null;

        if (vocab != null && vocab.getPronunciations() != null) {
            for (VocabularyPronunciation pron : vocab.getPronunciations()) {
                String accent = normalizePronunciationAccent(pron.getAccent());
                boolean allowedAudio = StringUtils.isNotBlank(pron.getAudioUrl())
                        && !WritingTtsService.isBlockedExternalAudioUrl(pron.getAudioUrl());
                if (ACCENT_US.equals(accent)) {
                    if (usIpa == null && StringUtils.isNotBlank(pron.getIpa())) {
                        usIpa = pron.getIpa();
                    }
                    if (usAudioUrl == null && allowedAudio) {
                        usAudioUrl = pron.getAudioUrl();
                    }
                } else if (ACCENT_UK.equals(accent)) {
                    if (ukIpa == null && StringUtils.isNotBlank(pron.getIpa())) {
                        ukIpa = pron.getIpa();
                    }
                    if (ukAudioUrl == null && allowedAudio) {
                        ukAudioUrl = pron.getAudioUrl();
                    }
                } else {
                    if (fallbackIpa == null && StringUtils.isNotBlank(pron.getIpa())) {
                        fallbackIpa = pron.getIpa();
                    }
                    if (fallbackAudioUrl == null && allowedAudio) {
                        fallbackAudioUrl = pron.getAudioUrl();
                    }
                }
            }
        }

        return new DictionaryPronunciations(usAudioUrl, ukAudioUrl, fallbackAudioUrl, usIpa, ukIpa, fallbackIpa);
    }

    /**
     * Normalizes accent codes (e.g. {@code EN-US}, {@code GB}) into {@code US}, {@code UK}, or {@code OTHER}.
     *
     * @param accent raw accent string
     * @return normalized accent tag
     */
    private String normalizePronunciationAccent(@Nullable String accent) {
        if (StringUtils.isBlank(accent)) {
            return ACCENT_OTHER;
        }
        return switch (accent.trim().toUpperCase(Locale.ROOT)) {
            case "US", "EN-US", "EN_US", "AMERICAN" -> ACCENT_US;
            case "UK", "GB", "EN-GB", "EN_GB", "BRITISH" -> ACCENT_UK;
            default -> ACCENT_OTHER;
        };
    }

    /**
     * Deserializes stored {@code grammarCheckJson}, returning {@code null} on blank or malformed JSON.
     *
     * @param json serialized JSON string
     * @return deserialized {@link GrammarValidationResultDto} or {@code null}
     */
    @Nullable
    private GrammarValidationResultDto deserializeGrammarCheckSafely(@Nullable String json) {
        if (StringUtils.isBlank(json) || EMPTY_JSON_OBJECT.equals(json.trim())) {
            return null;
        }
        try {
            return objectMapper.readValue(json, GrammarValidationResultDto.class);
        } catch (JsonProcessingException e) {
            log.warn("Failed to deserialize persisted grammarCheckJson: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Serializes an object to JSON safely without propagating serialization exceptions.
     *
     * @param value object to serialize
     * @return JSON string, or {@code "{}"} on serialization failure
     */
    private String serializeJsonSafely(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize Writing Assistant payload to JSON: {}", e.getMessage());
            return EMPTY_JSON_OBJECT;
        }
    }
}
