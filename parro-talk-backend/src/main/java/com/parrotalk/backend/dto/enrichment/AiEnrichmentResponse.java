package com.parrotalk.backend.dto.enrichment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Root structured response returned by the vocabulary enrichment AI prompt.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiEnrichmentResponse {

    /** Concise Vietnamese common meaning */
    private String commonMeaningVn;

    /** Derived or inflected word forms */
    private List<String> wordForms;

    /** Enriched dictionary senses */
    private List<AiEnrichedSenseItem> senses;

    /** Enriched idioms */
    private List<AiEnrichedPhraseItem> idioms;

    /** Enriched phrasal verbs */
    private List<AiEnrichedPhraseItem> phrasalVerbs;
}
