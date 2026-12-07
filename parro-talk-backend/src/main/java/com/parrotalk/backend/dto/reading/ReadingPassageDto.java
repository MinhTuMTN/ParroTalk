package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingPassageDto {
    private int passageNumber;
    private String title;
    private String subtitle;

    @Builder.Default
    private List<ReadingParagraphDto> paragraphs = new ArrayList<>();

    @Builder.Default
    private List<ReadingDiagramAssetDto> diagrams = new ArrayList<>();
}
