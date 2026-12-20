package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningContextualLookupResponseDto {
    private String selectionText;
    private String contextualMeaningVn;
    private String partOfSpeechOrType;
    private String grammarOrNuanceNoteVn;
    private String paraphraseIeltsEn;
}
