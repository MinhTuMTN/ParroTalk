package com.parrotalk.backend.dto.admin.reading;

import com.parrotalk.backend.constant.reading.ReadingTestStatus;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.constant.reading.ReadingTestVisibility;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Request payload for full admin updates to a reading test's metadata, content, status, and answer key.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReadingTestUpdateRequestDto {

    /** Updated test title */
    @NotBlank(message = "Test title must not be blank.")
    @Size(max = 300)
    private String title;

    /** Updated IELTS Reading module type */
    private ReadingTestType testType;

    /** Updated book or collection category */
    @Size(max = 120)
    private String category;

    /** Updated CEFR proficiency level (A1..C2) */
    @Size(max = 16)
    private String cefrLevel;

    /** Updated visibility scope */
    private ReadingTestVisibility visibility;

    /** Updated readiness status */
    private ReadingTestStatus status;

    /** Updated recommended completion time in minutes */
    private Integer recommendedTimeMinutes;

    /** Updated list of passages */
    @NotEmpty(message = "At least one passage is required.")
    private List<ReadingPassageDto> passages;

    /** Updated list of question groups */
    @NotEmpty(message = "At least one question group is required.")
    private List<ReadingQuestionGroupDto> questionGroups;

    /** Optional updated answer key entries */
    private List<ReadingAnswerSpecDto> answerKey;
}
