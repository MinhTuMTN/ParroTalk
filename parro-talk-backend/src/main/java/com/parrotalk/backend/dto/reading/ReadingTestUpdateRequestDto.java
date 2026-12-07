package com.parrotalk.backend.dto.reading;

import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
public class ReadingTestUpdateRequestDto {
    @NotBlank(message = "Test title must not be blank.")
    @Size(max = 300)
    private String title;

    private String description;
    private ReadingTestType testType;
    private ReadingTestVisibility visibility;
    private Integer recommendedTimeMinutes;

    @NotEmpty(message = "At least one passage is required.")
    private List<ReadingPassageDto> passages;

    @NotEmpty(message = "At least one question group is required.")
    private List<ReadingQuestionGroupDto> questionGroups;

    private List<ReadingAnswerSpecDto> answerKey;
}
