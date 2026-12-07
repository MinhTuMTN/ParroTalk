package com.parrotalk.backend.dto.ielts;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsQuotaStatusDto {
    private long usedToday;
    private int dailyLimit;
    private long remainingToday;
    private boolean unlimited;
    private String timezone;
    private String resetsAt;
}
