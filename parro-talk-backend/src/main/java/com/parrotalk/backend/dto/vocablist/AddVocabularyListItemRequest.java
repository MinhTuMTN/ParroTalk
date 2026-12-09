package com.parrotalk.backend.dto.vocablist;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public record AddVocabularyListItemRequest(
        List<String> words,
        String rawWord,
        UUID vocabularyId,
        String sourceOption,
        String userNote,
        Map<String, String> wordNotes
) {
    public AddVocabularyListItemRequest(List<String> words, String sourceOption, String userNote) {
        this(words, null, null, sourceOption, userNote, null);
    }

    public AddVocabularyListItemRequest(
            List<String> words,
            String rawWord,
            UUID vocabularyId,
            String sourceOption,
            String userNote) {
        this(words, rawWord, vocabularyId, sourceOption, userNote, null);
    }

    public String resolveUserNote(String word) {
        if (wordNotes != null && !wordNotes.isEmpty() && word != null) {
            String trimmed = word.trim();
            String exact = wordNotes.get(trimmed);
            if (exact != null && !exact.isBlank()) {
                return exact.trim();
            }
            String lower = trimmed.toLowerCase(Locale.ROOT);
            for (Map.Entry<String, String> entry : wordNotes.entrySet()) {
                if (entry.getKey() != null
                        && entry.getKey().trim().toLowerCase(Locale.ROOT).equals(lower)
                        && entry.getValue() != null
                        && !entry.getValue().isBlank()) {
                    return entry.getValue().trim();
                }
            }
        }
        return userNote;
    }

    public List<String> resolveWords() {
        List<String> result = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        if (words != null && !words.isEmpty()) {
            for (String w : words) {
                if (w != null && !w.isBlank()) {
                    String trimmed = w.trim();
                    if (seen.add(trimmed.toLowerCase())) {
                        result.add(trimmed);
                    }
                }
            }
        }
        if (rawWord != null && !rawWord.isBlank()) {
            String trimmed = rawWord.trim();
            if (seen.add(trimmed.toLowerCase())) {
                result.add(trimmed);
            }
        }
        if (result.size() > 100) {
            return result.subList(0, 100);
        }
        return result;
    }
}
