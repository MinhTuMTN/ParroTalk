package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningQuestionType;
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
public class ListeningQuestionGroupDto {
    private String groupId;
    private int partNumber;
    private ListeningQuestionType questionType;
    private int startQuestion;
    private int endQuestion;
    private String instruction;
    private String wordLimitInstruction;
    private boolean allowOptionReuse;
    @Builder.Default
    private List<ListeningOptionDto> sharedOptions = new ArrayList<>();
    private String contentTemplate;
    private ListeningTableDto tableData;
    @Builder.Default
    private List<ListeningFlowChartStepDto> flowChartSteps = new ArrayList<>();
    private String diagramAssetId;
    @Builder.Default
    private List<ListeningQuestionItemDto> questions = new ArrayList<>();
}
