package com.parrotalk.backend.dto.listening;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningDiagramHotspotDto {
    private int questionNumber;
    @JsonProperty("xPercent")
    private double xPercent;
    @JsonProperty("yPercent")
    private double yPercent;
    private Double widthPercent;
    private String label;
}
