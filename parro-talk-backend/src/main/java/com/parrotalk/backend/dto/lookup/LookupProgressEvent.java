package com.parrotalk.backend.dto.lookup;

/**
 * Progress event emitted during vocabulary lookup stages.
 *
 * @param step    stage identifier (e.g. {@code LOOKUP_DB}, {@code CRAWLING}, {@code CURATING_AI}, {@code DONE})
 * @param message status message describing the current stage
 * @author MinhTuMTN
 */
public record LookupProgressEvent(
        String step,
        String message
) {}
