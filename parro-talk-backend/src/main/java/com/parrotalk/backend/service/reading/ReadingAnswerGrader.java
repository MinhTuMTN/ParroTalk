package com.parrotalk.backend.service.reading;

import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingGradingResultDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionResultDto;
import com.parrotalk.backend.dto.reading.ReadingTypeBreakdownDto;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IELTS-authentic grading engine supporting:
 * - Case-insensitive matching
 * - Parenthetical optional words e.g. "(the) industrial revolution"
 * - Slash alternatives e.g. "19 / nineteen" or "colour/color"
 * - UK <-> US spelling equivalence
 * - TRUE/FALSE/NOT GIVEN & YES/NO/NOT GIVEN shorthands
 * - Word-limit validation on completion & short-answer questions
 * - Order-independent multi-select grading across linked question numbers
 */
@Component
public class ReadingAnswerGrader {

    private static final Pattern PARENTHETICAL_PATTERN = Pattern.compile("\\(([^()]{1,40})\\)");
    private static final Pattern PREFIXED_OPTION_KEY = Pattern.compile(
            "^([A-Z]|I{1,3}|IV|VI{0,3}|IX|X{1,2})(?:[.):\\-]\\s+|\\s+).+$");
    private static final int MAX_EXPANSION_VARIANTS = 16;

    private static final Map<String, String> UK_TO_US = buildUkToUsSpellingMap();

    public ReadingGradingResultDto grade(
            List<ReadingQuestionGroupDto> groups,
            List<ReadingAnswerSpecDto> answerKey,
            Map<String, String> userAnswers,
            ReadingTestType testType) {

        Map<Integer, ReadingAnswerSpecDto> answerByNumber = new HashMap<>();
        if (answerKey != null) {
            for (ReadingAnswerSpecDto spec : answerKey) {
                if (spec != null) {
                    answerByNumber.put(spec.getQuestionNumber(), spec);
                }
            }
        }

        Map<String, String> safeAnswers = userAnswers != null ? userAnswers : Map.of();
        List<ReadingQuestionResultDto> results = new ArrayList<>();
        Map<ReadingQuestionType, int[]> typeCounts = new LinkedHashMap<>();

        if (groups != null) {
            for (ReadingQuestionGroupDto group : groups) {
                if (group == null || group.getQuestions() == null) {
                    continue;
                }
                ReadingQuestionType qType = group.getQuestionType();
                if (qType == ReadingQuestionType.MULTIPLE_CHOICE_MULTIPLE) {
                    gradeMcqMultipleGroup(group, answerByNumber, safeAnswers, results, typeCounts);
                } else {
                    for (ReadingQuestionItemDto item : group.getQuestions()) {
                        gradeSingleQuestion(qType, item, answerByNumber.get(item.getQuestionNumber()), safeAnswers, results, typeCounts);
                    }
                }
            }
        }

        results.sort(Comparator.comparingInt(ReadingQuestionResultDto::getQuestionNumber));

        int totalQuestions = results.size();
        int correctCount = (int) results.stream().filter(ReadingQuestionResultDto::isCorrect).count();
        double accuracyPercent = totalQuestions == 0
                ? 0.0
                : Math.round((correctCount * 1000.0) / totalQuestions) / 10.0;

        ReadingBandCalculator.BandCalculation bandCalc =
                ReadingBandCalculator.calculate(correctCount, totalQuestions, testType);

        List<ReadingTypeBreakdownDto> breakdown = new ArrayList<>();
        for (Map.Entry<ReadingQuestionType, int[]> entry : typeCounts.entrySet()) {
            int correct = entry.getValue()[0];
            int total = entry.getValue()[1];
            double acc = total == 0 ? 0.0 : Math.round((correct * 1000.0) / total) / 10.0;
            breakdown.add(ReadingTypeBreakdownDto.builder()
                    .questionType(entry.getKey())
                    .correctCount(correct)
                    .totalCount(total)
                    .accuracyPercent(acc)
                    .build());
        }

        return ReadingGradingResultDto.builder()
                .correctCount(correctCount)
                .totalQuestions(totalQuestions)
                .accuracyPercent(accuracyPercent)
                .estimatedBand(bandCalc.getBand())
                .scaledBandNote(bandCalc.getScaledNote())
                .questionResults(results)
                .typeBreakdown(breakdown)
                .build();
    }

