package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Highlight or note annotation attached to a passage or question span.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingAnnotationDto {
    /** Unique annotation identifier */
    private String id;

    /** Target container type (e.g., PASSAGE or QUESTION) */
    private String targetType;

    /** Identifier of the target paragraph or question */
    private String targetId;

    /** Character start offset within the target text */
    private int startOffset;

    /** Character end offset within the target text */
    private int endOffset;

    /** Highlighted text snippet */
    private String quote;

    /** Highlight color key */
    private String color;

    /** Optional user note attached to the highlight */
    private String noteText;
}
