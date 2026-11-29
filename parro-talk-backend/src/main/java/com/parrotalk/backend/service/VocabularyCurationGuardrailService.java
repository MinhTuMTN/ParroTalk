package com.parrotalk.backend.service;

import com.parrotalk.backend.dto.lookup.PromptSenseInput;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CollocationItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CuratedSenseItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.WordMeaningItem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Deterministic pre-deduplicator and post-validator for vocabulary AI curation.
 *
 * <p>Provides punctuation normalization, rule-based sense duplicate detection prior to LLM calls,
 * and post-curation relation sanitization without external API or embedding calls.
 */
@Service
public class VocabularyCurationGuardrailService {

    private static final double DUPLICATE_JACCARD_THRESHOLD = 0.78;
    private static final int MIN_CONTENT_TOKENS_FOR_JACCARD = 3;
    private static final int MIN_COLLOCATION_WORDS = 2;
    private static final int MAX_COLLOCATION_WORDS = 6;

    private static final Pattern MULTIPLE_WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern SPACE_BEFORE_PUNCTUATION = Pattern.compile("\\s+([,.;:?!\\)\\]])");
    private static final Pattern SPACE_AFTER_OPEN_BRACKET = Pattern.compile("([\\(\\[])\\s+");
    private static final Pattern NON_ALNUM_OR_SPACE = Pattern.compile("[^\\p{L}\\p{N}\\s]");

