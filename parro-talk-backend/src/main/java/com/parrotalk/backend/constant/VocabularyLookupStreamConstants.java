package com.parrotalk.backend.constant;

/**
 * Constants for vocabulary lookup SSE streaming timeouts, event names, and payload keys.
 *
 * @author MinhTuMTN
 */
public final class VocabularyLookupStreamConstants {

    /**
     * Private constructor to prevent instantiation.
     */
    private VocabularyLookupStreamConstants() {
    }

    /** SSE stream timeout in milliseconds (90 seconds) */
    public static final long SSE_TIMEOUT_MS = 90_000L;

    /** SSE event name for lookup progress updates */
    public static final String EVENT_PROGRESS = "progress";

    /** SSE event name for the final lookup result */
    public static final String EVENT_RESULT = "result";

    /** SSE event name when the word is not found */
    public static final String EVENT_NOT_FOUND = "not_found";

    /** SSE event name when the user exceeds lookup rate limits */
    public static final String EVENT_RATE_LIMITED = "rate_limited";

    /** SSE event name when an unexpected or validation error occurs */
    public static final String EVENT_ERROR = "error";

    /** JSON payload key for human-readable error/status messages */
    public static final String KEY_MESSAGE = "message";

    /** JSON payload key for the queried word */
    public static final String KEY_WORD = "word";

    /** JSON payload key for spelling suggestions */
    public static final String KEY_SUGGESTIONS = "suggestions";

    /** JSON payload key for rate-limit retry delay in seconds */
    public static final String KEY_RETRY_AFTER_SECONDS = "retryAfterSeconds";

    /** Progress step identifier for database cache lookup */
    public static final String STEP_LOOKUP_DB = "LOOKUP_DB";

    /** Progress step identifier for external dictionary crawling */
    public static final String STEP_CRAWLING = "CRAWLING";

    /** Progress step identifier for AI curation */
    public static final String STEP_CURATING_AI = "CURATING_AI";

    /** Progress step identifier for completed lookup */
    public static final String STEP_DONE = "DONE";

    /** Progress message while checking the database vocabulary cache */
    public static final String MSG_LOOKUP_DB = "Searching vocabulary database...";

    /** Progress message while crawling external dictionaries */
    public static final String MSG_CRAWLING = "Collecting dictionary data from Oxford & Merriam-Webster...";

    /** Progress message while curating core meanings with AI */
    public static final String MSG_CURATING_AI = "Curating core meanings and examples with AI...";

    /** Progress message when vocabulary lookup completes */
    public static final String MSG_DONE = "Done!";
}
