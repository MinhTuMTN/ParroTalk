package com.parrotalk.backend.dto.enrichment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI-enriched dictionary sense payload produced during crawl result enrichment.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiEnrichedSenseItem {

    /** Zero-based sense index */
    private int index;

    /** Grammatical part of speech */
    private String partOfSpeech;

    /** CEFR proficiency level (A1..C2) */
    private String cefrLevel;

    /** English definition */
    private String definitionEn;

    /** Vietnamese definition */
    private String definitionVn;

    /** English example sentence */
    private String exampleEn;

    /** Vietnamese translation of the example sentence */
    private String exampleVn;

    /** Aligned English synonyms for this sense */
    private List<String> synonyms;

    /** Aligned English antonyms for this sense */
    private List<String> antonyms;

    /** Natural English collocations for this sense */
    private List<String> collocations;

    /** Domain topic name */
    private String topic;
}
