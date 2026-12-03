package com.parrotalk.backend.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.parrotalk.backend.dto.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void preservesHttpStatusAndReasonForResponseStatusException() {
        ResponseEntity<ApiResponse<Void>> notFound = handler.handleResponseStatusException(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Vocabulary list not found"));
        assertThat(notFound.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFound.getBody()).isNotNull();
        assertThat(notFound.getBody().getCode()).isEqualTo(404);
        assertThat(notFound.getBody().getErrorCode()).isEqualTo("NOT_FOUND");
        assertThat(notFound.getBody().getMessage()).isEqualTo("Vocabulary list not found");

        ResponseEntity<ApiResponse<Void>> forbidden = handler.handleResponseStatusException(
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owner can edit"));
        assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forbidden.getBody()).isNotNull();
        assertThat(forbidden.getBody().getErrorCode()).isEqualTo("FORBIDDEN");

        ResponseEntity<ApiResponse<Void>> unauthorized = handler.handleResponseStatusException(
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, null));
        assertThat(unauthorized.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthorized.getBody()).isNotNull();
        assertThat(unauthorized.getBody().getMessage()).isEqualTo("Unauthorized");
    }
}
