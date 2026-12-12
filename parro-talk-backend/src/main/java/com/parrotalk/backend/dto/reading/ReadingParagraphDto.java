package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Paragraph block within an IELTS Reading passage.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingParagraphDto {
    /** Paragraph identifier (e.g., A, B, p1) */
    private String id;

    /** Display label shown beside the paragraph */
    private String label;

    /** Paragraph body text */
    private String text;
}
