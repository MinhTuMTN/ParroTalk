package com.parrotalk.backend.constant;

import org.springframework.http.HttpStatus;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Centralized application error codes, messages, and HTTP statuses.
 *
 * @author MinhTuMTN
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    DUPLICATE_EMAIL(1001, "An account with this email already exists.", HttpStatus.BAD_REQUEST),
    INVALID_CREDENTIALS(1002, "Invalid credentials.", HttpStatus.BAD_REQUEST),
    EMAIL_NOT_VERIFIED(1003, "Please verify your email before logging in.", HttpStatus.FORBIDDEN),
    INVALID_REFRESH_TOKEN(1004, "Invalid refresh token.", HttpStatus.BAD_REQUEST),
    VERIFICATION_TOKEN_INVALID(1005, "Verification token is invalid.", HttpStatus.BAD_REQUEST),
    VERIFICATION_TOKEN_EXPIRED(1006, "Verification token has expired.", HttpStatus.BAD_REQUEST),
    VERIFICATION_TOKEN_USED(1007, "Verification token has already been used.", HttpStatus.BAD_REQUEST),
    VERIFICATION_TOKEN_SUPERSEDED(1008, "A newer verification email has already been sent.", HttpStatus.BAD_REQUEST),
    RESEND_COOLDOWN_ACTIVE(1009, "Please wait before requesting another verification email.", HttpStatus.TOO_MANY_REQUESTS),
    VALIDATION_ERROR(1010, "Validation failed.", HttpStatus.BAD_REQUEST),
    RESET_TOKEN_INVALID(1011, "Invalid reset link.", HttpStatus.BAD_REQUEST),
    RESET_TOKEN_EXPIRED(1012, "Reset link has expired.", HttpStatus.BAD_REQUEST),
    RESET_TOKEN_USED(1013, "This reset link has already been used.", HttpStatus.BAD_REQUEST),
    PASSWORD_MISMATCH(1014, "Passwords do not match.", HttpStatus.BAD_REQUEST),
    RATE_LIMIT_EXCEEDED(1015, "Too many requests. Please try again later.", HttpStatus.TOO_MANY_REQUESTS),
    REGISTRATION_DISABLED(1016, "New user registration is currently disabled.", HttpStatus.FORBIDDEN),
    UNAUTHORIZED(1017, "Authentication is required.", HttpStatus.UNAUTHORIZED),

    // AI & Classification
    LESSON_NOT_FOUND(2001, "Lesson not found.", HttpStatus.NOT_FOUND),
    LESSON_TITLE_MISSING(2002, "Lesson title is missing or blank.", HttpStatus.BAD_REQUEST),
    LESSON_TRANSCRIPT_EMPTY(2003, "Lesson transcript is empty or not available.", HttpStatus.BAD_REQUEST),
    ACTIVE_CATEGORIES_NOT_FOUND(2004, "No active allowed categories available for classification.", HttpStatus.BAD_REQUEST),

    // Vocabulary Lookup
    VOCABULARY_INVALID_WORD(2101, "Invalid lookup word (max 100 characters, must not contain control characters, '/' or '\\\\').", HttpStatus.BAD_REQUEST),
    VOCABULARY_NOT_FOUND(2102, "Word not found in dictionary.", HttpStatus.NOT_FOUND),
    VOCABULARY_LOOKUP_ERROR(2103, "An error occurred while looking up vocabulary. Please try again.", HttpStatus.BAD_GATEWAY),
    VOCABULARY_CRAWLER_UNAVAILABLE(2104, "Unable to connect to dictionary lookup service. Please try again later.", HttpStatus.BAD_GATEWAY),
    VOCABULARY_CRAWL_FAILED(2105, "Failed to collect dictionary data.", HttpStatus.BAD_GATEWAY),
    VOCABULARY_LOOKUP_BUSY(2106, "System is currently busy. Please try again later.", HttpStatus.SERVICE_UNAVAILABLE),
    VOCABULARY_LIST_NOT_FOUND(2107, "Vocabulary list not found.", HttpStatus.NOT_FOUND),
    VOCABULARY_LIST_FORBIDDEN(2108, "Only the owner can save vocabulary to this list.", HttpStatus.FORBIDDEN),
    VOCABULARY_SAVE_SELECTION_REQUIRED(2109, "Please select at least one sense, idiom, or phrasal verb to save.", HttpStatus.BAD_REQUEST),

    // Writing Assistant
    WRITING_SESSION_NOT_FOUND(2201, "Writing session not found.", HttpStatus.NOT_FOUND),
    WRITING_AI_ANALYSIS_FAILED(2202, "Unable to analyze the text right now. Please try again shortly.", HttpStatus.BAD_GATEWAY),
    WRITING_INVALID_LEVEL(2203, "Invalid proficiency scale or target level.", HttpStatus.BAD_REQUEST),

    // Reading Practice & AI Test Parser
    READING_TEST_NOT_FOUND(2301, "Reading test not found.", HttpStatus.NOT_FOUND),
    READING_SESSION_NOT_FOUND(2302, "Reading practice session not found.", HttpStatus.NOT_FOUND),
    READING_FILE_UNSUPPORTED(2303, "Unsupported file format. Please upload PDF, DOCX, or TXT.", HttpStatus.BAD_REQUEST),
    READING_EMPTY_CONTENT(2304, "Could not extract readable content from the uploaded file.", HttpStatus.BAD_REQUEST),
    READING_AI_PARSE_FAILED(2305, "Unable to parse the reading test structure right now. Please try again.", HttpStatus.BAD_GATEWAY),
    READING_FORBIDDEN(2306, "You do not have permission to access this reading resource.", HttpStatus.FORBIDDEN),
    READING_SESSION_ALREADY_SUBMITTED(2307, "This reading session has already been submitted.", HttpStatus.BAD_REQUEST),
    READING_UPLOAD_LIMIT_EXCEEDED(2308, "Daily reading test upload limit reached. Please try again later or upgrade to Pro.", HttpStatus.TOO_MANY_REQUESTS),

    // Listening Practice & AI Test Parser
    LISTENING_TEST_NOT_FOUND(2401, "Listening test not found.", HttpStatus.NOT_FOUND),
    LISTENING_SESSION_NOT_FOUND(2402, "Listening practice session not found.", HttpStatus.NOT_FOUND),
    LISTENING_AUDIO_UNSUPPORTED(2403, "Unsupported audio format. Please upload MP3, WAV, M4A, OGG, or WEBM.", HttpStatus.BAD_REQUEST),
    LISTENING_EMPTY_CONTENT(2404, "Could not extract readable content from the uploaded file.", HttpStatus.BAD_REQUEST),
    LISTENING_AI_PARSE_FAILED(2405, "Unable to parse the listening test structure right now. Please try again.", HttpStatus.BAD_GATEWAY),
    LISTENING_FORBIDDEN(2406, "You do not have permission to access this listening resource.", HttpStatus.FORBIDDEN),
    LISTENING_SESSION_ALREADY_SUBMITTED(2407, "This listening session has already been submitted.", HttpStatus.BAD_REQUEST),
    LISTENING_UPLOAD_LIMIT_EXCEEDED(2408, "Daily listening test upload limit reached. Please try again later or upgrade to Pro.", HttpStatus.TOO_MANY_REQUESTS),

    INTERNAL_SERVER_ERROR(1500, "Internal server error.", HttpStatus.INTERNAL_SERVER_ERROR);

    /** Numeric application error code */
    private final int code;

    /** Default user-facing English error message */
    private final String message;

    /** Mapped HTTP status */
    private final HttpStatus httpStatus;
}
