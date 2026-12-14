package com.parrotalk.backend.controller.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parrotalk.backend.constant.RegistrationWindowStatus;
import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsResponse;
import com.parrotalk.backend.dto.admin.settings.UpdateRegistrationSettingsRequest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.settings.RegistrationSettingsService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;

class AdminSystemSettingsControllerTest {

    private RegistrationSettingsService registrationSettingsService;
    private AdminSystemSettingsController controller;

    @BeforeEach
    void setUp() {
        registrationSettingsService = mock(RegistrationSettingsService.class);
        controller = new AdminSystemSettingsController(registrationSettingsService);
    }

    @Test
    void controllerRequiresAdminRoleViaPreAuthorize() {
        PreAuthorize annotation = AdminSystemSettingsController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(annotation);
        assertEquals("hasRole('ADMIN')", annotation.value());
    }

    @Test
    void getRegistrationSettingsDelegatesToService() {
        RegistrationSettingsResponse expected = RegistrationSettingsResponse.builder()
                .enabled(false)
                .currentlyOpen(false)
                .status(RegistrationWindowStatus.DISABLED)
                .serverTime(Instant.now())
                .build();
        when(registrationSettingsService.getRegistrationSettings()).thenReturn(expected);

        ResponseEntity<ApiResponse<RegistrationSettingsResponse>> response = controller.getRegistrationSettings();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(expected, response.getBody().getResult());
        verify(registrationSettingsService).getRegistrationSettings();
    }

    @Test
    void updateRegistrationSettingsForwardsAdminUserId() {
        UUID adminId = UUID.randomUUID();
        User admin = User.builder().id(adminId).email("admin@parrotalk.fun").fullName("Admin").build();
        UpdateRegistrationSettingsRequest request = UpdateRegistrationSettingsRequest.builder()
                .enabled(true)
                .startAt(Instant.parse("2026-12-14T10:00:00Z"))
                .endAt(Instant.parse("2026-12-20T10:00:00Z"))
                .build();
        RegistrationSettingsResponse expected = RegistrationSettingsResponse.builder()
                .enabled(true)
                .currentlyOpen(true)
                .status(RegistrationWindowStatus.OPEN)
                .updatedBy(adminId)
                .build();
        when(registrationSettingsService.updateRegistrationSettings(request, adminId)).thenReturn(expected);

        ResponseEntity<ApiResponse<RegistrationSettingsResponse>> response =
                controller.updateRegistrationSettings(request, admin);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(expected, response.getBody().getResult());
        assertEquals("Registration settings updated successfully.", response.getBody().getMessage());
        verify(registrationSettingsService).updateRegistrationSettings(request, adminId);
    }
}
