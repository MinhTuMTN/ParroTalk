package com.parrotalk.backend.dto.lookup;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Outcome of a vocabulary AI curation operation.
 *
 * @param vocabularyId persisted or updated vocabulary UUID
 * @param aiCurated    {@code true} if AI curation succeeded
 * @param notice       optional fallback notice when AI curation was unavailable
 * @author MinhTuMTN
 */
public record CurationResult(
        UUID vocabularyId,
        boolean aiCurated,
        @Nullable String notice
) {}
