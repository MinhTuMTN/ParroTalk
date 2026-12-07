package com.parrotalk.backend.dto.ielts;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPracticeMode;
import com.parrotalk.backend.constant.ielts.IeltsTestMode;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsStartTestRequest {

    @NotNull(message = "Module is required")
    private IeltsModule module;

    @NotNull(message = "Test mode is required")
    private IeltsTestMode testMode;

    @NotNull(message = "Practice mode is required")
    private IeltsPracticeMode practiceMode;

    private UUID promptId;
    private UUID task1PromptId;
    private UUID task2PromptId;
    private String feedbackLanguage;
}
