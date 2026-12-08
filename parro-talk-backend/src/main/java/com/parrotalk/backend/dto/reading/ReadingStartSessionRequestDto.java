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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingStartSessionRequestDto {
    @NotNull(message = "testId is required.")
    private UUID testId;

    @NotNull(message = "mode is required.")
    private ReadingPracticeMode mode;

    private ReadingTimerMode timerMode;

    @Min(value = 1, message = "Custom time must be at least 1 minute.")
    @Max(value = 180, message = "Custom time must not exceed 180 minutes.")
    private Integer customTimeMinutes;

    private List<Integer> selectedPassageNumbers;
}
