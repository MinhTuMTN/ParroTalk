package com.parrotalk.backend.exception;

import com.parrotalk.backend.constant.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a user exceeds a rate limit, carrying the recommended retry delay in seconds.
 *
 * @author MinhTuMTN
 */
@Getter
public class RateLimitExceededException extends ParroTalkException {

    /** Recommended delay before retrying the request, in seconds */
    private final long retryAfterSeconds;

    /**
     * Creates a new {@link RateLimitExceededException}.
     *
     * @param retryAfterSeconds retry delay in seconds
     * @param message           user-facing error message
     */
    public RateLimitExceededException(long retryAfterSeconds, String message) {
        super(message, ErrorCode.RATE_LIMIT_EXCEEDED.name(), HttpStatus.TOO_MANY_REQUESTS);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /**
     * Creates a new {@link RateLimitExceededException} from an {@link ErrorCode}.
     *
     * @param retryAfterSeconds retry delay in seconds
     * @param errorCode         structured error code
     */
    public RateLimitExceededException(long retryAfterSeconds, ErrorCode errorCode) {
        super(errorCode.getMessage(), errorCode.name(), errorCode.getHttpStatus());
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
