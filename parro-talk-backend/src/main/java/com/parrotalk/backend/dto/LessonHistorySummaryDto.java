package com.parrotalk.backend.dto;

import com.parrotalk.backend.constant.DictationMode;
import com.parrotalk.backend.constant.MediaType;
import com.parrotalk.backend.constant.SourceType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Grouped dictation learning history summary for a single lesson.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LessonHistorySummaryDto {

    private UUID lessonId;
    private String lessonTitle;
    private String thumbnailUrl;
    private Integer duration;
    private String program;
    private String source;
    private SourceType sourceType;
    private MediaType mediaType;
    private long attemptCount;
    private int bestScore;
    private int latestScore;
    private UUID latestHistoryId;
    private DictationMode latestDictationMode;
    private LocalDateTime lastSubmittedAt;
    private List<DictationMode> modesPracticed;
}
