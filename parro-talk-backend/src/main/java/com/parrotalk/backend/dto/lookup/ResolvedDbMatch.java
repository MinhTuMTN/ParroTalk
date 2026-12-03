package com.parrotalk.backend.dto.lookup;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Matched database vocabulary summary returned during lookup resolution.
 *
 * @param vocabularyId   matched vocabulary UUID
 * @param normalizedWord canonical normalized word
 * @param aiCurated      whether the vocabulary is already AI-curated
 * @param matchedFrom    optional inflected form that matched
 * @author MinhTuMTN
 */
public record ResolvedDbMatch(
        UUID vocabularyId,
        String normalizedWord,
        boolean aiCurated,
        @Nullable String matchedFrom
) {}
