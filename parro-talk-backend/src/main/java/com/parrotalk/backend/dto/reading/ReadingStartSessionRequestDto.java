package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingPracticeMode;
import com.parrotalk.backend.constant.reading.ReadingTimerMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/**
 * Request payload for starting a new IELTS Reading practice or exam session.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingStartSessionRequestDto {
    /** Identifier of the reading test to practice */
    @NotNull(message = "testId is required.")
    private UUID testId;

    /** Practice mode (EXAM or DICTIONARY) */
    @NotNull(message = "mode is required.")
    private ReadingPracticeMode mode;

    /** Optional timer mode override */
    private ReadingTimerMode timerMode;

    /** Optional custom countdown duration in minutes */
    @Min(value = 1, message = "Custom time must be at least 1 minute.")
    @Max(value = 180, message = "Custom time must not exceed 180 minutes.")
    private Integer customTimeMinutes;

    /** Optional subset of 1-based passage numbers to include */
    private List<Integer> selectedPassageNumbers;

    /** Whether to replace an existing in-progress session for the same test (defaults to false) */
    private Boolean replaceExisting;
}
