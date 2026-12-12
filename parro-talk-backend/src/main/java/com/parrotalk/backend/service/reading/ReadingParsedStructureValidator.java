package com.parrotalk.backend.service.reading;

import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingQuestionType;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingDiagramAssetDto;
import com.parrotalk.backend.dto.reading.ReadingOptionDto;
import com.parrotalk.backend.dto.reading.ReadingParagraphDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.dto.reading.ReadingTableDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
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
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Normalizes and validates parsed reading test payloads, canonicalizes inline blank markers {{n}},
 * infers missing metadata, and deterministically parses well-formed IELTS answer key lists.
 *
 * @author MinhTuMTN
 */
@Component
public class ReadingParsedStructureValidator {

    /** Regex matching underscore-wrapped blanks such as {@code ___ 1 ___} or {@code ___ (1) ___} */
    private static final Pattern UNDERSCORE_WRAPPED_BLANK =
            Pattern.compile("_{2,}\\s*[(\\[]?\\s*([1-9]\\d{0,2})\\s*[)\\]]?\\s*_{2,}");

    /** Regex matching parenthetical numbered blanks such as {@code (1) ____} or {@code (1) …} */
    private static final Pattern PARENTHETICAL_BLANK =
            Pattern.compile("\\(\\s*([1-9]\\d{0,2})\\s*\\)\\s*(?:[._-]{2,}|\\u2026+)");

    /** Regex matching bracketed blanks such as {@code [1]} or {@code [1] ...} without consuming trailing whitespace */
    private static final Pattern BRACKET_BLANK =
            Pattern.compile("\\[\\s*([1-9]\\d{0,2})\\s*](?:\\s*(?:[._]{2,}|\\u2026+))?");

    /** Regex matching number-followed-by-dots blanks such as {@code 1. ......} or {@code 1. …} */
    private static final Pattern NUMBER_DOT_BLANK =
            Pattern.compile("(?<![\\d.,])([1-5]\\d|60|[1-9])[.)]?\\s*(?:[._]{3,}|\\u2026+)");

    /** Regex matching canonical {@code {{n}}} blank markers */
    private static final Pattern EXISTING_CANONICAL_BLANK =
            Pattern.compile("\\{\\{\\s*([1-9]\\d{0,2})\\s*}}");

    /** Regex matching ranged answer key lines such as {@code 14-15. B, E} or {@code 14/15   B and E} */
    private static final Pattern ANSWER_RANGE_LINE = Pattern.compile(
            "^\\s*(?:Q\\.?\\s*)?([1-9]\\d{0,2})\\s*(?:[-\\u2013\\u2014&,/]|and|to)\\s*([1-9]\\d{0,2})(?:\\s*[.):\\-\\u2013\\u2014]\\s*|\\t+|\\s{2,})(.+?)\\s*$",
            Pattern.CASE_INSENSITIVE);

    /** Regex matching single answer key lines such as {@code 1. TRUE}, {@code 1 – TRUE}, or {@code 1\tTRUE} */
    private static final Pattern ANSWER_SINGLE_LINE = Pattern.compile(
            "^\\s*(?:Q\\.?\\s*)?([1-9]\\d{0,2})(?:\\s*[.):\\-\\u2013\\u2014]\\s*|\\t+|\\s{2,})(.+?)\\s*$",
            Pattern.CASE_INSENSITIVE);

    /**
     * Normalized and validated reading test structure ready for persistence.
     *
     * @author MinhTuMTN
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NormalizedReadingTest {
        /** Normalized test title */
        private String title;

        /** IELTS Reading module type */
        private ReadingTestType testType;

        /** Normalized passages sorted by passage number */
        private List<ReadingPassageDto> passages;

        /** Normalized question groups sorted by starting question */
        private List<ReadingQuestionGroupDto> questionGroups;

        /** Normalized answer key specifications */
        private List<ReadingAnswerSpecDto> answerKey;

