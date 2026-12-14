package com.parrotalk.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.parrotalk.backend.config.FrontendProperties;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;

class OAuth2AuthenticationFailureHandlerTest {

    private OAuth2AuthenticationFailureHandler handler;

    @BeforeEach
    void setUp() {
        FrontendProperties frontendProperties = new FrontendProperties();
        frontendProperties.setBaseUrl("https://parrotalk.fun");
        handler = new OAuth2AuthenticationFailureHandler(frontendProperties);
    }

    @Test
    void redirectsRegistrationDisabledWithoutOpensAtAndInvalidatesSession() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(
                request,
                response,
                new RegistrationDisabledOAuth2Exception("Registration closed", null));

        assertEquals("https://parrotalk.fun/login?error=registration_disabled", response.getRedirectedUrl());
        assertTrue(session.isInvalid());
    }

    @Test
    void redirectsRegistrationDisabledWithOpensAtAndInvalidatesSession() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();
        Instant opensAt = Instant.parse("2026-12-20T09:30:00Z");

        handler.onAuthenticationFailure(
                request,
                response,
                new RegistrationDisabledOAuth2Exception("Registration scheduled", opensAt));

        assertEquals(
                "https://parrotalk.fun/login?error=registration_disabled&opensAt=2026-12-20T09:30:00Z",
                response.getRedirectedUrl());
        assertTrue(session.isInvalid());
    }

    @Test
    void redirectsGenericAuthFailureToOAuthFailedAndInvalidatesSession() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(
                request,
                response,
                new BadCredentialsException("Bad credentials"));

        assertEquals("https://parrotalk.fun/login?error=oauth_failed", response.getRedirectedUrl());
        assertTrue(session.isInvalid());
    }
}
