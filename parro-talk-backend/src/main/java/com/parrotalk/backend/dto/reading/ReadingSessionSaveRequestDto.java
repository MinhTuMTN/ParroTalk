package com.parrotalk.backend.dto.reading;

import jakarta.validation.constraints.Min;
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
public class ReadingSessionSaveRequestDto {
    private Map<String, String> userAnswers;
    private List<Integer> reviewFlags;
    private List<ReadingAnnotationDto> highlights;
    private ReadingUiPreferencesDto uiPreferences;

    @Min(0)
    private Integer elapsedSeconds;
}
