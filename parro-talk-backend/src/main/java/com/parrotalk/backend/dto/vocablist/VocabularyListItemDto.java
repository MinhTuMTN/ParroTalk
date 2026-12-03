package com.parrotalk.backend.dto.vocablist;

import java.util.List;
import java.util.UUID;
import lombok.Builder;

/**
 * DTO representing a vocabulary item inside a custom vocabulary list along with its curated senses,
 * idioms, phrasal verbs, learner progress, and pronunciation metadata.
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
        String audioUsUrl
) {

    /**
     * Backward-compatible constructor omitting phonetic and audio URLs.
     *
     * @param id                     list item ID
     * @param vocabularyId           linked vocabulary ID
     * @param rawWord                raw input word
     * @param normalizedWord         normalized word key
     * @param commonMeaningVn        Vietnamese common meaning
     * @param dataSource             vocabulary data source
     * @param sourceOption           user-selected source option
     * @param crawlStatus            crawl status name
     * @param crawlErrorMessage      crawl error details if failed
     * @param userNote               learner note
     * @param selectedSenseIds       selected sense IDs
     * @param selectedIdiomIds       selected idiom IDs
     * @param selectedPhrasalVerbIds selected phrasal verb IDs
     * @param availableSenses        available senses
     * @param availableIdioms        available idioms
     * @param availablePhrasalVerbs  available phrasal verbs
     * @param masteryLevel           learner mastery level
     * @param correctCount           correct answer count
     * @param wrongCount             wrong answer count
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
                null, null, null, null
        );
    }

    /**
     * Bilingual example sentence item.
     *
     * @author MinhTuMTN
     */
    public record ExampleItemDto(
            String en,
            String vn
    ) {}

    /**
     * Collocation phrase with optional Vietnamese meaning.
     *
     * @author MinhTuMTN
     */
    public record CollocationItemDto(
            String phrase,
            String meaningVn
    ) {}

    /**
     * Related synonym or antonym word with optional Vietnamese meaning.
     *
     * @author MinhTuMTN
     */
    public record RelatedWordItemDto(
            String word,
            String meaningVn
    ) {}

    /**
     * Selectable sense option exposed on a custom vocabulary list item.
     *
     * @author MinhTuMTN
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
            List<RelatedWordItemDto> antonymItems
    ) {

        /**
         * Backward-compatible constructor omitting AI curation fields.
         *
         * @param id            sense ID
         * @param partOfSpeech  part of speech
         * @param cefrLevel     CEFR level
         * @param definitionEn  English definition
         * @param definitionVn  Vietnamese definition
         * @param exampleEn     English example
         * @param exampleVn     Vietnamese example
         * @param synonyms      synonym strings
         * @param antonyms      antonym strings
         * @param collocations  collocation strings
         * @param topic         topic name
         * @param dataSource    data source name
         * @param questionCount generated MCQ count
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
                    false, null, List.of(), List.of(), List.of(), List.of()
            );
        }
    }

    /**
     * Selectable idiom or phrasal verb option exposed on a custom vocabulary list item.
     *
     * @author MinhTuMTN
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
         *
         * @param id            phrase ID
         * @param phrase        idiom or phrasal verb phrase
         * @param definitionEn  English definition
         * @param definitionVn  Vietnamese definition
         * @param exampleEn     English example
         * @param exampleVn     Vietnamese example
         * @param dataSource    data source name
         * @param questionCount generated MCQ count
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
