package com.parrotalk.backend.security;

import java.io.IOException;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import com.parrotalk.backend.config.FrontendProperties;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class OAuth2AuthenticationFailureHandler implements AuthenticationFailureHandler {

    private final FrontendProperties frontendProperties;

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception) throws IOException, ServletException {

        UriComponentsBuilder builder = UriComponentsBuilder
                .fromUriString(frontendProperties.getBaseUrl())
                .path("/login");

        if (exception instanceof OAuth2AuthenticationException oauthException
                && RegistrationDisabledOAuth2Exception.ERROR_CODE.equals(oauthException.getError().getErrorCode())) {
            builder.queryParam("error", RegistrationDisabledOAuth2Exception.ERROR_CODE);
            if (oauthException instanceof RegistrationDisabledOAuth2Exception regEx && regEx.getOpensAt() != null) {
                builder.queryParam("opensAt", regEx.getOpensAt().toString());
            }
        } else {
            builder.queryParam("error", "oauth_failed");
        }

        String redirectUrl = builder
                .build()
                .encode()
                .toUriString();

        invalidateSession(request);
        response.sendRedirect(redirectUrl);
    }

    private void invalidateSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
