package com.parrotalk.backend.dto.ielts;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsSubmissionStatus;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsSubmissionSummaryDto {
    private UUID id;
    private UUID testId;
    private UUID promptId;
    private String promptTitle;
    private IeltsModule module;
    private IeltsTaskType taskType;
    private IeltsQuestionType questionType;
    private IeltsPracticeMode practiceMode;
    private IeltsSubmissionStatus status;
    private int revisionNumber;
    private UUID parentSubmissionId;
    private int wordCount;
    private int netWordCount;
    private Integer taTrBand;
    private Integer ccBand;
    private Integer lrBand;
    private Integer graBand;
    private Double overallBand;
    private String modelUsed;
    private LocalDateTime gradedAt;
    private LocalDateTime createdAt;
}
