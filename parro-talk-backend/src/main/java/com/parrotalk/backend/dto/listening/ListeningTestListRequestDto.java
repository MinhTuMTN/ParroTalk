package com.parrotalk.backend.dto.listening;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningTestListRequestDto {
    private String search;
    private String category;
    private String cefrLevel;
    private Integer partCount;
    private String questionType;
    @Builder.Default
    @Min(0)
    private int page = 0;
    @Builder.Default
    @Min(1)
    @Max(50)
    private int size = 12;
}
