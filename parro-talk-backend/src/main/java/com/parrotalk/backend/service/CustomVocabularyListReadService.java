package com.parrotalk.backend.service;

import com.parrotalk.backend.dto.vocablist.GenerateMoreQuestionsRequest;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Read-only transactional helper for {@link CustomVocabularyListService} used to validate ownership
 * and load target sense IDs before running synchronous AI question generation outside DB transactions.
 *
 * @author MinhTuMTN
 */
@Service
@RequiredArgsConstructor
public class CustomVocabularyListReadService {

    /** Repository for vocabulary list ownership checks */
    private final VocabularyListRepository listRepository;

    /** Repository for loading list items and their selected sense IDs */
    private final VocabularyListItemRepository itemRepository;

    /**
     * Verifies list ownership and resolves selected sense IDs when bulk question generation is requested.
     *
     * @param user    authenticated user
     * @param listId  vocabulary list UUID
     * @param request generation request specifying optional target sense, idiom, or phrasal verb
     * @return list of distinct selected sense IDs for bulk generation, or empty list when a specific target is provided
     */
    @Transactional(readOnly = true)
    public List<UUID> resolveOwnedSenseIdsForGeneration(
            User user,
            UUID listId,
            GenerateMoreQuestionsRequest request) {
        if (user == null || user.getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu đăng nhập");
        }
        VocabularyList list = listRepository.findById(listId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Danh sách không tồn tại"));
        if (list.getOwner() == null || !user.getId().equals(list.getOwner().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ chủ sở hữu mới có quyền chỉnh sửa danh sách");
        }

        // Only load all item sense IDs when generating questions across the whole list
        if (request.senseId() != null || request.idiomId() != null || request.phrasalVerbId() != null) {
            return List.of();
        }

        List<VocabularyListItem> items = itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);
        Set<UUID> senseIds = new LinkedHashSet<>();
        for (VocabularyListItem item : items) {
            if (item.getSelectedSenseIds() != null) {
                senseIds.addAll(item.getSelectedSenseIds());
            }
        }
        return new ArrayList<>(senseIds);
    }
}
