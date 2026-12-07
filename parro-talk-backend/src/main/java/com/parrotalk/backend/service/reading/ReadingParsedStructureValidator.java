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
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normalizes and validates parsed reading test payloads, canonicalizes inline blank markers {{n}},
 * infers missing metadata, and deterministically parses well-formed IELTS answer key lists.
 */
@Component
public class ReadingParsedStructureValidator {

    private static final Pattern PARENTHETICAL_BLANK = Pattern.compile("\\(\\s*(\\d{1,3})\\s*\\)\\s*[._\\u2026-]{2,}");
    private static final Pattern NUMBER_DOT_BLANK = Pattern.compile("(?<!\\d)([1-9]|[1-5]\\d|60)[.)]?\\s*[._\\u2026]{3,}");
    private static final Pattern UNDERSCORE_WRAPPED_BLANK = Pattern.compile("_{2,}\\s*(\\d{1,3})\\s*_{2,}");
    private static final Pattern BRACKET_BLANK = Pattern.compile("\\[\\s*(\\d{1,3})\\s*]\\s*(?:[._\\u2026]{2,})?");
    private static final Pattern EXISTING_CANONICAL_BLANK = Pattern.compile("\\{\\{\\s*(\\d{1,3})\\s*}}");

    private static final Pattern ANSWER_RANGE_LINE = Pattern.compile(
            "^\\s*(?:Q\\.?\\s*)?(\\d{1,3})\\s*(?:-|–|&|and|to)\\s*(\\d{1,3})\\s*[.):\\-]+\\s*(.+?)\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ANSWER_SINGLE_LINE = Pattern.compile(
            "^\\s*(?:Q\\.?\\s*)?(\\d{1,3})\\s*[.):\\-]+\\s*(.+?)\\s*$",
            Pattern.CASE_INSENSITIVE);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NormalizedReadingTest {
        private String title;
        private String description;
        private ReadingTestType testType;
        private List<ReadingPassageDto> passages;
        private List<ReadingQuestionGroupDto> questionGroups;
        private List<ReadingAnswerSpecDto> answerKey;
        private ReadingAnswerSource answerSource;
        private int totalQuestions;
        private int recommendedTimeMinutes;
        private String questionTypeTags;
    }

