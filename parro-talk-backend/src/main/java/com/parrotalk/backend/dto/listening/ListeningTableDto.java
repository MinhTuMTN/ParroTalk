package com.parrotalk.backend.dto.listening;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningTableDto {
    @Builder.Default
    private List<String> headers = new ArrayList<>();
    @Builder.Default
    private List<List<String>> rows = new ArrayList<>();
}
