package com.parrotalk.backend.dto.ielts;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsPromptUpdateRequest {
    private IeltsModule module;
    private IeltsTaskType taskType;
    private IeltsQuestionType questionType;

    @Size(max = 255, message = "Title cannot exceed 255 characters")
    private String title;

    @Size(max = 100, message = "Topic cannot exceed 100 characters")
    private String topic;

    @Size(max = 6000, message = "Prompt text is too long")
    private String promptText;

    private List<String> bulletPoints;
    private String expectedTone;
    private String imageUrl;
    private String chartConfigJson;
    private IeltsVisualDataSpecDto visualDataSpec;
    private String difficultyBand;
    private Boolean isPublished;
}
