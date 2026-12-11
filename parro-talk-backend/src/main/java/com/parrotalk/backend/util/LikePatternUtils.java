package com.parrotalk.backend.util;

import org.apache.commons.lang3.StringUtils;

import java.util.Locale;

/**
 * Utility methods for safely building SQL/JPA {@code LIKE} patterns with escaped wildcard characters.
 *
 * @author MinhTuMTN
 */
public final class LikePatternUtils {

    /** Escape character used in {@code LIKE ... ESCAPE '\'} expressions */
    public static final char DEFAULT_ESCAPE_CHAR = '\\';

    private LikePatternUtils() {
    }

    /**
     * Builds a trimmed, lower-cased {@code %keyword%} pattern with escaped wildcards.
     *
     * @param input raw search keyword
     * @return escaped contains pattern in lower case
     */
    public static String containsIgnoreCase(String input) {
        return "%" + escape(StringUtils.defaultString(input).trim().toLowerCase(Locale.ROOT)) + "%";
    }

    /**
     * Builds a trimmed, upper-cased {@code %keyword%} pattern with escaped wildcards.
     *
     * @param input raw search keyword
     * @return escaped contains pattern in upper case
     */
    public static String containsUpperCase(String input) {
        return "%" + escape(StringUtils.defaultString(input).trim().toUpperCase(Locale.ROOT)) + "%";
    }

    /**
     * Escapes SQL {@code LIKE} wildcard characters ({@code \}, {@code %}, {@code _}).
     *
     * @param input raw user input
     * @return escaped string safe for use inside a {@code LIKE} pattern
     */
    private static String escape(String input) {
        return StringUtils.defaultString(input)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
