package com.parrotalk.backend.dto.ielts;

import com.parrotalk.backend.constant.ielts.IeltsCriterion;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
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
public class IeltsAnalyticsDto {
    private long totalGradedSubmissions;
    private Double averageOverallBand;
    private Double bestOverallBand;
    private Double averageTaTrBand;
    private Double averageCcBand;
    private Double averageLrBand;
    private Double averageGraBand;
    private IeltsCriterion weakestCriterion;
    private IeltsQuotaStatusDto quota;

    @Builder.Default
    private List<TrendPointDto> trend = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrendPointDto {
        private UUID submissionId;
        private String promptTitle;
        private IeltsTaskType taskType;
        private double overallBand;
        private int taTrBand;
        private int ccBand;
        private int lrBand;
        private int graBand;
        private LocalDateTime gradedAt;
    }
}
