package com.parrotalk.backend.dto.ielts;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IeltsSaveDraftRequest {

    @NotNull(message = "Essay text is required")
    @Size(max = 25000, message = "Essay text cannot exceed 25,000 characters")
    private String essayText;

    private Integer timeSpentSeconds;
    private Integer testElapsedSeconds;
}
