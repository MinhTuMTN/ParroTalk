package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningFreeNoteDto {
    private String id;
    private Integer partNumber;
    private String text;
    private String createdAt;
}
