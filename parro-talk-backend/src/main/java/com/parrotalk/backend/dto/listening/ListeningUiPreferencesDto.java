package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningUiPreferencesDto {
    @Builder.Default
    private String fontSize = "standard";
    @Builder.Default
    private String contrastTheme = "black-on-white";
    @Builder.Default
    private double splitRatio = 0.45;
    @Builder.Default
    private double volume = 0.9;
    @Builder.Default
    private double playbackRate = 1.0;
}