    private void gradeSingleQuestion(
            ReadingQuestionType qType,
            ReadingQuestionItemDto item,
            ReadingAnswerSpecDto spec,
            Map<String, String> safeAnswers,
            List<ReadingQuestionResultDto> results,
            Map<ReadingQuestionType, int[]> typeCounts) {
        int qNum = item.getQuestionNumber();
        String userRaw = safeAnswers.get(String.valueOf(qNum));
        boolean skipped = StringUtils.isBlank(userRaw);

        String correctRaw = spec != null ? spec.getCorrectAnswer() : null;
        List<String> acceptable = spec != null && spec.getAcceptableAnswers() != null
                ? spec.getAcceptableAnswers()
                : List.of();

        boolean correct = isAnswerCorrect(qType, item, userRaw, correctRaw, acceptable);

        results.add(ReadingQuestionResultDto.builder()
                .questionNumber(qNum)
                .questionType(qType)
                .userAnswer(StringUtils.trimToEmpty(userRaw))
                .correctAnswer(correctRaw)
                .acceptableAnswers(acceptable)
                .correct(correct)
                .skipped(skipped)
                .evidenceQuote(spec != null ? spec.getEvidenceQuote() : null)
                .evidenceParagraphId(spec != null ? spec.getEvidenceParagraphId() : null)
                .explanationVn(spec != null ? spec.getExplanationVn() : null)
                .aiGenerated(spec != null && spec.isAiGenerated())
                .build());

        int[] counts = typeCounts.computeIfAbsent(qType, k -> new int[2]);
        counts[1]++;
        if (correct) {
            counts[0]++;
        }
    }

    private void gradeMcqMultipleGroup(
            ReadingQuestionGroupDto group,
            Map<Integer, ReadingAnswerSpecDto> answerByNumber,
            Map<String, String> safeAnswers,
            List<ReadingQuestionResultDto> results,
            Map<ReadingQuestionType, int[]> typeCounts) {

        List<ReadingQuestionItemDto> items = group.getQuestions();
        // Partition items into linked clusters (e.g. [21,22] together, or all questions in group)
        List<List<ReadingQuestionItemDto>> clusters = partitionMcqMultipleClusters(items);

        for (List<ReadingQuestionItemDto> cluster : clusters) {
            // Expected letter pool for this cluster
            Set<String> expectedLetters = new LinkedHashSet<>();
            for (ReadingQuestionItemDto item : cluster) {
                ReadingAnswerSpecDto spec = answerByNumber.get(item.getQuestionNumber());
                if (spec != null) {
                    expectedLetters.addAll(extractChoiceLetters(spec.getCorrectAnswer()));
                    if (spec.getAcceptableAnswers() != null) {
                        for (String acc : spec.getAcceptableAnswers()) {
                            expectedLetters.addAll(extractChoiceLetters(acc));
                        }
                    }
                }
            }

            // Collect unique user selections across the cluster (capped at cluster.size())
            LinkedHashSet<String> userLetters = new LinkedHashSet<>();
            for (ReadingQuestionItemDto item : cluster) {
                String raw = safeAnswers.get(String.valueOf(item.getQuestionNumber()));
                for (String letter : extractChoiceLetters(raw)) {
                    if (userLetters.size() < cluster.size()) {
                        userLetters.add(letter);
                    }
                }
            }

            Set<String> remainingExpected = new LinkedHashSet<>(expectedLetters);
            List<String> orderedUserList = new ArrayList<>(userLetters);

            for (int i = 0; i < cluster.size(); i++) {
                ReadingQuestionItemDto item = cluster.get(i);
                int qNum = item.getQuestionNumber();
                ReadingAnswerSpecDto spec = answerByNumber.get(qNum);

                String rawSlot = safeAnswers.get(String.valueOf(qNum));
                String assignedUserLetter = i < orderedUserList.size() ? orderedUserList.get(i) : "";
                boolean skipped = assignedUserLetter.isEmpty() && StringUtils.isBlank(rawSlot);

                boolean isCorrect = false;
                if (StringUtils.isNotBlank(assignedUserLetter)) {
                    String upper = assignedUserLetter.toUpperCase(Locale.ROOT);
                    if (remainingExpected.contains(upper)) {
                        isCorrect = true;
                        remainingExpected.remove(upper);
                    }
                }

                String displayCorrect = spec != null && StringUtils.isNotBlank(spec.getCorrectAnswer())
                        ? spec.getCorrectAnswer()
                        : String.join(", ", expectedLetters);

                results.add(ReadingQuestionResultDto.builder()
                        .questionNumber(qNum)
                        .questionType(ReadingQuestionType.MULTIPLE_CHOICE_MULTIPLE)
                        .userAnswer(assignedUserLetter)
                        .correctAnswer(displayCorrect)
                        .acceptableAnswers(spec != null && spec.getAcceptableAnswers() != null
                                ? spec.getAcceptableAnswers()
                                : new ArrayList<>(expectedLetters))
                        .correct(isCorrect)
                        .skipped(skipped)
                        .evidenceQuote(spec != null ? spec.getEvidenceQuote() : null)
                        .evidenceParagraphId(spec != null ? spec.getEvidenceParagraphId() : null)
                        .explanationVn(spec != null ? spec.getExplanationVn() : null)
                        .aiGenerated(spec != null && spec.isAiGenerated())
                        .build());

                int[] counts = typeCounts.computeIfAbsent(ReadingQuestionType.MULTIPLE_CHOICE_MULTIPLE, k -> new int[2]);
                counts[1]++;
                if (isCorrect) {
                    counts[0]++;
                }
            }
        }
    }

