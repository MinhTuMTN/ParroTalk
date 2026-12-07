package com.parrotalk.backend.dto.ielts;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
public class IeltsPromptCreateRequest {

    private String slug;

    @NotNull(message = "Module is required")
    private IeltsModule module;

    @NotNull(message = "Task type is required")
    private IeltsTaskType taskType;

    @NotNull(message = "Question type is required")
    private IeltsQuestionType questionType;

    @NotBlank(message = "Title is required")
    @Size(max = 255, message = "Title cannot exceed 255 characters")
    private String title;

    @Size(max = 100, message = "Topic cannot exceed 100 characters")
    private String topic;

    @NotBlank(message = "Prompt text is required")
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
