package com.parrotalk.backend.exception;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.dto.ApiResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Global REST exception handler translating domain, validation, security, and HTTP status exceptions
 * into consistent {@link ApiResponse} payloads.
 *
 * @author MinhTuMTN
 */
@ControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * Handles Spring Security authorization failures with HTTP 403 Forbidden.
     *
     * @param e access denied exception
     * @return forbidden error response
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("Access denied: {}", e.getMessage());
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(buildError(HttpStatus.FORBIDDEN.value(), "FORBIDDEN", "Access is denied"));
    }

    /**
     * Handles authentication domain errors using their configured {@link ErrorCode}.
     *
     * @param e authentication exception
     * @return structured error response
     */
    @ExceptionHandler(AuthException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthException(AuthException e) {
        ErrorCode errorCode = e.getErrorCode();
        String message = StringUtils.defaultIfBlank(e.getMessage(), errorCode.getMessage());
        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(buildError(errorCode.getCode(), errorCode.name(), message));
    }

    /**
     * Handles missing vocabulary lookups with optional spelling suggestions.
     *
     * @param e vocabulary not found exception
     * @return 404 response containing searched word and suggestions
     */
    @ExceptionHandler(VocabularyNotFoundException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleVocabularyNotFoundException(
            VocabularyNotFoundException e) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.<Map<String, Object>>builder()
                        .code(HttpStatus.NOT_FOUND.value())
                        .errorCode(e.getErrorCode())
                        .message(e.getMessage())
                        .result(Map.of(
                                "word", StringUtils.defaultString(e.getWord()),
                                "suggestions", e.getSuggestions()))
                        .build());
    }

    /**
     * Handles rate-limit rejections and includes the standard {@code Retry-After} header.
     *
     * @param e rate limit exceeded exception
     * @return 429 response with retry-after metadata
     */
    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleRateLimitExceededException(
            RateLimitExceededException e) {
        return ResponseEntity
                .status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()))
                .body(ApiResponse.<Map<String, Object>>builder()
                        .code(HttpStatus.TOO_MANY_REQUESTS.value())
                        .errorCode(e.getErrorCode())
                        .message(e.getMessage())
                        .result(Map.of("retryAfterSeconds", e.getRetryAfterSeconds()))
                        .build());
    }

    /**
     * Handles application-specific {@link ParroTalkException} instances.
     *
     * @param e application exception
     * @return response matching the exception's HTTP status and error code
     */
    @ExceptionHandler(ParroTalkException.class)
    public ResponseEntity<ApiResponse<Void>> handleParroTalkException(ParroTalkException e) {
        return ResponseEntity
                .status(e.getHttpStatusCode())
                .body(buildError(
                        e.getHttpStatusCode().value(),
                        e.getErrorCode(),
                        e.getMessage()));
    }

    /**
     * Preserves the exact HTTP status and reason from {@link ResponseStatusException}
     * before the generic {@link RuntimeException} catch-all handler runs.
     *
     * @param e response status exception
     * @return response preserving the original HTTP status and error reason
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> handleResponseStatusException(ResponseStatusException e) {
        HttpStatusCode statusCode = e.getStatusCode();
        HttpStatus resolvedStatus = HttpStatus.resolve(statusCode.value());
        String errorCode = resolvedStatus != null ? resolvedStatus.name() : "HTTP_" + statusCode.value();
        String fallbackReason = resolvedStatus != null ? resolvedStatus.getReasonPhrase() : "Request failed";
        String message = StringUtils.defaultIfBlank(e.getReason(), fallbackReason);
        return ResponseEntity
                .status(statusCode)
                .body(buildError(statusCode.value(), errorCode, message));
    }

    /**
     * Handles {@code @Valid} request body validation errors.
     *
     * @param e method argument validation exception
     * @return 400 validation error response
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getDefaultMessage() == null ? "Invalid request" : error.getDefaultMessage())
                .distinct()
                .collect(Collectors.joining("; "));

        return ResponseEntity
                .badRequest()
                .body(buildError(
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        ErrorCode.VALIDATION_ERROR.name(),
                        StringUtils.isBlank(message) ? ErrorCode.VALIDATION_ERROR.getMessage() : message));
    }

    /**
     * Handles Spring Framework 7 {@link HandlerMethodValidationException} for controller parameter validation.
     *
     * @param e handler method validation exception
     * @return 400 validation error response
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleHandlerMethodValidationException(HandlerMethodValidationException e) {
        String message = e.getAllErrors().stream()
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .collect(Collectors.joining("; "));

        return ResponseEntity
                .badRequest()
                .body(buildError(
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        ErrorCode.VALIDATION_ERROR.name(),
                        StringUtils.isBlank(message) ? ErrorCode.VALIDATION_ERROR.getMessage() : message));
    }

    /**
     * Handles Jakarta {@link ConstraintViolationException} raised by {@code @Validated} components.
     *
     * @param e constraint violation exception
     * @return 400 validation error response
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolationException(ConstraintViolationException e) {
        String message = e.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .collect(Collectors.joining("; "));

        return ResponseEntity
                .badRequest()
                .body(buildError(
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        ErrorCode.VALIDATION_ERROR.name(),
                        StringUtils.isBlank(message) ? ErrorCode.VALIDATION_ERROR.getMessage() : message));
    }

    /**
     * Handles invalid request parameter type conversions.
     *
     * @param e method argument type mismatch exception
     * @return 400 validation error response
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatchException(MethodArgumentTypeMismatchException e) {
        String message = "Invalid value for parameter '%s'.".formatted(e.getName());
        log.warn("Rejected request parameter: name={}", e.getName());

        return ResponseEntity
                .badRequest()
                .body(buildError(
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        ErrorCode.VALIDATION_ERROR.name(),
                        message));
    }

    /**
     * Handles missing required query/form parameters.
     *
     * @param e missing request parameter exception
     * @return 400 validation error response
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingRequestParamException(
            MissingServletRequestParameterException e) {
        String message = "Required request parameter '%s' is missing.".formatted(e.getParameterName());
        log.warn("Rejected request with missing parameter: name={}", e.getParameterName());

        return ResponseEntity
                .badRequest()
                .body(buildError(
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        ErrorCode.VALIDATION_ERROR.name(),
                        message));
    }

    /**
     * Handles malformed JSON or unreadable HTTP request bodies.
     *
     * @param e unreadable message exception
     * @return 400 validation error response
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnreadableBodyException(HttpMessageNotReadableException e) {
        log.warn("Rejected unreadable request body");

        return ResponseEntity
                .badRequest()
                .body(buildError(
                        ErrorCode.VALIDATION_ERROR.getCode(),
                        ErrorCode.VALIDATION_ERROR.name(),
                        "Request body is malformed or contains an unsupported value."));
    }

    /**
     * Fallback handler for unhandled {@link RuntimeException} instances.
     *
     * @param e runtime exception
     * @return 400 generic error response
     */
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ApiResponse<Void>> handleRuntimeException(RuntimeException e) {
        log.error("Runtime error", e);
        return ResponseEntity
                .badRequest()
                .body(buildError(
                        HttpStatus.BAD_REQUEST.value(),
                        ErrorCode.VALIDATION_ERROR.name(),
                        "An unexpected error occurred. Please try again."));
    }

    /**
     * Catch-all handler for checked or unexpected exceptions.
     *
     * @param e unhandled exception
     * @return 500 internal server error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleExceptions(Exception e) {
        log.error("Unhandled error", e);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(buildError(
                        ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                        ErrorCode.INTERNAL_SERVER_ERROR.name(),
                        ErrorCode.INTERNAL_SERVER_ERROR.getMessage()));
    }

    /**
     * Builds an empty-result {@link ApiResponse} error payload.
     *
     * @param code      numeric status/error code
     * @param errorCode symbolic error code string
     * @param message   human-readable error message
     * @return formatted {@link ApiResponse}
     */
    private ApiResponse<Void> buildError(int code, String errorCode, String message) {
        return ApiResponse.<Void>builder()
                .code(code)
                .errorCode(errorCode)
                .message(message)
                .build();
    }
}
