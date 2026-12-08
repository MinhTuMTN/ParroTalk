package com.parrotalk.backend.service;

import com.parrotalk.backend.dto.vocablist.GenerateMoreQuestionsRequest;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularySense;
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
 * Read-only transactional helper for {@link CustomVocabularyListService} used to validate ownership,
 * verify target membership within the list, and load target sense IDs before running synchronous
 * AI question generation outside DB transactions.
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
     * Verifies list ownership, enforces target membership within the list when a specific target ID
     * is supplied, and resolves selected sense IDs when bulk question generation is requested.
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

        List<VocabularyListItem> items = itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId);

        if (request.senseId() != null) {
            verifySenseBelongsToList(request.senseId(), items);
            return List.of();
        }
        if (request.idiomId() != null) {
            verifyIdiomBelongsToList(request.idiomId(), items);
            return List.of();
        }
        if (request.phrasalVerbId() != null) {
            verifyPhrasalVerbBelongsToList(request.phrasalVerbId(), items);
            return List.of();
        }

        Set<UUID> senseIds = new LinkedHashSet<>();
        for (VocabularyListItem item : items) {
            if (item.getSelectedSenseIds() != null) {
                senseIds.addAll(item.getSelectedSenseIds());
            }
        }
        return new ArrayList<>(senseIds);
    }

    private static void verifySenseBelongsToList(UUID targetSenseId, List<VocabularyListItem> items) {
        for (VocabularyListItem item : items) {
            Vocabulary vocab = item.getVocabulary();
            if (vocab != null && vocab.getSenses() != null) {
                for (VocabularySense sense : vocab.getSenses()) {
                    if (targetSenseId.equals(sense.getId())) {
                        if (sense.getDuplicateOfSenseId() != null) {
                            throw new ResponseStatusException(
                                    HttpStatus.BAD_REQUEST,
                                    "Nét nghĩa này là bản trùng lặp, không cần tạo câu hỏi AI riêng");
                        }
                        return;
                    }
                }
            }
            if (item.getSelectedSenseIds() != null && item.getSelectedSenseIds().contains(targetSenseId)) {
                return;
            }
        }
        throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Nét nghĩa được chọn không thuộc danh sách từ vựng này");
    }

    private static void verifyIdiomBelongsToList(UUID targetIdiomId, List<VocabularyListItem> items) {
        for (VocabularyListItem item : items) {
            if (item.getSelectedIdiomIds() != null && item.getSelectedIdiomIds().contains(targetIdiomId)) {
                return;
            }
            Vocabulary vocab = item.getVocabulary();
            if (vocab != null && vocab.getIdioms() != null) {
                for (Idiom idiom : vocab.getIdioms()) {
                    if (targetIdiomId.equals(idiom.getId())) {
                        return;
                    }
                }
            }
        }
        throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Idiom được chọn không thuộc danh sách từ vựng này");
    }

    private static void verifyPhrasalVerbBelongsToList(UUID targetPvId, List<VocabularyListItem> items) {
        for (VocabularyListItem item : items) {
            if (item.getSelectedPhrasalVerbIds() != null && item.getSelectedPhrasalVerbIds().contains(targetPvId)) {
                return;
            }
            Vocabulary vocab = item.getVocabulary();
            if (vocab != null && vocab.getPhrasalVerbs() != null) {
                for (PhrasalVerb pv : vocab.getPhrasalVerbs()) {
                    if (targetPvId.equals(pv.getId())) {
                        return;
                    }
                }
            }
        }
        throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Phrasal verb được chọn không thuộc danh sách từ vựng này");
    }
}