    private List<List<ReadingQuestionItemDto>> partitionMcqMultipleClusters(List<ReadingQuestionItemDto> items) {
        List<List<ReadingQuestionItemDto>> clusters = new ArrayList<>();
        Set<Integer> visited = new HashSet<>();
        Map<Integer, ReadingQuestionItemDto> byNum = new HashMap<>();
        for (ReadingQuestionItemDto item : items) {
            byNum.put(item.getQuestionNumber(), item);
        }

        for (ReadingQuestionItemDto item : items) {
            if (visited.contains(item.getQuestionNumber())) {
                continue;
            }
            if (item.getLinkedQuestionNumbers() != null && item.getLinkedQuestionNumbers().size() > 1) {
                List<ReadingQuestionItemDto> cluster = new ArrayList<>();
                for (Integer num : item.getLinkedQuestionNumbers()) {
                    ReadingQuestionItemDto target = byNum.get(num);
                    if (target != null && !visited.contains(num)) {
                        cluster.add(target);
                        visited.add(num);
                    }
                }
                if (!cluster.isEmpty()) {
                    clusters.add(cluster);
                    continue;
                }
            }
            visited.add(item.getQuestionNumber());
            clusters.add(List.of(item));
        }
        return clusters;
    }

    public boolean isAnswerCorrect(
            ReadingQuestionType qType,
            ReadingQuestionItemDto item,
            String userRaw,
            String correctRaw,
            List<String> acceptableAnswers) {

        if (StringUtils.isBlank(userRaw)) {
            return false;
        }
        List<String> candidates = new ArrayList<>();
        if (StringUtils.isNotBlank(correctRaw)) {
            candidates.add(correctRaw);
        }
        if (acceptableAnswers != null) {
            for (String acc : acceptableAnswers) {
                if (StringUtils.isNotBlank(acc)) {
                    candidates.add(acc);
                }
            }
        }
        if (candidates.isEmpty()) {
            return false;
        }

        if (qType == ReadingQuestionType.TRUE_FALSE_NOT_GIVEN) {
            String normalizedUser = normalizeTfng(userRaw);
            return candidates.stream().map(ReadingAnswerGrader::normalizeTfng).anyMatch(normalizedUser::equals);
        }
        if (qType == ReadingQuestionType.YES_NO_NOT_GIVEN) {
            String normalizedUser = normalizeYnng(userRaw);
            return candidates.stream().map(ReadingAnswerGrader::normalizeYnng).anyMatch(normalizedUser::equals);
        }
        if (isKeySelectionType(qType)) {
            String userKey = normalizeOptionKey(userRaw);
            return candidates.stream()
                    .flatMap(c -> expandSlashAlternatives(c).stream())
                    .map(ReadingAnswerGrader::normalizeOptionKey)
                    .anyMatch(userKey::equals);
        }

        // Text / completion / short-answer types: enforce word limit if specified
        if (item != null && item.getWordLimit() != null && item.getWordLimit() > 0) {
            int userWords = countWords(userRaw);
            if (userWords > item.getWordLimit()) {
                return false;
            }
        }

        String canonicalUser = canonicalizeFreeText(userRaw);
        if (canonicalUser.isEmpty()) {
            return false;
        }

        for (String candidate : candidates) {
            for (String expanded : expandAcceptableVariants(candidate)) {
                if (canonicalUser.equals(canonicalizeFreeText(expanded))) {
                    return true;
                }
            }
        }
        return false;
    }

