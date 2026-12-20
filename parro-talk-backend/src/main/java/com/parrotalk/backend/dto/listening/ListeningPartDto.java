package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningPartDto {
    private int partNumber;
    private String title;
    private String subtitle;
    private String audioUrl;
    private Double audioStartSec;
    private Double audioEndSec;
    private Integer durationSeconds;
    @Builder.Default
    private List<ListeningTranscriptSegmentDto> transcriptSegments = new ArrayList<>();
    @Builder.Default
    private List<ListeningDiagramAssetDto> diagrams = new ArrayList<>();
}
