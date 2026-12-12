package com.parrotalk.backend.service.reading;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.parrotalk.backend.ai.AiFeature;
import com.parrotalk.backend.ai.AiUsageContext;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.reading.ReadingAnswerSource;
import com.parrotalk.backend.constant.reading.ReadingTestType;
import com.parrotalk.backend.dto.reading.ReadingAnswerSpecDto;
import com.parrotalk.backend.dto.reading.ReadingContextualLookupRequestDto;
import com.parrotalk.backend.dto.reading.ReadingContextualLookupResponseDto;
import com.parrotalk.backend.dto.reading.ReadingPassageDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionGroupDto;
import com.parrotalk.backend.dto.reading.ReadingQuestionItemDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.service.AiCoreClient;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * AI-powered IELTS Reading parser, answer key extractor/solver, evidence explainer,
 * and contextual dictionary lookup service.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReadingParserAiService {

    /** Ordered AI provider chain for test structure parsing and answer solving */
    private static final List<String> PARSE_PROVIDER_ORDER = List.of("gemini", "gemini-vocab", "groq");

    /** Ordered multimodal vision AI provider chain for scanned PDF OCR */
    private static final List<String> VISION_PROVIDER_ORDER = List.of("gemini", "gemini-vocab");

    /** Ordered low-latency provider chain for answer parsing, explanations, and lookups */
    private static final List<String> FAST_PROVIDER_ORDER = List.of("groq", "gemini", "gemini-vocab");

    /** Maximum character length of extracted text sent to the structure parser */
    private static final int MAX_INPUT_TEXT_CHARS = 75_000;

    /** Shared AI client handling provider fallback and usage logging */
    private final AiCoreClient aiCoreClient;

    /** Validator/normalizer for parsed reading test structures */
    private final ReadingParsedStructureValidator validator;

    /** System prompt instructing the AI to separate passages, question groups, and explicit answer keys */
    private static final String STRUCTURE_PARSE_SYSTEM_PROMPT = """
            You are an expert IELTS Reading test digitizer and curriculum parser.
            Your task is to take raw extracted IELTS Reading text (from PDF, DOCX, TXT, or pasted text) and cleanly separate:
            1. Passages (reading articles ONLY - never put questions inside passages)
            2. Question Groups (classified into exact IELTS ReadingQuestionType enum values)
            3. Answer Key (ONLY if explicitly present in the provided document; otherwise return an empty list [])

            STRICT STRUCTURAL RULES:
            - Allowed ReadingQuestionType values:
              TRUE_FALSE_NOT_GIVEN, YES_NO_NOT_GIVEN, MULTIPLE_CHOICE_SINGLE, MULTIPLE_CHOICE_MULTIPLE,
              NOTE_COMPLETION, SUMMARY_COMPLETION, SENTENCE_COMPLETION, TABLE_COMPLETION,
              SUMMARY_COMPLETION_WORD_BANK, MATCHING_HEADINGS, MATCHING_INFORMATION,
              MATCHING_FEATURES, MATCHING_SENTENCE_ENDINGS, SHORT_ANSWER, DIAGRAM_LABEL_COMPLETION
            - Preserve EVERY paragraph of every reading passage faithfully in English. If paragraphs are labeled A, B, C... set paragraph.label = "A", "B", ... and paragraph.id = "A", "B", ...; otherwise set paragraph.id = "p1-1", "p1-2", etc.
            - For inline completion types (NOTE_COMPLETION, SUMMARY_COMPLETION, SENTENCE_COMPLETION, SUMMARY_COMPLETION_WORD_BANK):
              put the template text into group.contentTemplate and replace every numbered blank with canonical {{N}} (for example {{7}}, {{8}}), while STILL listing each question item in group.questions with questionNumber N and a short prompt/context clue.
            - For TABLE_COMPLETION: populate group.tableData (headers + rows) and put {{N}} markers in table cells where blanks appear, AND list each question item N in group.questions.
            - For MATCHING_HEADINGS / MATCHING_FEATURES / MATCHING_SENTENCE_ENDINGS / SUMMARY_COMPLETION_WORD_BANK:
              put the shared list of headings/features/endings/word-bank items into group.sharedOptions as { "key": "i" (or "A"), "text": "..." }.
            - For MULTIPLE_CHOICE_MULTIPLE (e.g. "Choose TWO letters, A-E" for Questions 21-22):
              create one ReadingQuestionItemDto per question number (21 and 22), put the shared options A-E on item 21 (or both), set maxSelections = 2, and set linkedQuestionNumbers = [21, 22] on both items.
            - NEVER invent answers if no Answer Key section exists in the source text. Leave answerKey as [] when absent.
            - If no user-provided title is given, generate a concise, descriptive English title for the test. If no user-selected testType is given, classify testType as ACADEMIC or GENERAL_TRAINING based on the passage style and topic.
            - Return ONLY valid JSON matching the schema. No markdown fences.
            """;

    /** System prompt for multimodal vision OCR on scanned IELTS Reading pages */
    private static final String VISION_OCR_SYSTEM_PROMPT = """
            You are a high-precision OCR transcriber for IELTS Reading exam pages.
            Transcribe all reading passages, paragraph labels (A, B, C...), instructions, numbered questions, options,
            word banks, markdown-formatted tables (| col1 | col2 |), and any answer keys visible on these scanned pages.
            Keep exact numbering, inline blanks as {{N}} or (N) ____, and preserve paragraph boundaries.
            Return JSON with field "transcribedText".
            """;

    /** System prompt for normalizing messy user-pasted answer key text */
    private static final String ANSWER_KEY_PARSE_SYSTEM_PROMPT = """
            You extract IELTS Reading answer keys from messy user-pasted text into structured JSON.
            Match each answer to the closest valid questionNumber. Keep parenthetical optional words e.g. "(the) moon"
            and slash alternatives e.g. "19 / nineteen" intact in correctAnswer, and populate acceptableAnswers with expanded variants.
            Set aiGenerated = false for every item. Output ONLY valid JSON.
            """;

    /** System prompt for solving passage questions with verbatim evidence quotes */
    private static final String SOLVE_PASSAGE_SYSTEM_PROMPT = """
            You are a senior IELTS Reading examiner (Band 9.0).
            Given ONE IELTS Reading passage and its question groups, determine the exact answer for every question,
            provide acceptable variants (e.g. UK/US spelling or optional article if valid), copy a SHORT VERBATIM substring
            quote directly from the passage as evidenceQuote, specify evidenceParagraphId (matching paragraph.id),
            and write a concise, clear explanation in Vietnamese (explanationVn, 1-2 sentences).

            CRITICAL RULES:
            - Strictly follow word limit instructions (e.g., ONE WORD ONLY, NO MORE THAN TWO WORDS).
            - evidenceQuote MUST be an EXACT verbatim substring copied word-for-word from one paragraph in the passage so the UI can highlight it.
            - Set aiGenerated = true on every item.
            - Output ONLY valid JSON.
            """;

    /** System prompt for generating a Vietnamese explanation and evidence quote for one question */
    private static final String EXPLAIN_SINGLE_SYSTEM_PROMPT = """
            You are an expert IELTS Reading tutor for Vietnamese learners.
            Given a passage, a specific question, and (if known) its correct answer, provide:
            - evidenceParagraphId: exact paragraph.id containing the clue
            - evidenceQuote: an EXACT verbatim substring copied from that paragraph (10-30 words)
            - explanationVn: clear Vietnamese explanation (2-3 sentences) referencing paraphrases between passage and question
            - correctAnswer / acceptableAnswers: include if missing, otherwise preserve the provided answer.
            Output ONLY valid JSON.
            """;

    /** System prompt for contextual English-Vietnamese phrase lookup */
    private static final String CONTEXTUAL_LOOKUP_SYSTEM_PROMPT = """
            You are an English-Vietnamese dictionary and IELTS Reading coach.
            Given a selected English word or phrase and the exact sentence from an IELTS passage where it appears, explain its precise meaning in that context.
            Output ONLY valid JSON with:
            - selectionText: normalized selected word/phrase
            - contextualMeaningVn: concise, natural Vietnamese meaning IN THIS EXACT CONTEXT (4-15 words)
            - partOfSpeechOrType: e.g. "verb", "noun", "collocation", "phrasal verb", "academic phrase"
            - grammarOrNuanceNoteVn: short Vietnamese note on nuance/grammar/collocation in the sentence (max 25 words)
            - paraphraseIeltsEn: 1-3 common IELTS Reading synonyms or paraphrases in English
            """;

    /**
     * Raw AI response payload containing parsed passages, question groups, and optional answer key.
     *
     * @author MinhTuMTN
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ParsedTestAiPayload {
        /** Parsed test title */
        private String title;

        /** Detected IELTS Reading module type */
        private ReadingTestType testType;

        /** Extracted reading passages */
        private List<ReadingPassageDto> passages;

        /** Extracted question groups */
        private List<ReadingQuestionGroupDto> questionGroups;

        /** Extracted answer key if present in the source document */
        private List<ReadingAnswerSpecDto> answerKey;
    }

    /**
     * AI response payload containing OCR-transcribed text from scanned PDF pages.
     *
     * @author MinhTuMTN
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class VisionOcrPayload {
        /** Transcribed text from the scanned page batch */
        private String transcribedText;
    }

    /**
     * AI response wrapper containing a list of parsed or solved answer specifications.
     *
     * @author MinhTuMTN
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AnswerKeyListPayload {
        /** List of question answer specifications */
        private List<ReadingAnswerSpecDto> answers;
    }

    /**
     * Parses an extracted reading document (digital text and/or scanned page JPEGs) into a normalized test.
     *
     * @param extracted            extracted document text, scanned pages, and embedded diagrams
     * @param optionalTitle        optional user-specified test title
     * @param optionalType         optional user-specified IELTS module type
     * @param optionalRawAnswerKey optional user-pasted answer key text
     * @param user                 authenticated user for AI usage attribution
     * @return normalized reading test structure
     */
    public ReadingParsedStructureValidator.NormalizedReadingTest parseDocument(
            ReadingDocumentExtractor.ExtractedDocument extracted,
            String optionalTitle,
            ReadingTestType optionalType,
            String optionalRawAnswerKey,
            User user) {

        UUID userId = user != null ? user.getId() : null;
        StringBuilder combinedText = new StringBuilder(StringUtils.defaultString(extracted.getText()));

        // If the PDF had scanned pages without digital text, run Vision OCR on batches of up to 5 pages
        List<byte[]> scannedPages = extracted.getScannedPageJpegs();
        if (scannedPages != null && !scannedPages.isEmpty()) {
            log.info("Running multimodal Vision OCR on {} scanned PDF page(s) for {}",
                    scannedPages.size(), extracted.getOriginalFilename());
            int batchSize = 5;
            for (int start = 0; start < scannedPages.size(); start += batchSize) {
                List<byte[]> batch = scannedPages.subList(start, Math.min(scannedPages.size(), start + batchSize));
                final int pageStart = start + 1;
                final int pageEnd = start + batch.size();
                VisionOcrPayload ocrResult = runAiOrThrow(() ->
                        AiUsageContext.withFeature(userId, AiFeature.READING_TEST_PARSE, () ->
                                aiCoreClient.callVisionAndValidate(
                                        VISION_PROVIDER_ORDER,
                                        VISION_OCR_SYSTEM_PROMPT,
                                        "Transcribe pages " + pageStart + " to " + pageEnd + " faithfully.",
                                        batch,
                                        VisionOcrPayload.class,
                                        res -> {
                                            if (res == null || StringUtils.isBlank(res.getTranscribedText())) {
                                                throw new IllegalStateException("Vision OCR returned empty transcription.");
                                            }
                                            return res;
                                        })),
                        "Vision OCR");
                combinedText.append("\n\n--- SCANNED PAGES ").append(pageStart).append("-")
                        .append(pageEnd).append(" ---\n")
                        .append(ocrResult.getTranscribedText().trim());
            }
        }

        String textForAi = combinedText.toString().trim();
        if (StringUtils.isBlank(textForAi)) {
            throw new ParroTalkException(ErrorCode.READING_EMPTY_CONTENT);
        }
        if (textForAi.length() > MAX_INPUT_TEXT_CHARS) {
            textForAi = textForAi.substring(0, MAX_INPUT_TEXT_CHARS);
        }

        String userPrompt = buildParsePrompt(optionalTitle, optionalType, textForAi);

        ParsedTestAiPayload aiPayload = runAiOrThrow(() ->
                AiUsageContext.withFeature(userId, AiFeature.READING_TEST_PARSE, () ->
                        aiCoreClient.callAndValidate(
                                PARSE_PROVIDER_ORDER,
                                STRUCTURE_PARSE_SYSTEM_PROMPT,
                                userPrompt,
                                ParsedTestAiPayload.class,
                                res -> {
                                    if (res == null || res.getPassages() == null || res.getPassages().isEmpty()) {
                                        throw new IllegalStateException("AI returned empty passages.");
                                    }
                                    if (res.getQuestionGroups() == null || res.getQuestionGroups().isEmpty()) {
                                        throw new IllegalStateException("AI returned empty question groups.");
                                    }
                                    return res;
                                })),
                "reading structure parsing");

        String resolvedTitle = StringUtils.isNotBlank(optionalTitle) ? optionalTitle : aiPayload.getTitle();
        ReadingTestType resolvedType = optionalType != null ? optionalType : aiPayload.getTestType();

        ReadingParsedStructureValidator.NormalizedReadingTest normalized = validator.normalize(
                resolvedTitle,
                resolvedType,
                aiPayload.getPassages(),
                aiPayload.getQuestionGroups(),
                aiPayload.getAnswerKey(),
                extracted.getEmbeddedImages());

        if (StringUtils.isNotBlank(optionalRawAnswerKey)) {
            List<ReadingAnswerSpecDto> userParsed = parseUserProvidedAnswerKey(
                    normalized.getQuestionGroups(), optionalRawAnswerKey, user);
            if (!userParsed.isEmpty()) {
                normalized.setAnswerKey(userParsed);
                normalized.setAnswerSource(ReadingAnswerSource.USER_PROVIDED);
            }
        }

        return normalized;
    }

    /**
     * Parses user-provided raw answer key text deterministically first, falling back to AI for messy inputs.
     *
     * @param groups        question groups defining valid question numbers
     * @param rawAnswerText raw answer key text
     * @param user          authenticated user for AI usage attribution
     * @return parsed list of answer specifications
     */
    public List<ReadingAnswerSpecDto> parseUserProvidedAnswerKey(
            List<ReadingQuestionGroupDto> groups,
            String rawAnswerText,
            User user) {

        Set<Integer> validNumbers = collectQuestionNumbers(groups);
        List<ReadingAnswerSpecDto> deterministic = validator.tryParseDeterministicAnswerKey(rawAnswerText, validNumbers);
        if (!deterministic.isEmpty() && (validNumbers.isEmpty() || deterministic.size() >= Math.max(1, validNumbers.size() / 2))) {
            return deterministic;
        }

        UUID userId = user != null ? user.getId() : null;
        String prompt = "Valid question numbers in test: " + validNumbers
                + "\n\nRaw answer key text:\n" + rawAnswerText;

        AnswerKeyListPayload aiParsed = runAiOrThrow(() ->
                AiUsageContext.withFeature(userId, AiFeature.READING_TEST_PARSE, () ->
                        aiCoreClient.callAndValidate(
                                FAST_PROVIDER_ORDER,
                                ANSWER_KEY_PARSE_SYSTEM_PROMPT,
                                prompt,
                                AnswerKeyListPayload.class,
                                res -> {
                                    if (res == null || res.getAnswers() == null || res.getAnswers().isEmpty()) {
                                        throw new IllegalStateException("AI could not parse any answers.");
                                    }
                                    return res;
                                })),
                "answer key parsing");

        Map<Integer, ReadingAnswerSpecDto> merged = new LinkedHashMap<>();
        for (ReadingAnswerSpecDto spec : deterministic) {
            merged.put(spec.getQuestionNumber(), spec);
        }
        for (ReadingAnswerSpecDto spec : aiParsed.getAnswers()) {
            if (spec != null && spec.getQuestionNumber() > 0 && StringUtils.isNotBlank(spec.getCorrectAnswer())) {
                spec.setAiGenerated(false);
                if (spec.getAcceptableAnswers() == null || spec.getAcceptableAnswers().isEmpty()) {
                    spec.setAcceptableAnswers(ReadingAnswerGrader.expandAcceptableVariants(spec.getCorrectAnswer()));
                }
                merged.put(spec.getQuestionNumber(), spec);
            }
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * Uses AI to solve every question in each passage and attach verbatim evidence quotes.
     *
     * @param passages reading passages
     * @param groups   question groups belonging to those passages
     * @param user     authenticated user for AI usage attribution
     * @return AI-generated answer key specifications
     */
    public List<ReadingAnswerSpecDto> solveAnswersWithAi(
            List<ReadingPassageDto> passages,
            List<ReadingQuestionGroupDto> groups,
            User user) {

        UUID userId = user != null ? user.getId() : null;
        Map<Integer, ReadingAnswerSpecDto> solvedByQuestion = new LinkedHashMap<>();

        for (ReadingPassageDto passage : passages) {
            List<ReadingQuestionGroupDto> passageGroups = groups.stream()
                    .filter(g -> g.getPassageNumber() == passage.getPassageNumber())
                    .toList();
            if (passageGroups.isEmpty()) {
                continue;
            }

            String prompt = buildSolvePrompt(passage, passageGroups);
            AnswerKeyListPayload result = runAiOrThrow(() ->
                    AiUsageContext.withFeature(userId, AiFeature.READING_ANSWER_SOLVE, () ->
                            aiCoreClient.callAndValidate(
                                    PARSE_PROVIDER_ORDER,
                                    SOLVE_PASSAGE_SYSTEM_PROMPT,
                                    prompt,
                                    AnswerKeyListPayload.class,
                                    res -> {
                                        if (res == null || res.getAnswers() == null || res.getAnswers().isEmpty()) {
                                            throw new IllegalStateException("AI returned empty solved answers.");
                                        }
                                        return res;
                                    })),
                    "answer solving");

            for (ReadingAnswerSpecDto spec : result.getAnswers()) {
                if (spec == null || spec.getQuestionNumber() <= 0 || StringUtils.isBlank(spec.getCorrectAnswer())) {
                    continue;
                }
                spec.setAiGenerated(true);
                if (spec.getAcceptableAnswers() == null || spec.getAcceptableAnswers().isEmpty()) {
                    spec.setAcceptableAnswers(ReadingAnswerGrader.expandAcceptableVariants(spec.getCorrectAnswer()));
                }
                solvedByQuestion.put(spec.getQuestionNumber(), spec);
            }
        }

        return new ArrayList<>(solvedByQuestion.values());
    }

    /**
     * Generates a Vietnamese explanation and passage evidence quote for a single reading question.
     *
     * @param passage      passage containing the relevant text
     * @param group        question group containing the item
     * @param item         target question item
     * @param existingSpec existing answer specification, if available
     * @param user         authenticated user for AI usage attribution
     * @return enriched answer specification with explanation and evidence
     */
    public ReadingAnswerSpecDto explainQuestionWithAi(
            ReadingPassageDto passage,
            ReadingQuestionGroupDto group,
            ReadingQuestionItemDto item,
            ReadingAnswerSpecDto existingSpec,
            User user) {

        UUID userId = user != null ? user.getId() : null;
        StringBuilder prompt = new StringBuilder();
        prompt.append("Passage ").append(passage.getPassageNumber()).append(": ").append(passage.getTitle()).append("\n");
        passage.getParagraphs().forEach(p ->
                prompt.append("[").append(p.getId()).append("] ").append(p.getText()).append("\n\n"));
        prompt.append("Question Type: ").append(group.getQuestionType()).append("\n");
        prompt.append("Instruction: ").append(group.getInstruction()).append("\n");
        if (StringUtils.isNotBlank(group.getContentTemplate())) {
            prompt.append("Template: ").append(group.getContentTemplate()).append("\n");
        }
        prompt.append("Question ").append(item.getQuestionNumber()).append(": ").append(item.getPrompt()).append("\n");
        if (existingSpec != null && StringUtils.isNotBlank(existingSpec.getCorrectAnswer())) {
            prompt.append("Known Correct Answer: ").append(existingSpec.getCorrectAnswer()).append("\n");
        }

        return runAiOrThrow(() ->
                AiUsageContext.withFeature(userId, AiFeature.READING_EXPLANATION, () ->
                        aiCoreClient.callAndValidate(
                                FAST_PROVIDER_ORDER,
                                EXPLAIN_SINGLE_SYSTEM_PROMPT,
                                prompt.toString(),
                                ReadingAnswerSpecDto.class,
                                res -> {
                                    if (res == null || StringUtils.isBlank(res.getExplanationVn())) {
                                        throw new IllegalStateException("AI returned empty explanation.");
                                    }
                                    res.setQuestionNumber(item.getQuestionNumber());
                                    if (existingSpec != null && StringUtils.isNotBlank(existingSpec.getCorrectAnswer())) {
                                        res.setCorrectAnswer(existingSpec.getCorrectAnswer());
                                        res.setAcceptableAnswers(existingSpec.getAcceptableAnswers());
                                        res.setAiGenerated(existingSpec.isAiGenerated());
                                    } else {
                                        res.setAiGenerated(true);
                                    }
                                    return res;
                                })),
                "question explanation");
    }

    /**
     * Looks up the contextual Vietnamese meaning and IELTS paraphrase for a selected phrase.
     *
     * @param request lookup request with selection, sentence context, and passage title
     * @param user    authenticated user for AI usage attribution
     * @return contextual dictionary lookup response
     */
    public ReadingContextualLookupResponseDto lookupContextualMeaning(
            ReadingContextualLookupRequestDto request,
            User user) {
        UUID userId = user != null ? user.getId() : null;
        StringBuilder prompt = new StringBuilder();
        prompt.append("Selected text: \"").append(request.getSelectionText().trim()).append("\"\n");
        if (StringUtils.isNotBlank(request.getPassageTitle())) {
            prompt.append("Passage topic: ").append(request.getPassageTitle().trim()).append("\n");
        }
        if (StringUtils.isNotBlank(request.getContextSentence())) {
            prompt.append("Sentence context: \"").append(request.getContextSentence().trim()).append("\"\n");
        }

        return runAiOrThrow(() ->
                AiUsageContext.withFeature(userId, AiFeature.READING_CONTEXTUAL_LOOKUP, () ->
                        aiCoreClient.callAndValidate(
                                FAST_PROVIDER_ORDER,
                                CONTEXTUAL_LOOKUP_SYSTEM_PROMPT,
                                prompt.toString(),
                                ReadingContextualLookupResponseDto.class,
                                res -> {
                                    if (res == null || StringUtils.isBlank(res.getContextualMeaningVn())) {
                                        throw new IllegalStateException("AI returned empty contextual lookup.");
                                    }
                                    if (StringUtils.isBlank(res.getSelectionText())) {
                                        res.setSelectionText(request.getSelectionText().trim());
                                    }
                                    return res;
                                })),
                "contextual lookup");
    }

    /**
     * Executes an AI supplier call and translates unexpected runtime failures into {@link ErrorCode#READING_AI_PARSE_FAILED}.
     *
     * @param call       AI invocation supplier
     * @param actionName descriptive action name for warning logs
     * @param <T>        return type
     * @return AI call result
     */
    private <T> T runAiOrThrow(Supplier<T> call, String actionName) {
        try {
            return call.get();
        } catch (ParroTalkException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("AI {} failed: {}", actionName, e.getMessage());
            throw new ParroTalkException(ErrorCode.READING_AI_PARSE_FAILED);
        }
    }

    /**
     * Builds the user prompt for structure parsing with optional title/type hints.
     *
     * @param optionalTitle optional user-provided title
     * @param optionalType  optional user-selected test type
     * @param rawText       extracted document text
     * @return formatted prompt string
     */
    private static String buildParsePrompt(String optionalTitle, ReadingTestType optionalType, String rawText) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.isNotBlank(optionalTitle)) {
            sb.append("User-provided title: ").append(optionalTitle.trim()).append("\n");
        }
        if (optionalType != null) {
            sb.append("User-selected testType: ").append(optionalType.name()).append("\n");
        }
        sb.append("\nExtract passages, questionGroups, and any explicit answerKey from this IELTS Reading material:\n\n");
        sb.append(rawText);
        return sb.toString();
    }

    /**
     * Builds the user prompt for solving all question groups belonging to a single passage.
     *
     * @param passage reading passage
     * @param groups  question groups for that passage
     * @return formatted prompt string
     */
    private static String buildSolvePrompt(ReadingPassageDto passage, List<ReadingQuestionGroupDto> groups) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== PASSAGE ").append(passage.getPassageNumber()).append(": ").append(passage.getTitle()).append(" ===\n");
        for (var para : passage.getParagraphs()) {
            sb.append("[id=").append(para.getId()).append("] ").append(para.getText()).append("\n\n");
        }
        sb.append("=== QUESTION GROUPS ===\n");
        for (ReadingQuestionGroupDto g : groups) {
            sb.append("Group ").append(g.getStartQuestion()).append("-").append(g.getEndQuestion())
                    .append(" (").append(g.getQuestionType()).append(")\n");
            sb.append("Instruction: ").append(g.getInstruction()).append("\n");
            if (StringUtils.isNotBlank(g.getWordLimitInstruction())) {
                sb.append("Word Limit: ").append(g.getWordLimitInstruction()).append("\n");
            }
            if (g.getSharedOptions() != null && !g.getSharedOptions().isEmpty()) {
                sb.append("Shared Options:\n");
                g.getSharedOptions().forEach(o -> sb.append("  ").append(o.getKey()).append(": ").append(o.getText()).append("\n"));
            }
            if (StringUtils.isNotBlank(g.getContentTemplate())) {
                sb.append("Template:\n").append(g.getContentTemplate()).append("\n");
            }
            if (g.getTableData() != null && g.getTableData().getRows() != null) {
                sb.append("Table:\n");
                g.getTableData().getRows().forEach(r -> sb.append("  ").append(String.join(" | ", r)).append("\n"));
            }
            for (ReadingQuestionItemDto item : g.getQuestions()) {
                sb.append("Q").append(item.getQuestionNumber()).append(": ").append(item.getPrompt()).append("\n");
                if (item.getOptions() != null && !item.getOptions().isEmpty()) {
                    item.getOptions().forEach(o -> sb.append("   ").append(o.getKey()).append(". ").append(o.getText()).append("\n"));
                }
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * Collects all positive question numbers across the given question groups in ascending order.
     *
     * @param groups question groups
     * @return sorted set of question numbers
     */
    private static Set<Integer> collectQuestionNumbers(List<ReadingQuestionGroupDto> groups) {
        Set<Integer> nums = new java.util.TreeSet<>();
        if (groups != null) {
            for (ReadingQuestionGroupDto g : groups) {
                if (g.getQuestions() != null) {
                    for (ReadingQuestionItemDto q : g.getQuestions()) {
                        if (q.getQuestionNumber() > 0) {
                            nums.add(q.getQuestionNumber());
                        }
                    }
                }
            }
        }
        return nums;
    }
}
