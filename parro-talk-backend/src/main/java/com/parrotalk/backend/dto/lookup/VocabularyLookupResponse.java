package com.parrotalk.backend.dto.lookup;

import java.util.List;
import java.util.UUID;
import lombok.Builder;

/**
 * Response payload for interactive vocabulary lookup.
 *
 * @author MinhTuMTN
 */
@Builder
public record VocabularyLookupResponse(
        UUID vocabularyId,
        String word,
        String normalizedWord,
        String matchedFrom,
        String commonMeaningVn,
        String dataSource,
        boolean aiCurated,
        String curatedByModel,
        String notice,
        List<String> wordForms,
        List<PronunciationDto> pronunciations,
        List<LookupSenseDto> senses,
        List<LookupPhraseDto> idioms,
        List<LookupPhraseDto> phrasalVerbs,
        List<ExistingListMembershipDto> existingInLists,
        UUID targetListId
) {

    /**
     * Pronunciation details for a specific accent.
     *
     * @author MinhTuMTN
     */
    @Builder
    public record PronunciationDto(
            String accent,
            String ipa,
            String audioUrl
    ) {}

    /**
     * Bilingual example sentence pair.
     *
     * @author MinhTuMTN
     */
    @Builder
    public record ExampleItemDto(
            String en,
            String vn
    ) {}

    /**
     * Collocation phrase and Vietnamese meaning.
     *
     * @author MinhTuMTN
     */
    @Builder
    public record CollocationItemDto(
            String phrase,
            String meaningVn
    ) {}

    /**
     * Synonym, antonym, or related word and Vietnamese meaning.
     *
     * @author MinhTuMTN
     */
    @Builder
    public record RelatedWordItemDto(
            String word,
            String meaningVn
    ) {}

    /**
     * Curated dictionary sense entry.
     *
     * @author MinhTuMTN
     */
    @Builder
    public record LookupSenseDto(
            UUID id,
            String partOfSpeech,
            String cefrLevel,
            boolean recommended,
            int priorityOrder,
            String definitionEn,
            String definitionVn,
            String usageContextVn,
            String exampleEn,
            String exampleVn,
            List<ExampleItemDto> extraExamples,
            List<CollocationItemDto> collocations,
            List<RelatedWordItemDto> synonyms,
            List<RelatedWordItemDto> antonyms,
            List<RelatedWordItemDto> relatedWords,
            String topic,
            String dataSource
    ) {}

    /**
     * Curated idiom or phrasal verb entry.
     *
     * @author MinhTuMTN
     */
    @Builder
    public record LookupPhraseDto(
            UUID id,
            String phrase,
            boolean recommended,
            String definitionEn,
            String definitionVn,
            String usageContextVn,
            String exampleEn,
            String exampleVn,
            String dataSource
    ) {}

    /**
     * Existing membership of the looked-up word in one of the user's vocabulary lists.
     *
     * @author MinhTuMTN
     */
    @Builder
    public record ExistingListMembershipDto(
            UUID listId,
            String listTitle,
            UUID itemId,
            List<UUID> selectedSenseIds,
            List<UUID> selectedIdiomIds,
            List<UUID> selectedPhrasalVerbIds,
            String userNote
    ) {}
}
