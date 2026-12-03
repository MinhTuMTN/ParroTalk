package com.parrotalk.backend.dto.lookup;

import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto;
import java.util.UUID;

public record SaveLookupVocabularyResponse(
        UUID listId,
        String listTitle,
        boolean createdNewList,
        boolean updatedExistingItem,
        int selectedCount,
        VocabularyListItemDto item
) {
    public SaveLookupVocabularyResponse(
            UUID listId,
            String listTitle,
            boolean createdNewList,
            VocabularyListItemDto item) {
        this(listId, listTitle, createdNewList, false, 0, item);
    }
}
