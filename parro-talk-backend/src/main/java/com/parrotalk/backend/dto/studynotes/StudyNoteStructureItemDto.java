package com.parrotalk.backend.dto.studynotes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class StudyNoteStructureItemDto {
    private String id;
    private String pattern;
    private String explanationVi;
    private UUID segmentId;
    private Integer segmentIndex;
    private Double startTime;
    private Double endTime;
    private String quote;
    private List<StudyNoteExampleDto> examples;
}
