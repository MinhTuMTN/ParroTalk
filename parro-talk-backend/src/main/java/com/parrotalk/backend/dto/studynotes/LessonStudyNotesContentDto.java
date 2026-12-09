package com.parrotalk.backend.dto.studynotes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class LessonStudyNotesContentDto {
    private StudyNoteOverviewDto overview;
    private List<StudyNoteVocabItemDto> vocabularies;
    private List<StudyNoteStructureItemDto> structures;
}
