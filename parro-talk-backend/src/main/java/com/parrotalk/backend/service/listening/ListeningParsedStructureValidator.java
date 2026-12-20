package com.parrotalk.backend.service.listening;

import com.parrotalk.backend.constant.listening.ListeningAnswerSource;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.constant.listening.ListeningQuestionType;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningDiagramAssetDto;
import com.parrotalk.backend.dto.listening.ListeningFlowChartStepDto;
import com.parrotalk.backend.dto.listening.ListeningOptionDto;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionItemDto;
import com.parrotalk.backend.dto.listening.ListeningTableDto;
import com.parrotalk.backend.dto.listening.ListeningTranscriptSegmentDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Normalizes and validates parsed IELTS Listening test payloads, canonicalizes {{n}} blanks,
 * infers word/number limits from instructions, aligns transcript timestamps with Parts,
 * and deterministically parses well-formed answer key lists.
 *
 * @author MinhTuMTN
 */
@Component
public class ListeningParsedStructureValidator {

    private static final Pattern UNDERSCORE_WRAPPED_BLANK =
            Pattern.compile("_{2,}\\s*[(\\[]?\\s*([1-9]\\d{0,2})\\s*[)\\]]?\\s*_{2,}");
    private static final Pattern PARENTHETICAL_BLANK =
            Pattern.compile("\\(\\s*([1-9]\\d{0,2})\\s*\\)\\s*(?:[._-]{2,}|\\u2026+)");
    private static final Pattern BRACKET_BLANK =
            Pattern.compile("\\[\\s*([1-9]\\d{0,2})\\s*](?:\\s*(?:[._]{2,}|\\u2026+))?");
    private static final Pattern NUMBER_DOT_BLANK =
            Pattern.compile("(?<![\\d.,])([1-5]\\d|60|[1-9])[.)]?\\s*(?:[._]{3,}|\\u2026+)");
    private static final Pattern EXISTING_CANONICAL_BLANK =
            Pattern.compile("\\{\\{\\s*([1-9]\\d{0,2})\\s*}}");

    private static final Pattern ANSWER_RANGE_LINE = Pattern.compile(
            "^\\s*(?:Q\\.?\\s*)?([1-9]\\d{0,2})\\s*(?:[-\\u2013\\u2014&,/]|and|to)\\s*([1-9]\\d{0,2})(?:\\s*[.):\\-\\u2013\\u2014]\\s*|\\t+|\\s{2,})(.+?)\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ANSWER_SINGLE_LINE = Pattern.compile(
            "^\\s*(?:Q\\.?\\s*)?([1-9]\\d{0,2})(?:\\s*[.):\\-\\u2013\\u2014]\\s*|\\t+|\\s{2,})(.+?)\\s*$",
            Pattern.CASE_INSENSITIVE);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NormalizedListeningTest {
        private String title;
        private ListeningAudioMode audioMode;
        private String audioUrl;
        private int audioDurationSeconds;
        private List<ListeningPartDto> parts;
        private List<ListeningQuestionGroupDto> questionGroups;
        private List<ListeningAnswerSpecDto> answerKey;
        private ListeningAnswerSource answerSource;
        private int totalQuestions;
        private int recommendedTimeMinutes;
        private String questionTypeTags;
    }

