package com.parrotalk.backend.dto.admin.settings;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Admin request payload to update registration window settings.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateRegistrationSettingsRequest {

    @NotNull(message = "enabled is required.")
    private Boolean enabled;

    @Nullable
    private Instant startAt;

    @Nullable
    private Instant endAt;
}
