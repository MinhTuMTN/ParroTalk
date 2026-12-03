package com.parrotalk.backend.dto.lookup;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Candidate vocabulary sense input included in the AI curation prompt.
 *
 * @param index           zero-based sense index for in-place alignment
 * @param partOfSpeech    part of speech label
 * @param cefrLevel       existing CEFR level if known
 * @param definitionEn    English definition
 * @param definitionVn    existing Vietnamese definition if known
 * @param exampleEn       primary English example sentence
 * @param extraExamplesEn additional English example sentences
 * @param synonyms        candidate synonym words
 * @param antonyms        candidate antonym words
 * @param collocations    candidate collocation phrases
 * @param topic           existing topic name if assigned
 * @author MinhTuMTN
 */
public record PromptSenseInput(
        int index,
        @Nullable String partOfSpeech,
        @Nullable String cefrLevel,
        @Nullable String definitionEn,
        @Nullable String definitionVn,
        @Nullable String exampleEn,
        List<String> extraExamplesEn,
        List<String> synonyms,
        List<String> antonyms,
        List<String> collocations,
        @Nullable String topic
) {}
