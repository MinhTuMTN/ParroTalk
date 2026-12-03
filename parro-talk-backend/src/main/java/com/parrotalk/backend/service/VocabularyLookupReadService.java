package com.parrotalk.backend.service;

import com.parrotalk.backend.dto.lookup.ResolvedDbMatch;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.CollocationItemDto;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.ExampleItemDto;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.ExistingListMembershipDto;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.LookupPhraseDto;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.LookupSenseDto;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.PronunciationDto;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.RelatedWordItemDto;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only Spring Data JPA service supporting {@link VocabularyLookupService} for
 * database matching, spelling suggestions, and full-graph response mapping.
 *
 * @author MinhTuMTN
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VocabularyLookupReadService {

    /** Maximum number of spelling suggestions returned */
    private static final int MAX_SUGGESTIONS = 5;

    /** Default priority order for non-recommended senses */
    private static final int DEFAULT_PRIORITY_ORDER = 100;

    /** Fallback data source label when none is stored */
    private static final String DEFAULT_DATA_SOURCE = "IMPORT_JSON";

    /** English possessive suffix stripped during fallback lookup */
    private static final String POSSESSIVE_SUFFIX = "'s";

    /** JSON map key for related word term */
    private static final String KEY_WORD = "word";

    /** JSON map key for related word Vietnamese meaning */
    private static final String KEY_MEANING_VN = "meaningVn";

    /** Repository for vocabulary entries and graphs */
    private final VocabularyRepository vocabularyRepository;

    /** Repository for user vocabulary lists */
    private final VocabularyListRepository listRepository;

    /** Repository for items inside user vocabulary lists */
    private final VocabularyListItemRepository itemRepository;

    /** TTS service used to resolve playable pronunciation audio URLs */
    private final WritingTtsService writingTtsService;

    /**
     * Resolves a normalized lookup word against exact entries, possessive forms, and word-form aliases.
     *
     * @param normalized normalized lookup word
     * @return matching vocabulary metadata if present
     */
    public Optional<ResolvedDbMatch> resolveInDatabase(String normalized) {
        // 1. Exact match
        Optional<Vocabulary> exact =
                vocabularyRepository.findByNormalizedWord(normalized);

        if (exact.isPresent()) {
                return exact.map(v -> toResolvedMatch(v, null));
        }

        // 2. Determine base word for possessive forms
        boolean possessive = normalized.endsWith(POSSESSIVE_SUFFIX)
                && normalized.length() > POSSESSIVE_SUFFIX.length();

        String baseWord = possessive
                ? normalized.substring(0, normalized.length() - POSSESSIVE_SUFFIX.length())
                : normalized;

        if (possessive) {
                // 3. Exact match of base word
                Optional<Vocabulary> baseExact =
                        vocabularyRepository.findByNormalizedWord(baseWord);

                if (baseExact.isPresent()) {
                return baseExact.map(v -> toResolvedMatch(v, null));
                }
        }

        // 4. Word-form alias lookup
        Optional<Vocabulary> formMatch =
                vocabularyRepository.findFirstByWordForm(normalized);

        if (formMatch.isPresent()) {
                return formMatch.map(v -> toResolvedMatch(v, normalized));
        }

        // 5. Word-form alias lookup of base word (possessive only)
        if (possessive) {
                return vocabularyRepository.findFirstByWordForm(baseWord)
                        .map(v -> toResolvedMatch(v, baseWord));
        }

        return Optional.empty();
    }

    /**
     * Finds up to {@value #MAX_SUGGESTIONS} spelling suggestions from the vocabulary table.
     *
     * @param normalized normalized lookup word that had no exact match
     * @return ordered list of candidate word suggestions
     */
    public List<String> findSuggestions(String normalized) {
        LinkedHashSet<String> suggestions = new LinkedHashSet<>();

        // Progressive prefix matching from longest prefix down to 2 characters
        int prefixLen = Math.min(normalized.length(), Math.max(2, normalized.length() - 1));
        for (int len = prefixLen; len >= 2 && suggestions.size() < MAX_SUGGESTIONS; len--) {
            String prefix = normalized.substring(0, len);
            for (Vocabulary v : vocabularyRepository.findTop5ByNormalizedWordStartingWithOrderByNormalizedWordAsc(prefix)) {
                if (v.getWord() != null && !v.getNormalizedWord().equalsIgnoreCase(normalized)) {
                    suggestions.add(v.getWord());
                    if (suggestions.size() >= MAX_SUGGESTIONS) {
                        break;
                    }
                }
            }
        }

        // Substring fallback when prefix matches do not fill the suggestion quota
        if (suggestions.size() < MAX_SUGGESTIONS && normalized.length() >= 3) {
            String fragment = normalized.substring(0, Math.min(normalized.length(), 4));
            for (Vocabulary v : vocabularyRepository.findTop5ByNormalizedWordContainingOrderByNormalizedWordAsc(fragment)) {
                if (v.getWord() != null && !v.getNormalizedWord().equalsIgnoreCase(normalized)) {
                    suggestions.add(v.getWord());
                    if (suggestions.size() >= MAX_SUGGESTIONS) {
                        break;
                    }
                }
            }
        }
        return new ArrayList<>(suggestions);
    }

    /**
     * Loads the full vocabulary entity graph and maps it into a {@link VocabularyLookupResponse}.
     *
     * @param vocabularyId    target vocabulary ID
     * @param matchedFrom     optional inflected form that matched the entry
     * @param notice          optional informational notice
     * @param requestedListId optional list ID to verify ownership
     * @param user            authenticated user
     * @return mapped {@link VocabularyLookupResponse}
     */
    public VocabularyLookupResponse loadAndMapResponse(
            UUID vocabularyId,
            @Nullable String matchedFrom,
            @Nullable String notice,
            @Nullable UUID requestedListId,
            User user) {

        Vocabulary vocab = vocabularyRepository.findByIdWithGraph(vocabularyId)
                .orElseThrow(() -> new IllegalStateException("Vocabulary not found: " + vocabularyId));

        // Map pronunciations with playable TTS fallback URLs
        List<PronunciationDto> pronunciations = vocab.getPronunciations().stream()
                .map(p -> PronunciationDto.builder()
                        .accent(p.getAccent())
                        .ipa(p.getIpa())
                        .audioUrl(resolveAudioUrl(vocab.getWord(), p.getAccent(), p.getAudioUrl()))
                        .build())
                .toList();

        // Resolve user's existing list memberships for this vocabulary
        List<VocabularyListItem> memberships = itemRepository.findByListOwnerIdAndVocabularyId(user.getId(), vocab.getId());
        List<ExistingListMembershipDto> existingInLists = memberships.stream()
                .filter(it -> it.getVocabularyList() != null)
                .map(it -> ExistingListMembershipDto.builder()
                        .listId(it.getVocabularyList().getId())
                        .listTitle(it.getVocabularyList().getTitle())
                        .itemId(it.getId())
                        .selectedSenseIds(it.getSelectedSenseIds())
                        .selectedIdiomIds(it.getSelectedIdiomIds())
                        .selectedPhrasalVerbIds(it.getSelectedPhrasalVerbIds())
                        .userNote(it.getUserNote())
                        .build())
                .toList();

        Set<UUID> userSelectedSenseIds = existingInLists.stream()
                .map(ExistingListMembershipDto::selectedSenseIds)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .collect(Collectors.toSet());

        // Filter to canonical senses (plus duplicates already selected by the user); fall back to all senses if every sense is marked duplicate
        List<VocabularySense> allSenses = vocab.getSenses();
        List<VocabularySense> canonicalSenses = allSenses.stream()
                .filter(s -> s.getDuplicateOfSenseId() == null
                        || userSelectedSenseIds.contains(s.getId()))
                .toList();
        List<VocabularySense> effectiveSenses = canonicalSenses.isEmpty() ? allSenses : canonicalSenses;

        // Map and sort senses (recommended first, then priorityOrder ascending)
        List<LookupSenseDto> senses = effectiveSenses.stream()
                .sorted(Comparator
                        .comparing((VocabularySense s) -> !Boolean.TRUE.equals(s.getIsRecommended()))
                        .thenComparingInt(s -> s.getPriorityOrder() != null ? s.getPriorityOrder() : DEFAULT_PRIORITY_ORDER))
                .map(s -> LookupSenseDto.builder()
                        .id(s.getId())
                        .partOfSpeech(s.getPartOfSpeech())
                        .cefrLevel(s.getCefrLevel())
                        .recommended(Boolean.TRUE.equals(s.getIsRecommended()))
                        .priorityOrder(s.getPriorityOrder() != null ? s.getPriorityOrder() : DEFAULT_PRIORITY_ORDER)
                        .definitionEn(s.getDefinitionEn())
                        .definitionVn(s.getDefinitionVn())
                        .usageContextVn(s.getUsageContextVn())
                        .exampleEn(s.getExampleEn())
                        .exampleVn(s.getExampleVn())
                        .extraExamples(s.getExtraExamples() != null
                                ? s.getExtraExamples().stream()
                                        .filter(Objects::nonNull)
                                        .map(ex -> ExampleItemDto.builder()
                                                .en(ex.get("en"))
                                                .vn(ex.get("vn"))
                                                .build())
                                        .filter(ex -> StringUtils.isNotBlank(ex.en()))
                                        .toList()
                                : List.of())
                        .collocations(s.getCollocations() != null
                                ? s.getCollocations().stream()
                                        .map(c -> CollocationItemDto.builder()
                                                .phrase(c.getCollocationWord())
                                                .meaningVn(c.getCollocationVn())
                                                .build())
                                        .toList()
                                : List.of())
                        .synonyms(s.getSynonyms() != null
                                ? s.getSynonyms().stream()
                                        .map(syn -> RelatedWordItemDto.builder()
                                                .word(syn.getSynonymWord())
                                                .meaningVn(syn.getSynonymVn())
                                                .build())
                                        .toList()
                                : List.of())
                        .antonyms(s.getAntonyms() != null
                                ? s.getAntonyms().stream()
                                        .map(ant -> RelatedWordItemDto.builder()
                                                .word(ant.getAntonymWord())
                                                .meaningVn(ant.getAntonymVn())
                                                .build())
                                        .toList()
                                : List.of())
                        .relatedWords(mapRelatedWords(s.getRelatedWords()))
                        .topic(s.getTopic() != null ? s.getTopic().getName() : null)
                        .dataSource(s.getDataSource() != null ? s.getDataSource().name() : DEFAULT_DATA_SOURCE)
                        .build())
                .toList();

        // Map and sort idioms (recommended first)
        List<LookupPhraseDto> idioms = vocab.getIdioms().stream()
                .sorted(Comparator.comparing((Idiom idm) -> !Boolean.TRUE.equals(idm.getIsRecommended())))
                .map(idm -> LookupPhraseDto.builder()
                        .id(idm.getId())
                        .phrase(idm.getPhrase())
                        .recommended(Boolean.TRUE.equals(idm.getIsRecommended()))
                        .definitionEn(idm.getDefinition())
                        .definitionVn(idm.getDefinitionVn())
                        .usageContextVn(idm.getUsageContextVn())
                        .exampleEn(idm.getExample())
                        .exampleVn(idm.getExampleVn())
                        .dataSource(idm.getDataSource() != null ? idm.getDataSource().name() : DEFAULT_DATA_SOURCE)
                        .build())
                .toList();

        // Map and sort phrasal verbs (recommended first)
        List<LookupPhraseDto> phrasalVerbs = vocab.getPhrasalVerbs().stream()
                .sorted(Comparator.comparing((PhrasalVerb pv) -> !Boolean.TRUE.equals(pv.getIsRecommended())))
                .map(pv -> LookupPhraseDto.builder()
                        .id(pv.getId())
                        .phrase(pv.getPhrase())
                        .recommended(Boolean.TRUE.equals(pv.getIsRecommended()))
                        .definitionEn(pv.getDefinition())
                        .definitionVn(pv.getDefinitionVn())
                        .usageContextVn(pv.getUsageContextVn())
                        .exampleEn(pv.getExample())
                        .exampleVn(pv.getExampleVn())
                        .dataSource(pv.getDataSource() != null ? pv.getDataSource().name() : DEFAULT_DATA_SOURCE)
                        .build())
                .toList();

        // Only echo requestedListId back to the client if the list exists and belongs to this user
        UUID verifiedTargetListId = requestedListId != null
                && listRepository.existsByIdAndOwnerId(requestedListId, user.getId())
                ? requestedListId
                : null;

        List<String> wordForms = vocab.getWordForms() != null ? List.copyOf(vocab.getWordForms()) : List.of();

        return VocabularyLookupResponse.builder()
                .vocabularyId(vocab.getId())
                .word(vocab.getWord())
                .normalizedWord(vocab.getNormalizedWord())
                .matchedFrom(matchedFrom)
                .commonMeaningVn(vocab.getCommonMeaningVn())
                .dataSource(vocab.getDataSource() != null ? vocab.getDataSource().name() : DEFAULT_DATA_SOURCE)
                .aiCurated(Boolean.TRUE.equals(vocab.getIsAiCurated()))
                .curatedByModel(vocab.getCuratedByModel())
                .notice(notice)
                .wordForms(wordForms)
                .pronunciations(pronunciations)
                .senses(senses)
                .idioms(idioms)
                .phrasalVerbs(phrasalVerbs)
                .existingInLists(existingInLists)
                .targetListId(verifiedTargetListId)
                .build();
    }

    /**
     * Converts a matched {@link Vocabulary} entity into a {@link ResolvedDbMatch} DTO.
     *
     * @param vocabulary  matched vocabulary entity
     * @param matchedForm optional inflected/base form that matched the query
     * @return resolved database match summary
     */
    private ResolvedDbMatch toResolvedMatch(Vocabulary vocabulary, @Nullable String matchedForm) {
        return new ResolvedDbMatch(
                vocabulary.getId(),
                vocabulary.getNormalizedWord(),
                Boolean.TRUE.equals(vocabulary.getIsAiCurated()),
                matchedForm
        );
    }

    /**
     * Resolves a playable pronunciation audio URL via {@link WritingTtsService}.
     *
     * @param word           target word
     * @param accent         pronunciation accent (e.g. {@code UK}, {@code US})
     * @param storedAudioUrl stored audio URL if present
     * @return resolved playable audio URL
     */
    private String resolveAudioUrl(String word, String accent, String storedAudioUrl) {
        return writingTtsService.resolvePronunciationAudioUrl(word, accent, storedAudioUrl);
    }

    /**
     * Maps raw JSONB related-word entries into {@link RelatedWordItemDto} items,
     * filtering out null entries and blank word values.
     *
     * @param rawRelatedWords raw JSONB list of word/meaning maps (may be {@code null})
     * @return immutable list of valid {@link RelatedWordItemDto} entries
     */
    private List<RelatedWordItemDto> mapRelatedWords(@Nullable List<Map<String, String>> rawRelatedWords) {
        if (rawRelatedWords == null || rawRelatedWords.isEmpty()) {
            return List.of();
        }
        return rawRelatedWords.stream()
                .filter(Objects::nonNull)
                .filter(entry -> StringUtils.isNotBlank(entry.get(KEY_WORD)))
                .map(entry -> RelatedWordItemDto.builder()
                        .word(entry.get(KEY_WORD))
                        .meaningVn(entry.get(KEY_MEANING_VN))
                        .build())
                .toList();
    }
}

