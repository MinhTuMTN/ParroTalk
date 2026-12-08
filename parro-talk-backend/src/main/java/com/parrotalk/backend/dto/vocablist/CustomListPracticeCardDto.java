package com.parrotalk.backend.dto.vocablist;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Practice card DTO served in a Custom Vocabulary List hybrid review session.
 * Never exposes targetWord or correctAnswer upfront for graded question cards.
 *
 * @author MinhTuMTN
 */
@Builder
public record CustomListPracticeCardDto(
        String cardId,
        UUID listItemId,
        UUID vocabularyId,
        UUID senseId,
        UUID idiomId,
        UUID phrasalVerbId,
        UUID mcqQuestionId,
        String cardType,
        String source,
        String deterministicSubtype,
        String questionCategory,
        String generationSource,
        String difficulty,
        String partOfSpeech,
        String phoneticUk,
        String phoneticUs,
        String audioUkUrl,
        String audioUsUrl,
        String promptText,
        String promptMeaningVn,
        String promptMeaningEn,
        List<String> options,
        String maskedWordHint,
        String exampleHintEn,
        String usageContextVn,
        String userNote,
        String masteryLevel,
        @Nullable FlashcardBackDto flashcardBack
) {

    @Builder
    public record FlashcardBackDto(
            String targetWord,
            String definitionEn,
            String definitionVn,
            String exampleEn,
            String exampleVn,
            List<VocabularyListItemDto.ExampleItemDto> extraExamples,
            String usageContextVn,
            List<VocabularyListItemDto.CollocationItemDto> collocations,
            List<VocabularyListItemDto.RelatedWordItemDto> synonyms,
            List<VocabularyListItemDto.RelatedWordItemDto> antonyms,
            List<VocabularyListItemDto.RelatedWordItemDto> relatedWords,
            String userNote,
            Map<String, String> projectedIntervals
    ) {}
}
