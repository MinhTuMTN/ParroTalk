package com.parrotalk.backend.dto.listening;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningContextualLookupRequestDto {
    @NotBlank(message = "Selection text is required.")
    private String selectionText;
    private String contextSentence;
    private String partTitle;
}
