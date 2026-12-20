package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningAnnotationDto {
    private String id;
    private String targetType; // "TRANSCRIPT" | "QUESTION"
    private String targetId;
    private int startOffset;
    private int endOffset;
    private String quote;
    private String color;
    private String noteText;
}
