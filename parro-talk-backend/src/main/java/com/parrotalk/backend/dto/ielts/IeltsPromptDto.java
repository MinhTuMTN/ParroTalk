package com.parrotalk.backend.dto.ielts;

import com.fasterxml.jackson.databind.JsonNode;
import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsPromptDto {
    private UUID id;
    private String slug;
    private IeltsModule module;
    private IeltsTaskType taskType;
    private IeltsQuestionType questionType;
    private String title;
    private String topic;
    private String promptText;
    private List<String> bulletPoints;
    private String expectedTone;
    private String imageUrl;
    private JsonNode chartConfig;
    private IeltsVisualDataSpecDto visualDataSpec;
    private int minWords;
    private int recommendedMinutes;
    private IeltsPromptSource source;
    private boolean published;
    private String difficultyBand;
    private boolean hasCoachingCache;
    private LocalDateTime createdAt;
}