    public NormalizedReadingTest normalize(
            String fallbackTitle,
            ReadingTestType fallbackType,
            List<ReadingPassageDto> rawPassages,
            List<ReadingQuestionGroupDto> rawGroups,
            List<ReadingAnswerSpecDto> rawAnswers,
            List<ReadingDiagramAssetDto> extractedImages) {

        List<ReadingPassageDto> passages = new ArrayList<>();
        if (rawPassages != null) {
            int seqPassage = 1;
            for (ReadingPassageDto p : rawPassages) {
                if (p == null) continue;
                int pNum = p.getPassageNumber() > 0 ? p.getPassageNumber() : seqPassage;
                seqPassage = Math.max(seqPassage + 1, pNum + 1);

                List<ReadingParagraphDto> normalizedParagraphs = new ArrayList<>();
                if (p.getParagraphs() != null) {
                    int idx = 1;
                    for (ReadingParagraphDto para : p.getParagraphs()) {
                        if (para == null || StringUtils.isBlank(para.getText())) continue;
                        String id = StringUtils.isNotBlank(para.getId())
                                ? para.getId().trim()
                                : (StringUtils.isNotBlank(para.getLabel()) ? para.getLabel().trim() : "p" + pNum + "-" + idx);
                        normalizedParagraphs.add(ReadingParagraphDto.builder()
                                .id(id)
                                .label(StringUtils.trimToNull(para.getLabel()))
                                .text(para.getText().trim())
                                .build());
                        idx++;
                    }
                }
                if (normalizedParagraphs.isEmpty()) continue;

                List<ReadingDiagramAssetDto> diagrams = p.getDiagrams() != null
                        ? new ArrayList<>(p.getDiagrams())
                        : new ArrayList<>();

                passages.add(ReadingPassageDto.builder()
                        .passageNumber(pNum)
                        .title(StringUtils.isNotBlank(p.getTitle()) ? p.getTitle().trim() : "Reading Passage " + pNum)
                        .subtitle(StringUtils.trimToNull(p.getSubtitle()))
                        .paragraphs(normalizedParagraphs)
                        .diagrams(diagrams)
                        .build());
            }
        }
        passages.sort(Comparator.comparingInt(ReadingPassageDto::getPassageNumber));

        if (passages.isEmpty()) {
            throw new IllegalArgumentException("Parsed reading test contains no readable passages.");
        }

        // Attach uploaded document diagrams onto matching passage if needed
        if (extractedImages != null && !extractedImages.isEmpty()) {
            boolean anyDiagramAttached = passages.stream().anyMatch(p -> !p.getDiagrams().isEmpty());
            if (!anyDiagramAttached) {
                ReadingPassageDto targetPassage = passages.get(0);
                if (rawGroups != null) {
                    for (ReadingQuestionGroupDto g : rawGroups) {
                        if (g != null && g.getQuestionType() == ReadingQuestionType.DIAGRAM_LABEL_COMPLETION) {
                            targetPassage = passages.stream()
                                    .filter(p -> p.getPassageNumber() == g.getPassageNumber())
                                    .findFirst()
                                    .orElse(passages.get(0));
                            break;
                        }
                    }
                }
                targetPassage.getDiagrams().addAll(extractedImages);
            }
        }

        Map<Integer, ReadingPassageDto> passageByNum = new HashMap<>();
        for (ReadingPassageDto p : passages) {
            passageByNum.put(p.getPassageNumber(), p);
        }

        List<ReadingQuestionGroupDto> groups = new ArrayList<>();
        Set<String> typeTags = new LinkedHashSet<>();
        int nextFallbackQ = 1;

        if (rawGroups != null) {
            for (int gi = 0; gi < rawGroups.size(); gi++) {
                ReadingQuestionGroupDto g = rawGroups.get(gi);
                if (g == null) continue;

                ReadingQuestionType qType = g.getQuestionType() != null
                        ? g.getQuestionType()
                        : ReadingQuestionType.SHORT_ANSWER;
                typeTags.add(qType.name());

                int pNum = passageByNum.containsKey(g.getPassageNumber())
                        ? g.getPassageNumber()
                        : passages.get(0).getPassageNumber();

                String normalizedTemplate = normalizeInlineBlanks(g.getContentTemplate());
                ReadingTableDto normalizedTable = normalizeTableBlanks(g.getTableData());
                Integer groupWordLimit = parseWordLimit(g.getWordLimitInstruction());
                boolean allowNumbers = g.getWordLimitInstruction() != null
                        && g.getWordLimitInstruction().toUpperCase(Locale.ROOT).contains("NUMBER");

                List<ReadingQuestionItemDto> normalizedItems = new ArrayList<>();
                if (g.getQuestions() != null) {
                    for (ReadingQuestionItemDto item : g.getQuestions()) {
                        if (item == null) continue;
                        int qNum = item.getQuestionNumber() > 0 ? item.getQuestionNumber() : nextFallbackQ;
                        nextFallbackQ = Math.max(nextFallbackQ + 1, qNum + 1);

                        Integer wl = item.getWordLimit() != null ? item.getWordLimit() : groupWordLimit;
                        normalizedItems.add(ReadingQuestionItemDto.builder()
                                .questionNumber(qNum)
                                .prompt(StringUtils.defaultString(item.getPrompt()).trim())
                                .options(item.getOptions() != null ? new ArrayList<>(item.getOptions()) : new ArrayList<>())
                                .maxSelections(item.getMaxSelections())
                                .linkedQuestionNumbers(item.getLinkedQuestionNumbers() != null
                                        ? new ArrayList<>(item.getLinkedQuestionNumbers())
                                        : new ArrayList<>())
                                .placeholderLabel(StringUtils.trimToNull(item.getPlaceholderLabel()))
                                .wordLimit(wl)
                                .numberAllowed(item.getNumberAllowed() != null ? item.getNumberAllowed() : allowNumbers)
                                .build());
                    }
                }

                // Collect {{n}} markers from both contentTemplate and tableData and backfill any missing items
                Set<Integer> existingItemNumbers = new HashSet<>();
                for (ReadingQuestionItemDto item : normalizedItems) {
                    existingItemNumbers.add(item.getQuestionNumber());
                }
                for (int markerQ : collectAllInlineBlankNumbers(normalizedTemplate, normalizedTable)) {
                    if (!existingItemNumbers.contains(markerQ)) {
                        existingItemNumbers.add(markerQ);
                        normalizedItems.add(ReadingQuestionItemDto.builder()
                                .questionNumber(markerQ)
                                .prompt("Blank " + markerQ)
                                .wordLimit(groupWordLimit)
                                .numberAllowed(allowNumbers)
                                .build());
                    }
                }

                if (normalizedItems.isEmpty()) continue;
                normalizedItems.sort(Comparator.comparingInt(ReadingQuestionItemDto::getQuestionNumber));

                // Ensure MCQ_MULTIPLE items in a shared cluster carry linkedQuestionNumbers
                if (qType == ReadingQuestionType.MULTIPLE_CHOICE_MULTIPLE && normalizedItems.size() > 1) {
                    boolean hasLinked = normalizedItems.stream()
                            .anyMatch(i -> i.getLinkedQuestionNumbers() != null && i.getLinkedQuestionNumbers().size() > 1);
                    if (!hasLinked) {
                        List<Integer> allNums = normalizedItems.stream().map(ReadingQuestionItemDto::getQuestionNumber).toList();
                        for (ReadingQuestionItemDto item : normalizedItems) {
                            item.setLinkedQuestionNumbers(new ArrayList<>(allNums));
                            if (item.getMaxSelections() == null) {
                                item.setMaxSelections(allNums.size());
                            }
                        }
                    }
                }

                // Auto-populate paragraph letters A, B, C... for MATCHING_INFORMATION if sharedOptions empty
                List<ReadingOptionDto> sharedOpts = g.getSharedOptions() != null
                        ? new ArrayList<>(g.getSharedOptions())
                        : new ArrayList<>();
                if (qType == ReadingQuestionType.MATCHING_INFORMATION && sharedOpts.isEmpty()) {
                    ReadingPassageDto targetP = passageByNum.get(pNum);
                    if (targetP != null) {
                        for (ReadingParagraphDto para : targetP.getParagraphs()) {
                            String key = StringUtils.isNotBlank(para.getLabel()) ? para.getLabel() : para.getId();
                            sharedOpts.add(ReadingOptionDto.builder().key(key).text("Paragraph " + key).build());
                        }
                    }
                }

                // Auto-link first diagram asset on passage for DIAGRAM_LABEL_COMPLETION if diagramAssetId omitted
                String diagramId = StringUtils.trimToNull(g.getDiagramAssetId());
                if (qType == ReadingQuestionType.DIAGRAM_LABEL_COMPLETION && diagramId == null) {
                    ReadingPassageDto targetP = passageByNum.get(pNum);
                    if (targetP != null && !targetP.getDiagrams().isEmpty()) {
                        diagramId = targetP.getDiagrams().get(0).getId();
                    }
                }

                int startQ = normalizedItems.get(0).getQuestionNumber();
                int endQ = normalizedItems.get(normalizedItems.size() - 1).getQuestionNumber();
                String groupId = StringUtils.isNotBlank(g.getGroupId())
                        ? g.getGroupId().trim()
                        : "p" + pNum + "-g" + (gi + 1) + "-q" + startQ + "-" + endQ;

                groups.add(ReadingQuestionGroupDto.builder()
                        .groupId(groupId)
                        .passageNumber(pNum)
                        .questionType(qType)
                        .startQuestion(startQ)
                        .endQuestion(endQ)
                        .instruction(StringUtils.defaultString(g.getInstruction()).trim())
                        .wordLimitInstruction(StringUtils.trimToNull(g.getWordLimitInstruction()))
                        .sharedOptions(sharedOpts)
                        .contentTemplate(normalizedTemplate)
                        .tableData(normalizedTable)
                        .diagramAssetId(diagramId)
                        .questions(normalizedItems)
                        .build());
            }
        }

        groups.sort(Comparator.comparingInt(ReadingQuestionGroupDto::getStartQuestion));
        int totalQuestions = groups.stream().mapToInt(gr -> gr.getQuestions().size()).sum();

        Map<Integer, ReadingAnswerSpecDto> answerMap = new LinkedHashMap<>();
        if (rawAnswers != null) {
            for (ReadingAnswerSpecDto spec : rawAnswers) {
                if (spec != null && spec.getQuestionNumber() > 0 && StringUtils.isNotBlank(spec.getCorrectAnswer())) {
                    String trimmedAnswer = spec.getCorrectAnswer().trim();
                    List<String> acceptable = (spec.getAcceptableAnswers() != null && !spec.getAcceptableAnswers().isEmpty())
                            ? spec.getAcceptableAnswers()
                            : ReadingAnswerGrader.expandAcceptableVariants(trimmedAnswer);
                    answerMap.put(spec.getQuestionNumber(), ReadingAnswerSpecDto.builder()
                            .questionNumber(spec.getQuestionNumber())
                            .correctAnswer(trimmedAnswer)
                            .acceptableAnswers(acceptable)
                            .evidenceQuote(StringUtils.trimToNull(spec.getEvidenceQuote()))
                            .evidenceParagraphId(StringUtils.trimToNull(spec.getEvidenceParagraphId()))
                            .explanationVn(StringUtils.trimToNull(spec.getExplanationVn()))
                            .aiGenerated(spec.isAiGenerated())
                            .build());
                }
            }
        }
        List<ReadingAnswerSpecDto> normalizedAnswers = new ArrayList<>(answerMap.values());
        normalizedAnswers.sort(Comparator.comparingInt(ReadingAnswerSpecDto::getQuestionNumber));

        long answeredCount = normalizedAnswers.stream()
                .filter(a -> StringUtils.isNotBlank(a.getCorrectAnswer()))
                .count();
        ReadingAnswerSource answerSource = (totalQuestions > 0 && answeredCount >= Math.max(1, totalQuestions / 2))
                ? ReadingAnswerSource.EXTRACTED
                : ReadingAnswerSource.MISSING;

        int recommendedMins = passages.size() >= 3 ? 60 : Math.max(15, passages.size() * 20);
        String finalTitle = StringUtils.isNotBlank(fallbackTitle)
                ? fallbackTitle.trim()
                : passages.get(0).getTitle();

        return NormalizedReadingTest.builder()
                .title(finalTitle)
                .description(null)
                .testType(fallbackType != null ? fallbackType : ReadingTestType.ACADEMIC)
                .passages(passages)
                .questionGroups(groups)
                .answerKey(normalizedAnswers)
                .answerSource(answerSource)
                .totalQuestions(totalQuestions)
                .recommendedTimeMinutes(recommendedMins)
                .questionTypeTags(String.join(",", typeTags))
                .build();
    }

    public static String normalizeInlineBlanks(String template) {
        if (StringUtils.isBlank(template)) {
            return StringUtils.trimToNull(template);
        }
        String result = template;
        result = EXISTING_CANONICAL_BLANK.matcher(result).replaceAll("{{$1}}");
        result = PARENTHETICAL_BLANK.matcher(result).replaceAll("{{$1}}");
        result = UNDERSCORE_WRAPPED_BLANK.matcher(result).replaceAll("{{$1}}");
        result = BRACKET_BLANK.matcher(result).replaceAll("{{$1}}");
        result = NUMBER_DOT_BLANK.matcher(result).replaceAll("{{$1}}");
        return result.trim();
    }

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
                    String[] tokens = rawVal.split("[,;/\\s]+");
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
                        continue;
                    }
                }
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

    private ReadingAnswerSpecDto buildAnswerSpec(int qNum, String rawAnswer) {
        List<String> variants = ReadingAnswerGrader.expandAcceptableVariants(rawAnswer);
        return ReadingAnswerSpecDto.builder()
                .questionNumber(qNum)
                .correctAnswer(rawAnswer.trim())
                .acceptableAnswers(variants)
                .aiGenerated(false)
                .build();
    }
}