    public NormalizedListeningTest normalize(
            String fallbackTitle,
            ListeningAudioMode audioMode,
            String audioUrl,
            int audioDurationSeconds,
            List<ListeningPartDto> rawParts,
            List<ListeningQuestionGroupDto> rawGroups,
            List<ListeningAnswerSpecDto> rawAnswers,
            List<ListeningDiagramAssetDto> extractedImages) {

        ListeningAudioMode effectiveAudioMode = audioMode != null ? audioMode : ListeningAudioMode.SINGLE_COMBINED;
        List<ListeningPartDto> parts = normalizeParts(rawParts, effectiveAudioMode, audioUrl, audioDurationSeconds);
        attachDiagramsToParts(parts, rawGroups, extractedImages);

        List<ListeningQuestionGroupDto> questionGroups = normalizeQuestionGroups(rawGroups, parts);
        int totalQuestions = questionGroups.stream()
                .mapToInt(g -> g.getQuestions().size())
                .sum();
        String questionTypeTags = questionGroups.stream()
                .map(g -> g.getQuestionType().name())
                .distinct()
                .collect(Collectors.joining(","));

        List<ListeningAnswerSpecDto> normalizedAnswers = normalizeAnswerKey(rawAnswers);
        ListeningAnswerSource answerSource = resolveAnswerSource(totalQuestions, normalizedAnswers);

        int computedDuration = audioDurationSeconds;
        if (computedDuration <= 0) {
            computedDuration = parts.stream()
                    .mapToInt(p -> p.getDurationSeconds() != null ? p.getDurationSeconds() : 0)
                    .sum();
        }
        // Standard IELTS Listening CD timing: audio duration + 2 min review check
        int recommendedMinutes = computedDuration > 0
                ? Math.max(5, (int) Math.ceil((computedDuration + 120) / 60.0))
                : (parts.size() >= 4 ? 32 : Math.max(8, parts.size() * 8));

        String finalTitle = StringUtils.isNotBlank(fallbackTitle)
                ? fallbackTitle.trim()
                : (parts.isEmpty() ? "IELTS Listening Practice Test" : parts.get(0).getTitle());

        return NormalizedListeningTest.builder()
                .title(finalTitle)
                .audioMode(effectiveAudioMode)
                .audioUrl(StringUtils.trimToNull(audioUrl))
                .audioDurationSeconds(Math.max(0, computedDuration))
                .parts(parts)
                .questionGroups(questionGroups)
                .answerKey(normalizedAnswers)
                .answerSource(answerSource)
                .totalQuestions(totalQuestions)
                .recommendedTimeMinutes(recommendedMinutes)
                .questionTypeTags(questionTypeTags)
                .build();
    }

    public List<ListeningPartDto> normalizeParts(
            List<ListeningPartDto> rawParts,
            ListeningAudioMode audioMode,
            String globalAudioUrl,
            int globalDurationSeconds) {

        List<ListeningPartDto> result = new ArrayList<>();
        if (rawParts != null && !rawParts.isEmpty()) {
            int idx = 1;
            for (ListeningPartDto raw : rawParts) {
                if (raw == null) continue;
                int partNum = raw.getPartNumber() > 0 ? raw.getPartNumber() : idx;
                List<ListeningTranscriptSegmentDto> segments = normalizeSegments(raw.getTranscriptSegments(), partNum);
                List<ListeningDiagramAssetDto> diagrams = raw.getDiagrams() != null
                        ? new ArrayList<>(raw.getDiagrams())
                        : new ArrayList<>();

                Double startSec = raw.getAudioStartSec();
                Double endSec = raw.getAudioEndSec();
                Integer durSec = raw.getDurationSeconds();

                if (durSec == null || durSec <= 0) {
                    if (startSec != null && endSec != null && endSec > startSec) {
                        durSec = (int) Math.round(endSec - startSec);
                    } else if (!segments.isEmpty()) {
                        double maxEnd = segments.stream().mapToDouble(ListeningTranscriptSegmentDto::getEndTime).max().orElse(0);
                        double minStart = segments.stream().mapToDouble(ListeningTranscriptSegmentDto::getStartTime).min().orElse(0);
                        durSec = (int) Math.max(0, Math.round(maxEnd - minStart));
                    }
                }

                String partAudioUrl = StringUtils.trimToNull(raw.getAudioUrl());
                if (partAudioUrl == null && audioMode == ListeningAudioMode.SINGLE_COMBINED) {
                    partAudioUrl = StringUtils.trimToNull(globalAudioUrl);
                }

                result.add(ListeningPartDto.builder()
                        .partNumber(partNum)
                        .title(StringUtils.isNotBlank(raw.getTitle()) ? raw.getTitle().trim() : "Part " + partNum)
                        .subtitle(StringUtils.trimToNull(raw.getSubtitle()))
                        .audioUrl(partAudioUrl)
                        .audioStartSec(startSec)
                        .audioEndSec(endSec)
                        .durationSeconds(durSec != null ? Math.max(0, durSec) : 0)
                        .transcriptSegments(segments)
                        .diagrams(diagrams)
                        .build());
                idx++;
            }
        }

        if (result.isEmpty()) {
            result.add(ListeningPartDto.builder()
                    .partNumber(1)
                    .title("Part 1")
                    .subtitle("Listen and answer questions 1–10.")
                    .audioUrl(StringUtils.trimToNull(globalAudioUrl))
                    .durationSeconds(Math.max(0, globalDurationSeconds))
                    .transcriptSegments(new ArrayList<>())
                    .diagrams(new ArrayList<>())
                    .build());
        }

        result.sort(Comparator.comparingInt(ListeningPartDto::getPartNumber));

        // If SINGLE_COMBINED and multiple parts lack explicit start/end ranges, spread evenly when globalDuration > 0
        if (audioMode == ListeningAudioMode.SINGLE_COMBINED && globalDurationSeconds > 0 && result.size() > 1) {
            boolean allMissingRanges = result.stream().allMatch(p -> p.getAudioStartSec() == null && p.getAudioEndSec() == null);
            if (allMissingRanges) {
                double slice = (double) globalDurationSeconds / result.size();
                for (int i = 0; i < result.size(); i++) {
                    ListeningPartDto p = result.get(i);
                    p.setAudioStartSec(Math.round(i * slice * 10.0) / 10.0);
                    p.setAudioEndSec(Math.round((i + 1) * slice * 10.0) / 10.0);
                    if (p.getDurationSeconds() == null || p.getDurationSeconds() <= 0) {
                        p.setDurationSeconds((int) Math.round(slice));
                    }
                }
            }
        }

        return result;
    }

