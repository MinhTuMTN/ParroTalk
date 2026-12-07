package com.parrotalk.backend.dto.ielts;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsCompleteTestRequest {

    @Size(max = 25000, message = "Task 1 essay text is too long")
    private String task1EssayText;
    private Integer task1TimeSpentSeconds;

    @Size(max = 25000, message = "Task 2 essay text is too long")
    private String task2EssayText;
    private Integer task2TimeSpentSeconds;

    private Integer testElapsedSeconds;
    private String feedbackLanguage;
}
