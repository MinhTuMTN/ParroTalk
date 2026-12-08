package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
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
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingQuestionGroupDto {
    private String groupId;
    private int passageNumber;
    private ReadingQuestionType questionType;
    private int startQuestion;
    private int endQuestion;
    private String instruction;
    private String wordLimitInstruction;

    @Builder.Default
    private List<ReadingOptionDto> sharedOptions = new ArrayList<>();

    private String contentTemplate;
    private ReadingTableDto tableData;
    private String diagramAssetId;

    @Builder.Default
    private List<ReadingQuestionItemDto> questions = new ArrayList<>();
}
