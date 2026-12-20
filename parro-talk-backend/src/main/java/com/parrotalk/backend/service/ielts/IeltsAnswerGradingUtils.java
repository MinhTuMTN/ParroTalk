package com.parrotalk.backend.service.ielts;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared IELTS answer normalization, variant expansion, UK-US spelling equivalence,
 * option-key extraction, and word-counting utilities reused by Reading and Listening graders.
 *
 * @author MinhTuMTN
 */
public final class IeltsAnswerGradingUtils {

    /** Regex matching optional parenthetical segments such as {@code (the)} */
    private static final Pattern PARENTHETICAL_PATTERN = Pattern.compile("\\(([^()]{1,40})\\)");

    /** Regex extracting leading option letters or Roman numerals from prefixed choices */
    private static final Pattern PREFIXED_OPTION_KEY = Pattern.compile(
            "^([A-Z]|I{1,3}|IV|VI{0,3}|IX|X{1,2})(?:[.):\\-]\\s+|\\s+).+$");

    /** Cap on expanded acceptable-answer variants per candidate */
    private static final int MAX_EXPANSION_VARIANTS = 16;

    /** Lookup map converting UK spellings to canonical US equivalents */
    private static final Map<String, String> UK_TO_US = buildUkToUsSpellingMap();

    /** Words that always end in {@code -ise} in both UK and US English */
    private static final Set<String> ALWAYS_ISE = Set.of(
            "advise", "arise", "comprise", "compromise", "despise", "devise",
            "disguise", "enterprise", "exercise", "franchise", "improvise", "merchandise",
            "otherwise", "precise", "promise", "raise", "revise", "rise", "supervise",
            "surprise", "televise", "wise");

    private IeltsAnswerGradingUtils() {
    }

    /**
     * Expands slash-separated alternatives and optional parentheticals into concrete answer variants.
     *
     * @param raw raw answer specification string
     * @return list of expanded acceptable strings
     */
    public static List<String> expandAcceptableVariants(String raw) {
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        Set<String> results = new LinkedHashSet<>();
        for (String slashPart : expandSlashAlternatives(raw)) {
            expandParentheses(slashPart.trim(), results);
        }
        return new ArrayList<>(results);
    }

    /**
     * Splits slash-delimited answer alternatives at both phrase and token levels.
     *
     * @param raw raw answer string
     * @return list of alternative phrases
     */
    public static List<String> expandSlashAlternatives(String raw) {
        if (raw == null) {
            return List.of();
        }
        String trimmed = raw.trim();
        if (!trimmed.contains("/")) {
            return List.of(trimmed);
        }
        // Handle both "19 / nineteen" and "colour/color" or "the town/city centre"
        if (trimmed.contains(" / ")) {
            List<String> parts = new ArrayList<>();
            for (String p : trimmed.split("\\s+/\\s+")) {
                if (StringUtils.isNotBlank(p)) {
                    parts.addAll(expandTokenSlashes(p.trim()));
                }
            }
            return parts;
        }
        // Preserve compact date slashes like 14/07
        if (trimmed.matches("^\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?$")) {
            return List.of(trimmed);
        }
        return expandTokenSlashes(trimmed);
    }

    /**
     * Expands inline token slashes (e.g., {@code town/city}) into full phrase combinations.
     *
     * @param phrase phrase containing zero or more token-level slashes
     * @return expanded phrase combinations
     */
    public static List<String> expandTokenSlashes(String phrase) {
        String[] words = phrase.split("\\s+");
        List<String> combos = new ArrayList<>();
        combos.add("");
        for (String word : words) {
            String[] alternatives = word.contains("/") && !word.matches("^\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?$")
                    ? word.split("/")
                    : new String[]{word};
            List<String> next = new ArrayList<>();
            for (String prefix : combos) {
                for (String alt : alternatives) {
                    if (next.size() >= MAX_EXPANSION_VARIANTS) {
                        break;
                    }
                    String trimmedAlt = alt.trim();
                    if (!trimmedAlt.isEmpty()) {
                        next.add(prefix.isEmpty() ? trimmedAlt : prefix + " " + trimmedAlt);
                    }
                }
            }
            if (!next.isEmpty()) {
                combos = next;
            }
        }
        return combos;
    }

