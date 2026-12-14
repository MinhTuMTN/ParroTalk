package com.parrotalk.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parrotalk.backend.constant.AuthProvider;
import com.parrotalk.backend.constant.Role;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.UserOAuthAccount;
import com.parrotalk.backend.repository.UserOAuthAccountRepository;
import com.parrotalk.backend.repository.UserRepository;
import com.parrotalk.backend.service.settings.RegistrationSettingsService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

class CustomOAuth2UserServiceTest {

    private UserRepository userRepository;
    private UserOAuthAccountRepository userOAuthAccountRepository;
    private RegistrationSettingsService registrationSettingsService;
    private OidcUser oidcUser;
    private TestableCustomOAuth2UserService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        userOAuthAccountRepository = mock(UserOAuthAccountRepository.class);
        registrationSettingsService = mock(RegistrationSettingsService.class);
        service = new TestableCustomOAuth2UserService(
                userRepository,
                userOAuthAccountRepository,
                registrationSettingsService);

        oidcUser = buildOidcUser("google-sub-123", "learner@example.com", "Google Learner", "https://img/a.png");
    }

    @Test
    void returningGoogleUserLogsInEvenWhenRegistrationClosed() {
        User existingUser = User.builder()
                .id(UUID.randomUUID())
                .email("learner@example.com")
                .fullName("Google Learner")
                .avatarUrl("https://img/a.png")
                .role(Role.USER)
                .emailVerified(true)
                .enabled(true)
                .build();
        UserOAuthAccount oauthAccount = UserOAuthAccount.builder()
                .user(existingUser)
                .provider(AuthProvider.GOOGLE)
                .providerId("google-sub-123")
                .build();

        when(userOAuthAccountRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-123"))
                .thenReturn(Optional.of(oauthAccount));
        doThrow(new RegistrationDisabledOAuth2Exception("Closed", null))
                .when(registrationSettingsService).assertRegistrationOpenForOAuth();

        OidcUser result = service.loadUser(mock(OidcUserRequest.class));

        assertNotNull(result);
        verify(registrationSettingsService, never()).assertRegistrationOpenForOAuth();
        verify(userRepository, never()).save(any());
    }

    @Test
    void existingMixedCaseEmailUserLinksGoogleEvenWhenRegistrationClosed() {
        User existingMixedCaseUser = User.builder()
                .id(UUID.randomUUID())
                .email("Learner@Example.com")
                .fullName("Google Learner")
                .avatarUrl("https://img/a.png")
                .role(Role.USER)
                .emailVerified(true)
                .enabled(true)
                .build();

        when(userOAuthAccountRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-123"))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("learner@example.com"))
                .thenReturn(Optional.of(existingMixedCaseUser));
        when(userOAuthAccountRepository.findByUserAndProvider(existingMixedCaseUser, AuthProvider.GOOGLE))
                .thenReturn(Optional.empty());
        doThrow(new RegistrationDisabledOAuth2Exception("Closed", null))
                .when(registrationSettingsService).assertRegistrationOpenForOAuth();

        OidcUser result = service.loadUser(mock(OidcUserRequest.class));

        assertNotNull(result);
        verify(registrationSettingsService, never()).assertRegistrationOpenForOAuth();
        verify(userOAuthAccountRepository).save(any(UserOAuthAccount.class));
    }

    @Test
    void brandNewOrSoftDeletedGoogleUserIsBlockedWhenRegistrationClosedWithoutDbWrites() {
        Instant opensAt = Instant.parse("2026-12-20T00:00:00Z");
        when(userOAuthAccountRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-123"))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("learner@example.com")).thenReturn(Optional.empty());
        doThrow(new RegistrationDisabledOAuth2Exception("Closed until later", opensAt))
                .when(registrationSettingsService).assertRegistrationOpenForOAuth();

        RegistrationDisabledOAuth2Exception ex = assertThrows(
                RegistrationDisabledOAuth2Exception.class,
                () -> service.loadUser(mock(OidcUserRequest.class)));

        assertEquals(RegistrationDisabledOAuth2Exception.ERROR_CODE, ex.getError().getErrorCode());
        assertEquals(opensAt, ex.getOpensAt());
        verify(userOAuthAccountRepository, never()).deleteByProviderAndProviderId(any(), any());
        verify(userRepository, never()).findByEmailIncludeDeleted(any());
        verify(userRepository, never()).save(any());
        verify(userOAuthAccountRepository, never()).save(any());
    }

    @Test
    void softDeletedGoogleUserReRegistersCleanlyWhenRegistrationOpen() {
        User softDeletedUser = User.builder()
                .id(UUID.randomUUID())
                .email("learner@example.com")
                .displayUsername("learner_old")
                .fullName("Old Learner")
                .role(Role.USER)
                .build();
        softDeletedUser.setDeleted(true);

        when(userOAuthAccountRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-123"))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("learner@example.com")).thenReturn(Optional.empty());
        doNothing().when(registrationSettingsService).assertRegistrationOpenForOAuth();
        when(userRepository.findByEmailIncludeDeleted("learner@example.com"))
                .thenReturn(Optional.of(softDeletedUser));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User user = inv.getArgument(0);
            user.setId(UUID.randomUUID());
            return user;
        });
        when(userOAuthAccountRepository.findByUserAndProvider(any(User.class), any()))
                .thenReturn(Optional.empty());

        OidcUser result = service.loadUser(mock(OidcUserRequest.class));

        assertNotNull(result);
        verify(userOAuthAccountRepository).deleteByProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-123");
        ArgumentCaptor<User> flushedCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(flushedCaptor.capture());
        assertTrue(flushedCaptor.getValue().getEmail().contains("_deleted_"));
        assertTrue(flushedCaptor.getValue().getDisplayUsername().contains("_deleted_"));
        verify(userRepository).save(any(User.class));
        verify(userOAuthAccountRepository).save(any(UserOAuthAccount.class));
    }

    @Test
    void brandNewGoogleUserSucceedsWhenRegistrationOpen() {
        when(userOAuthAccountRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-123"))
                .thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("learner@example.com")).thenReturn(Optional.empty());
        doNothing().when(registrationSettingsService).assertRegistrationOpenForOAuth();
        when(userRepository.findByEmailIncludeDeleted("learner@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User user = inv.getArgument(0);
            user.setId(UUID.randomUUID());
            return user;
        });
        when(userOAuthAccountRepository.findByUserAndProvider(any(User.class), any()))
                .thenReturn(Optional.empty());

        OidcUser result = service.loadUser(mock(OidcUserRequest.class));

        assertNotNull(result);
        verify(registrationSettingsService).assertRegistrationOpenForOAuth();
        verify(userRepository).save(any(User.class));
        verify(userOAuthAccountRepository).save(any(UserOAuthAccount.class));
    }

    private OidcUser buildOidcUser(String sub, String email, String name, String picture) {
        Instant now = Instant.now();
        OidcIdToken idToken = new OidcIdToken(
                "token-val",
                now,
                now.plusSeconds(300),
                Map.of("sub", sub, "email", email, "email_verified", true));
        OidcUserInfo userInfo = new OidcUserInfo(Map.of(
                "sub", sub,
                "email", email,
                "email_verified", true,
                "name", name,
                "picture", picture));
        return new DefaultOidcUser(
                List.of(new SimpleGrantedAuthority("ROLE_USER")),
                idToken,
                userInfo,
                "sub");
    }

    private class TestableCustomOAuth2UserService extends CustomOAuth2UserService {

        TestableCustomOAuth2UserService(
                UserRepository userRepository,
                UserOAuthAccountRepository userOAuthAccountRepository,
                RegistrationSettingsService registrationSettingsService) {
            super(userRepository, userOAuthAccountRepository, registrationSettingsService);
        }

        @Override
        protected OidcUser loadOidcUser(OidcUserRequest userRequest) {
            return oidcUser;
        }
    }
}
