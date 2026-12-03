package com.parrotalk.backend.dto.lookup;

import com.parrotalk.backend.entity.VocabularyList;

/**
 * Resolved target vocabulary list and whether it was newly created.
 *
 * @param list           target vocabulary list entity
 * @param createdNewList {@code true} if a new list was created
 * @author MinhTuMTN
 */
public record ResolvedTargetList(
        VocabularyList list,
        boolean createdNewList
) {}
