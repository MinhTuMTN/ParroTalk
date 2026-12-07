package com.parrotalk.backend.dto.ielts;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsChartUploadResponseDto {
    private String imageUrl;
    private IeltsVisualDataSpecDto visualDataSpec;
    private boolean visionExtracted;
    private String visionNotice;
}
