package com.parrotalk.backend.service.listening;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.parrotalk.backend.ai.AiFeature;
import com.parrotalk.backend.ai.AiUsageContext;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.listening.ListeningAudioMode;
import com.parrotalk.backend.dto.listening.ListeningAnswerSpecDto;
import com.parrotalk.backend.dto.listening.ListeningContextualLookupRequestDto;
import com.parrotalk.backend.dto.listening.ListeningContextualLookupResponseDto;
import com.parrotalk.backend.dto.listening.ListeningDiagramAssetDto;
import com.parrotalk.backend.dto.listening.ListeningPartDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionGroupDto;
import com.parrotalk.backend.dto.listening.ListeningQuestionItemDto;
import com.parrotalk.backend.dto.listening.ListeningTranscriptSegmentDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.service.AiCoreClient;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * AI-powered IELTS Listening parser, answer key extractor/solver, evidence explainer,
 * and contextual dictionary lookup service.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ListeningParserAiService {

    private static final List<String> PARSE_PROVIDER_ORDER = List.of("gemini", "gemini-vocab", "groq");
    private static final List<String> FAST_PROVIDER_ORDER = List.of("groq", "gemini", "gemini-vocab");
    private static final int MAX_INPUT_TEXT_CHARS = 75_000;

    private final AiCoreClient aiCoreClient;
    private final ListeningParsedStructureValidator validator;

    private static final String STRUCTURE_PARSE_SYSTEM_PROMPT = """
            You are an expert IELTS Listening test digitizer and curriculum parser.
            Parse the raw IELTS Listening question sheet text (and optional transcript text) into clean JSON with:
            1. title: concise descriptive English title
            2. parts: array of 1–4 parts with { partNumber, title, subtitle, transcriptSegments: [{ id, speaker, text, startTime, endTime }] }
            3. questionGroups: array classified strictly into these ListeningQuestionType values:
               FORM_COMPLETION, NOTE_COMPLETION, TABLE_COMPLETION, SUMMARY_COMPLETION, SENTENCE_COMPLETION,
               FLOW_CHART_COMPLETION, SHORT_ANSWER, MULTIPLE_CHOICE_SINGLE, MULTIPLE_CHOICE_MULTIPLE,
               MATCHING, MAP_PLAN_DIAGRAM_LABELLING
            4. answerKey: ONLY if explicitly present in the document; otherwise return []

            STRICT RULES:
            - For FORM_COMPLETION, NOTE_COMPLETION, SUMMARY_COMPLETION, SENTENCE_COMPLETION:
              put the template text into contentTemplate with canonical {{N}} blank markers, and list every question item in questions.
            - For TABLE_COMPLETION: populate tableData (headers + rows with {{N}} markers) AND list each question item in questions.
            - For FLOW_CHART_COMPLETION: populate flowChartSteps ([{ id, title, content }] with {{N}} markers) AND optional sharedOptions if word bank is provided.
            - For MATCHING and MAP_PLAN_DIAGRAM_LABELLING: put shared list of options into sharedOptions as { "key": "A", "text": "..." }.
            - For MULTIPLE_CHOICE_MULTIPLE (e.g. "Choose TWO letters, A-E" for Q24-25):
              create one question item per number, copy shared options, set maxSelections = 2, and set linkedQuestionNumbers = [24, 25].
            - Never invent answers when no Answer Key section is present. Return ONLY valid JSON without markdown fences.
            """;

    private static final String ANSWER_KEY_PARSE_SYSTEM_PROMPT = """
            Extract IELTS Listening answer keys from raw user text into JSON with field "answers": array of
            { questionNumber, correctAnswer, acceptableAnswers, aiGenerated: false }.
            Keep parenthetical optional words e.g. "(the) library" and slash alternatives e.g. "15 / fifteen".
            Output ONLY valid JSON.
            """;

    private static final String SOLVE_PART_SYSTEM_PROMPT = """
            You are a senior IELTS Listening examiner (Band 9.0).
            Given ONE IELTS Listening Part transcript (with segment IDs and timestamps) and its question groups,
            determine the exact answer for every question, provide acceptable variants (UK/US spelling, number/digit if applicable),
            copy a short VERBATIM quote from the transcript as evidenceQuote, set evidenceSegmentId and evidenceTimestampSec
            matching the segment where the answer appears, and write a concise Vietnamese explanation (explanationVn, 1–2 sentences).
            Strictly obey word limit instructions. Set aiGenerated = true on every item.
            Return ONLY valid JSON with field "answers".
            """;

    private static final String EXPLAIN_SINGLE_SYSTEM_PROMPT = """
            You are an expert IELTS Listening tutor for Vietnamese learners.
            Given a Part transcript (with segment IDs and timestamps), a specific question, and its correct answer (if known), return JSON:
            - questionNumber
            - evidenceSegmentId: exact segment id containing the clue
            - evidenceTimestampSec: startTime of that segment
            - evidenceQuote: verbatim substring from that segment
            - explanationVn: clear Vietnamese explanation (2–3 sentences) highlighting paraphrases and distractors
            - correctAnswer / acceptableAnswers: preserve provided answer if present
            Output ONLY valid JSON.
            """;

    private static final String CONTEXTUAL_LOOKUP_SYSTEM_PROMPT = """
            You are an English-Vietnamese dictionary and IELTS Listening coach.
            Given a selected English word or phrase and its surrounding sentence, output ONLY valid JSON:
            - selectionText
            - contextualMeaningVn (4–15 words in Vietnamese)
            - partOfSpeechOrType (e.g. noun, verb, collocation, phrasal verb)
            - grammarOrNuanceNoteVn (short Vietnamese nuance/pronunciation/paraphrase note, max 25 words)
            - paraphraseIeltsEn (1–3 common IELTS synonyms/paraphrases)
            """;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ParsedTestAiPayload {
        private String title;
        private List<ListeningPartDto> parts = new ArrayList<>();
        private List<ListeningQuestionGroupDto> questionGroups = new ArrayList<>();
        private List<ListeningAnswerSpecDto> answerKey = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AnswerListAiPayload {
        private List<ListeningAnswerSpecDto> answers = new ArrayList<>();
    }

    public ListeningParsedStructureValidator.NormalizedListeningTest parseStructureFromDocument(
            String optionalTitle,
            ListeningAudioMode audioMode,
            String audioUrl,
            int audioDurationSeconds,
            String rawQuestionText,
            String rawTranscript,
            String rawAnswerKey,
            List<ListeningDiagramAssetDto> extractedImages,
            User user) {

        String trimmedText = StringUtils.left(StringUtils.defaultString(rawQuestionText).trim(), MAX_INPUT_TEXT_CHARS);
        StringBuilder prompt = new StringBuilder();
        if (StringUtils.isNotBlank(optionalTitle)) {
            prompt.append("User-provided title: ").append(optionalTitle.trim()).append("\n");
        }
        prompt.append("\n=== QUESTION SHEET TEXT ===\n").append(trimmedText).append("\n");
        if (StringUtils.isNotBlank(rawTranscript)) {
            prompt.append("\n=== TRANSCRIPT ===\n")
                    .append(StringUtils.left(rawTranscript.trim(), MAX_INPUT_TEXT_CHARS))
                    .append("\n");
        }
        if (StringUtils.isNotBlank(rawAnswerKey)) {
            prompt.append("\n=== ANSWER KEY ===\n").append(rawAnswerKey.trim()).append("\n");
        }

        UUID userId = user != null ? user.getId() : null;
        ParsedTestAiPayload parsed = runAiOrThrow(() ->
                        AiUsageContext.withFeature(userId, AiFeature.LISTENING_TEST_PARSE, () ->
                                aiCoreClient.callAndValidate(
                                        PARSE_PROVIDER_ORDER,
                                        STRUCTURE_PARSE_SYSTEM_PROMPT,
                                        prompt.toString(),
                                        ParsedTestAiPayload.class,
                                        res -> {
                                            if (res == null || res.getQuestionGroups() == null || res.getQuestionGroups().isEmpty()) {
                                                throw new IllegalStateException("AI returned no question groups.");
                                            }
                                            return res;
                                        })),
                "listening structure parse");

        List<ListeningAnswerSpecDto> mergedAnswers = parsed.getAnswerKey() != null
                ? new ArrayList<>(parsed.getAnswerKey())
                : new ArrayList<>();
        if (StringUtils.isNotBlank(rawAnswerKey)) {
            List<ListeningAnswerSpecDto> det = validator.parseAnswerKeyDeterministically(rawAnswerKey);
            if (!det.isEmpty()) {
                mergedAnswers = det;
            }
        }

        return validator.normalize(
                StringUtils.isNotBlank(optionalTitle) ? optionalTitle : parsed.getTitle(),
                audioMode,
                audioUrl,
                audioDurationSeconds,
                parsed.getParts(),
                parsed.getQuestionGroups(),
                mergedAnswers,
                extractedImages);
    }

    public List<ListeningAnswerSpecDto> parseAnswerKeyText(String rawAnswerKey, User user) {
        List<ListeningAnswerSpecDto> deterministic = validator.parseAnswerKeyDeterministically(rawAnswerKey);
        if (!deterministic.isEmpty()) {
            return validator.normalizeAnswerKey(deterministic);
        }
        UUID userId = user != null ? user.getId() : null;
        AnswerListAiPayload payload = runAiOrThrow(() ->
                        AiUsageContext.withFeature(userId, AiFeature.LISTENING_TEST_PARSE, () ->
                                aiCoreClient.callAndValidate(
                                        FAST_PROVIDER_ORDER,
                                        ANSWER_KEY_PARSE_SYSTEM_PROMPT,
                                        rawAnswerKey.trim(),
                                        AnswerListAiPayload.class,
                                        res -> {
                                            if (res == null || res.getAnswers() == null || res.getAnswers().isEmpty()) {
                                                throw new IllegalStateException("AI returned empty answer key.");
                                            }
                                            return res;
                                        })),
                "listening answer key parse");
        return validator.normalizeAnswerKey(payload.getAnswers());
    }

    public List<ListeningAnswerSpecDto> solveAnswersFromTranscript(
            ListeningPartDto part,
            List<ListeningQuestionGroupDto> groups,
            User user) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("=== PART ").append(part.getPartNumber()).append(": ").append(part.getTitle()).append(" ===\n");
        if (part.getTranscriptSegments() != null) {
            for (ListeningTranscriptSegmentDto seg : part.getTranscriptSegments()) {
                prompt.append("[id=").append(seg.getId())
                        .append(", t=").append(seg.getStartTime()).append("s] ")
                        .append(seg.getSpeaker() != null ? seg.getSpeaker() + ": " : "")
                        .append(seg.getText()).append("\n");
            }
        }
        prompt.append("\n=== QUESTIONS ===\n");
        for (ListeningQuestionGroupDto g : groups) {
            prompt.append("Group ").append(g.getStartQuestion()).append("-").append(g.getEndQuestion())
                    .append(" (").append(g.getQuestionType()).append(") ").append(g.getInstruction()).append("\n");
            if (StringUtils.isNotBlank(g.getWordLimitInstruction())) {
                prompt.append("Limit: ").append(g.getWordLimitInstruction()).append("\n");
            }
            if (g.getSharedOptions() != null && !g.getSharedOptions().isEmpty()) {
                g.getSharedOptions().forEach(o -> prompt.append("  ").append(o.getKey()).append(": ").append(o.getText()).append("\n"));
            }
            if (g.getContentTemplate() != null) {
                prompt.append("Template:\n").append(g.getContentTemplate()).append("\n");
            }
            for (ListeningQuestionItemDto q : g.getQuestions()) {
                prompt.append("Q").append(q.getQuestionNumber()).append(": ").append(q.getPrompt()).append("\n");
            }
        }

        UUID userId = user != null ? user.getId() : null;
        AnswerListAiPayload payload = runAiOrThrow(() ->
                        AiUsageContext.withFeature(userId, AiFeature.LISTENING_ANSWER_SOLVE, () ->
                                aiCoreClient.callAndValidate(
                                        PARSE_PROVIDER_ORDER,
                                        SOLVE_PART_SYSTEM_PROMPT,
                                        prompt.toString(),
                                        AnswerListAiPayload.class,
                                        res -> {
                                            if (res == null || res.getAnswers() == null || res.getAnswers().isEmpty()) {
                                                throw new IllegalStateException("AI returned no answers for part.");
                                            }
                                            res.getAnswers().forEach(a -> a.setAiGenerated(true));
                                            return res;
                                        })),
                "listening solve part");
        return validator.normalizeAnswerKey(payload.getAnswers());
    }

    public ListeningAnswerSpecDto explainSingleQuestion(
            ListeningPartDto part,
            ListeningQuestionGroupDto group,
            ListeningQuestionItemDto item,
            ListeningAnswerSpecDto existingSpec,
            User user) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("=== PART ").append(part.getPartNumber()).append(": ").append(part.getTitle()).append(" ===\n");
        if (part.getTranscriptSegments() != null) {
            for (ListeningTranscriptSegmentDto seg : part.getTranscriptSegments()) {
                prompt.append("[id=").append(seg.getId())
                        .append(", t=").append(seg.getStartTime()).append("s] ")
                        .append(seg.getSpeaker() != null ? seg.getSpeaker() + ": " : "")
                        .append(seg.getText()).append("\n");
            }
        }
        prompt.append("\nQuestion Type: ").append(group.getQuestionType()).append("\n");
        prompt.append("Instruction: ").append(group.getInstruction()).append("\n");
        prompt.append("Question ").append(item.getQuestionNumber()).append(": ").append(item.getPrompt()).append("\n");
        if (existingSpec != null && StringUtils.isNotBlank(existingSpec.getCorrectAnswer())) {
            prompt.append("Correct Answer: ").append(existingSpec.getCorrectAnswer()).append("\n");
        }

        UUID userId = user != null ? user.getId() : null;
        return runAiOrThrow(() ->
                        AiUsageContext.withFeature(userId, AiFeature.LISTENING_EXPLANATION, () ->
                                aiCoreClient.callAndValidate(
                                        FAST_PROVIDER_ORDER,
                                        EXPLAIN_SINGLE_SYSTEM_PROMPT,
                                        prompt.toString(),
                                        ListeningAnswerSpecDto.class,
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
                "listening question explanation");
    }

    public ListeningContextualLookupResponseDto lookupContextualMeaning(
            ListeningContextualLookupRequestDto request,
            User user) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("Selected text: \"").append(request.getSelectionText().trim()).append("\"\n");
        if (StringUtils.isNotBlank(request.getPartTitle())) {
            prompt.append("Part topic: ").append(request.getPartTitle().trim()).append("\n");
        }
        if (StringUtils.isNotBlank(request.getContextSentence())) {
            prompt.append("Sentence context: \"").append(request.getContextSentence().trim()).append("\"\n");
        }
        UUID userId = user != null ? user.getId() : null;
        return runAiOrThrow(() ->
                        AiUsageContext.withFeature(userId, AiFeature.LISTENING_CONTEXTUAL_LOOKUP, () ->
                                aiCoreClient.callAndValidate(
                                        FAST_PROVIDER_ORDER,
                                        CONTEXTUAL_LOOKUP_SYSTEM_PROMPT,
                                        prompt.toString(),
                                        ListeningContextualLookupResponseDto.class,
                                        res -> {
                                            if (res == null || StringUtils.isBlank(res.getContextualMeaningVn())) {
                                                throw new IllegalStateException("AI returned empty contextual lookup.");
                                            }
                                            if (StringUtils.isBlank(res.getSelectionText())) {
                                                res.setSelectionText(request.getSelectionText().trim());
                                            }
                                            return res;
                                        })),
                "listening contextual lookup");
    }

    private <T> T runAiOrThrow(Supplier<T> call, String actionName) {
        try {
            return call.get();
        } catch (ParroTalkException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("AI {} failed: {}", actionName, e.getMessage());
            throw new ParroTalkException(ErrorCode.LISTENING_AI_PARSE_FAILED);
        }
    }
}
