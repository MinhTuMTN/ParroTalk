package com.parrotalk.backend.dto.lookup;

import java.util.Map;
import java.util.UUID;

/**
 * Read-only database snapshot prepared for building an AI curation prompt.
 *
 * @param vocabularyId   target vocabulary UUID
 * @param alreadyCurated {@code true} if the vocabulary was already AI-curated
 * @param promptPayload  structured prompt payload map sent to the AI model
 * @author MinhTuMTN
 */
public record PromptSnapshot(
        UUID vocabularyId,
        boolean alreadyCurated,
        Map<String, Object> promptPayload
) {}
