package com.parrotalk.backend.dto.enrichment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI-enriched idiom or phrasal verb payload produced during crawl result enrichment.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiEnrichedPhraseItem {

    /** Idiom or phrasal verb text */
    private String phrase;

    /** English definition */
    private String definitionEn;

    /** Vietnamese definition */
    private String definitionVn;

    /** English example sentence */
    private String exampleEn;

    /** Vietnamese translation of the example sentence */
    private String exampleVn;
}
