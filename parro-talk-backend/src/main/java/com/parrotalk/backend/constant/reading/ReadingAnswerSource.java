package com.parrotalk.backend.constant.reading;

/**
 * Provenance of the answer key for an IELTS Reading question.
 *
 * @author MinhTuMTN
 */
public enum ReadingAnswerSource {
    CURATED,
    EXTRACTED,
    USER_PROVIDED,
    AI_GENERATED,
    MISSING
}