    private List<ListeningTranscriptSegmentDto> normalizeSegments(List<ListeningTranscriptSegmentDto> raw, int partNum) {
        if (raw == null || raw.isEmpty()) {
            return new ArrayList<>();
        }
        List<ListeningTranscriptSegmentDto> out = new ArrayList<>();
        int idx = 1;
        for (ListeningTranscriptSegmentDto seg : raw) {
            if (seg == null || StringUtils.isBlank(seg.getText())) continue;
            double start = Math.max(0, seg.getStartTime());
            double end = Math.max(start, seg.getEndTime());
            out.add(ListeningTranscriptSegmentDto.builder()
                    .id(StringUtils.isNotBlank(seg.getId()) ? seg.getId().trim() : "p" + partNum + "-s" + idx)
                    .speaker(StringUtils.trimToNull(seg.getSpeaker()))
                    .text(seg.getText().trim())
                    .startTime(start)
                    .endTime(end)
                    .build());
            idx++;
        }
        out.sort(Comparator.comparingDouble(ListeningTranscriptSegmentDto::getStartTime));
        return out;
    }

    private void attachDiagramsToParts(
            List<ListeningPartDto> parts,
            List<ListeningQuestionGroupDto> rawGroups,
            List<ListeningDiagramAssetDto> extractedImages) {
        if (extractedImages == null || extractedImages.isEmpty() || parts.isEmpty()) {
            return;
        }
        int targetPartNum = parts.get(0).getPartNumber();
        if (rawGroups != null) {
            for (ListeningQuestionGroupDto g : rawGroups) {
                if (g != null && (g.getQuestionType() == ListeningQuestionType.MAP_PLAN_DIAGRAM_LABELLING
                        || g.getQuestionType() == ListeningQuestionType.FLOW_CHART_COMPLETION)) {
                    targetPartNum = g.getPartNumber() > 0 ? g.getPartNumber() : targetPartNum;
                    break;
                }
            }
        }
        final int finalTarget = targetPartNum;
        ListeningPartDto targetPart = parts.stream()
                .filter(p -> p.getPartNumber() == finalTarget)
                .findFirst()
                .orElse(parts.get(0));
        if (targetPart.getDiagrams() == null) {
            targetPart.setDiagrams(new ArrayList<>());
        }
        Set<String> existingIds = targetPart.getDiagrams().stream()
                .map(ListeningDiagramAssetDto::getId)
                .collect(Collectors.toSet());
        for (ListeningDiagramAssetDto img : extractedImages) {
            if (img != null && !existingIds.contains(img.getId())) {
                targetPart.getDiagrams().add(img);
            }
        }
    }

