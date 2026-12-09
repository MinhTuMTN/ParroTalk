package com.parrotalk.backend.service;

import com.parrotalk.backend.ai.AiFeature;
import com.parrotalk.backend.ai.AiUsageContext;
import com.parrotalk.backend.constant.StudyNoteVocabCategory;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.studynotes.LessonStudyNotesContentDto;
import com.parrotalk.backend.dto.studynotes.LlmStudyNotesResponse;
import com.parrotalk.backend.dto.studynotes.StudyNoteExampleDto;
import com.parrotalk.backend.dto.studynotes.StudyNoteOverviewDto;
import com.parrotalk.backend.dto.studynotes.StudyNoteStructureItemDto;
import com.parrotalk.backend.dto.studynotes.StudyNoteVocabItemDto;
import com.parrotalk.backend.entity.Lesson;
import com.parrotalk.backend.entity.TranscriptionSegment;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.VocabularyRepository;
import com.parrotalk.backend.util.WordFormGenerator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Generates structured lesson study notes (overview, vocabulary &amp; sentence structures) via {@link AiCoreClient}
 * and enriches extracted lexical items against the local {@code vocabularies} dictionary without additional AI calls.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LessonStudyNotesAiService {

    private static final int MAX_PROMPT_TRANSCRIPT_CHARS = 24_000;
    private static final int SHORT_LESSON_SEGMENT_THRESHOLD = 15;
    private static final int MEDIUM_LESSON_SEGMENT_THRESHOLD = 50;
    private static final List<String> CEFR_ORDER = List.of("B1", "B2", "C1", "A2", "C2", "A1");

    private static final String SYSTEM_PROMPT = """
            You are an expert English listening & ESL curriculum designer helping Vietnamese learners study from real audio/video transcripts.
            Analyze the numbered transcript segments and produce structured study notes strictly in JSON matching the requested schema.
            All explanations, meanings, usage notes, and summaries MUST be written in clear, natural Vietnamese.

            Strict rules:
            1. Every vocabulary/phrase item and sentence structure MUST come from the transcript itself. Never invent quotes or facts not present in the transcript.
            2. Prioritize B1-C1 words, phrasal verbs, collocations, and idioms. Skip trivial A1 words (e.g., hello, good, time, go, today) unless used in an idiomatic expression.
            3. For each item, set "segmentIndex" to the exact 0-based segment index [n] from the transcript and set "quote" to the exact verbatim sentence (or clause) from that segment.
            4. For each vocabulary item:
               - "term": the exact word/phrase as used or its natural expression form
               - "lookupWord": the clean dictionary base/headword form (e.g., "give up", "implement", "break the ice")
               - "category": MUST be one of WORD, PHRASAL_VERB, COLLOCATION, IDIOM
               - "partOfSpeech": concise POS label (e.g., noun, verb, adj, adv, phrasal verb, phrase)
               - "cefrLevel": A2, B1, B2, C1, or C2
               - "ipa": standard IPA if helpful
               - "meaningVi": concise Vietnamese meaning accurate to the listening context
               - "usageNoteVi": brief practical nuance, register, or listening tip in Vietnamese
            5. For each sentence structure:
               - "pattern": reusable grammatical formula or conversational pattern (e.g., "Not only + auxiliary + S + V, but also...", "end up + V-ing")
               - "explanationVi": clear explanation of structure, function, and nuance in Vietnamese
               - "examples": 1 to 2 natural extra examples with "en" and "vi" fields
            6. Respect the requested item count range. If a clip is very short, include fewer genuinely useful items rather than padding with trivial words.
            """;

    private final AiCoreClient aiCoreClient;
    private final VocabularyRepository vocabularyRepository;
    private final WordFormGenerator wordFormGenerator;
    private final TransactionTemplate transactionTemplate;

    /**
     * Generates and locally enriches study notes for the given lesson and ordered segments.
     */
    public AiCallResult<LessonStudyNotesContentDto> generateAndEnrich(
            Lesson lesson,
            List<TranscriptionSegment> segments,
            String targetLanguage,
            UUID triggerUserId) {
        if (segments == null || segments.isEmpty()) {
            throw new IllegalArgumentException("Lesson has no segments to analyze");
        }

        String userPrompt = buildUserPrompt(lesson, segments, targetLanguage);
        AiCallResult<LessonStudyNotesContentDto> aiResult = AiUsageContext.withFeature(
                triggerUserId,
                AiFeature.LESSON_STUDY_NOTES,
                () -> aiCoreClient.callAndValidateWithMetadata(
                        SYSTEM_PROMPT,
                        userPrompt,
                        LlmStudyNotesResponse.class,
                        raw -> validateAndMap(raw, segments)));

        LessonStudyNotesContentDto content = aiResult.data();
        enrichVocabulariesFromDb(content.getVocabularies());
        return new AiCallResult<>(content, aiResult.providerModel());
    }

    String buildUserPrompt(Lesson lesson, List<TranscriptionSegment> segments, String targetLanguage) {
        int totalSegments = segments.size();
        String sizingInstruction;
        if (totalSegments < SHORT_LESSON_SEGMENT_THRESHOLD) {
            sizingInstruction = "This is a SHORT lesson (" + totalSegments
                    + " segments). Extract 4-8 high-value vocabulary/phrase items and 2-3 key sentence structures (or fewer if the clip is very short; never pad with trivial A1 words).";
        } else if (totalSegments <= MEDIUM_LESSON_SEGMENT_THRESHOLD) {
            sizingInstruction = "This is a MEDIUM lesson (" + totalSegments
                    + " segments). Extract 8-14 high-value vocabulary/phrase items and 3-5 key sentence structures.";
        } else {
            sizingInstruction = "This is a LONG lesson (" + totalSegments
                    + " segments). Extract 15-20 highest-value vocabulary/phrase items and 6-8 key sentence structures across the whole lesson.";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Target explanation language code: ")
                .append(StringUtils.defaultIfBlank(targetLanguage, "vi"))
                .append("\n");
        if (lesson != null && StringUtils.isNotBlank(lesson.getTitle())) {
            sb.append("Lesson title: ").append(lesson.getTitle().trim()).append("\n");
        }
        sb.append("Sizing guidance: ").append(sizingInstruction).append("\n\n");
        sb.append("Overview requirements:\n");
        sb.append("- summaryVi: 2-3 Vietnamese sentences summarizing topic & main takeaway\n");
        sb.append("- topicLabel: short topic tag in Vietnamese (e.g., Công nghệ, Giao tiếp công sở, Cuộc sống hàng ngày)\n");
        sb.append("- registerTone: tone/register label in Vietnamese (e.g., Thân mật / Giao tiếp tự nhiên, Trang trọng / Học thuật, Bán trang trọng)\n");
        sb.append("- communicativePurposeVi: 1 concise Vietnamese sentence explaining the speaker's communicative goal\n\n");
        sb.append("Numbered transcript segments:\n");

        List<Integer> selectedIndices = selectTranscriptSegmentIndices(segments);
        int currentChars = 0;
        for (int idx : selectedIndices) {
            TranscriptionSegment seg = segments.get(idx);
            String text = seg.getText() != null ? seg.getText().trim() : "";
            if (text.isEmpty()) {
                continue;
            }
            String line = "[" + idx + "] " + text + "\n";
            if (currentChars + line.length() > MAX_PROMPT_TRANSCRIPT_CHARS && currentChars > 0) {
                break;
            }
            sb.append(line);
            currentChars += line.length();
        }
        return sb.toString();
    }

    private List<Integer> selectTranscriptSegmentIndices(List<TranscriptionSegment> segments) {
        int totalChars = 0;
        for (TranscriptionSegment seg : segments) {
            totalChars += (seg.getText() != null ? seg.getText().length() : 0) + 10;
        }
        if (totalChars <= MAX_PROMPT_TRANSCRIPT_CHARS) {
            List<Integer> all = new ArrayList<>(segments.size());
            for (int i = 0; i < segments.size(); i++) {
                all.add(i);
            }
            return all;
        }

        int targetSegments = Math.max(20, Math.min(segments.size(), MAX_PROMPT_TRANSCRIPT_CHARS / 120));
        List<Integer> sampled = new ArrayList<>(targetSegments);
        double step = (double) (segments.size() - 1) / Math.max(1, targetSegments - 1);
        int prev = -1;
        for (int i = 0; i < targetSegments; i++) {
            int idx = (int) Math.round(i * step);
            if (idx >= segments.size()) {
                idx = segments.size() - 1;
            }
            if (idx != prev) {
                sampled.add(idx);
                prev = idx;
            }
        }
        return sampled;
    }

    LessonStudyNotesContentDto validateAndMap(LlmStudyNotesResponse raw, List<TranscriptionSegment> segments) {
        if (raw == null || raw.getOverview() == null || StringUtils.isBlank(raw.getOverview().getSummaryVi())) {
            throw new IllegalStateException("AI returned empty study notes overview");
        }

        StudyNoteOverviewDto overview = StudyNoteOverviewDto.builder()
                .summaryVi(raw.getOverview().getSummaryVi().trim())
                .topicLabel(trimToNull(raw.getOverview().getTopicLabel()))
                .registerTone(trimToNull(raw.getOverview().getRegisterTone()))
                .communicativePurposeVi(trimToNull(raw.getOverview().getCommunicativePurposeVi()))
                .build();

        List<StudyNoteVocabItemDto> vocabItems = new ArrayList<>();
        Set<String> seenTerms = new LinkedHashSet<>();
        if (raw.getVocabularies() != null) {
            int seq = 1;
            for (LlmStudyNotesResponse.VocabItem item : raw.getVocabularies()) {
                if (item == null || StringUtils.isBlank(item.getTerm()) || StringUtils.isBlank(item.getMeaningVi())) {
                    continue;
                }
                String term = item.getTerm().trim();
                String dedupKey = term.toLowerCase(Locale.ROOT);
                if (!seenTerms.add(dedupKey)) {
                    continue;
                }

                String lookupWord = StringUtils.isNotBlank(item.getLookupWord())
                        ? item.getLookupWord().trim()
                        : term;
                int resolvedIndex = resolveSegmentIndex(
                        item.getSegmentIndex(),
                        item.getQuote(),
                        term,
                        segments);
                TranscriptionSegment seg = segments.get(resolvedIndex);
                String quote = StringUtils.isNotBlank(item.getQuote())
                        ? item.getQuote().trim()
                        : seg.getText().trim();

                vocabItems.add(StudyNoteVocabItemDto.builder()
                        .id("vocab-" + seq++)
                        .term(term)
                        .lookupWord(lookupWord)
                        .category(parseCategory(item.getCategory()))
                        .partOfSpeech(trimToNull(item.getPartOfSpeech()))
                        .cefrLevel(normalizeCefr(item.getCefrLevel()))
                        .ipa(trimToNull(item.getIpa()))
                        .meaningVi(item.getMeaningVi().trim())
                        .usageNoteVi(trimToNull(item.getUsageNoteVi()))
                        .segmentId(seg.getId())
                        .segmentIndex(resolvedIndex)
                        .startTime(seg.getStartTime())
                        .endTime(seg.getEndTime())
                        .quote(quote)
                        .build());
            }
        }

        List<StudyNoteStructureItemDto> structureItems = new ArrayList<>();
        Set<String> seenPatterns = new LinkedHashSet<>();
        if (raw.getStructures() != null) {
            int seq = 1;
            for (LlmStudyNotesResponse.StructureItem item : raw.getStructures()) {
                if (item == null
                        || StringUtils.isBlank(item.getPattern())
                        || StringUtils.isBlank(item.getExplanationVi())) {
                    continue;
                }
                String pattern = item.getPattern().trim();
                String dedupKey = pattern.toLowerCase(Locale.ROOT);
                if (!seenPatterns.add(dedupKey)) {
                    continue;
                }

                int resolvedIndex = resolveSegmentIndex(
                        item.getSegmentIndex(),
                        item.getQuote(),
                        pattern,
                        segments);
                TranscriptionSegment seg = segments.get(resolvedIndex);
                String quote = StringUtils.isNotBlank(item.getQuote())
                        ? item.getQuote().trim()
                        : seg.getText().trim();

                List<StudyNoteExampleDto> examples = new ArrayList<>();
                if (item.getExamples() != null) {
                    for (LlmStudyNotesResponse.Example ex : item.getExamples()) {
                        if (ex != null && StringUtils.isNotBlank(ex.getEn()) && StringUtils.isNotBlank(ex.getVi())) {
                            examples.add(StudyNoteExampleDto.builder()
                                    .en(ex.getEn().trim())
                                    .vi(ex.getVi().trim())
                                    .build());
                            if (examples.size() >= 2) {
                                break;
                            }
                        }
                    }
                }

                structureItems.add(StudyNoteStructureItemDto.builder()
                        .id("struct-" + seq++)
                        .pattern(pattern)
                        .explanationVi(item.getExplanationVi().trim())
                        .segmentId(seg.getId())
                        .segmentIndex(resolvedIndex)
                        .startTime(seg.getStartTime())
                        .endTime(seg.getEndTime())
                        .quote(quote)
                        .examples(examples)
                        .build());
            }
        }

        return LessonStudyNotesContentDto.builder()
                .overview(overview)
                .vocabularies(vocabItems)
                .structures(structureItems)
                .build();
    }

    void enrichVocabulariesFromDb(List<StudyNoteVocabItemDto> items) {
        if (items == null || items.isEmpty()) {
            return;
        }

        Set<String> lookupKeys = new LinkedHashSet<>();
        Map<StudyNoteVocabItemDto, List<String>> itemCandidates = new HashMap<>();
        for (StudyNoteVocabItemDto item : items) {
            List<String> candidates = buildLookupCandidates(item);
            itemCandidates.put(item, candidates);
            lookupKeys.addAll(candidates);
        }
        if (lookupKeys.isEmpty()) {
            return;
        }

        Map<String, Vocabulary> matchedByNormalizedWord = loadVocabulariesInReadOnlyTx(lookupKeys);
        if (matchedByNormalizedWord.isEmpty()) {
            return;
        }

        for (StudyNoteVocabItemDto item : items) {
            Vocabulary matched = null;
            for (String candidate : itemCandidates.getOrDefault(item, List.of())) {
                matched = matchedByNormalizedWord.get(candidate);
                if (matched != null) {
                    break;
                }
            }
            if (matched == null) {
                continue;
            }

            item.setVocabularyId(matched.getId());
            if (StringUtils.isNotBlank(matched.getWord())) {
                item.setLookupWord(matched.getWord().trim());
            }

            PronunciationPick pron = pickPronunciation(matched.getPronunciations());
            if (pron != null) {
                if (StringUtils.isNotBlank(pron.ipa())) {
                    item.setIpa(pron.ipa());
                }
                if (StringUtils.isNotBlank(pron.audioUrl())) {
                    item.setAudioUrl(pron.audioUrl());
                }
            }

            if (StringUtils.isBlank(item.getCefrLevel())) {
                item.setCefrLevel(pickCefrFromSenses(matched.getSenses()));
            }
        }
    }

    private Map<String, Vocabulary> loadVocabulariesInReadOnlyTx(Set<String> lookupKeys) {
        if (transactionTemplate == null) {
            return fetchAndIndexVocabularies(lookupKeys);
        }
        try {
            TransactionTemplate executorTemplate = transactionTemplate.getTransactionManager() != null
                    ? createReadOnlyTxTemplate(transactionTemplate.getTransactionManager())
                    : transactionTemplate;
            Map<String, Vocabulary> loaded = executorTemplate.execute(status -> {
                Map<String, Vocabulary> map = fetchAndIndexVocabularies(lookupKeys);
                // Force batch-load of pronunciations within active Hibernate session before returning
                for (Vocabulary vocab : map.values()) {
                    if (vocab.getPronunciations() != null) {
                        vocab.getPronunciations().size();
                    }
                }
                return map;
            });
            return loaded != null ? loaded : Map.of();
        } catch (RuntimeException ex) {
            log.warn("Local vocabulary enrichment skipped due to DB lookup error: {}", ex.getMessage());
            return Map.of();
        }
    }

    private TransactionTemplate createReadOnlyTxTemplate(
            org.springframework.transaction.PlatformTransactionManager transactionManager) {
        TransactionTemplate readOnlyTx = new TransactionTemplate(transactionManager);
        readOnlyTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        readOnlyTx.setReadOnly(true);
        return readOnlyTx;
    }

    private Map<String, Vocabulary> fetchAndIndexVocabularies(Set<String> lookupKeys) {
        List<Vocabulary> found = vocabularyRepository.findByNormalizedWordInWithSenses(lookupKeys);
        Map<String, Vocabulary> map = new HashMap<>();
        if (found != null) {
            for (Vocabulary vocab : found) {
                if (vocab != null && StringUtils.isNotBlank(vocab.getNormalizedWord())) {
                    map.putIfAbsent(vocab.getNormalizedWord().trim().toLowerCase(Locale.ROOT), vocab);
                }
            }
        }
        return map;
    }

    private List<String> buildLookupCandidates(StudyNoteVocabItemDto item) {
        Set<String> candidates = new LinkedHashSet<>();
        addWordAndLemmaCandidates(candidates, item.getLookupWord());
        addWordAndLemmaCandidates(candidates, item.getTerm());
        return new ArrayList<>(candidates);
    }

    private void addWordAndLemmaCandidates(Set<String> candidates, String raw) {
        if (StringUtils.isBlank(raw)) {
            return;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        candidates.add(normalized);
        if (normalized.contains(" ")) {
            return;
        }
        if (normalized.endsWith("ies") && normalized.length() > 4) {
            candidates.add(normalized.substring(0, normalized.length() - 3) + "y");
        }
        if (normalized.endsWith("es") && normalized.length() > 3) {
            candidates.add(normalized.substring(0, normalized.length() - 2));
        }
        if (normalized.endsWith("s") && normalized.length() > 3) {
            candidates.add(normalized.substring(0, normalized.length() - 1));
        }
        if (normalized.endsWith("ied") && normalized.length() > 4) {
            candidates.add(normalized.substring(0, normalized.length() - 3) + "y");
        }
        if (normalized.endsWith("ed") && normalized.length() > 3) {
            String stem = normalized.substring(0, normalized.length() - 2);
            candidates.add(stem);
            candidates.add(stem + "e");
        }
        if (normalized.endsWith("ing") && normalized.length() > 4) {
            String stem = normalized.substring(0, normalized.length() - 3);
            candidates.add(stem);
            candidates.add(stem + "e");
        }
        // Check if any generated form matches irregular roots or base variants via WordFormGenerator
        if (wordFormGenerator != null && normalized.length() >= 2) {
            for (String generated : wordFormGenerator.generateForms(normalized)) {
                candidates.add(generated);
            }
        }
    }

    private PronunciationPick pickPronunciation(List<VocabularyPronunciation> pronunciations) {
        if (pronunciations == null || pronunciations.isEmpty()) {
            return null;
        }
        String bestIpa = null;
        String bestAudio = null;
        for (VocabularyPronunciation pron : pronunciations) {
            if (pron == null) {
                continue;
            }
            String accent = pron.getAccent() != null ? pron.getAccent().trim().toUpperCase(Locale.ROOT) : "";
            boolean isUs = "US".equals(accent) || "EN-US".equals(accent) || "EN_US".equals(accent);
            if (isUs) {
                if (StringUtils.isNotBlank(pron.getIpa())) {
                    bestIpa = pron.getIpa().trim();
                }
                if (StringUtils.isNotBlank(pron.getAudioUrl())) {
                    bestAudio = pron.getAudioUrl().trim();
                }
            }
        }
        if (bestIpa == null || bestAudio == null) {
            for (VocabularyPronunciation pron : pronunciations) {
                if (pron == null) {
                    continue;
                }
                if (bestIpa == null && StringUtils.isNotBlank(pron.getIpa())) {
                    bestIpa = pron.getIpa().trim();
                }
                if (bestAudio == null && StringUtils.isNotBlank(pron.getAudioUrl())) {
                    bestAudio = pron.getAudioUrl().trim();
                }
            }
        }
        if (bestIpa == null && bestAudio == null) {
            return null;
        }
        return new PronunciationPick(bestIpa, bestAudio);
    }

    private String pickCefrFromSenses(List<VocabularySense> senses) {
        if (senses == null || senses.isEmpty()) {
            return null;
        }
        Set<String> found = new LinkedHashSet<>();
        for (VocabularySense sense : senses) {
            if (sense != null && StringUtils.isNotBlank(sense.getCefrLevel())) {
                found.add(sense.getCefrLevel().trim().toUpperCase(Locale.ROOT));
            }
        }
        for (String level : CEFR_ORDER) {
            if (found.contains(level)) {
                return level;
            }
        }
        return found.isEmpty() ? null : found.iterator().next();
    }

    private int resolveSegmentIndex(
            Integer requestedIndex,
            String quote,
            String fallbackNeedle,
            List<TranscriptionSegment> segments) {
        if (requestedIndex != null && requestedIndex >= 0 && requestedIndex < segments.size()) {
            String segText = safeLower(segments.get(requestedIndex).getText());
            String q = safeLower(quote);
            String needle = safeLower(fallbackNeedle);
            if ((!q.isEmpty() && segText.contains(q))
                    || (!needle.isEmpty() && segText.contains(needle))
                    || q.isEmpty()) {
                return requestedIndex;
            }
            // Quote did not match the requested index; try locating a matching segment before keeping requestedIndex
            int matchedByQuote = findSegmentIndexContaining(q, segments);
            if (matchedByQuote >= 0) {
                return matchedByQuote;
            }
            return requestedIndex;
        }

        int matchedByQuote = findSegmentIndexContaining(safeLower(quote), segments);
        if (matchedByQuote >= 0) {
            return matchedByQuote;
        }
        int matchedByNeedle = findSegmentIndexContaining(safeLower(fallbackNeedle), segments);
        if (matchedByNeedle >= 0) {
            return matchedByNeedle;
        }
        return 0;
    }

    private int findSegmentIndexContaining(String needleLower, List<TranscriptionSegment> segments) {
        if (needleLower.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < segments.size(); i++) {
            String text = safeLower(segments.get(i).getText());
            if (!text.isEmpty() && text.contains(needleLower)) {
                return i;
            }
        }
        return -1;
    }

    private StudyNoteVocabCategory parseCategory(String rawCategory) {
        if (StringUtils.isBlank(rawCategory)) {
            return StudyNoteVocabCategory.WORD;
        }
        String normalized = rawCategory.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "PHRASAL_VERB", "PHRASALVERB" -> StudyNoteVocabCategory.PHRASAL_VERB;
            case "COLLOCATION" -> StudyNoteVocabCategory.COLLOCATION;
            case "IDIOM" -> StudyNoteVocabCategory.IDIOM;
            default -> StudyNoteVocabCategory.WORD;
        };
    }

    private String normalizeCefr(String cefr) {
        if (StringUtils.isBlank(cefr)) {
            return null;
        }
        String upper = cefr.trim().toUpperCase(Locale.ROOT);
        if (upper.length() > 10) {
            return upper.substring(0, 10);
        }
        return upper;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String safeLower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private record PronunciationPick(String ipa, String audioUrl) {}
}
