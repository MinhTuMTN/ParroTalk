package com.parrotalk.backend.service.listening;

import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningGradingResultDto;
import com.parrotalk.backend.dto.listening.ListeningOptionDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionItemDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionResultDto;
import com.parrotalk.backend.dto.listening.ListeningTypeBreakdownDto;
import com.parrotalk.backend.service.ielts.IeltsAnswerGradingUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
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
 * IELTS-authentic Listening grading engine built on {@link IeltsAnswerGradingUtils}, adding:
 * - Separate word-count vs numeric-token enforcement for {@code wordLimit} and {@code numberAllowed}
 * - Hyphenated compounds counting as 1 word (e.g. {@code check-in})
 * - Number word <-> digit equivalence (e.g. {@code 15} <-> {@code fifteen}, {@code 1st} <-> {@code first})
 * - Time equivalence (e.g. {@code 9:30} <-> {@code 9.30} <-> {@code half past nine})
 * - Currency equivalence (e.g. {@code £15} <-> {@code 15 pounds}, {@code $20} <-> {@code 20 dollars})
 * - Date equivalence (e.g. {@code 14 July} <-> {@code July 14} <-> {@code 14th July} <-> {@code 14/07})
 * - Option-key OR option-text acceptance for drag-and-drop Matching / Map / Flow-chart
 * - Order-independent multi-select grading across linked question numbers
 *
 * @author MinhTuMTN
 */
@Component
public class ListeningAnswerGrader {

    private static final Map<String, Integer> WORD_TO_NUM = buildWordToNumberMap();
    private static final Map<String, Integer> MONTH_TO_NUM = buildMonthMap();

    private static final Pattern TIME_PATTERN = Pattern.compile("^(\\d{1,2})[:.](\\d{2})$");
    private static final Pattern TIME_WORDS_PATTERN = Pattern.compile(
            "^(half past|quarter past|quarter to)\\s+([a-z0-9]+)$");
    private static final Pattern CURRENCY_SYMBOL_PREFIX = Pattern.compile(
            "^([£$€])\\s*(\\d+(?:,\\d{3})*(?:\\.\\d{1,2})?)$");
    private static final Pattern CURRENCY_WORD_SUFFIX = Pattern.compile(
            "^(\\d+(?:,\\d{3})*(?:\\.\\d{1,2})?)\\s*(pounds?|gbp|dollars?|usd|euros?|eur)$");
    private static final Pattern DATE_DAY_MONTH = Pattern.compile(
            "^(\\d{1,2})(?:st|nd|rd|th)?\\s+([a-z]+)$");
    private static final Pattern DATE_MONTH_DAY = Pattern.compile(
            "^([a-z]+)\\s+(\\d{1,2})(?:st|nd|rd|th)?$");
    private static final Pattern DATE_NUMERIC = Pattern.compile(
            "^(\\d{1,2})/(\\d{1,2})$");
    private static final Pattern NUMERIC_TOKEN = Pattern.compile(
            "^[£$€]?\\d+(?:[,.:/]\\d+)*(?:st|nd|rd|th|am|pm|%)?$", Pattern.CASE_INSENSITIVE);

