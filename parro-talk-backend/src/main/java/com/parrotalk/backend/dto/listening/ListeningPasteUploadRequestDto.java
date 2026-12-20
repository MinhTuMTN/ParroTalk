package com.parrotalk.backend.dto.listening;

import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningPasteUploadRequestDto {
    private String title;
    private ListeningAudioMode audioMode;
    private String audioUrl;
    private List<String> partAudioUrls;
    private Integer audioDurationSeconds;
    @NotBlank(message = "Raw question sheet text is required.")
    private String rawText;
    private String rawTranscript;
    private String rawAnswerKey;
    @Builder.Default
    private Boolean autoTranscribe = false;
}
