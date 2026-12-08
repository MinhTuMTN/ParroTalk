package com.parrotalk.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.VocabularyDataSource;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.lookup.AiOutcome;
import com.parrotalk.backend.dto.lookup.CrawlResponse;
import com.parrotalk.backend.dto.lookup.CrawledPayloadSnapshot;
import com.parrotalk.backend.dto.lookup.CrawledPronunciation;
import com.parrotalk.backend.dto.lookup.CurationResult;
import com.parrotalk.backend.dto.lookup.PromptPhraseInput;
import com.parrotalk.backend.dto.lookup.PromptSenseInput;
import com.parrotalk.backend.dto.lookup.PromptSnapshot;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse;
import com.parrotalk.backend.util.WordNormalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Orchestrates AI curation for raw database or freshly crawled dictionary entries into learner-friendly
 * Vietnamese summaries using a single LLM call, delegating all Spring Data JPA reads/writes to
 * {@link VocabularyLookupCurationPersistenceService} so LLM network calls remain outside DB transactions.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VocabularyLookupCurationService {

    /** Maximum number of senses included in a curation prompt */
    static final int MAX_PROMPT_SENSES = VocabularyLookupCurationPersistenceService.MAX_PROMPT_SENSES;

    /** Maximum number of idioms included in a curation prompt */
    static final int MAX_PROMPT_IDIOMS = VocabularyLookupCurationPersistenceService.MAX_PROMPT_IDIOMS;

    /** Maximum number of phrasal verbs included in a curation prompt */
    static final int MAX_PROMPT_PHRASAL_VERBS = VocabularyLookupCurationPersistenceService.MAX_PROMPT_PHRASAL_VERBS;

    /** Maximum number of recommended senses allowed per vocabulary */
    static final int MAX_RECOMMENDED_SENSES = VocabularyLookupCurationPersistenceService.MAX_RECOMMENDED_SENSES;

    /** Maximum number of recommended idioms or phrasal verbs allowed per vocabulary */
    static final int MAX_RECOMMENDED_PHRASES = VocabularyLookupCurationPersistenceService.MAX_RECOMMENDED_PHRASES;

    /** Maximum number of raw crawled examples retained per sense */
    private static final int MAX_CRAWLED_EXAMPLES = 3;

    /** Default ordered AI provider fallback chain */
    private static final List<String> DEFAULT_PROVIDER_ORDER = List.of("gemini-vocab", "gemini", "groq");

    /** System prompt guiding English-Vietnamese lexicographical curation and strict JSON output */
    private static final String CURATION_SYSTEM_PROMPT = """
            You are an expert English-Vietnamese lexicographer for IELTS and general English learners.

            Given a target word, candidate senses (indexed 0..N-1), optional possibleDuplicates hints,
            optional idioms, phrasal verbs, Merriam-Webster synonym/antonym/related-word groups, and allowedTopics:

            1. Provide concise, natural Vietnamese `commonMeaningVn`, prioritizing common modern meanings.

            2. Provide `wordForms`: lowercase, unique inflected or derived forms only.
               Exclude the original word, synonyms, and unrelated words.

            3. Deduplication rule (inspect ALL input senses 0..N-1):
               - If two senses describe the same meaning (including UK/US spelling variants or paraphrased
                 wording across dictionaries, consulting `possibleDuplicates` hints if provided), keep the
                 clearest, most informative sense as canonical and mark the redundant sense with:
                 `"duplicateOfIndex": <canonical_index>`, `"recommended": false`, `"priorityOrder": 100`.
               - NEVER merge genuinely distinct meanings (e.g., school pupil vs. art/music pupil vs. eye pupil).

            4. Select up to 4 most useful non-duplicate senses (fewer if appropriate), prioritizing frequency
               and practical relevance:
               - Preserve original `index`; never invent or omit input senses.
               - Set selected senses to `recommended: true`, `priorityOrder: 1..4`.
               - Provide accurate `definitionVn` and concise `usageContextVn`.
               - Provide 2 bilingual examples: primary `exampleEn`/`exampleVn`, plus one pair in
                 `extraExamples: [{"en": "...", "vn": "..."}]`.
               - No forced quotas for lexical relations — ALWAYS prefer `[]` over fabricating weak or unnatural items:
                 * `collocations`: up to 4 natural, high-frequency learner phrases (`[{"phrase": "...", "meaningVn": "..."}]`).
                   Never output awkward grammatical constructions (e.g., `"pupil of a teacher"`).
                 * `synonyms`: up to 4 words truly interchangeable in this specific sense (`[{"word": "...", "meaningVn": "..."}]`).
                 * `antonyms`: up to 3 genuine opposites only (`[{"word": "...", "meaningVn": "..."}]`).
                   Return `[]` when none exist (e.g., concrete nouns like body parts).
                 * `relatedWords`: up to 4 same-semantic-field / domain terms that are NOT synonyms or antonyms
                   (`[{"word": "...", "meaningVn": "..."}]`, e.g., `iris`, `cornea` for eye `pupil`;
                   `master`, `mentor` for student `pupil`).
               - Set appropriate `cefrLevel` (A1-C2).
               - Set `topic` to an exact value from `allowedTopics`, or null.

            5. For all remaining non-recommended senses:
               - Set `recommended: false`, `priorityOrder: 100`.
               - Provide concise `definitionVn`, one bilingual example (`exampleEn`/`exampleVn`), and valid `topic`.

            6. For `idioms` and `phrasalVerbs`:
               - Recommend the 1-3 most useful items (`recommended: true`) when available.
               - Provide natural `definitionVn`, `usageContextVn`, `exampleEn`, and `exampleVn`.
               - Mark remaining items as `recommended: false` with concise `definitionVn`.

            7. Natural Vietnamese translation rules:
               - Translate every definition, collocation, synonym, antonym, and related word in the exact context
                 of the sense using standard, idiomatic Vietnamese terminology (e.g., `pupil dilation` -> `giãn đồng tử`,
                 `iris` -> `mống mắt`, `cornea` -> `giác mạc`, `apprentice` -> `người học việc`).
               - NEVER produce literal word-by-word calques (e.g., `phóng đại lỗ mống`, `đoạn lục giác`,
                 `điểm mạc`, or `đào tạo` for a person noun).

            8. Accuracy rules:
               - Never invent senses or linguistic information.
               - Synonyms must fit the specific sense; antonyms must be genuine opposites; relatedWords must not
                 overlap with synonyms or antonyms.
               - Collocations and examples must be natural and grammatically correct.
               - Return fewer items or `[]` rather than fabricate information.

            Output ONLY valid JSON matching VocabCurationAiResponse. No Markdown.
            """;

    /** Core AI client supporting multi-provider fallback and key rotation */
    private final AiCoreClient aiCoreClient;

    /** JSON serializer for prompt payloads */
    private final ObjectMapper objectMapper;

    /** Normalizer for canonical vocabulary keys */
    private final WordNormalizer wordNormalizer;

    /** Transactional JPA persistence service for reading snapshots and persisting curations */
    private final VocabularyLookupCurationPersistenceService persistenceService;

    /** Ordered AI provider fallback chain configured via application properties */
    @Value("${application.vocab-lookup.provider-order:gemini-vocab,gemini,groq}")
    private List<String> providerOrder = DEFAULT_PROVIDER_ORDER;

    /**
     * Curates an existing raw database vocabulary entry in-place, preserving all existing UUIDs.
     *
     * @param vocabularyId target vocabulary UUID
     * @return {@link CurationResult} indicating curation outcome
     */
    public CurationResult curateExistingVocabulary(UUID vocabularyId) {
        PromptSnapshot snapshot = persistenceService.loadPromptSnapshotFromDb(vocabularyId);
        if (snapshot.alreadyCurated()) {
            return new CurationResult(snapshot.vocabularyId(), true, null);
        }

        AiOutcome aiOutcome = callCurationAi(snapshot.promptPayload());
        return persistenceService.persistExistingVocabularyCuration(vocabularyId, aiOutcome);
    }

    /**
     * Curates and persists a freshly crawled word ({@code status=SUCCESS}).
     * On total LLM failure, persists the raw crawled data with {@code isAiCurated = false}.
     *
     * @param normalizedWord normalized lookup word
     * @param crawlResponse  crawler response containing raw dictionary payload
     * @return {@link CurationResult} indicating persistence and curation outcome
     */
    public CurationResult curateAndPersistCrawledWord(String normalizedWord, CrawlResponse crawlResponse) {
        CrawledPayloadSnapshot crawled = parseCrawledPayload(normalizedWord, crawlResponse);
        List<String> allowedTopicNames = persistenceService.loadAllowedTopicNames();

        Map<String, Object> promptPayload = persistenceService.buildPromptPayload(
                crawled.word(),
                crawled.wordForms(),
                crawled.senses().stream().limit(MAX_PROMPT_SENSES).toList(),
                crawled.idioms().stream().limit(MAX_PROMPT_IDIOMS).toList(),
                crawled.phrasalVerbs().stream().limit(MAX_PROMPT_PHRASAL_VERBS).toList(),
                crawled.mwGroups(),
                allowedTopicNames
        );

        AiOutcome aiOutcome = callCurationAi(promptPayload);
        return persistenceService.persistCrawledVocabularyCuration(crawled, aiOutcome);
    }

    /**
     * Invokes the configured AI provider chain with the serialized curation prompt payload.
     *
     * @param promptPayload structured prompt payload map
     * @return {@link AiOutcome} containing parsed response or failure marker
     */
    private AiOutcome callCurationAi(Map<String, Object> promptPayload) {
        List<String> effectiveProviders = (providerOrder != null && !providerOrder.isEmpty())
                ? providerOrder
                : DEFAULT_PROVIDER_ORDER;
        try {
            String userPrompt = objectMapper.writeValueAsString(promptPayload);
            AiCallResult<VocabCurationAiResponse> result = com.parrotalk.backend.ai.AiUsageContext.withFeature(
                    com.parrotalk.backend.ai.AiFeature.VOCABULARY_LOOKUP_CURATION,
                    () -> aiCoreClient.callAndValidateWithMetadata(
                            effectiveProviders,
                            CURATION_SYSTEM_PROMPT,
                            userPrompt,
                            VocabCurationAiResponse.class,
                            resp -> {
                                if (resp == null) {
                                    throw new IllegalArgumentException("AI returned null curation response");
                                }
                                return resp;
                            }
                    ));
            return new AiOutcome(true, result.data(), result.providerModel());
        } catch (Exception ex) {
            log.warn("Vocabulary lookup AI curation failed across providers {}: {}", effectiveProviders, ex.getMessage());
            return new AiOutcome(false, null, null);
        }
    }

    /**
     * Parses a raw {@link CrawlResponse} JSON payload into a strongly-typed {@link CrawledPayloadSnapshot}.
     *
     * @param searchedNormalizedWord normalized word originally searched by the user
     * @param crawlResponse          crawler HTTP response
     * @return parsed {@link CrawledPayloadSnapshot}
     */
    private CrawledPayloadSnapshot parseCrawledPayload(String searchedNormalizedWord, CrawlResponse crawlResponse) {
        JsonNode payload = crawlResponse.payload();
        String word = StringUtils.isNotBlank(crawlResponse.word())
                ? crawlResponse.word().trim()
                : searchedNormalizedWord;
        String canonicalNormalized = wordNormalizer.normalize(word);
        if (StringUtils.isBlank(canonicalNormalized)) {
            canonicalNormalized = searchedNormalizedWord;
        }
        VocabularyDataSource dataSource = resolveDataSource(crawlResponse.dataSource());

        // Collect word forms from crawler payload and preserve searched alias when different from canonical headword
        LinkedHashSet<String> wordFormsSet = new LinkedHashSet<>();
        VocabularyLookupCurationPersistenceService.readWordFormStrings(payload != null ? payload.path("wordForms") : null)
                .forEach(f -> VocabularyLookupCurationPersistenceService.addLowerForm(wordFormsSet, f));
        if (StringUtils.isNotBlank(searchedNormalizedWord)
                && !searchedNormalizedWord.trim().equalsIgnoreCase(canonicalNormalized)) {
            VocabularyLookupCurationPersistenceService.addLowerForm(wordFormsSet, searchedNormalizedWord);
        }
        List<String> wordForms = new ArrayList<>(wordFormsSet);

        // Parse pronunciations
        List<CrawledPronunciation> pronunciations = new ArrayList<>();
        if (payload != null && payload.path("pronunciations").isArray()) {
            for (JsonNode p : payload.path("pronunciations")) {
                String accent = p.path("accent").asText("").trim();
                if (StringUtils.isNotBlank(accent)) {
                    pronunciations.add(new CrawledPronunciation(
                            accent.toUpperCase(Locale.ROOT),
                            StringUtils.trimToNull(p.path("ipa").asText(null)),
                            StringUtils.trimToNull(p.path("audioUrl").asText(null))
                    ));
                }
            }
        }

        // Parse candidate senses
        List<PromptSenseInput> senses = new ArrayList<>();
        if (payload != null && payload.path("senses").isArray()) {
            int idx = 0;
            for (JsonNode s : payload.path("senses")) {
                String defEn = s.path("definitionEn").asText("").trim();
                if (StringUtils.isBlank(defEn)) {
                    continue;
                }
                List<String> crawledExamples = readBoundedExamples(
                        s.path("examplesEn"),
                        s.path("exampleEn").asText(null),
                        MAX_CRAWLED_EXAMPLES);
                String primaryExampleEn = crawledExamples.isEmpty() ? null : crawledExamples.get(0);
                List<String> extraExamplesEn = crawledExamples.size() > 1
                        ? List.copyOf(crawledExamples.subList(1, crawledExamples.size()))
                        : List.of();
                senses.add(new PromptSenseInput(
                        idx++,
                        StringUtils.trimToNull(s.path("partOfSpeech").asText(null)),
                        StringUtils.trimToNull(s.path("cefrLevel").asText(null)),
                        defEn,
                        StringUtils.trimToNull(StringUtils.firstNonBlank(
                                s.path("definitionVi").asText(null),
                                s.path("definitionVn").asText(null))),
                        primaryExampleEn,
                        extraExamplesEn,
                        VocabularyLookupCurationPersistenceService.readWordFormStrings(s.path("synonyms")),
                        VocabularyLookupCurationPersistenceService.readWordFormStrings(s.path("antonyms")),
                        VocabularyLookupCurationPersistenceService.readWordFormStrings(s.path("collocations")),
                        StringUtils.trimToNull(s.path("topic").asText(null))
                ));
            }
        }

        // Parse idioms
        List<PromptPhraseInput> idioms = new ArrayList<>();
        if (payload != null && payload.path("idioms").isArray()) {
            int idx = 0;
            for (JsonNode node : payload.path("idioms")) {
                String phrase = node.path("phrase").asText("").trim();
                if (StringUtils.isNotBlank(phrase)) {
                    idioms.add(new PromptPhraseInput(
                            idx++,
                            phrase,
                            StringUtils.trimToNull(node.path("definitionEn").asText(null)),
                            StringUtils.trimToNull(node.path("exampleEn").asText(null))
                    ));
                }
            }
        }

        // Parse phrasal verbs
        List<PromptPhraseInput> phrasalVerbs = new ArrayList<>();
        if (payload != null && payload.path("phrasalVerbs").isArray()) {
            int idx = 0;
            for (JsonNode node : payload.path("phrasalVerbs")) {
                String phrase = node.path("phrase").asText("").trim();
                if (StringUtils.isNotBlank(phrase)) {
                    phrasalVerbs.add(new PromptPhraseInput(
                            idx++,
                            phrase,
                            StringUtils.trimToNull(node.path("definitionEn").asText(null)),
                            StringUtils.trimToNull(node.path("exampleEn").asText(null))
                    ));
                }
            }
        }

        // Parse Merriam-Webster sense synonym/antonym groups
        List<Map<String, Object>> mwGroups = new ArrayList<>();
        if (payload != null && payload.path("mwSenseSynAntGroups").isArray()) {
            for (JsonNode g : payload.path("mwSenseSynAntGroups")) {
                Map<String, Object> group = new LinkedHashMap<>();
                group.put("partOfSpeech", g.path("partOfSpeech").asText(""));
                group.put("senseDefinition", g.path("senseDefinition").asText(""));
                group.put("synonyms", VocabularyLookupCurationPersistenceService.readWordFormStrings(g.path("synonyms")));
                group.put("antonyms", VocabularyLookupCurationPersistenceService.readWordFormStrings(g.path("antonyms")));
                group.put("relatedWords", VocabularyLookupCurationPersistenceService.readWordFormStrings(g.path("relatedWords")));
                mwGroups.add(group);
            }
        }

        return new CrawledPayloadSnapshot(
                word, canonicalNormalized, dataSource, wordForms, pronunciations, senses, idioms, phrasalVerbs, mwGroups);
    }

    /**
     * Resolves a crawler {@code dataSource} string into {@link VocabularyDataSource}.
     *
     * @param rawDataSource raw data source string
     * @return resolved {@link VocabularyDataSource}, defaulting to {@link VocabularyDataSource#OXFORD_MW_HYBRID}
     */
    private static VocabularyDataSource resolveDataSource(String rawDataSource) {
        if (StringUtils.isBlank(rawDataSource)) {
            return VocabularyDataSource.OXFORD_MW_HYBRID;
        }
        try {
            return VocabularyDataSource.valueOf(rawDataSource.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return VocabularyDataSource.OXFORD_MW_HYBRID;
        }
    }

    /**
     * Reads up to {@code limit} unique non-blank English examples from the crawler payload.
     *
     * @param examplesEnNode    JSON array of example sentences
     * @param fallbackExampleEn single fallback example sentence
     * @param limit             maximum number of examples to retain
     * @return ordered list of unique example sentences
     */
    private static List<String> readBoundedExamples(JsonNode examplesEnNode, String fallbackExampleEn, int limit) {
        LinkedHashSet<String> examples = new LinkedHashSet<>();
        if (examplesEnNode != null && examplesEnNode.isArray()) {
            for (JsonNode n : examplesEnNode) {
                String txt = n.asText("").trim();
                if (StringUtils.isNotBlank(txt)) {
                    examples.add(txt);
                    if (examples.size() >= limit) {
                        break;
                    }
                }
            }
        }
        if (examples.isEmpty() && StringUtils.isNotBlank(fallbackExampleEn)) {
            examples.add(fallbackExampleEn.trim());
        }
        return new ArrayList<>(examples);
    }
}
