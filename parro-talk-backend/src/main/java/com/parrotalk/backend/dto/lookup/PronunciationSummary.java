package com.parrotalk.backend.dto.lookup;

import org.jspecify.annotations.Nullable;

/**
 * Resolved UK/US pronunciation IPA and audio URL summary.
 *
 * @param phoneticUk UK IPA transcription
 * @param phoneticUs US IPA transcription
 * @param audioUkUrl UK audio URL
 * @param audioUsUrl US audio URL
 * @author MinhTuMTN
 */
public record PronunciationSummary(
        @Nullable String phoneticUk,
        @Nullable String phoneticUs,
        @Nullable String audioUkUrl,
        @Nullable String audioUsUrl
) {}
