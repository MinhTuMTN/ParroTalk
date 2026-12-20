package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningTranscriptSegmentDto {
    private String id;
    private String speaker;
    private String text;
    private double startTime;
    private double endTime;
}
