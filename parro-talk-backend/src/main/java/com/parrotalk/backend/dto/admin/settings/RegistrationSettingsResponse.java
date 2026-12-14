package com.parrotalk.backend.dto.admin.settings;

import com.parrotalk.backend.constant.RegistrationWindowStatus;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Admin API response describing registration window settings and current effective status.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegistrationSettingsResponse {

    private boolean enabled;

    @Nullable
    private Instant startAt;

    @Nullable
    private Instant endAt;

    private boolean currentlyOpen;

    private RegistrationWindowStatus status;

    private Instant serverTime;

    @Nullable
    private Instant updatedAt;

    @Nullable
    private UUID updatedBy;
}