    public ListeningGradingResultDto grade(
            List<ListeningQuestionGroupDto> groups,
            List<ListeningAnswerSpecDto> answerKey,
            Map<String, String> userAnswers) {

        Map<Integer, ListeningAnswerSpecDto> answerByNumber = new HashMap<>();
        if (answerKey != null) {
            for (ListeningAnswerSpecDto spec : answerKey) {
                if (spec != null) {
                    answerByNumber.put(spec.getQuestionNumber(), spec);
                }
            }
        }

        Map<String, String> safeAnswers = userAnswers != null ? userAnswers : Map.of();
        List<ListeningQuestionResultDto> results = new ArrayList<>();
        Map<ListeningQuestionType, int[]> typeCounts = new LinkedHashMap<>();

        if (groups != null) {
            for (ListeningQuestionGroupDto group : groups) {
                if (group == null || group.getQuestions() == null) {
                    continue;
                }
                ListeningQuestionType qType = group.getQuestionType();
                if (qType == ListeningQuestionType.MULTIPLE_CHOICE_MULTIPLE) {
                    gradeMcqMultipleGroup(group, answerByNumber, safeAnswers, results, typeCounts);
                } else {
                    for (ListeningQuestionItemDto item : group.getQuestions()) {
                        gradeSingleQuestion(group, item, answerByNumber.get(item.getQuestionNumber()), safeAnswers, results, typeCounts);
                    }
                }
            }
        }

        results.sort(Comparator.comparingInt(ListeningQuestionResultDto::getQuestionNumber));

        int totalQuestions = results.size();
        int correctCount = (int) results.stream().filter(ListeningQuestionResultDto::isCorrect).count();
        double accuracyPercent = totalQuestions == 0
                ? 0.0
                : Math.round((correctCount * 1000.0) / totalQuestions) / 10.0;

        ListeningBandCalculator.BandCalculation bandCalc =
                ListeningBandCalculator.calculate(correctCount, totalQuestions);

        List<ListeningTypeBreakdownDto> breakdown = new ArrayList<>();
        for (Map.Entry<ListeningQuestionType, int[]> entry : typeCounts.entrySet()) {
            int correct = entry.getValue()[0];
            int total = entry.getValue()[1];
            double acc = total == 0 ? 0.0 : Math.round((correct * 1000.0) / total) / 10.0;
            breakdown.add(ListeningTypeBreakdownDto.builder()
                    .questionType(entry.getKey())
                    .correctCount(correct)
                    .totalCount(total)
                    .accuracyPercent(acc)
                    .build());
        }

        return ListeningGradingResultDto.builder()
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
            ListeningQuestionGroupDto group,
            ListeningQuestionItemDto item,
            ListeningAnswerSpecDto spec,
            Map<String, String> safeAnswers,
            List<ListeningQuestionResultDto> results,
            Map<ListeningQuestionType, int[]> typeCounts) {

        ListeningQuestionType qType = group.getQuestionType();
        int qNum = item.getQuestionNumber();
        String userRaw = safeAnswers.get(String.valueOf(qNum));
        boolean skipped = StringUtils.isBlank(userRaw);

        String correctRaw = spec != null ? spec.getCorrectAnswer() : null;
        List<String> acceptable = spec != null && spec.getAcceptableAnswers() != null
                ? spec.getAcceptableAnswers()
                : List.of();

        List<ListeningOptionDto> effectiveOptions = !group.getSharedOptions().isEmpty()
                ? group.getSharedOptions()
                : item.getOptions();

        boolean correct = isAnswerCorrect(qType, item, effectiveOptions, userRaw, correctRaw, acceptable);

        results.add(ListeningQuestionResultDto.builder()
                .questionNumber(qNum)
                .questionType(qType)
                .userAnswer(StringUtils.trimToEmpty(userRaw))
                .correctAnswer(correctRaw)
                .acceptableAnswers(acceptable)
                .correct(correct)
                .skipped(skipped)
                .evidenceQuote(spec != null ? spec.getEvidenceQuote() : null)
                .evidenceSegmentId(spec != null ? spec.getEvidenceSegmentId() : null)
                .evidenceTimestampSec(spec != null ? spec.getEvidenceTimestampSec() : null)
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
            ListeningQuestionGroupDto group,
            Map<Integer, ListeningAnswerSpecDto> answerByNumber,
            Map<String, String> safeAnswers,
            List<ListeningQuestionResultDto> results,
            Map<ListeningQuestionType, int[]> typeCounts) {

        List<ListeningQuestionItemDto> items = group.getQuestions();
        List<List<ListeningQuestionItemDto>> clusters = partitionMcqMultipleClusters(items);

        for (List<ListeningQuestionItemDto> cluster : clusters) {
            Set<String> expectedLetters = new LinkedHashSet<>();
            for (ListeningQuestionItemDto item : cluster) {
                ListeningAnswerSpecDto spec = answerByNumber.get(item.getQuestionNumber());
                if (spec != null) {
                    expectedLetters.addAll(IeltsAnswerGradingUtils.extractChoiceLetters(spec.getCorrectAnswer()));
                    if (spec.getAcceptableAnswers() != null) {
                        for (String acc : spec.getAcceptableAnswers()) {
                            expectedLetters.addAll(IeltsAnswerGradingUtils.extractChoiceLetters(acc));
                        }
                    }
                }
            }

            LinkedHashSet<String> userLetters = new LinkedHashSet<>();
            for (ListeningQuestionItemDto item : cluster) {
                String raw = safeAnswers.get(String.valueOf(item.getQuestionNumber()));
                for (String letter : IeltsAnswerGradingUtils.extractChoiceLetters(raw)) {
                    if (userLetters.size() < cluster.size()) {
                        userLetters.add(letter);
                    }
                }
            }

            Set<String> remainingExpected = new LinkedHashSet<>(expectedLetters);
            List<String> orderedUserList = new ArrayList<>(userLetters);

            for (int i = 0; i < cluster.size(); i++) {
                ListeningQuestionItemDto item = cluster.get(i);
                int qNum = item.getQuestionNumber();
                ListeningAnswerSpecDto spec = answerByNumber.get(qNum);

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

                results.add(ListeningQuestionResultDto.builder()
                        .questionNumber(qNum)
                        .questionType(ListeningQuestionType.MULTIPLE_CHOICE_MULTIPLE)
                        .userAnswer(assignedUserLetter)
                        .correctAnswer(displayCorrect)
                        .acceptableAnswers(spec != null && spec.getAcceptableAnswers() != null
                                ? spec.getAcceptableAnswers()
                                : new ArrayList<>(expectedLetters))
                        .correct(isCorrect)
                        .skipped(skipped)
                        .evidenceQuote(spec != null ? spec.getEvidenceQuote() : null)
                        .evidenceSegmentId(spec != null ? spec.getEvidenceSegmentId() : null)
                        .evidenceTimestampSec(spec != null ? spec.getEvidenceTimestampSec() : null)
                        .explanationVn(spec != null ? spec.getExplanationVn() : null)
                        .aiGenerated(spec != null && spec.isAiGenerated())
                        .build());

                int[] counts = typeCounts.computeIfAbsent(ListeningQuestionType.MULTIPLE_CHOICE_MULTIPLE, k -> new int[2]);
                counts[1]++;
                if (isCorrect) {
                    counts[0]++;
                }
            }
        }
    }

    private List<List<ListeningQuestionItemDto>> partitionMcqMultipleClusters(List<ListeningQuestionItemDto> items) {
        List<List<ListeningQuestionItemDto>> clusters = new ArrayList<>();
        Set<Integer> visited = new HashSet<>();
        Map<Integer, ListeningQuestionItemDto> byNum = new HashMap<>();
        for (ListeningQuestionItemDto item : items) {
            byNum.put(item.getQuestionNumber(), item);
        }

        for (ListeningQuestionItemDto item : items) {
            if (visited.contains(item.getQuestionNumber())) {
                continue;
            }
            if (item.getLinkedQuestionNumbers() != null && item.getLinkedQuestionNumbers().size() > 1) {
                List<ListeningQuestionItemDto> cluster = new ArrayList<>();
                for (Integer num : item.getLinkedQuestionNumbers()) {
                    ListeningQuestionItemDto target = byNum.get(num);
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
            ListeningQuestionType qType,
            ListeningQuestionItemDto item,
            List<ListeningOptionDto> options,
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

        boolean hasOptions = options != null && !options.isEmpty();
        if (isKeySelectionType(qType, hasOptions)) {
            String userKey = resolveToOptionKey(userRaw, options);
            String userTextNorm = IeltsAnswerGradingUtils.canonicalizeFreeText(userRaw);

            for (String candidate : candidates) {
                for (String alt : IeltsAnswerGradingUtils.expandAcceptableVariants(candidate)) {
                    String candKey = resolveToOptionKey(alt, options);
                    if (!userKey.isEmpty() && userKey.equals(candKey)) {
                        return true;
                    }
                    String candTextNorm = IeltsAnswerGradingUtils.canonicalizeFreeText(alt);
                    if (!userTextNorm.isEmpty() && userTextNorm.equals(candTextNorm)) {
                        return true;
                    }
                }
            }
            return false;
        }

        // Enforce Listening wordLimit & numberAllowed rules
        if (!satisfiesWordAndNumberLimit(userRaw, item)) {
            return false;
        }

        String userCanon = canonicalizeListeningText(userRaw);
        if (userCanon.isEmpty()) {
            return false;
        }

        for (String candidate : candidates) {
            for (String expanded : IeltsAnswerGradingUtils.expandAcceptableVariants(candidate)) {
                String candCanon = canonicalizeListeningText(expanded);
                if (userCanon.equals(candCanon)) {
                    return true;
                }
                if (matchesEquivalenceGroup(userRaw, expanded)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks IELTS Listening word-limit rules where hyphenated words count as 1 word
     * and numbers may be excluded or allowed separately depending on {@code numberAllowed}.
     */
    public static boolean satisfiesWordAndNumberLimit(String userRaw, ListeningQuestionItemDto item) {
        if (item == null || item.getWordLimit() == null || item.getWordLimit() < 0) {
            return true;
        }
        String trimmed = userRaw.trim().replaceAll("^[.,;:!?\"']+|[.,;:!?\"']+$", "");
        if (trimmed.isEmpty()) {
            return false;
        }
        String[] tokens = trimmed.split("\\s+");
        int wordCount = 0;
        int numberCount = 0;
        for (String token : tokens) {
            if (token.isEmpty()) continue;
            if (NUMERIC_TOKEN.matcher(token).matches()
                    || WORD_TO_NUM.containsKey(token.toLowerCase(Locale.ROOT))) {
                numberCount++;
            } else {
                wordCount++;
            }
        }

        boolean allowNumber = item.getNumberAllowed() == null || item.getNumberAllowed();
        if (!allowNumber) {
            // e.g. "ONE WORD ONLY": reject numbers and excess words
            return numberCount == 0 && wordCount <= item.getWordLimit();
        }
        // e.g. "ONE WORD AND/OR A NUMBER": up to wordLimit words plus up to 1 number token
        if (numberCount > 1) {
            return false;
        }
        return wordCount <= item.getWordLimit();
    }

    /**
     * Canonicalizes free-text Listening answers including UK/US spelling, number words,
     * currency, time, and dates.
     */
    public static String canonicalizeListeningText(String raw) {
        String base = IeltsAnswerGradingUtils.canonicalizeFreeText(raw);
        if (base.isEmpty()) {
            return "";
        }

        String timeNorm = normalizeTime(base);
        if (timeNorm != null) {
            return timeNorm;
        }
        String currencyNorm = normalizeCurrency(base);
        if (currencyNorm != null) {
            return currencyNorm;
        }
        String dateNorm = normalizeDate(base);
        if (dateNorm != null) {
            return dateNorm;
        }
        String numNorm = normalizeNumberPhrase(base);
        if (numNorm != null) {
            return numNorm;
        }
        return base;
    }

    private static boolean matchesEquivalenceGroup(String userRaw, String candRaw) {
        String u = IeltsAnswerGradingUtils.canonicalizeFreeText(userRaw);
        String c = IeltsAnswerGradingUtils.canonicalizeFreeText(candRaw);

        // Compare individual tokens if they share word-number equivalence (e.g., "15 minutes" vs "fifteen minutes")
        String[] ut = u.split("\\s+");
        String[] ct = c.split("\\s+");
        if (ut.length == ct.length) {
            boolean allEqual = true;
            for (int i = 0; i < ut.length; i++) {
                String un = normalizeNumberPhrase(ut[i]);
                String cn = normalizeNumberPhrase(ct[i]);
                String uEff = un != null ? un : ut[i];
                String cEff = cn != null ? cn : ct[i];
                if (!uEff.equals(cEff)) {
                    allEqual = false;
                    break;
                }
            }
            if (allEqual) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeTime(String base) {
        Matcher m = TIME_PATTERN.matcher(base);
        if (m.matches()) {
            int h = Integer.parseInt(m.group(1));
            int min = Integer.parseInt(m.group(2));
            if (h >= 0 && h <= 23 && min >= 0 && min <= 59) {
                return String.format("TIME:%02d:%02d", h, min);
            }
        }
        Matcher mw = TIME_WORDS_PATTERN.matcher(base);
        if (mw.matches()) {
            String phrase = mw.group(1);
            Integer hour = parseSingleNumber(mw.group(2));
            if (hour != null && hour >= 1 && hour <= 12) {
                return switch (phrase) {
                    case "half past" -> String.format("TIME:%02d:30", hour);
                    case "quarter past" -> String.format("TIME:%02d:15", hour);
                    case "quarter to" -> String.format("TIME:%02d:45", hour == 1 ? 12 : hour - 1);
                    default -> null;
                };
            }
        }
        return null;
    }

    private static String normalizeCurrency(String base) {
        Matcher mp = CURRENCY_SYMBOL_PREFIX.matcher(base);
        if (mp.matches()) {
            String code = switch (mp.group(1)) {
                case "£" -> "GBP";
                case "$" -> "USD";
                case "€" -> "EUR";
                default -> mp.group(1);
            };
            String num = stripTrailingZeroDecimals(mp.group(2).replace(",", ""));
            return "CUR:" + code + ":" + num;
        }
        Matcher ms = CURRENCY_WORD_SUFFIX.matcher(base);
        if (ms.matches()) {
            String word = ms.group(2);
            String code;
            if (word.startsWith("pound") || word.equals("gbp")) {
                code = "GBP";
            } else if (word.startsWith("dollar") || word.equals("usd")) {
                code = "USD";
            } else {
                code = "EUR";
            }
            String num = stripTrailingZeroDecimals(ms.group(1).replace(",", ""));
            return "CUR:" + code + ":" + num;
        }
        return null;
    }

    private static String normalizeDate(String base) {
        Matcher m1 = DATE_DAY_MONTH.matcher(base);
        if (m1.matches()) {
            Integer month = MONTH_TO_NUM.get(m1.group(2));
            int day = Integer.parseInt(m1.group(1));
            if (month != null && day >= 1 && day <= 31) {
                return String.format("DATE:%02d-%02d", month, day);
            }
        }
        Matcher m2 = DATE_MONTH_DAY.matcher(base);
        if (m2.matches()) {
            Integer month = MONTH_TO_NUM.get(m2.group(1));
            int day = Integer.parseInt(m2.group(2));
            if (month != null && day >= 1 && day <= 31) {
                return String.format("DATE:%02d-%02d", month, day);
            }
        }
        Matcher m3 = DATE_NUMERIC.matcher(base);
        if (m3.matches()) {
            int first = Integer.parseInt(m3.group(1));
            int second = Integer.parseInt(m3.group(2));
            // Treat DD/MM (IELTS British standard) when valid
            if (first >= 1 && first <= 31 && second >= 1 && second <= 12) {
                return String.format("DATE:%02d-%02d", second, first);
            }
        }
        return null;
    }

    private static String normalizeNumberPhrase(String base) {
        String cleaned = base.replace(",", "").replace("-", " ").trim();
        // Check pure digit or ordinal digit (e.g. "15", "1st", "21st")
        if (cleaned.matches("^\\d+(?:\\.\\d+)?$")) {
            return "NUM:" + stripTrailingZeroDecimals(cleaned);
        }
        Matcher ordDigit = Pattern.compile("^(\\d+)(?:st|nd|rd|th)$").matcher(cleaned);
        if (ordDigit.matches()) {
            return "ORD:" + Integer.parseInt(ordDigit.group(1));
        }

        // Check word ordinal (single or hyphen-expanded two words)
        Integer parsedOrd = parseOrdinalWords(cleaned);
        if (parsedOrd != null) {
            return "ORD:" + parsedOrd;
        }

        // Check word cardinal number
        Integer parsedCard = parseCardinalWords(cleaned);
        if (parsedCard != null) {
            return "NUM:" + parsedCard;
        }
        return null;
    }

    private static Integer parseSingleNumber(String token) {
        if (token.matches("^\\d+$")) {
            return Integer.parseInt(token);
        }
        return WORD_TO_NUM.get(token);
    }

    private static Integer parseOrdinalWords(String phrase) {
        Map<String, Integer> ordinals = Map.ofEntries(
                Map.entry("first", 1), Map.entry("second", 2), Map.entry("third", 3),
                Map.entry("fourth", 4), Map.entry("fifth", 5), Map.entry("sixth", 6),
                Map.entry("seventh", 7), Map.entry("eighth", 8), Map.entry("ninth", 9),
                Map.entry("tenth", 10), Map.entry("eleventh", 11), Map.entry("twelfth", 12),
                Map.entry("thirteenth", 13), Map.entry("fourteenth", 14), Map.entry("fifteenth", 15),
                Map.entry("sixteenth", 16), Map.entry("seventeenth", 17), Map.entry("eighteenth", 18),
                Map.entry("nineteenth", 19), Map.entry("twentieth", 20), Map.entry("thirtieth", 30)
        );
        if (ordinals.containsKey(phrase)) {
            return ordinals.get(phrase);
        }
        String[] parts = phrase.split("\\s+");
        if (parts.length == 2) {
            Integer tens = WORD_TO_NUM.get(parts[0]);
            Integer ones = ordinals.get(parts[1]);
            if (tens != null && tens >= 20 && tens % 10 == 0 && ones != null && ones < 10) {
                return tens + ones;
            }
        }
        return null;
    }

    private static Integer parseCardinalWords(String phrase) {
        if (WORD_TO_NUM.containsKey(phrase)) {
            return WORD_TO_NUM.get(phrase);
        }
        String[] parts = phrase.split("\\s+");
        if (parts.length < 2 || parts.length > 6) {
            return null;
        }
        int total = 0;
        int current = 0;
        boolean sawNumber = false;
        for (String p : parts) {
            if (p.equals("and")) continue;
            if (p.equals("hundred")) {
                if (current == 0) current = 1;
                current *= 100;
                sawNumber = true;
            } else if (p.equals("thousand")) {
                if (current == 0) current = 1;
                total += current * 1000;
                current = 0;
                sawNumber = true;
            } else if (WORD_TO_NUM.containsKey(p)) {
                current += WORD_TO_NUM.get(p);
                sawNumber = true;
            } else {
                return null;
            }
        }
        return sawNumber ? total + current : null;
    }

    private static String stripTrailingZeroDecimals(String num) {
        if (num.contains(".")) {
            return num.replaceAll("\\.?0+$", "");
        }
        return num;
    }

    private static boolean isKeySelectionType(ListeningQuestionType type, boolean hasOptions) {
        return type == ListeningQuestionType.MULTIPLE_CHOICE_SINGLE
                || type == ListeningQuestionType.MATCHING
                || (type == ListeningQuestionType.MAP_PLAN_DIAGRAM_LABELLING && hasOptions)
                || (type == ListeningQuestionType.FLOW_CHART_COMPLETION && hasOptions);
    }

    private static String resolveToOptionKey(String raw, List<ListeningOptionDto> options) {
        String keyNorm = IeltsAnswerGradingUtils.normalizeOptionKey(raw);
        if (options != null && !options.isEmpty()) {
            String textNorm = IeltsAnswerGradingUtils.canonicalizeFreeText(raw);
            for (ListeningOptionDto opt : options) {
                if (opt.getKey() != null && opt.getKey().trim().equalsIgnoreCase(keyNorm)) {
                    return opt.getKey().trim().toUpperCase(Locale.ROOT);
                }
                if (opt.getText() != null &&
                        IeltsAnswerGradingUtils.canonicalizeFreeText(opt.getText()).equals(textNorm)) {
                    return opt.getKey().trim().toUpperCase(Locale.ROOT);
                }
            }
        }
        return keyNorm;
    }

    private static Map<String, Integer> buildWordToNumberMap() {
        Map<String, Integer> m = new HashMap<>();
        m.put("zero", 0);
        m.put("oh", 0);
        m.put("one", 1);
        m.put("two", 2);
        m.put("three", 3);
        m.put("four", 4);
        m.put("five", 5);
        m.put("six", 6);
        m.put("seven", 7);
        m.put("eight", 8);
        m.put("nine", 9);
        m.put("ten", 10);
        m.put("eleven", 11);
        m.put("twelve", 12);
        m.put("thirteen", 13);
        m.put("fourteen", 14);
        m.put("fifteen", 15);
        m.put("sixteen", 16);
        m.put("seventeen", 17);
        m.put("eighteen", 18);
        m.put("nineteen", 19);
        m.put("twenty", 20);
        m.put("thirty", 30);
        m.put("forty", 40);
        m.put("fifty", 50);
        m.put("sixty", 60);
        m.put("seventy", 70);
        m.put("eighty", 80);
        m.put("ninety", 90);
        return Map.copyOf(m);
    }

    private static Map<String, Integer> buildMonthMap() {
        Map<String, Integer> m = new HashMap<>();
        m.put("jan", 1); m.put("january", 1);
        m.put("feb", 2); m.put("february", 2);
        m.put("mar", 3); m.put("march", 3);
        m.put("apr", 4); m.put("april", 4);
        m.put("may", 5);
        m.put("jun", 6); m.put("june", 6);
        m.put("jul", 7); m.put("july", 7);
        m.put("aug", 8); m.put("august", 8);
        m.put("sep", 9); m.put("sept", 9); m.put("september", 9);
        m.put("oct", 10); m.put("october", 10);
        m.put("nov", 11); m.put("november", 11);
        m.put("dec", 12); m.put("december", 12);
        return Map.copyOf(m);
    }
}
