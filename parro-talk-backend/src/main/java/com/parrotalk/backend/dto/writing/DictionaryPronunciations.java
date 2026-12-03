package com.parrotalk.backend.dto.writing;

/**
 * Extracted US/UK/fallback dictionary IPA and audio URLs for a linked vocabulary entity.
 *
 * @param usAudioUrl       US pronunciation audio URL
 * @param ukAudioUrl       UK pronunciation audio URL
 * @param fallbackAudioUrl fallback pronunciation audio URL
 * @param usIpa            US IPA phonetic transcription
 * @param ukIpa            UK IPA phonetic transcription
 * @param fallbackIpa      fallback IPA phonetic transcription
 * @author MinhTuMTN
 */
public record DictionaryPronunciations(
        String usAudioUrl,
        String ukAudioUrl,
        String fallbackAudioUrl,
        String usIpa,
        String ukIpa,
        String fallbackIpa) {
}
