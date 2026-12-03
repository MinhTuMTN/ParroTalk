package com.parrotalk.backend.dto.lookup;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Response payload returned by {@code parro-talk-vocab-crawler} for a word crawl request.
 *
 * @param word       the crawled word
 * @param status     the crawl status (e.g. {@code SUCCESS}, {@code NOT_FOUND}, {@code FAILED})
 * @param dataSource the external dictionary source identifier
 * @param error      optional error message when crawling fails
 * @param payload    raw JSON dictionary payload
 * @author MinhTuMTN
 */
public record CrawlResponse(
        String word,
        String status,
        String dataSource,
        String error,
        JsonNode payload
) {

    /** Status value indicating the word was not found */
    private static final String STATUS_NOT_FOUND = "NOT_FOUND";

    /** Status value indicating the crawl succeeded */
    private static final String STATUS_SUCCESS = "SUCCESS";

    /**
     * Checks whether the crawled word was not found in external dictionaries.
     *
     * @return {@code true} if status equals {@code NOT_FOUND} (case-insensitive)
     */
    public boolean isNotFound() {
        return STATUS_NOT_FOUND.equalsIgnoreCase(status);
    }

    /**
     * Checks whether the crawl completed successfully.
     *
     * @return {@code true} if status equals {@code SUCCESS} (case-insensitive)
     */
    public boolean isSuccess() {
        return STATUS_SUCCESS.equalsIgnoreCase(status);
    }
}
