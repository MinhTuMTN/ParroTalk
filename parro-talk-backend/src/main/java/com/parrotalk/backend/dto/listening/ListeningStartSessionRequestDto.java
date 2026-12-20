package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningPracticeMode;
import com.parrotalk.backend.constant.listening.ListeningTimerMode;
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
public class ListeningStartSessionRequestDto {
    @NotNull(message = "testId is required.")
    private UUID testId;
    @NotNull(message = "mode is required.")
    private ListeningPracticeMode mode;
    private ListeningTimerMode timerMode;
    private Integer customTimeMinutes;
    private List<Integer> selectedPartNumbers;
}
