package com.parrotalk.backend.dto.studynotes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class StudyNoteOverviewDto {
    private String summaryVi;
    private String topicLabel;
    private String registerTone;
    private String communicativePurposeVi;
}
