package com.parrotalk.backend.dto.reading;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for contextual dictionary lookup of a selected reading phrase.
 *
 * @author MinhTuMTN
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingContextualLookupRequestDto {
    /** Selected word or phrase to look up */
    @NotBlank(message = "selectionText must not be blank.")
    @Size(max = 200, message = "Selection must not exceed 200 characters.")
    private String selectionText;

    /** Surrounding sentence providing context */
    @Size(max = 1200, message = "Context sentence must not exceed 1,200 characters.")
    private String contextSentence;

    /** Title of the reading passage */
    @Size(max = 300)
    private String passageTitle;
}
