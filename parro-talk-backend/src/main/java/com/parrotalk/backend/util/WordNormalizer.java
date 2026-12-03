package com.parrotalk.backend.util;

import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.exception.ParroTalkException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Normalizes and validates words for dictionary lookup without changing their linguistic meaning.
 *
 * @author MinhTuMTN
 */
@Component
public class WordNormalizer {

    /** Maximum allowed character length for a normalized lookup word */
    public static final int MAX_WORD_LENGTH = 100;

    /** Pattern matching leading or trailing punctuation characters */
    private static final Pattern LEADING_OR_TRAILING_PUNCTUATION = Pattern.compile("^[\\p{Punct}]+|[\\p{Punct}]+$");

    /** Pattern matching Unicode combining diacritical marks */
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    /** Pattern matching ASCII control characters */
    private static final Pattern CONTROL_CHARS_PATTERN = Pattern.compile("[\\x00-\\x1f\\x7f]");

    /**
     * Normalize a user-selected word for stable dictionary lookup.
     *
     * <p>This intentionally keeps contractions such as {@code don't} and {@code it's}
     * as single lexical forms. It also avoids stemming/lemmatization because dictionary
     * lookup should not silently change the transcript text selected by the user.</p>
     *
     * @param word raw word from transcript or UI
     * @return normalized lookup key, or an empty string when input is null/blank
     */
    public String normalize(String word) {
        if (StringUtils.isBlank(word)) {
            return "";
        }

        String normalized = word.trim()
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace('\u201B', '\'')
                .replace('\u0060', '\'')
                .toLowerCase(Locale.ROOT);

        normalized = Normalizer.normalize(normalized, Normalizer.Form.NFKC);
        normalized = LEADING_OR_TRAILING_PUNCTUATION.matcher(normalized).replaceAll("");
        normalized = COMBINING_MARKS.matcher(normalized).replaceAll("");

        return normalized.trim();
    }

    /**
     * Validates and normalizes a raw lookup word.
     *
     * @param rawWord raw word submitted by the caller
     * @return validated and normalized lookup word
     * @throws ParroTalkException if the input is blank, too long, or contains disallowed characters
     */
    public String normalizeAndValidate(String rawWord) {
        if (StringUtils.isBlank(rawWord) || CONTROL_CHARS_PATTERN.matcher(rawWord).find()) {
            throw new ParroTalkException(
                    ErrorCode.VOCABULARY_INVALID_WORD.getMessage(),
                    ErrorCode.VALIDATION_ERROR.name(),
                    ErrorCode.VOCABULARY_INVALID_WORD.getHttpStatus());
        }

        String normalized = normalize(rawWord);
        if (StringUtils.isBlank(normalized)
                || normalized.length() > MAX_WORD_LENGTH
                || normalized.contains("/")
                || normalized.contains("\\")
                || CONTROL_CHARS_PATTERN.matcher(normalized).find()) {
            throw new ParroTalkException(
                    ErrorCode.VOCABULARY_INVALID_WORD.getMessage(),
                    ErrorCode.VALIDATION_ERROR.name(),
                    ErrorCode.VOCABULARY_INVALID_WORD.getHttpStatus());
        }

        return normalized;
    }
}
