package com.parrotalk.backend.dto.lookup;

import org.jspecify.annotations.Nullable;

/**
 * Result wrapper for a vocabulary curation AI invocation.
 *
 * @param success       {@code true} if the AI call succeeded and returned a valid response
 * @param response      parsed {@link VocabCurationAiResponse}, or {@code null} on failure
 * @param providerModel identifier of the provider/model that fulfilled the call, or {@code null}
 * @author MinhTuMTN
 */
public record AiOutcome(
        boolean success,
        @Nullable VocabCurationAiResponse response,
        @Nullable String providerModel
) {}
