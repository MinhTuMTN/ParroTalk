package com.parrotalk.backend.dto.lookup;

import com.parrotalk.backend.constant.SharedLookupStatus;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Result payload shared across coalesced single-flight lookup callers.
 *
 * @param status       terminal lookup status
 * @param vocabularyId matched or persisted vocabulary ID
 * @param matchedFrom  optional inflected form that matched
 * @param aiCurated    whether AI curation succeeded
 * @param notice       optional informational notice
 * @param suggestions  spelling suggestions when not found
 * @param errorMessage error message when lookup failed
 * @author MinhTuMTN
 */
public record SharedLookupResult(
        SharedLookupStatus status,
        @Nullable UUID vocabularyId,
        @Nullable String matchedFrom,
        boolean aiCurated,
        @Nullable String notice,
        List<String> suggestions,
        @Nullable String errorMessage
) {

    /**
     * Creates a successful lookup result.
     *
     * @param vocabularyId vocabulary ID
     * @param matchedFrom  optional inflected form
     * @param aiCurated    whether AI curation succeeded
     * @param notice       optional notice
     * @return found {@link SharedLookupResult}
     */
    public static SharedLookupResult found(
            UUID vocabularyId,
            @Nullable String matchedFrom,
            boolean aiCurated,
            @Nullable String notice) {
        return new SharedLookupResult(
                SharedLookupStatus.FOUND,
                vocabularyId,
                matchedFrom,
                aiCurated,
                notice,
                List.of(),
                null);
    }

    /**
     * Creates a not-found lookup result with spelling suggestions.
     *
     * @param suggestions candidate spelling suggestions
     * @return not-found {@link SharedLookupResult}
     */
    public static SharedLookupResult notFound(List<String> suggestions) {
        return new SharedLookupResult(
                SharedLookupStatus.NOT_FOUND,
                null,
                null,
                false,
                null,
                suggestions,
                null);
    }

    /**
     * Creates an error lookup result.
     *
     * @param errorMessage error message describing the failure
     * @return error {@link SharedLookupResult}
     */
    public static SharedLookupResult error(String errorMessage) {
        return new SharedLookupResult(
                SharedLookupStatus.ERROR,
                null,
                null,
                false,
                null,
                List.of(),
                errorMessage);
    }
}
