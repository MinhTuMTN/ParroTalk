package com.parrotalk.backend.dto.lookup;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record SaveLookupVocabularyRequest(
        @NotNull(message = "vocabularyId is required")
        UUID vocabularyId,
        UUID listId,
        @Size(max = 200, message = "newListTitle must not exceed 200 characters")
        String newListTitle,
        List<UUID> selectedSenseIds,
        List<UUID> selectedIdiomIds,
        List<UUID> selectedPhrasalVerbIds,
        @Size(max = 2000, message = "userNote must not exceed 2000 characters")
        String userNote
) {}
