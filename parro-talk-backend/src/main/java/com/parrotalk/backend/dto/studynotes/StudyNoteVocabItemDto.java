package com.parrotalk.backend.dto.studynotes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.parrotalk.backend.constant.StudyNoteVocabCategory;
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
public class StudyNoteVocabItemDto {
    private String id;
    private String term;
    private String lookupWord;
    private StudyNoteVocabCategory category;
    private String partOfSpeech;
    private String cefrLevel;
    private String ipa;
    private String audioUrl;
    private UUID vocabularyId;
    private String meaningVi;
    private String usageNoteVi;
    private UUID segmentId;
    private Integer segmentIndex;
    private Double startTime;
    private Double endTime;
    private String quote;
}