    public List<ListeningQuestionGroupDto> normalizeQuestionGroups(
            List<ListeningQuestionGroupDto> rawGroups,
            List<ListeningPartDto> parts) {

        if (rawGroups == null || rawGroups.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Integer> validPartNums = parts.stream()
                .map(ListeningPartDto::getPartNumber)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        int defaultPart = parts.isEmpty() ? 1 : parts.get(0).getPartNumber();

        List<ListeningQuestionGroupDto> normalized = new ArrayList<>();
        int gIdx = 1;
        for (ListeningQuestionGroupDto raw : rawGroups) {
            if (raw == null) continue;
            ListeningQuestionType type = raw.getQuestionType() != null
                    ? raw.getQuestionType()
                    : ListeningQuestionType.NOTE_COMPLETION;
            int partNum = validPartNums.contains(raw.getPartNumber()) ? raw.getPartNumber() : defaultPart;
            String groupId = StringUtils.isNotBlank(raw.getGroupId()) ? raw.getGroupId().trim() : "lg-" + gIdx;

            WordLimitSpec limitSpec = parseWordLimitInstruction(raw.getWordLimitInstruction());
            String contentTemplate = raw.getContentTemplate() != null
                    ? canonicalizeBlanks(raw.getContentTemplate())
                    : null;
            ListeningTableDto tableData = normalizeTable(raw.getTableData());
            List<ListeningFlowChartStepDto> flowSteps = normalizeFlowSteps(raw.getFlowChartSteps());

            List<ListeningOptionDto> sharedOptions = normalizeOptions(raw.getSharedOptions());
            List<ListeningQuestionItemDto> items = new ArrayList<>();
            if (raw.getQuestions() != null) {
                for (ListeningQuestionItemDto q : raw.getQuestions()) {
                    if (q == null || q.getQuestionNumber() <= 0) continue;
                    Integer wordLimit = q.getWordLimit() != null ? q.getWordLimit() : limitSpec.wordLimit;
                    Boolean numAllowed = q.getNumberAllowed() != null ? q.getNumberAllowed() : limitSpec.numberAllowed;
                    items.add(ListeningQuestionItemDto.builder()
                            .questionNumber(q.getQuestionNumber())
                            .prompt(StringUtils.defaultString(q.getPrompt()).trim())
                            .options(normalizeOptions(q.getOptions()))
                            .maxSelections(q.getMaxSelections())
                            .linkedQuestionNumbers(q.getLinkedQuestionNumbers() != null
                                    ? new ArrayList<>(q.getLinkedQuestionNumbers())
                                    : new ArrayList<>())
                            .placeholderLabel(StringUtils.trimToNull(q.getPlaceholderLabel()))
                            .wordLimit(wordLimit)
                            .numberAllowed(numAllowed)
                            .build());
                }
            }
            items.sort(Comparator.comparingInt(ListeningQuestionItemDto::getQuestionNumber));

            int startQ = raw.getStartQuestion() > 0 ? raw.getStartQuestion()
                    : (items.isEmpty() ? 0 : items.get(0).getQuestionNumber());
            int endQ = raw.getEndQuestion() > 0 ? raw.getEndQuestion()
                    : (items.isEmpty() ? startQ : items.get(items.size() - 1).getQuestionNumber());

            normalized.add(ListeningQuestionGroupDto.builder()
                    .groupId(groupId)
                    .partNumber(partNum)
                    .questionType(type)
                    .startQuestion(startQ)
                    .endQuestion(endQ)
                    .instruction(StringUtils.defaultString(raw.getInstruction()).trim())
                    .wordLimitInstruction(StringUtils.trimToNull(raw.getWordLimitInstruction()))
                    .allowOptionReuse(raw.isAllowOptionReuse())
                    .sharedOptions(sharedOptions)
                    .contentTemplate(contentTemplate)
                    .tableData(tableData)
                    .flowChartSteps(flowSteps)
                    .diagramAssetId(StringUtils.trimToNull(raw.getDiagramAssetId()))
                    .questions(items)
                    .build());
            gIdx++;
        }

        normalized.sort(Comparator.comparingInt(ListeningQuestionGroupDto::getPartNumber)
                .thenComparingInt(ListeningQuestionGroupDto::getStartQuestion));
        return normalized;
    }

    private ListeningTableDto normalizeTable(ListeningTableDto table) {
        if (table == null) return null;
        List<String> headers = table.getHeaders() != null
                ? table.getHeaders().stream().map(h -> StringUtils.defaultString(h).trim()).toList()
                : new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        if (table.getRows() != null) {
            for (List<String> row : table.getRows()) {
                if (row == null) continue;
                rows.add(row.stream().map(cell -> canonicalizeBlanks(StringUtils.defaultString(cell))).toList());
            }
        }
        return ListeningTableDto.builder().headers(headers).rows(rows).build();
    }

    private List<ListeningFlowChartStepDto> normalizeFlowSteps(List<ListeningFlowChartStepDto> steps) {
        if (steps == null || steps.isEmpty()) {
            return new ArrayList<>();
        }
        List<ListeningFlowChartStepDto> out = new ArrayList<>();
        int idx = 1;
        for (ListeningFlowChartStepDto s : steps) {
            if (s == null) continue;
            out.add(ListeningFlowChartStepDto.builder()
                    .id(StringUtils.isNotBlank(s.getId()) ? s.getId().trim() : "step-" + idx)
                    .title(StringUtils.trimToNull(s.getTitle()))
                    .content(canonicalizeBlanks(StringUtils.defaultString(s.getContent())))
                    .build());
            idx++;
        }
        return out;
    }

    private List<ListeningOptionDto> normalizeOptions(List<ListeningOptionDto> options) {
        if (options == null || options.isEmpty()) {
            return new ArrayList<>();
        }
        List<ListeningOptionDto> out = new ArrayList<>();
        for (ListeningOptionDto opt : options) {
            if (opt == null || StringUtils.isBlank(opt.getKey())) continue;
            out.add(ListeningOptionDto.builder()
                    .key(opt.getKey().trim())
                    .text(StringUtils.defaultString(opt.getText()).trim())
                    .build());
        }
        return out;
    }

    public static String canonicalizeBlanks(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        // Protect already canonical blanks first
        Map<String, String> placeholders = new LinkedHashMap<>();
        Matcher existing = EXISTING_CANONICAL_BLANK.matcher(input);
        StringBuffer step0 = new StringBuffer();
        int idx = 0;
        while (existing.find()) {
            String token = "\u0000B" + (idx++) + "\u0000";
            placeholders.put(token, "{{" + existing.group(1) + "}}");
            existing.appendReplacement(step0, Matcher.quoteReplacement(token));
        }
        existing.appendTail(step0);
        String s = step0.toString();

        s = UNDERSCORE_WRAPPED_BLANK.matcher(s).replaceAll("{{$1}}");
        s = PARENTHETICAL_BLANK.matcher(s).replaceAll("{{$1}}");
        s = BRACKET_BLANK.matcher(s).replaceAll("{{$1}}");
        s = NUMBER_DOT_BLANK.matcher(s).replaceAll("{{$1}}");

        for (Map.Entry<String, String> e : placeholders.entrySet()) {
            s = s.replace(e.getKey(), e.getValue());
        }
        return s;
    }

    public record WordLimitSpec(Integer wordLimit, Boolean numberAllowed) {
    }

    public static WordLimitSpec parseWordLimitInstruction(String instruction) {
        if (StringUtils.isBlank(instruction)) {
            return new WordLimitSpec(null, null);
        }
        String upper = instruction.toUpperCase(Locale.ROOT);
        boolean numberAllowed = upper.contains("NUMBER");
        Integer limit = null;
        if (upper.contains("ONE WORD")) {
            limit = 1;
        } else if (upper.contains("TWO WORDS")) {
            limit = 2;
        } else if (upper.contains("THREE WORDS")) {
            limit = 3;
        } else if (upper.contains("FOUR WORDS")) {
            limit = 4;
        } else if (upper.contains("A NUMBER ONLY") || upper.contains("ONE NUMBER ONLY")) {
            limit = 0;
            numberAllowed = true;
        }
        return new WordLimitSpec(limit, limit != null ? numberAllowed : null);
    }

    public List<ListeningAnswerSpecDto> normalizeAnswerKey(List<ListeningAnswerSpecDto> rawAnswers) {
        if (rawAnswers == null || rawAnswers.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Integer, ListeningAnswerSpecDto> byNum = new LinkedHashMap<>();
        for (ListeningAnswerSpecDto spec : rawAnswers) {
            if (spec == null || spec.getQuestionNumber() <= 0 || StringUtils.isBlank(spec.getCorrectAnswer())) {
                continue;
            }
            byNum.put(spec.getQuestionNumber(), ListeningAnswerSpecDto.builder()
                    .questionNumber(spec.getQuestionNumber())
                    .correctAnswer(spec.getCorrectAnswer().trim())
                    .acceptableAnswers(spec.getAcceptableAnswers() != null
                            ? spec.getAcceptableAnswers().stream().filter(StringUtils::isNotBlank).map(String::trim).toList()
                            : new ArrayList<>())
                    .evidenceQuote(StringUtils.trimToNull(spec.getEvidenceQuote()))
                    .evidenceSegmentId(StringUtils.trimToNull(spec.getEvidenceSegmentId()))
                    .evidenceTimestampSec(spec.getEvidenceTimestampSec())
                    .explanationVn(StringUtils.trimToNull(spec.getExplanationVn()))
                    .aiGenerated(spec.isAiGenerated())
                    .build());
        }
        List<ListeningAnswerSpecDto> out = new ArrayList<>(byNum.values());
        out.sort(Comparator.comparingInt(ListeningAnswerSpecDto::getQuestionNumber));
        return out;
    }

    public ListeningAnswerSource resolveAnswerSource(int totalQuestions, List<ListeningAnswerSpecDto> answers) {
        if (answers == null || answers.isEmpty() || totalQuestions <= 0) {
            return ListeningAnswerSource.MISSING;
        }
        boolean anyAi = answers.stream().anyMatch(ListeningAnswerSpecDto::isAiGenerated);
        return anyAi ? ListeningAnswerSource.AI_GENERATED : ListeningAnswerSource.EXTRACTED;
    }

    /**
     * Deterministically parses standard IELTS answer key lists such as:
     * {@code 1. Green Park}, {@code 21-22: B, E}, {@code Q3) 14 July}.
     */
    public List<ListeningAnswerSpecDto> parseAnswerKeyDeterministically(String rawText) {
        if (StringUtils.isBlank(rawText)) {
            return new ArrayList<>();
        }
        Map<Integer, ListeningAnswerSpecDto> map = new HashMap<>();
        for (String line : rawText.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;

            Matcher rm = ANSWER_RANGE_LINE.matcher(trimmed);
            if (rm.matches()) {
                int start = Integer.parseInt(rm.group(1));
                int end = Integer.parseInt(rm.group(2));
                String ans = rm.group(3).trim();
                String[] parts = ans.split("\\s*(?:,|/|&|\\band\\b)\\s*");
                if (end >= start && (end - start) <= 6) {
                    int count = end - start + 1;
                    for (int i = 0; i < count; i++) {
                        int qNum = start + i;
                        String single = parts.length == count ? parts[i].trim() : ans;
                        map.put(qNum, ListeningAnswerSpecDto.builder()
                                .questionNumber(qNum)
                                .correctAnswer(single)
                                .acceptableAnswers(List.of(ans))
                                .aiGenerated(false)
                                .build());
                    }
                    continue;
                }
            }

            Matcher sm = ANSWER_SINGLE_LINE.matcher(trimmed);
            if (sm.matches()) {
                int qNum = Integer.parseInt(sm.group(1));
                String ans = sm.group(2).trim();
                if (!ans.isEmpty()) {
                    map.put(qNum, ListeningAnswerSpecDto.builder()
                            .questionNumber(qNum)
                            .correctAnswer(ans)
                            .aiGenerated(false)
                            .build());
                }
            }
        }
        List<ListeningAnswerSpecDto> list = new ArrayList<>(map.values());
        list.sort(Comparator.comparingInt(ListeningAnswerSpecDto::getQuestionNumber));
        return list;
    }
}
