package com.parrotalk.backend.dto.lookup;

import org.jspecify.annotations.Nullable;

/**
 * Parsed pronunciation entry extracted from a crawler payload.
 *
 * @param accent   normalized accent code (e.g. {@code US}, {@code UK})
 * @param ipa      IPA phonetic transcription
 * @param audioUrl audio URL from external dictionary
 * @author MinhTuMTN
 */
public record CrawledPronunciation(
        String accent,
        @Nullable String ipa,
        @Nullable String audioUrl
) {}
