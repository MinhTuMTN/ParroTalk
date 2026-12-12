package com.parrotalk.backend.dto.reading;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Group of related reading questions sharing an instruction block and question type.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReadingQuestionGroupDto {
    /** Unique group identifier */
    private String groupId;

    /** 1-based passage number this group belongs to */
    private int passageNumber;

    /** IELTS Reading question type for this group */
    private ReadingQuestionType questionType;

    /** First question number in the group */
    private int startQuestion;

    /** Last question number in the group */
    private int endQuestion;

    /** Group instruction text */
    private String instruction;

    /** Word/number limit instruction (e.g., ONE WORD AND/OR A NUMBER) */
    private String wordLimitInstruction;

    /** Shared option list for matching or word-bank groups */
    @Builder.Default
    private List<ReadingOptionDto> sharedOptions = new ArrayList<>();

    /** Markdown/placeholder template for note or summary completion */
    private String contentTemplate;

    /** Structured table data for table completion groups */
    private ReadingTableDto tableData;

    /** Identifier of an associated diagram asset, if any */
    private String diagramAssetId;

    /** Individual question items in this group */
    @Builder.Default
    private List<ReadingQuestionItemDto> questions = new ArrayList<>();
}