    /**
     * Recursively expands optional parenthetical segments into variants with and without the inner text.
     *
     * @param input phrase to expand
     * @param out   accumulator set of expanded variants
     */
    public static void expandParentheses(String input, Set<String> out) {
        if (out.size() >= MAX_EXPANSION_VARIANTS) {
            return;
        }
        Matcher m = PARENTHETICAL_PATTERN.matcher(input);
        if (!m.find()) {
            String cleaned = input.replaceAll("\\s+", " ").trim();
            if (!cleaned.isEmpty()) {
                out.add(cleaned);
            }
            return;
        }
        String withInner = input.substring(0, m.start()) + m.group(1) + input.substring(m.end());
        String withoutInner = input.substring(0, m.start()) + input.substring(m.end());
        expandParentheses(withInner, out);
        expandParentheses(withoutInner, out);
    }

    /**
     * Normalizes free-text answers by standardizing quotes/dashes, stripping outer punctuation,
     * and canonicalizing UK/US spelling per token.
     *
     * @param raw raw answer text
     * @return canonicalized lowercase string
     */
    public static String canonicalizeFreeText(String raw) {
        if (raw == null) {
            return "";
        }
        String cleaned = raw.trim()
                .replace('’', '\'')
                .replace('‘', '\'')
                .replace('“', '"')
                .replace('”', '"')
                .replace('–', '-')
                .replace('—', '-')
                .toLowerCase(Locale.ROOT);

        cleaned = cleaned.replaceAll("^[\\s\"']+|[\\s.,;:!?\"']+$", "");
        if (cleaned.isEmpty()) {
            return "";
        }

        String[] tokens = cleaned.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String token : tokens) {
            String stripped = token.replaceAll("^[.,;:!?\"']|[.,;:!?\"']$", "");
            if (stripped.isEmpty()) {
                continue;
            }
            String canonicalToken = canonicalizeSpellingToken(stripped);
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(canonicalToken);
        }
        return sb.toString();
    }

    /**
     * Maps a single lowercase token from UK to US spelling where applicable.
     *
     * @param token lowercase word token
     * @return canonicalized spelling token
     */
    public static String canonicalizeSpellingToken(String token) {
        String mapped = UK_TO_US.get(token);
        if (mapped != null) {
            return mapped;
        }
        if (token.endsWith("isation") && token.length() > 8) {
            return token.substring(0, token.length() - 7) + "ization";
        }
        if (token.endsWith("isations") && token.length() > 9) {
            return token.substring(0, token.length() - 8) + "izations";
        }
        if (token.endsWith("ised") && token.length() > 5) {
            return token.substring(0, token.length() - 4) + "ized";
        }
        if (token.endsWith("ising") && token.length() > 6) {
            return token.substring(0, token.length() - 5) + "izing";
        }
        if (token.endsWith("ise") && token.length() > 4 && !ALWAYS_ISE.contains(token)) {
            return token.substring(0, token.length() - 3) + "ize";
        }
        return token;
    }

    /**
     * Counts whitespace-separated words in an answer after stripping outer punctuation.
     * Hyphenated compounds such as {@code check-in} count as one word.
     *
     * @param raw raw user answer
     * @return word count
     */
    public static int countWords(String raw) {
        if (StringUtils.isBlank(raw)) {
            return 0;
        }
        String trimmed = raw.trim().replaceAll("^[.,;:!?\"']+|[.,;:!?\"']+$", "");
        if (trimmed.isEmpty()) {
            return 0;
        }
        return (int) Arrays.stream(trimmed.split("\\s+"))
                .filter(StringUtils::isNotBlank)
                .count();
    }

    /**
     * Normalizes an option key by stripping surrounding brackets/punctuation and extracting any leading label.
     *
     * @param raw raw option value
     * @return uppercase normalized key
     */
    public static String normalizeOptionKey(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim().replaceAll("^[(\\[]|[)\\].:]+$", "").trim().toUpperCase(Locale.ROOT);
        Matcher m = PREFIXED_OPTION_KEY.matcher(trimmed);
        if (m.matches()) {
            return m.group(1);
        }
        return trimmed;
    }

    /**
     * Extracts individual choice letters/tokens from a multi-select answer string.
     *
     * @param raw raw multi-select answer string
     * @return list of uppercase alphanumeric choice tokens
     */
    public static List<String> extractChoiceLetters(String raw) {
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        String cleaned = raw.trim().toUpperCase(Locale.ROOT);
        String[] parts = cleaned.split("[,;/\\s]+");
        List<String> letters = new ArrayList<>();
        for (String part : parts) {
            String token = part.replaceAll("[^A-Z0-9]", "");
            if (!token.isEmpty()) {
                letters.add(token);
            }
        }
        return letters;
    }

    /**
     * Builds the immutable UK-to-US spelling equivalence dictionary.
     *
     * @return immutable map of UK spellings to US spellings
     */
    private static Map<String, String> buildUkToUsSpellingMap() {
        Map<String, String> m = new HashMap<>();
        m.put("colour", "color");
        m.put("colours", "colors");
        m.put("coloured", "colored");
        m.put("colourful", "colorful");
        m.put("behaviour", "behavior");
        m.put("behaviours", "behaviors");
        m.put("favour", "favor");
        m.put("favours", "favors");
        m.put("favourite", "favorite");
        m.put("honour", "honor");
        m.put("labour", "labor");
        m.put("neighbour", "neighbor");
        m.put("neighbours", "neighbors");
        m.put("neighbourhood", "neighborhood");
        m.put("humour", "humor");
        m.put("flavour", "flavor");
        m.put("flavours", "flavors");
        m.put("harbour", "harbor");
        m.put("rumour", "rumor");
        m.put("vapour", "vapor");
        m.put("vigour", "vigor");
        m.put("centre", "center");
        m.put("centres", "centers");
        m.put("metre", "meter");
        m.put("metres", "meters");
        m.put("kilometre", "kilometer");
        m.put("kilometres", "kilometers");
        m.put("centimetre", "centimeter");
        m.put("centimetres", "centimeters");
        m.put("litre", "liter");
        m.put("litres", "liters");
        m.put("theatre", "theater");
        m.put("theatres", "theaters");
        m.put("fibre", "fiber");
        m.put("fibres", "fibers");
        m.put("spectre", "specter");
        m.put("labelled", "labeled");
        m.put("labelling", "labeling");
        m.put("travelling", "traveling");
        m.put("travelled", "traveled");
        m.put("traveller", "traveler");
        m.put("travellers", "travelers");
        m.put("cancelled", "canceled");
        m.put("cancelling", "canceling");
        m.put("modelling", "modeling");
        m.put("modelled", "modeled");
        m.put("counselled", "counseled");
        m.put("programme", "program");
        m.put("programmes", "programs");
        m.put("catalogue", "catalog");
        m.put("dialog", "dialogue");
        m.put("defence", "defense");
        m.put("offence", "offense");
        m.put("licence", "license");
        m.put("practise", "practice");
        m.put("grey", "gray");
        m.put("fulfil", "fulfill");
        m.put("enrolment", "enrollment");
        m.put("skilful", "skillful");
        m.put("wilful", "willful");
        m.put("jewellery", "jewelry");
        m.put("tyre", "tire");
        m.put("tyres", "tires");
        m.put("kerb", "curb");
        m.put("plough", "plow");
        m.put("cheque", "check");
        m.put("pyjamas", "pajamas");
        m.put("aluminium", "aluminum");
        m.put("speciality", "specialty");
        m.put("marvellous", "marvelous");
        m.put("ageing", "aging");
        m.put("judgement", "judgment");
        m.put("acknowledgement", "acknowledgment");
        m.put("analyse", "analyze");
        m.put("analysed", "analyzed");
        m.put("analysing", "analyzing");
        m.put("organisation", "organization");
        m.put("organisations", "organizations");
        m.put("organise", "organize");
        m.put("organised", "organized");
        return Map.copyOf(m);
    }
}
