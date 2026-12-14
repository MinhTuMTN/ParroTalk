package com.parrotalk.backend.dto.admin.settings;

import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Cached raw snapshot of registration window settings loaded from {@code system_settings}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegistrationSettingsSnapshot {

    private boolean enabled;

    @Nullable
    private Instant startAt;

    @Nullable
    private Instant endAt;

    @Nullable
    private Instant updatedAt;

    @Nullable
    private UUID updatedBy;
}
