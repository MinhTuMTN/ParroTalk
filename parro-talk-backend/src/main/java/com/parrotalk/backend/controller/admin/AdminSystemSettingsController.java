package com.parrotalk.backend.controller.admin;

import com.parrotalk.backend.dto.ApiResponse;
import com.parrotalk.backend.dto.admin.settings.RegistrationSettingsResponse;
import com.parrotalk.backend.dto.admin.settings.UpdateRegistrationSettingsRequest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.service.settings.RegistrationSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin endpoints for managing system-wide settings.
 */
@RestController
@RequestMapping("/api/admin/settings")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminSystemSettingsController {

    private final RegistrationSettingsService registrationSettingsService;

    @GetMapping("/registration")
    public ResponseEntity<ApiResponse<RegistrationSettingsResponse>> getRegistrationSettings() {
        return ResponseEntity.ok(ApiResponse.<RegistrationSettingsResponse>builder()
                .result(registrationSettingsService.getRegistrationSettings())
                .build());
    }

    @PutMapping("/registration")
    public ResponseEntity<ApiResponse<RegistrationSettingsResponse>> updateRegistrationSettings(
            @Valid @RequestBody UpdateRegistrationSettingsRequest request,
            @AuthenticationPrincipal @Nullable User adminUser) {
        RegistrationSettingsResponse result = registrationSettingsService.updateRegistrationSettings(
                request,
                adminUser != null ? adminUser.getId() : null);
        return ResponseEntity.ok(ApiResponse.<RegistrationSettingsResponse>builder()
                .message("Registration settings updated successfully.")
                .result(result)
                .build());
    }
}
