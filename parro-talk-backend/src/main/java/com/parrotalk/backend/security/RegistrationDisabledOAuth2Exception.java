package com.parrotalk.backend.security;

import java.time.Instant;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/**
 * OAuth2 authentication exception raised when new account creation is blocked by the registration window.
 */
@Getter
public class RegistrationDisabledOAuth2Exception extends OAuth2AuthenticationException {

    public static final String ERROR_CODE = "registration_disabled";

    @Nullable
    private final Instant opensAt;

    public RegistrationDisabledOAuth2Exception(String description, @Nullable Instant opensAt) {
        super(new OAuth2Error(ERROR_CODE, description, null), description);
        this.opensAt = opensAt;
    }
}
