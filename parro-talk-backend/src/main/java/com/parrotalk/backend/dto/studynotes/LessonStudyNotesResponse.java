package com.parrotalk.backend.dto.studynotes;

import com.parrotalk.backend.constant.LessonStudyNoteStatus;
import java.time.LocalDateTime;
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
public class LessonStudyNotesResponse {
    private UUID lessonId;
    private String targetLanguage;
    private LessonStudyNoteStatus status;
    private boolean stale;
    private StudyNoteOverviewDto overview;
    private List<StudyNoteVocabItemDto> vocabularies;
    private List<StudyNoteStructureItemDto> structures;
    private String provider;
    private String model;
    private String errorMessage;
    private LocalDateTime generatedAt;
    private LocalDateTime updatedAt;
}
