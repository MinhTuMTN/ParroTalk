package com.parrotalk.backend.dto;

import com.parrotalk.backend.constant.DictationMode;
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
public class LatestLessonResultResponse {
    private UUID lessonId;
    private String lessonTitle;
    private DictationMode mode;
    private double score;
    private boolean passed;
    private LocalDateTime submittedAt;
    private List<UUID> struggledSegmentIds;
}
