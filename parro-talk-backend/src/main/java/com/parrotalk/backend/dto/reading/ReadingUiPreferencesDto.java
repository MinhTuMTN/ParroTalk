package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Persisted UI workspace preferences for an IELTS Reading practice session.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingUiPreferencesDto {
    /** Font size preset (e.g., standard, large, extra-large) */
    @Builder.Default
    private String fontSize = "standard";

    /** Contrast theme preset (e.g., black-on-white, white-on-black, yellow-on-black) */
    @Builder.Default
    private String contrastTheme = "black-on-white";

    /** Split-pane width ratio between passage and questions */
    @Builder.Default
    private Double splitRatio = 0.5;
}
