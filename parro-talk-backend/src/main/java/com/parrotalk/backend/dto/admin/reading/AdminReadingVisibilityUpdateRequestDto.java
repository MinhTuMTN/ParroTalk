package com.parrotalk.backend.dto.admin.reading;

import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for toggling a reading test's visibility between PUBLIC and PRIVATE.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingVisibilityUpdateRequestDto {

    /** Target visibility scope */
    @NotNull(message = "Visibility is required.")
    private ReadingTestVisibility visibility;
}
