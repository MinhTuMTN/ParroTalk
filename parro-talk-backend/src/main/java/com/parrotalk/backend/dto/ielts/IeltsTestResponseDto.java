package com.parrotalk.backend.dto.ielts;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsTestMode;
import com.parrotalk.backend.constant.ielts.IeltsTestStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsTestResponseDto {
    private UUID id;
    private IeltsModule module;
    private IeltsTestMode testMode;
    private IeltsPracticeMode practiceMode;
    private IeltsTestStatus status;
    private Integer timeLimitSeconds;
    private int elapsedSeconds;
    private Double task1Band;
    private Double task2Band;
    private Double overallWritingBand;
    private LocalDateTime completedAt;
    private LocalDateTime createdAt;

    @Builder.Default
    private List<IeltsSubmissionDetailDto> submissions = new ArrayList<>();
}
