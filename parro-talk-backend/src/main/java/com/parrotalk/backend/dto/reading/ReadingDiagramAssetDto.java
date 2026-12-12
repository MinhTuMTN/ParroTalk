package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Embedded diagram or image asset associated with a reading question group.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingDiagramAssetDto {
    /** Unique diagram asset identifier */
    private String id;

    /** Optional caption describing the diagram */
    private String caption;

    /** Base64 or URL data URI of the diagram image */
    private String imageDataUrl;
}
