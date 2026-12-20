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
public class ListeningQuestionItemDto {
    private int questionNumber;
    private String prompt;
    @Builder.Default
    private List<ListeningOptionDto> options = new ArrayList<>();
    private Integer maxSelections;
    @Builder.Default
    private List<Integer> linkedQuestionNumbers = new ArrayList<>();
    private String placeholderLabel;
    private Integer wordLimit;
    private Boolean numberAllowed;
}