        /** Inferred answer key provenance */
        private ReadingAnswerSource answerSource;

        /** Total number of questions across all groups */
        private int totalQuestions;

        /** Recommended completion time in minutes */
        private int recommendedTimeMinutes;

        /** Comma-separated question type tags */
        private String questionTypeTags;
    }

    /**
     * Normalizes raw passages, question groups, answer keys, and extracted diagrams into a consistent reading test.
     *
     * @param fallbackTitle   fallback test title when omitted
     * @param fallbackType    fallback IELTS module type when omitted
     * @param rawPassages     raw passage list
     * @param rawGroups       raw question group list
     * @param rawAnswers      raw answer key list
     * @param extractedImages embedded diagram images extracted from the source document
     * @return normalized reading test container
     */
    public NormalizedReadingTest normalize(
            String fallbackTitle,
            ReadingTestType fallbackType,
            List<ReadingPassageDto> rawPassages,
            List<ReadingQuestionGroupDto> rawGroups,
            List<ReadingAnswerSpecDto> rawAnswers,
            List<ReadingDiagramAssetDto> extractedImages) {

        // Phase 1: Normalize passages and attach extracted diagram images
        List<ReadingPassageDto> passages = normalizePassages(rawPassages);
        if (passages.isEmpty()) {
            throw new IllegalArgumentException("Parsed reading test contains no readable passages.");
        }
        attachDiagramsToPassages(passages, rawGroups, extractedImages);

        // Phase 2: Normalize question groups, inline blanks, and type-specific defaults
        List<ReadingQuestionGroupDto> questionGroups = normalizeQuestionGroups(rawGroups, passages);
        int totalQuestions = questionGroups.stream()
                .mapToInt(questionGroup -> questionGroup.getQuestions().size())
                .sum();
        String questionTypeTags = questionGroups.stream()
                .map(questionGroup -> questionGroup.getQuestionType().name())
                .distinct()
                .collect(Collectors.joining(","));

        // Phase 3: Normalize answer key and determine answer provenance
        List<ReadingAnswerSpecDto> normalizedAnswers = normalizeAnswerKey(rawAnswers);
        ReadingAnswerSource answerSource = resolveAnswerSource(totalQuestions, normalizedAnswers);

        // Phase 4: Compute recommended duration, title, and test type defaults
        int recommendedMinutes = passages.size() >= 3 ? 60 : Math.max(15, passages.size() * 20);
        String finalTitle = StringUtils.isNotBlank(fallbackTitle)
                ? fallbackTitle.trim()
                : passages.get(0).getTitle();

        return NormalizedReadingTest.builder()
                .title(finalTitle)
                .testType(fallbackType != null ? fallbackType : ReadingTestType.ACADEMIC)
                .passages(passages)
                .questionGroups(questionGroups)
                .answerKey(normalizedAnswers)
                .answerSource(answerSource)
                .totalQuestions(totalQuestions)
                .recommendedTimeMinutes(recommendedMinutes)
                .questionTypeTags(questionTypeTags)
                .build();
    }

    /**
     * Converts various inline gap-fill notation styles into canonical {@code {{n}}} markers.
     *
     * @param template raw completion template text
     * @return normalized template string, or {@code null} if blank
     */
    public static String normalizeInlineBlanks(String template) {
        if (StringUtils.isBlank(template)) {
            return StringUtils.trimToNull(template);
        }
        String result = template;
        result = EXISTING_CANONICAL_BLANK.matcher(result).replaceAll("{{$1}}");
        result = UNDERSCORE_WRAPPED_BLANK.matcher(result).replaceAll("{{$1}}");
        result = PARENTHETICAL_BLANK.matcher(result).replaceAll("{{$1}}");
        result = BRACKET_BLANK.matcher(result).replaceAll("{{$1}}");
        result = NUMBER_DOT_BLANK.matcher(result).replaceAll("{{$1}}");
        return result.trim();
    }

    /**
     * Normalizes inline blank markers across all cells of a {@link ReadingTableDto}.
     *
     * @param table raw table DTO
     * @return normalized table DTO, or {@code null} if input is {@code null}
     */
    private static ReadingTableDto normalizeTableBlanks(ReadingTableDto table) {
        if (table == null) {
            return null;
        }
        List<List<String>> newRows = new ArrayList<>();
        if (table.getRows() != null) {
            for (List<String> row : table.getRows()) {
                List<String> newRow = new ArrayList<>();
                if (row != null) {
                    for (String cell : row) {
                        String norm = normalizeInlineBlanks(cell);
                        newRow.add(norm != null ? norm : "");
                    }
                }
                newRows.add(newRow);
            }
        }
        return ReadingTableDto.builder()
                .headers(table.getHeaders() != null ? new ArrayList<>(table.getHeaders()) : new ArrayList<>())
                .rows(newRows)
                .build();
    }

    /**
     * Collects all unique {@code {{n}}} question numbers from a group's template and table cells.
     *
     * @param template normalized content template
     * @param table    normalized table data
     * @return ordered list of distinct question numbers
     */
    private static List<Integer> collectAllInlineBlankNumbers(String template, ReadingTableDto table) {
        Set<Integer> nums = new LinkedHashSet<>();
        if (StringUtils.isNotBlank(template)) {
            extractTemplateBlankNumbers(template, nums);
        }
        if (table != null && table.getRows() != null) {
            for (List<String> row : table.getRows()) {
                if (row == null) continue;
                for (String cell : row) {
                    if (StringUtils.isNotBlank(cell)) {
                        extractTemplateBlankNumbers(cell, nums);
                    }
                }
            }
        }
        return new ArrayList<>(nums);
    }

    /**
     * Extracts positive integer question numbers from {@code {{n}}} markers in a text snippet.
     *
     * @param text source text
     * @param out  accumulator set of question numbers
     */
    private static void extractTemplateBlankNumbers(String text, Set<Integer> out) {
        Matcher m = EXISTING_CANONICAL_BLANK.matcher(text);
        while (m.find()) {
            try {
                int val = Integer.parseInt(m.group(1));
                if (val > 0) {
                    out.add(val);
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    /**
     * Parses a numeric word limit from an IELTS instruction string (e.g., {@code NO MORE THAN TWO WORDS}).
     *
     * @param instruction instruction text
     * @return word limit integer, or {@code null} if not specified
     */
    public static Integer parseWordLimit(String instruction) {
        if (StringUtils.isBlank(instruction)) {
            return null;
        }
        String upper = instruction.toUpperCase(Locale.ROOT);
        if (upper.contains("ONE WORD")) return 1;
        if (upper.contains("TWO WORDS")) return 2;
        if (upper.contains("THREE WORDS")) return 3;
        if (upper.contains("FOUR WORDS")) return 4;
        Matcher digit = Pattern.compile("NO MORE THAN\\s+(\\d+)\\s+WORD").matcher(upper);
        if (digit.find()) {
            return Integer.parseInt(digit.group(1));
        }
        return null;
    }

    /**
     * Deterministically parses standard IELTS answer key formats such as:
     * "1. TRUE", "2) (the) industrial revolution", "14-15. B, E", "27. NOT GIVEN".
     *
     * @param rawAnswerText  raw answer key text
     * @param validQuestions optional whitelist of valid question numbers
     * @return list of parsed answer specifications
     */
    public List<ReadingAnswerSpecDto> tryParseDeterministicAnswerKey(String rawAnswerText, Set<Integer> validQuestions) {
        if (StringUtils.isBlank(rawAnswerText)) {
            return List.of();
        }
        Map<Integer, ReadingAnswerSpecDto> parsed = new LinkedHashMap<>();
        String[] lines = rawAnswerText.replace("\r\n", "\n").split("\n");

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;

            Matcher rangeMatcher = ANSWER_RANGE_LINE.matcher(trimmed);
            if (rangeMatcher.matches()) {
                int start = Integer.parseInt(rangeMatcher.group(1));
                int end = Integer.parseInt(rangeMatcher.group(2));
                String rawVal = rangeMatcher.group(3).trim();
                if (end >= start && end - start <= 5) {
                    String[] tokens = rawVal.split("(?i)(?:\\s+and\\s+|[,;/&\\s]+)");
                    List<String> cleanTokens = new ArrayList<>();
                    for (String t : tokens) {
                        if (StringUtils.isNotBlank(t)) {
                            cleanTokens.add(t.trim());
                        }
                    }
                    int count = end - start + 1;
                    if (cleanTokens.size() == count) {
                        for (int idx = 0; idx < count; idx++) {
                            int q = start + idx;
                            if (validQuestions == null || validQuestions.isEmpty() || validQuestions.contains(q)) {
                                parsed.put(q, buildAnswerSpec(q, cleanTokens.get(idx)));
                            }
                        }
                    }
                }
                continue;
            }

            Matcher singleMatcher = ANSWER_SINGLE_LINE.matcher(trimmed);
            if (singleMatcher.matches()) {
                int q = Integer.parseInt(singleMatcher.group(1));
                String ans = singleMatcher.group(2).trim();
                if ((validQuestions == null || validQuestions.isEmpty() || validQuestions.contains(q))
                        && StringUtils.isNotBlank(ans)) {
                    parsed.put(q, buildAnswerSpec(q, ans));
                }
            }
        }
        return new ArrayList<>(parsed.values());
    }

    /**
     * Builds a {@link ReadingAnswerSpecDto} with expanded acceptable variants for a raw answer.
     *
     * @param questionNumber question number
     * @param rawAnswer      raw answer string
     * @return constructed answer specification
     */
    private ReadingAnswerSpecDto buildAnswerSpec(int questionNumber, String rawAnswer) {
        List<String> variants = ReadingAnswerGrader.expandAcceptableVariants(rawAnswer);
        return ReadingAnswerSpecDto.builder()
                .questionNumber(questionNumber)
                .correctAnswer(rawAnswer.trim())
                .acceptableAnswers(variants)
                .aiGenerated(false)
                .build();
    }

    /**
     * Normalizes raw passages, filtering empty entries and assigning sequential numbers and paragraph IDs.
     *
     * @param rawPassages raw passage list
     * @return sorted list of normalized passages
     */
    private List<ReadingPassageDto> normalizePassages(List<ReadingPassageDto> rawPassages) {
        List<ReadingPassageDto> passages = new ArrayList<>();
        int nextPassageNumber = 1;

        for (ReadingPassageDto rawPassage : safeList(rawPassages)) {
            if (rawPassage == null) {
                continue;
            }
            int passageNumber = rawPassage.getPassageNumber() > 0
                    ? rawPassage.getPassageNumber()
                    : nextPassageNumber;
            nextPassageNumber = Math.max(nextPassageNumber + 1, passageNumber + 1);

            // Filter blank paragraphs and assign stable IDs for evidence linking
            List<ReadingParagraphDto> normalizedParagraphs = new ArrayList<>();
            int paragraphIndex = 1;
            for (ReadingParagraphDto rawParagraph : safeList(rawPassage.getParagraphs())) {
                if (rawParagraph == null || StringUtils.isBlank(rawParagraph.getText())) {
                    continue;
                }
                String paragraphId = StringUtils.firstNonBlank(
                        rawParagraph.getId(),
                        rawParagraph.getLabel(),
                        "p" + passageNumber + "-" + paragraphIndex).trim();
                normalizedParagraphs.add(ReadingParagraphDto.builder()
                        .id(paragraphId)
                        .label(StringUtils.trimToNull(rawParagraph.getLabel()))
                        .text(rawParagraph.getText().trim())
                        .build());
                paragraphIndex++;
            }
            if (normalizedParagraphs.isEmpty()) {
                continue;
            }

            List<ReadingDiagramAssetDto> diagrams = new ArrayList<>(safeList(rawPassage.getDiagrams()));
            passages.add(ReadingPassageDto.builder()
                    .passageNumber(passageNumber)
                    .title(StringUtils.isNotBlank(rawPassage.getTitle())
                            ? rawPassage.getTitle().trim()
                            : "Reading Passage " + passageNumber)
                    .subtitle(StringUtils.trimToNull(rawPassage.getSubtitle()))
                    .paragraphs(normalizedParagraphs)
                    .diagrams(diagrams)
                    .build());
        }

        passages.sort(Comparator.comparingInt(ReadingPassageDto::getPassageNumber));
        return passages;
    }

    /**
     * Attaches extracted document diagrams to the matching diagram-label passage when none are already linked.
     *
     * @param passages        normalized passages
     * @param rawGroups       raw question groups used to locate diagram-label passage numbers
     * @param extractedImages diagram assets extracted from the uploaded file
     */
    private void attachDiagramsToPassages(
            List<ReadingPassageDto> passages,
            List<ReadingQuestionGroupDto> rawGroups,
            List<ReadingDiagramAssetDto> extractedImages) {
        if (extractedImages == null || extractedImages.isEmpty()) {
            return;
        }
        boolean anyDiagramAttached = passages.stream()
                .anyMatch(passage -> !passage.getDiagrams().isEmpty());
        if (anyDiagramAttached) {
            return;
        }

        // Prefer the passage referenced by a DIAGRAM_LABEL_COMPLETION group, falling back to the first passage
        ReadingPassageDto targetPassage = passages.get(0);
        for (ReadingQuestionGroupDto rawGroup : safeList(rawGroups)) {
            if (rawGroup != null && rawGroup.getQuestionType() == ReadingQuestionType.DIAGRAM_LABEL_COMPLETION) {
                targetPassage = passages.stream()
                        .filter(passage -> passage.getPassageNumber() == rawGroup.getPassageNumber())
                        .findFirst()
                        .orElse(passages.get(0));
                break;
            }
        }
        targetPassage.getDiagrams().addAll(extractedImages);
    }

    /**
     * Normalizes question groups, inline blanks, and question-type-specific defaults.
     *
     * @param rawGroups raw question groups
     * @param passages  normalized passages
     * @return sorted list of normalized question groups
     */
    private List<ReadingQuestionGroupDto> normalizeQuestionGroups(
            List<ReadingQuestionGroupDto> rawGroups,
            List<ReadingPassageDto> passages) {

        Map<Integer, ReadingPassageDto> passageByNumber = new HashMap<>();
        for (ReadingPassageDto passage : passages) {
            passageByNumber.put(passage.getPassageNumber(), passage);
        }

        List<ReadingQuestionGroupDto> questionGroups = new ArrayList<>();
        int nextFallbackQuestionNumber = 1;
        List<ReadingQuestionGroupDto> safeGroups = safeList(rawGroups);

        for (int groupIndex = 0; groupIndex < safeGroups.size(); groupIndex++) {
            ReadingQuestionGroupDto rawGroup = safeGroups.get(groupIndex);
            if (rawGroup == null) {
                continue;
            }

            ReadingQuestionType questionType = rawGroup.getQuestionType() != null
                    ? rawGroup.getQuestionType()
                    : ReadingQuestionType.SHORT_ANSWER;

            int passageNumber = passageByNumber.containsKey(rawGroup.getPassageNumber())
                    ? rawGroup.getPassageNumber()
                    : passages.get(0).getPassageNumber();

            String normalizedTemplate = normalizeInlineBlanks(rawGroup.getContentTemplate());
            ReadingTableDto normalizedTable = normalizeTableBlanks(rawGroup.getTableData());
            Integer groupWordLimit = parseWordLimit(rawGroup.getWordLimitInstruction());
            boolean allowNumbers = rawGroup.getWordLimitInstruction() != null
                    && rawGroup.getWordLimitInstruction().toUpperCase(Locale.ROOT).contains("NUMBER");

            List<ReadingQuestionItemDto> normalizedItems = normalizeQuestionItems(
                    rawGroup,
                    normalizedTemplate,
                    normalizedTable,
                    groupWordLimit,
                    allowNumbers,
                    nextFallbackQuestionNumber);
            if (normalizedItems.isEmpty()) {
                continue;
            }

            int startQuestion = normalizedItems.get(0).getQuestionNumber();
            int endQuestion = normalizedItems.get(normalizedItems.size() - 1).getQuestionNumber();
            nextFallbackQuestionNumber = Math.max(nextFallbackQuestionNumber, endQuestion + 1);

            ReadingPassageDto targetPassage = passageByNumber.get(passageNumber);
            List<ReadingOptionDto> sharedOptions = new ArrayList<>(safeList(rawGroup.getSharedOptions()));

            // Populate type-specific defaults for multi-select MCQ and paragraph matching
            applySpecialGroupDefaults(questionType, normalizedItems, sharedOptions, targetPassage);

            // Resolve diagram asset ID for diagram labeling groups
            String diagramAssetId = resolveDiagramAssetId(
                    questionType, StringUtils.trimToNull(rawGroup.getDiagramAssetId()), targetPassage);

            String groupId = StringUtils.isNotBlank(rawGroup.getGroupId())
                    ? rawGroup.getGroupId().trim()
                    : "p" + passageNumber + "-g" + (groupIndex + 1) + "-q" + startQuestion + "-" + endQuestion;

            questionGroups.add(ReadingQuestionGroupDto.builder()
                    .groupId(groupId)
                    .passageNumber(passageNumber)
                    .questionType(questionType)
                    .startQuestion(startQuestion)
                    .endQuestion(endQuestion)
                    .instruction(StringUtils.defaultString(rawGroup.getInstruction()).trim())
                    .wordLimitInstruction(StringUtils.trimToNull(rawGroup.getWordLimitInstruction()))
                    .sharedOptions(sharedOptions)
                    .contentTemplate(normalizedTemplate)
                    .tableData(normalizedTable)
                    .diagramAssetId(diagramAssetId)
                    .questions(normalizedItems)
                    .build());
        }

        questionGroups.sort(Comparator.comparingInt(ReadingQuestionGroupDto::getStartQuestion));
        return questionGroups;
    }

    /**
     * Normalizes question items within a group and backfills missing items referenced by {@code {{n}}} markers.
     *
     * @param rawGroup                   raw question group
     * @param normalizedTemplate         normalized inline blank template
     * @param normalizedTable            normalized table data
     * @param groupWordLimit             group-level word limit
     * @param allowNumbers               whether numbers are allowed in answers
     * @param nextFallbackQuestionNumber starting fallback number for unnumbered items
     * @return sorted list of normalized question items
     */
    private List<ReadingQuestionItemDto> normalizeQuestionItems(
            ReadingQuestionGroupDto rawGroup,
            String normalizedTemplate,
            ReadingTableDto normalizedTable,
            Integer groupWordLimit,
            boolean allowNumbers,
            int nextFallbackQuestionNumber) {

        List<ReadingQuestionItemDto> normalizedItems = new ArrayList<>();
        int fallbackQuestionNumber = nextFallbackQuestionNumber;

        for (ReadingQuestionItemDto rawItem : safeList(rawGroup.getQuestions())) {
            if (rawItem == null) {
                continue;
            }
            int questionNumber = rawItem.getQuestionNumber() > 0
                    ? rawItem.getQuestionNumber()
                    : fallbackQuestionNumber;
            fallbackQuestionNumber = Math.max(fallbackQuestionNumber + 1, questionNumber + 1);

            Integer wordLimit = rawItem.getWordLimit() != null ? rawItem.getWordLimit() : groupWordLimit;
            normalizedItems.add(ReadingQuestionItemDto.builder()
                    .questionNumber(questionNumber)
                    .prompt(StringUtils.defaultString(rawItem.getPrompt()).trim())
                    .options(new ArrayList<>(safeList(rawItem.getOptions())))
                    .maxSelections(rawItem.getMaxSelections())
                    .linkedQuestionNumbers(new ArrayList<>(safeList(rawItem.getLinkedQuestionNumbers())))
                    .placeholderLabel(StringUtils.trimToNull(rawItem.getPlaceholderLabel()))
                    .wordLimit(wordLimit)
                    .numberAllowed(rawItem.getNumberAllowed() != null ? rawItem.getNumberAllowed() : allowNumbers)
                    .build());
        }

        // Collect {{n}} markers from both contentTemplate and tableData and backfill any missing items
        Set<Integer> existingItemNumbers = new HashSet<>();
        for (ReadingQuestionItemDto item : normalizedItems) {
            existingItemNumbers.add(item.getQuestionNumber());
        }
        for (int markerQuestionNumber : collectAllInlineBlankNumbers(normalizedTemplate, normalizedTable)) {
            if (!existingItemNumbers.contains(markerQuestionNumber)) {
                existingItemNumbers.add(markerQuestionNumber);
                normalizedItems.add(ReadingQuestionItemDto.builder()
                        .questionNumber(markerQuestionNumber)
                        .prompt("Blank " + markerQuestionNumber)
                        .wordLimit(groupWordLimit)
                        .numberAllowed(allowNumbers)
                        .build());
            }
        }

        normalizedItems.sort(Comparator.comparingInt(ReadingQuestionItemDto::getQuestionNumber));
        return normalizedItems;
    }

    /**
     * Applies type-specific defaults for multi-select MCQ and paragraph matching groups.
     *
     * @param questionType    resolved question type
     * @param normalizedItems normalized question items in the group
     * @param sharedOptions   mutable shared options list
     * @param targetPassage   associated passage, or {@code null}
     */
    private void applySpecialGroupDefaults(
            ReadingQuestionType questionType,
            List<ReadingQuestionItemDto> normalizedItems,
            List<ReadingOptionDto> sharedOptions,
            ReadingPassageDto targetPassage) {

        // Ensure MCQ_MULTIPLE items in a shared cluster carry linkedQuestionNumbers
        if (questionType == ReadingQuestionType.MULTIPLE_CHOICE_MULTIPLE && normalizedItems.size() > 1) {
            boolean hasLinkedCluster = normalizedItems.stream()
                    .anyMatch(questionItem -> questionItem.getLinkedQuestionNumbers() != null
                            && questionItem.getLinkedQuestionNumbers().size() > 1);
            if (!hasLinkedCluster) {
                List<Integer> allQuestionNumbers = normalizedItems.stream()
                        .map(ReadingQuestionItemDto::getQuestionNumber)
                        .toList();
                for (ReadingQuestionItemDto questionItem : normalizedItems) {
                    questionItem.setLinkedQuestionNumbers(new ArrayList<>(allQuestionNumbers));
                    if (questionItem.getMaxSelections() == null) {
                        questionItem.setMaxSelections(allQuestionNumbers.size());
                    }
                }
            }
        }

        // Auto-populate paragraph letters (A, B, C...) for MATCHING_INFORMATION when sharedOptions is empty
        if (questionType == ReadingQuestionType.MATCHING_INFORMATION && sharedOptions.isEmpty() && targetPassage != null) {
            for (ReadingParagraphDto paragraph : targetPassage.getParagraphs()) {
                String optionKey = StringUtils.isNotBlank(paragraph.getLabel())
                        ? paragraph.getLabel()
                        : paragraph.getId();
                sharedOptions.add(ReadingOptionDto.builder()
                        .key(optionKey)
                        .text("Paragraph " + optionKey)
                        .build());
            }
        }
    }

    /**
     * Resolves the diagram asset ID for a diagram labeling group, falling back to the passage's first diagram.
     *
     * @param questionType   resolved question type
     * @param diagramAssetId existing diagram asset ID, or {@code null}
     * @param targetPassage  associated passage, or {@code null}
     * @return resolved diagram asset ID, or {@code null}
     */
    private String resolveDiagramAssetId(
            ReadingQuestionType questionType,
            String diagramAssetId,
            ReadingPassageDto targetPassage) {
        if (questionType == ReadingQuestionType.DIAGRAM_LABEL_COMPLETION
                && diagramAssetId == null
                && targetPassage != null
                && !targetPassage.getDiagrams().isEmpty()) {
            return targetPassage.getDiagrams().get(0).getId();
        }
        return diagramAssetId;
    }

    /**
     * Normalizes raw answer specifications, deduplicating by question number and expanding acceptable variants.
     *
     * @param rawAnswers raw answer key list
     * @return sorted list of normalized answer specifications
     */
    private List<ReadingAnswerSpecDto> normalizeAnswerKey(List<ReadingAnswerSpecDto> rawAnswers) {
        Map<Integer, ReadingAnswerSpecDto> answerByQuestionNumber = new LinkedHashMap<>();
        for (ReadingAnswerSpecDto answerSpec : safeList(rawAnswers)) {
            if (answerSpec == null
                    || answerSpec.getQuestionNumber() <= 0
                    || StringUtils.isBlank(answerSpec.getCorrectAnswer())) {
                continue;
            }
            String trimmedAnswer = answerSpec.getCorrectAnswer().trim();
            List<String> acceptableAnswers = (answerSpec.getAcceptableAnswers() != null
                    && !answerSpec.getAcceptableAnswers().isEmpty())
                    ? answerSpec.getAcceptableAnswers()
                    : ReadingAnswerGrader.expandAcceptableVariants(trimmedAnswer);

            answerByQuestionNumber.put(answerSpec.getQuestionNumber(), ReadingAnswerSpecDto.builder()
                    .questionNumber(answerSpec.getQuestionNumber())
                    .correctAnswer(trimmedAnswer)
                    .acceptableAnswers(acceptableAnswers)
                    .evidenceQuote(StringUtils.trimToNull(answerSpec.getEvidenceQuote()))
                    .evidenceParagraphId(StringUtils.trimToNull(answerSpec.getEvidenceParagraphId()))
                    .explanationVn(StringUtils.trimToNull(answerSpec.getExplanationVn()))
                    .aiGenerated(answerSpec.isAiGenerated())
                    .build());
        }

        List<ReadingAnswerSpecDto> normalizedAnswers = new ArrayList<>(answerByQuestionNumber.values());
        normalizedAnswers.sort(Comparator.comparingInt(ReadingAnswerSpecDto::getQuestionNumber));
        return normalizedAnswers;
    }

    /**
     * Determines whether the normalized test has enough extracted answers to mark {@link ReadingAnswerSource#EXTRACTED}.
     *
     * @param totalQuestions    total question count across all groups
     * @param normalizedAnswers normalized answer key list (already filtered for non-blank answers)
     * @return resolved answer source
     */
    private ReadingAnswerSource resolveAnswerSource(
            int totalQuestions,
            List<ReadingAnswerSpecDto> normalizedAnswers) {
        return (totalQuestions > 0 && normalizedAnswers.size() >= Math.max(1, totalQuestions / 2))
                ? ReadingAnswerSource.EXTRACTED
                : ReadingAnswerSource.MISSING;
    }

    /**
     * Returns the given list when non-null, or an empty immutable list otherwise.
     *
     * @param items nullable list
     * @param <T>   element type
     * @return non-null list
     */
    private static <T> List<T> safeList(List<T> items) {
        return Objects.requireNonNullElse(items, List.of());
    }
}
