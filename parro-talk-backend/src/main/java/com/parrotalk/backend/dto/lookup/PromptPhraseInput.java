package com.parrotalk.backend.dto.lookup;

import org.jspecify.annotations.Nullable;

/**
 * Candidate idiom or phrasal verb input included in the AI curation prompt.
 *
 * @param index        zero-based phrase index for in-place alignment
 * @param phrase       idiom or phrasal verb text
 * @param definitionEn English definition
 * @param exampleEn    English example sentence
 * @author MinhTuMTN
 */
public record PromptPhraseInput(
        int index,
        String phrase,
        @Nullable String definitionEn,
        @Nullable String exampleEn
) {}
