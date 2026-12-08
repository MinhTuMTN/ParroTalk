package com.parrotalk.backend.dto.vocablist;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

/**
 * DTO representing a vocabulary item inside a custom vocabulary list along with its curated senses,
 * idioms, phrasal verbs, learner SM-2 SRS progress, and pronunciation metadata.
 *
 * @author MinhTuMTN
 */
@Builder
public record VocabularyListItemDto(
        UUID id,
        UUID vocabularyId,
        String rawWord,
        String normalizedWord,
        String commonMeaningVn,
        String dataSource,
        String sourceOption,
        String crawlStatus,
        String crawlErrorMessage,
        String userNote,
        List<UUID> selectedSenseIds,
        List<UUID> selectedIdiomIds,
        List<UUID> selectedPhrasalVerbIds,
        List<SenseOptionDto> availableSenses,
        List<PhraseOptionDto> availableIdioms,
        List<PhraseOptionDto> availablePhrasalVerbs,
        String masteryLevel,
        int correctCount,
        int wrongCount,
        String phoneticUk,
        String phoneticUs,
        String audioUkUrl,
        String audioUsUrl,
        double easeFactor,
        int intervalDays,
        int repetitions,
        int lapses,
        LocalDateTime nextReviewAt,
        boolean isDue
) {

    /**
     * Backward-compatible constructor omitting SM-2 fields.
     */
    public VocabularyListItemDto(
            UUID id,
            UUID vocabularyId,
            String rawWord,
            String normalizedWord,
            String commonMeaningVn,
            String dataSource,
            String sourceOption,
            String crawlStatus,
            String crawlErrorMessage,
            String userNote,
            List<UUID> selectedSenseIds,
            List<UUID> selectedIdiomIds,
            List<UUID> selectedPhrasalVerbIds,
            List<SenseOptionDto> availableSenses,
            List<PhraseOptionDto> availableIdioms,
            List<PhraseOptionDto> availablePhrasalVerbs,
            String masteryLevel,
            int correctCount,
            int wrongCount,
            String phoneticUk,
            String phoneticUs,
            String audioUkUrl,
            String audioUsUrl
    ) {
        this(
                id, vocabularyId, rawWord, normalizedWord, commonMeaningVn, dataSource,
                sourceOption, crawlStatus, crawlErrorMessage, userNote,
                selectedSenseIds, selectedIdiomIds, selectedPhrasalVerbIds,
                availableSenses, availableIdioms, availablePhrasalVerbs,
                masteryLevel, correctCount, wrongCount,
                phoneticUk, phoneticUs, audioUkUrl, audioUsUrl,
                2.5, 0, 0, 0, null, false
        );
    }

    /**
     * Backward-compatible constructor omitting phonetic, audio URLs, and SM-2 fields.
     */
    public VocabularyListItemDto(
            UUID id,
            UUID vocabularyId,
            String rawWord,
            String normalizedWord,
            String commonMeaningVn,
            String dataSource,
            String sourceOption,
            String crawlStatus,
            String crawlErrorMessage,
            String userNote,
            List<UUID> selectedSenseIds,
            List<UUID> selectedIdiomIds,
            List<UUID> selectedPhrasalVerbIds,
            List<SenseOptionDto> availableSenses,
            List<PhraseOptionDto> availableIdioms,
            List<PhraseOptionDto> availablePhrasalVerbs,
            String masteryLevel,
            int correctCount,
            int wrongCount
    ) {
        this(
                id, vocabularyId, rawWord, normalizedWord, commonMeaningVn, dataSource,
                sourceOption, crawlStatus, crawlErrorMessage, userNote,
                selectedSenseIds, selectedIdiomIds, selectedPhrasalVerbIds,
                availableSenses, availableIdioms, availablePhrasalVerbs,
                masteryLevel, correctCount, wrongCount,
                null, null, null, null,
                2.5, 0, 0, 0, null, false
        );
    }

    /**
     * Bilingual example sentence item.
     */
    public record ExampleItemDto(
            String en,
            String vn
    ) {}

    /**
     * Collocation phrase with optional Vietnamese meaning.
     */
    public record CollocationItemDto(
            String phrase,
            String meaningVn
    ) {}

    /**
     * Related synonym, antonym, or semantically related word with optional Vietnamese meaning.
     */
    public record RelatedWordItemDto(
            String word,
            String meaningVn
    ) {}

    /**
     * Selectable sense option exposed on a custom vocabulary list item.
     */
    @Builder
    public record SenseOptionDto(
            UUID id,
            String partOfSpeech,
            String cefrLevel,
            String definitionEn,
            String definitionVn,
            String exampleEn,
            String exampleVn,
            List<String> synonyms,
            List<String> antonyms,
            List<String> collocations,
            String topic,
            String dataSource,
            long questionCount,
            boolean recommended,
            String usageContextVn,
            List<ExampleItemDto> examples,
            List<CollocationItemDto> collocationItems,
            List<RelatedWordItemDto> synonymItems,
            List<RelatedWordItemDto> antonymItems,
            List<RelatedWordItemDto> relatedWords
    ) {

        /**
         * Backward-compatible constructor omitting relatedWords.
         */
        public SenseOptionDto(
                UUID id,
                String partOfSpeech,
                String cefrLevel,
                String definitionEn,
                String definitionVn,
                String exampleEn,
                String exampleVn,
                List<String> synonyms,
                List<String> antonyms,
                List<String> collocations,
                String topic,
                String dataSource,
                long questionCount,
                boolean recommended,
                String usageContextVn,
                List<ExampleItemDto> examples,
                List<CollocationItemDto> collocationItems,
                List<RelatedWordItemDto> synonymItems,
                List<RelatedWordItemDto> antonymItems
        ) {
            this(
                    id, partOfSpeech, cefrLevel, definitionEn, definitionVn,
                    exampleEn, exampleVn, synonyms, antonyms, collocations,
                    topic, dataSource, questionCount, recommended, usageContextVn,
                    examples, collocationItems, synonymItems, antonymItems, List.of()
            );
        }

        /**
         * Backward-compatible constructor omitting AI curation fields.
         */
        public SenseOptionDto(
                UUID id,
                String partOfSpeech,
                String cefrLevel,
                String definitionEn,
                String definitionVn,
                String exampleEn,
                String exampleVn,
                List<String> synonyms,
                List<String> antonyms,
                List<String> collocations,
                String topic,
                String dataSource,
                long questionCount
        ) {
            this(
                    id, partOfSpeech, cefrLevel, definitionEn, definitionVn,
                    exampleEn, exampleVn, synonyms, antonyms, collocations,
                    topic, dataSource, questionCount,
                    false, null, List.of(), List.of(), List.of(), List.of(), List.of()
            );
        }
    }

    /**
     * Selectable idiom or phrasal verb option exposed on a custom vocabulary list item.
     */
    @Builder
    public record PhraseOptionDto(
            UUID id,
            String phrase,
            String definitionEn,
            String definitionVn,
            String exampleEn,
            String exampleVn,
            String dataSource,
            long questionCount,
            boolean recommended,
            String usageContextVn
    ) {

        /**
         * Backward-compatible constructor omitting AI curation fields.
         */
        public PhraseOptionDto(
                UUID id,
                String phrase,
                String definitionEn,
                String definitionVn,
                String exampleEn,
                String exampleVn,
                String dataSource,
                long questionCount
        ) {
            this(id, phrase, definitionEn, definitionVn, exampleEn, exampleVn, dataSource, questionCount, false, null);
        }
    }
}
