package com.parrotalk.backend.service.reading;

import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingGradingResultDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionResultDto;
import com.parrotalk.backend.dto.reading.ReadingTypeBreakdownDto;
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

/**
 * IELTS-authentic grading engine supporting:
 * - Case-insensitive matching
 * - Parenthetical optional words e.g. "(the) industrial revolution"
 * - Slash alternatives e.g. "19 / nineteen" or "colour/color"
 * - UK <-> US spelling equivalence
 * - TRUE/FALSE/NOT GIVEN & YES/NO/NOT GIVEN shorthands
 * - Word-limit validation on completion & short-answer questions
 * - Order-independent multi-select grading across linked question numbers
 *
 * @author MinhTuMTN
 */
@Component
public class ReadingAnswerGrader {

    /**
     * Grades all questions in a reading session and computes accuracy, band score, and type breakdown.
     *
     * @param groups      question groups included in the session
     * @param answerKey   authoritative answer key specifications
     * @param userAnswers map of question number string to user answer
     * @param testType    IELTS module type for band score lookup
     * @return aggregated grading result
     */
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

    /**
     * Grades a single non-multi-select question and records its result and type counts.
     *
     * @param qType      question type
     * @param item       question item metadata
     * @param spec       answer key specification, or {@code null} if missing
     * @param safeAnswers map of user answers
     * @param results    accumulator list for per-question results
     * @param typeCounts accumulator map for per-type [correct, total] counts
     */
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

    /**
     * Grades a {@code MULTIPLE_CHOICE_MULTIPLE} group using order-independent cluster matching.
     *
     * @param group          question group
     * @param answerByNumber answer key map keyed by question number
     * @param safeAnswers    map of user answers
     * @param results        accumulator list for per-question results
     * @param typeCounts     accumulator map for per-type [correct, total] counts
     */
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

    /**
     * Partitions multi-select question items into linked clusters (e.g., questions 21-22).
     *
     * @param items question items in the group
     * @return ordered list of question clusters
     */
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

    /**
     * Evaluates whether a single user answer matches the canonical answer or any acceptable variant.
     *
     * @param qType             question type
     * @param item              question item metadata (used for word-limit checks)
     * @param userRaw           raw user answer
     * @param correctRaw        canonical correct answer
     * @param acceptableAnswers additional acceptable answers
     * @return {@code true} if the user answer is accepted
     */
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

    /**
     * Expands slash-separated alternatives and optional parentheticals into concrete answer variants.
     *
     * @param raw raw answer specification string
     * @return list of expanded acceptable strings
     */
    static List<String> expandAcceptableVariants(String raw) {
        return IeltsAnswerGradingUtils.expandAcceptableVariants(raw);
    }

    private static List<String> expandSlashAlternatives(String raw) {
        return IeltsAnswerGradingUtils.expandSlashAlternatives(raw);
    }

    static String canonicalizeFreeText(String raw) {
        return IeltsAnswerGradingUtils.canonicalizeFreeText(raw);
    }

    public static int countWords(String raw) {
        return IeltsAnswerGradingUtils.countWords(raw);
    }

    /**
     * Returns whether a question type is graded by option key (letter or Roman numeral) rather than free text.
     *
     * @param type question type
     * @return {@code true} if graded by normalized option key
     */
    private static boolean isKeySelectionType(ReadingQuestionType type) {
        return type == ReadingQuestionType.MULTIPLE_CHOICE_SINGLE
                || type == ReadingQuestionType.MATCHING_HEADINGS
                || type == ReadingQuestionType.MATCHING_INFORMATION
                || type == ReadingQuestionType.MATCHING_FEATURES
                || type == ReadingQuestionType.MATCHING_SENTENCE_ENDINGS
                || type == ReadingQuestionType.SUMMARY_COMPLETION_WORD_BANK;
    }

    /**
     * Normalizes TRUE/FALSE/NOT GIVEN answers and shorthands (T, F, NG).
     *
     * @param raw raw answer text
     * @return canonical uppercase label
     */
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

    /**
     * Normalizes YES/NO/NOT GIVEN answers and shorthands (Y, N, NG).
     *
     * @param raw raw answer text
     * @return canonical uppercase label
     */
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
        return IeltsAnswerGradingUtils.normalizeOptionKey(raw);
    }

    private static List<String> extractChoiceLetters(String raw) {
        return IeltsAnswerGradingUtils.extractChoiceLetters(raw);
    }
}
