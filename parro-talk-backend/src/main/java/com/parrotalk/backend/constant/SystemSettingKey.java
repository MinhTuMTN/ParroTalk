package com.parrotalk.backend.constant;

import java.util.List;

/**
 * Keys for system-wide settings stored in {@code system_settings}.
 */
public final class SystemSettingKey {

    private SystemSettingKey() {
    }

    public static final String AUTH_REGISTRATION_ENABLED = "auth.registration.enabled";
    public static final String AUTH_REGISTRATION_START_AT = "auth.registration.start_at";
    public static final String AUTH_REGISTRATION_END_AT = "auth.registration.end_at";

    public static final List<String> AUTH_REGISTRATION_KEYS = List.of(
            AUTH_REGISTRATION_ENABLED,
            AUTH_REGISTRATION_START_AT,
            AUTH_REGISTRATION_END_AT
    );
}
