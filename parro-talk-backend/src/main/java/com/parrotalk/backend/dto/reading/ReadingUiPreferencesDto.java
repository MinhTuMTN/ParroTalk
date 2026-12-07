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
public class ReadingUiPreferencesDto {
    @Builder.Default
    private String fontSize = "standard";

    @Builder.Default
    private String contrastTheme = "black-on-white";

    @Builder.Default
    private Double splitRatio = 0.5;
}
