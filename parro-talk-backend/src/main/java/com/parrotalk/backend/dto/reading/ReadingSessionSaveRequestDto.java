package com.parrotalk.backend.dto.reading;

import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Request payload for auto-saving in-progress reading session state.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingSessionSaveRequestDto {
    /** Map of question number to user answer */
    private Map<String, String> userAnswers;

    /** List of question numbers flagged for review */
    private List<Integer> reviewFlags;

    /** User highlights and annotations */
    private List<ReadingAnnotationDto> highlights;

    /** User UI preferences */
    private ReadingUiPreferencesDto uiPreferences;

    /** Elapsed time in seconds */
    @Min(0)
    private Integer elapsedSeconds;
}
