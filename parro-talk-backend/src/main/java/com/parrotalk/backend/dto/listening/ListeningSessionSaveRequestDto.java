package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningSessionSaveRequestDto {
    private Map<String, String> userAnswers;
    private List<Integer> reviewFlags;
    private List<ListeningAnnotationDto> highlights;
    private List<ListeningFreeNoteDto> freeNotes;
    private ListeningUiPreferencesDto uiPreferences;
    private Integer elapsedSeconds;
    private Double audioPositionSeconds;
    private Integer activePartNumber;
    private Boolean audioCompleted;
}
