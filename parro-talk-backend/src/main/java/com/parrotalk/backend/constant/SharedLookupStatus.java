package com.parrotalk.backend.constant;

/**
 * Terminal status for a single-flight vocabulary lookup execution.
 *
 * @author MinhTuMTN
 */
public enum SharedLookupStatus {

    /** Vocabulary was found or curated successfully */
    FOUND,

    /** Vocabulary was not found in database or external dictionaries */
    NOT_FOUND,

    /** Lookup failed due to an external or internal error */
    ERROR
}
