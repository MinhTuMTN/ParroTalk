package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningTestUpdateRequestDto {
    private String title;
    private ListeningAudioMode audioMode;
    private String audioUrl;
    private Integer audioDurationSeconds;
    private String category;
    private String cefrLevel;
    private List<ListeningPartDto> parts;
    private List<ListeningQuestionGroupDto> questionGroups;
    private List<ListeningAnswerSpecDto> answerKey;
}
