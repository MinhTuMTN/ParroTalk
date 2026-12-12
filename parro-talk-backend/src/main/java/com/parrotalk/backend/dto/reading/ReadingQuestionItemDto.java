package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Single question item within a {@link ReadingQuestionGroupDto}.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingQuestionItemDto {
    /** 1-based question number */
    private int questionNumber;

    /** Question prompt or stem text */
    private String prompt;

    /** Per-question options for multiple-choice items */
    @Builder.Default
    private List<ReadingOptionDto> options = new ArrayList<>();

    /** Maximum number of selectable options for multi-select items */
    private Integer maxSelections;

    /** Question numbers linked to a combined multi-select prompt */
    @Builder.Default
    private List<Integer> linkedQuestionNumbers = new ArrayList<>();

    /** Placeholder label for gap-fill inputs */
    private String placeholderLabel;

    /** Maximum allowed words for completion answers */
    private Integer wordLimit;

    /** Whether numeric values are permitted in the answer */
    private Boolean numberAllowed;
}