    private static final Map<String, String> UK_TO_US_SPELLING = Map.ofEntries(
            Map.entry("centre", "center"),
            Map.entry("colour", "color"),
            Map.entry("favour", "favor"),
            Map.entry("honour", "honor"),
            Map.entry("labour", "labor"),
            Map.entry("neighbour", "neighbor"),
            Map.entry("behaviour", "behavior"),
            Map.entry("organise", "organize"),
            Map.entry("realise", "realize"),
            Map.entry("recognise", "recognize"),
            Map.entry("defence", "defense"),
            Map.entry("offence", "offense"),
            Map.entry("licence", "license"),
            Map.entry("practise", "practice"),
            Map.entry("travelling", "traveling")
    );

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "the", "of", "in", "on", "at", "to", "for", "with", "by",
            "that", "which", "who", "is", "are", "be", "being", "esp", "especially",
            "or", "and", "as", "from", "into", "through"
    );

    /**
     * Sanitized relation lists returned by {@link #sanitizeRelations(String, CuratedSenseItem)}.
     *
     * <p>{@code null} lists preserve the semantic meaning "field omitted/untouched", whereas empty
     * non-null lists preserve "explicitly none exist".
     */
    public record SanitizedRelations(
            @Nullable List<CollocationItem> collocations,
            @Nullable List<WordMeaningItem> synonyms,
            @Nullable List<WordMeaningItem> antonyms,
            @Nullable List<WordMeaningItem> relatedWords
    ) {}

    private record NormalizedSense(String pos, String normalizedDefinition, Set<String> contentTokens) {}

    /**
     * Normalizes spaced punctuation, collapses repeated whitespace, and trims display text.
     *
     * @param text raw display text, or {@code null}
     * @return cleaned text, or {@code null} if {@code text} is {@code null}
     */
    @Nullable
    public String cleanDisplayText(@Nullable String text) {
        if (text == null) {
            return null;
        }
        String collapsed = MULTIPLE_WHITESPACE.matcher(text).replaceAll(" ").trim();
        collapsed = SPACE_BEFORE_PUNCTUATION.matcher(collapsed).replaceAll("$1");
        collapsed = SPACE_AFTER_OPEN_BRACKET.matcher(collapsed).replaceAll("$1");
        return MULTIPLE_WHITESPACE.matcher(collapsed).replaceAll(" ").trim();
    }

    /**
     * Detects likely duplicate senses deterministically by comparing senses with matching normalized
     * parts of speech using normalized string equality and content-token Jaccard similarity.
     *
     * @param senses candidate senses ordered for prompt inclusion
     * @return map of {@code duplicateIndex -> canonicalIndex} with root-resolved canonical indices
     */
    public Map<Integer, Integer> detectDuplicateHints(@Nullable List<PromptSenseInput> senses) {
        return detectDuplicates(senses, false);
    }

    /**
     * Detects exact normalized duplicate senses deterministically (same POS and identical
     * normalized definition after UK-to-US spelling and punctuation normalization).
     *
     * @param senses candidate senses ordered for prompt inclusion
     * @return map of {@code duplicateIndex -> canonicalIndex} with root-resolved canonical indices
     */
    public Map<Integer, Integer> detectExactDuplicateHints(@Nullable List<PromptSenseInput> senses) {
        return detectDuplicates(senses, true);
    }

    private Map<Integer, Integer> detectDuplicates(@Nullable List<PromptSenseInput> senses, boolean exactOnly) {
        if (senses == null || senses.isEmpty()) {
            return Map.of();
        }

        int count = senses.size();
        List<NormalizedSense> normalized = new ArrayList<>(count);
        for (PromptSenseInput sense : senses) {
            normalized.add(normalizeSense(sense));
        }

        int[] parent = new int[count];
        for (int i = 0; i < count; i++) {
            parent[i] = i;
        }

        for (int i = 0; i < count; i++) {
            NormalizedSense left = normalized.get(i);
            if (left.normalizedDefinition().isEmpty()) {
                continue;
            }
            for (int j = i + 1; j < count; j++) {
                NormalizedSense right = normalized.get(j);
                if (right.normalizedDefinition().isEmpty() || !left.pos().equals(right.pos())) {
                    continue;
                }
                if (isDuplicateDefinition(left, right, exactOnly)) {
                    unionWithCanonicalRoot(parent, senses, i, j);
                }
            }
        }

        Map<Integer, Integer> hints = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            int root = findRoot(parent, i);
            int senseIndex = senses.get(i).index();
            int canonicalIndex = senses.get(root).index();
            if (senseIndex != canonicalIndex) {
                hints.put(senseIndex, canonicalIndex);
            }
        }
        return Collections.unmodifiableMap(hints);
    }

    /**
     * Sanitizes collocations, synonyms, antonyms, and related words for a curated sense.
     *
     * @param headword target vocabulary headword
     * @param item     curated sense payload from AI, or {@code null}
     * @return sanitized relation lists preserving {@code null} vs. empty list distinction
     */
    public SanitizedRelations sanitizeRelations(@Nullable String headword, @Nullable CuratedSenseItem item) {
        if (item == null) {
            return new SanitizedRelations(null, null, null, null);
        }

        String normalizedHeadword = normalizeKey(headword);
        List<WordMeaningItem> synonyms = sanitizeWordList(item.getSynonyms(), normalizedHeadword);
        List<WordMeaningItem> antonyms = sanitizeWordList(item.getAntonyms(), normalizedHeadword);
        List<WordMeaningItem> relatedWords = sanitizeWordList(item.getRelatedWords(), normalizedHeadword);

        Set<String> contradictions = new HashSet<>();
        if (synonyms != null && antonyms != null) {
            Set<String> synKeys = extractLowercaseWords(synonyms);
            Set<String> antKeys = extractLowercaseWords(antonyms);
            contradictions.addAll(synKeys);
            contradictions.retainAll(antKeys);
            if (!contradictions.isEmpty()) {
                synonyms = removeWords(synonyms, contradictions);
                antonyms = removeWords(antonyms, contradictions);
            }
        }

        if (relatedWords != null) {
            Set<String> excludedFromRelated = new HashSet<>(contradictions);
            if (synonyms != null) {
                excludedFromRelated.addAll(extractLowercaseWords(synonyms));
            }
            if (antonyms != null) {
                excludedFromRelated.addAll(extractLowercaseWords(antonyms));
            }
            if (!excludedFromRelated.isEmpty()) {
                relatedWords = removeWords(relatedWords, excludedFromRelated);
            }
        }

        List<CollocationItem> collocations = sanitizeCollocations(item.getCollocations(), normalizedHeadword);
        return new SanitizedRelations(collocations, synonyms, antonyms, relatedWords);
    }

    private NormalizedSense normalizeSense(PromptSenseInput sense) {
        String pos = normalizeKey(sense.partOfSpeech());
        String cleaned = cleanDisplayText(sense.definitionEn());
        if (StringUtils.isBlank(cleaned)) {
            return new NormalizedSense(pos, "", Set.of());
        }

        String lowerNoPunct = NON_ALNUM_OR_SPACE.matcher(cleaned.toLowerCase(Locale.ROOT)).replaceAll(" ");
        String[] rawTokens = MULTIPLE_WHITESPACE.matcher(lowerNoPunct.trim()).replaceAll(" ").split(" ");

        List<String> normalizedTokens = new ArrayList<>(rawTokens.length);
        Set<String> contentTokens = new LinkedHashSet<>();
        for (String rawToken : rawTokens) {
            if (rawToken.isEmpty()) {
                continue;
            }
            String canonicalToken = UK_TO_US_SPELLING.getOrDefault(rawToken, rawToken);
            normalizedTokens.add(canonicalToken);
            if (!STOP_WORDS.contains(canonicalToken)) {
                contentTokens.add(canonicalToken);
            }
        }

        return new NormalizedSense(pos, String.join(" ", normalizedTokens), contentTokens);
    }

    private static boolean isDuplicateDefinition(NormalizedSense left, NormalizedSense right, boolean exactOnly) {
        if (left.normalizedDefinition().equals(right.normalizedDefinition())) {
            return true;
        }
        if (exactOnly) {
            return false;
        }
        Set<String> leftTokens = left.contentTokens();
        Set<String> rightTokens = right.contentTokens();
        if (leftTokens.size() < MIN_CONTENT_TOKENS_FOR_JACCARD
                || rightTokens.size() < MIN_CONTENT_TOKENS_FOR_JACCARD) {
            return false;
        }

        Set<String> smaller = leftTokens.size() <= rightTokens.size() ? leftTokens : rightTokens;
        Set<String> larger = leftTokens.size() <= rightTokens.size() ? rightTokens : leftTokens;
        int intersection = 0;
        for (String token : smaller) {
            if (larger.contains(token)) {
                intersection++;
            }
        }
        int union = leftTokens.size() + rightTokens.size() - intersection;
        return union > 0 && ((double) intersection / union) >= DUPLICATE_JACCARD_THRESHOLD;
    }

    private static void unionWithCanonicalRoot(int[] parent, List<PromptSenseInput> senses, int i, int j) {
        int rootI = findRoot(parent, i);
        int rootJ = findRoot(parent, j);
        if (rootI == rootJ) {
            return;
        }
        if (isPreferredCanonical(senses.get(rootI), senses.get(rootJ))) {
            parent[rootJ] = rootI;
        } else {
            parent[rootI] = rootJ;
        }
    }

    private static boolean isPreferredCanonical(PromptSenseInput candidate, PromptSenseInput incumbent) {
        boolean candidateHasCefr = StringUtils.isNotBlank(candidate.cefrLevel());
        boolean incumbentHasCefr = StringUtils.isNotBlank(incumbent.cefrLevel());
        if (candidateHasCefr != incumbentHasCefr) {
            return candidateHasCefr;
        }
        return candidate.index() <= incumbent.index();
    }

    private static int findRoot(int[] parent, int node) {
        int current = node;
        while (parent[current] != current) {
            parent[current] = parent[parent[current]];
            current = parent[current];
        }
        return current;
    }

    @Nullable
    private static List<WordMeaningItem> sanitizeWordList(
            @Nullable List<WordMeaningItem> items,
            String normalizedHeadword
    ) {
        if (items == null) {
            return null;
        }
        List<WordMeaningItem> sanitized = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (WordMeaningItem entry : items) {
            if (entry == null || StringUtils.isBlank(entry.getWord())) {
                continue;
            }
            String word = MULTIPLE_WHITESPACE.matcher(entry.getWord().trim()).replaceAll(" ");
            String key = word.toLowerCase(Locale.ROOT);
            if ((!normalizedHeadword.isEmpty() && key.equals(normalizedHeadword)) || !seenKeys.add(key)) {
                continue;
            }
            String meaningVn = entry.getMeaningVn() == null ? null : entry.getMeaningVn().trim();
            sanitized.add(WordMeaningItem.builder()
                    .word(word)
                    .meaningVn(meaningVn)
                    .build());
        }
        return sanitized;
    }

    @Nullable
    private static List<CollocationItem> sanitizeCollocations(
            @Nullable List<CollocationItem> items,
            String normalizedHeadword
    ) {
        if (items == null) {
            return null;
        }
        List<CollocationItem> sanitized = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (CollocationItem entry : items) {
            if (entry == null || StringUtils.isBlank(entry.getPhrase())) {
                continue;
            }
            String phrase = MULTIPLE_WHITESPACE.matcher(entry.getPhrase().trim()).replaceAll(" ");
            String key = phrase.toLowerCase(Locale.ROOT);
            if (!normalizedHeadword.isEmpty() && key.equals(normalizedHeadword)) {
                continue;
            }
            int wordCount = phrase.split(" ").length;
            if (wordCount < MIN_COLLOCATION_WORDS || wordCount > MAX_COLLOCATION_WORDS) {
                continue;
            }
            if (!seenKeys.add(key)) {
                continue;
            }
            String meaningVn = entry.getMeaningVn() == null ? null : entry.getMeaningVn().trim();
            sanitized.add(CollocationItem.builder()
                    .phrase(phrase)
                    .meaningVn(meaningVn)
                    .build());
        }
        return sanitized;
    }

    private static Set<String> extractLowercaseWords(List<WordMeaningItem> items) {
        Set<String> words = new HashSet<>();
        for (WordMeaningItem item : items) {
            words.add(item.getWord().toLowerCase(Locale.ROOT));
        }
        return words;
    }

    private static List<WordMeaningItem> removeWords(List<WordMeaningItem> items, Set<String> excludedLowercase) {
        List<WordMeaningItem> filtered = new ArrayList<>(items.size());
        for (WordMeaningItem item : items) {
            if (!excludedLowercase.contains(item.getWord().toLowerCase(Locale.ROOT))) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    private static String normalizeKey(@Nullable String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