    static List<String> expandAcceptableVariants(String raw) {
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        Set<String> results = new LinkedHashSet<>();
        for (String slashPart : expandSlashAlternatives(raw)) {
            expandParentheses(slashPart.trim(), results);
        }
        return new ArrayList<>(results);
    }

    private static List<String> expandSlashAlternatives(String raw) {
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
        return expandTokenSlashes(trimmed);
    }

    private static List<String> expandTokenSlashes(String phrase) {
        String[] words = phrase.split("\\s+");
        List<String> combos = new ArrayList<>();
        combos.add("");
        for (String word : words) {
            String[] alternatives = word.contains("/") ? word.split("/") : new String[]{word};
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

    private static void expandParentheses(String input, Set<String> out) {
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

    static String canonicalizeFreeText(String raw) {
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

        // Strip trailing punctuation like periods, commas, colons, semicolons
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

    private static String canonicalizeSpellingToken(String token) {
        String mapped = UK_TO_US.get(token);
        if (mapped != null) {
            return mapped;
        }
        // Common UK/US suffix patterns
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
        if (token.endsWith("ise") && token.length() > 4 && !isAlwaysIse(token)) {
            return token.substring(0, token.length() - 3) + "ize";
        }
        return token;
    }

    private static boolean isAlwaysIse(String token) {
        return Set.of("advise", "arise", "comprise", "compromise", "despise", "devise",
                "disguise", "enterprise", "exercise", "franchise", "improvise", "merchandise",
                "otherwise", "precise", "promise", "raise", "revise", "rise", "supervise",
                "surprise", "televise", "wise").contains(token);
    }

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

    private static boolean isKeySelectionType(ReadingQuestionType type) {
        return type == ReadingQuestionType.MULTIPLE_CHOICE_SINGLE
                || type == ReadingQuestionType.MATCHING_HEADINGS
                || type == ReadingQuestionType.MATCHING_INFORMATION
                || type == ReadingQuestionType.MATCHING_FEATURES
                || type == ReadingQuestionType.MATCHING_SENTENCE_ENDINGS
                || type == ReadingQuestionType.SUMMARY_COMPLETION_WORD_BANK;
    }

    private static String normalizeTfng(String raw) {
        if (raw == null) return "";
        String norm = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[._-]+", " ").replaceAll("\\s+", " ");
        return switch (norm) {
            case "T", "TRUE" -> "TRUE";
            case "F", "FALSE" -> "FALSE";
            case "NG", "NOT GIVEN", "NOTGIVEN" -> "NOT GIVEN";
            default -> norm;
        };
    }

    private static String normalizeYnng(String raw) {
        if (raw == null) return "";
        String norm = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[._-]+", " ").replaceAll("\\s+", " ");
        return switch (norm) {
            case "Y", "YES" -> "YES";
            case "N", "NO" -> "NO";
            case "NG", "NOT GIVEN", "NOTGIVEN" -> "NOT GIVEN";
            default -> norm;
        };
    }

    private static String normalizeOptionKey(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim().replaceAll("^[(\\[]|[)\\].:]+$", "").trim().toUpperCase(Locale.ROOT);
        Matcher m = PREFIXED_OPTION_KEY.matcher(trimmed);
        if (m.matches()) {
            return m.group(1);
        }
        return trimmed;
    }

    private static List<String> extractChoiceLetters(String raw) {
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
