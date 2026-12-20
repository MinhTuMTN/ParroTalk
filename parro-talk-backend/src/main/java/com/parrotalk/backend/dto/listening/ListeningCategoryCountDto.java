package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ListeningCategoryCountDto {
    private String category;
    private long testCount;
}
