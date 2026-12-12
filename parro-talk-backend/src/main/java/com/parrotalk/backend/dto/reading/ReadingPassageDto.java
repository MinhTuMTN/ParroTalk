package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Structured IELTS Reading passage containing paragraphs and optional diagrams.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingPassageDto {
    /** 1-based passage index within the test */
    private int passageNumber;

    /** Passage title */
    private String title;

    /** Optional passage subtitle or deck */
    private String subtitle;

    /** Ordered list of paragraphs in the passage */
    @Builder.Default
    private List<ReadingParagraphDto> paragraphs = new ArrayList<>();

    /** Embedded diagrams associated with this passage */
    @Builder.Default
    private List<ReadingDiagramAssetDto> diagrams = new ArrayList<>();
}
