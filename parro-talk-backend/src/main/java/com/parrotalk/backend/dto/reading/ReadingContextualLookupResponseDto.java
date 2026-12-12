package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response payload containing contextual Vietnamese meaning and IELTS paraphrase notes.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingContextualLookupResponseDto {
    /** Original selected word or phrase */
    private String selectionText;

    /** Vietnamese meaning in the given context */
    private String contextualMeaningVn;

    /** Part of speech or grammatical category */
    private String partOfSpeechOrType;

    /** Grammar or usage nuance note in Vietnamese */
    private String grammarOrNuanceNoteVn;

    /** English IELTS-style paraphrase */
    private String paraphraseIeltsEn;
}
