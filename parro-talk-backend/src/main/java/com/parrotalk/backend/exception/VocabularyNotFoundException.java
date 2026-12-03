package com.parrotalk.backend.exception;

import com.parrotalk.backend.constant.ErrorCode;
import java.util.List;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a vocabulary lookup finds no matching entry, carrying optional spelling suggestions.
 *
 * @author MinhTuMTN
 */
@Getter
public class VocabularyNotFoundException extends ParroTalkException {

    /** Normalized or raw word that was searched */
    private final String word;

    /** Suggested similar words found in the dictionary */
    private final List<String> suggestions;

    /**
     * Creates a new {@link VocabularyNotFoundException}.
     *
     * @param word        the word that could not be found
     * @param suggestions fallback spelling suggestions
     * @param message     user-facing error message
     */
    public VocabularyNotFoundException(String word, List<String> suggestions, String message) {
        super(message, ErrorCode.VOCABULARY_NOT_FOUND.name(), HttpStatus.NOT_FOUND);
        this.word = word;
        this.suggestions = suggestions != null ? List.copyOf(suggestions) : List.of();
    }
}
