package com.parrotalk.backend.dto.lookup;

import com.parrotalk.backend.constant.VocabularyDataSource;
import java.util.List;
import java.util.Map;

/**
 * Parsed snapshot of an external dictionary crawler response ready for AI curation and persistence.
 *
 * @param word           canonical display word
 * @param normalizedWord canonical normalized lookup key
 * @param dataSource     dictionary data source enum
 * @param wordForms      inflected or derived word forms
 * @param pronunciations parsed pronunciation entries
 * @param senses         parsed candidate senses
 * @param idioms         parsed candidate idioms
 * @param phrasalVerbs   parsed candidate phrasal verbs
 * @param mwGroups       optional Merriam-Webster synonym/antonym groups
 * @author MinhTuMTN
 */
public record CrawledPayloadSnapshot(
        String word,
        String normalizedWord,
        VocabularyDataSource dataSource,
        List<String> wordForms,
        List<CrawledPronunciation> pronunciations,
        List<PromptSenseInput> senses,
        List<PromptPhraseInput> idioms,
        List<PromptPhraseInput> phrasalVerbs,
        List<Map<String, Object>> mwGroups
) {}
