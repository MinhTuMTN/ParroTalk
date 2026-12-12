package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Structured table representation for IELTS Reading table completion question groups.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingTableDto {
    /** Column header labels */
    @Builder.Default
    private List<String> headers = new ArrayList<>();

    /** Table body rows containing text or gap placeholders */
    @Builder.Default
    private List<List<String>> rows = new ArrayList<>();
}
