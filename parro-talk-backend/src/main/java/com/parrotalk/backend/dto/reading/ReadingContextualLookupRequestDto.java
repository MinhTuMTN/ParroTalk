package com.parrotalk.backend.dto.reading;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingContextualLookupRequestDto {
    @NotBlank(message = "selectionText must not be blank.")
    @Size(max = 200, message = "Selection must not exceed 200 characters.")
    private String selectionText;

    @Size(max = 1200, message = "Context sentence must not exceed 1,200 characters.")
    private String contextSentence;

    @Size(max = 300)
    private String passageTitle;
}
