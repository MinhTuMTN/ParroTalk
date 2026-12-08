package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingContextualLookupResponseDto {
    private String selectionText;
    private String contextualMeaningVn;
    private String partOfSpeechOrType;
    private String grammarOrNuanceNoteVn;
    private String paraphraseIeltsEn;
}
