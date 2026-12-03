package com.parrotalk.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.VocabularyDataSource;
import com.parrotalk.backend.dto.enrichment.AiEnrichedSenseItem;
import com.parrotalk.backend.dto.enrichment.AiEnrichmentResponse;
import com.parrotalk.backend.entity.VocabularySense;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Orchestrates AI enrichment of asynchronous vocabulary crawl results while delegating all
 * transactional database reads and writes to {@link VocabularyEnrichmentPersistenceService}.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VocabularyEnrichmentAiService {

    /** CEFR levels auto-selected by default for newly added vocabulary items */
    private static final Set<String> AUTO_SELECT_CEFR_LEVELS = Set.of("A1", "A2", "B1", "B2");

    /** Crawl message status values */
    private static final String STATUS_FAILED = "FAILED";
    private static final String STATUS_NOT_FOUND = "NOT_FOUND";

    /** Default values used in fallback enrichment */
    private static final String DEFAULT_PART_OF_SPEECH = "noun";
    private static final String DEFAULT_CEFR_LEVEL = "B1";
    private static final String DEFAULT_CRAWLER_ERROR = "Crawler error";

    /** JSON field names used when parsing crawl result messages */
    private static final String KEY_WORD = "word";
    private static final String KEY_STATUS = "status";
    private static final String KEY_DATA_SOURCE = "dataSource";
    private static final String KEY_LIST_ITEM_ID = "listItemId";
    private static final String KEY_LIST_ID = "listId";
    private static final String KEY_PAYLOAD = "payload";
    private static final String KEY_ERROR = "error";

    /** System prompt instructing the LLM on bilingual dictionary enrichment */
    private static final String ENRICH_SYSTEM_PROMPT = """
            You are an expert English-Vietnamese lexicographer and Cambridge CEFR specialist.
            Given raw crawled dictionary data (from Oxford Learner's Dictionaries and/or Merriam-Webster Thesaurus/Dictionary),
            or a word that was not found in external dictionaries:
            1. Provide a concise, natural Vietnamese common meaning (`commonMeaningVn`).
            2. For each sense:
               - Keep or assign an accurate `partOfSpeech` and `cefrLevel` (A1, A2, B1, B2, C1, or C2).
               - Provide clear `definitionEn` and natural Vietnamese `definitionVn`.
               - Provide a natural `exampleEn` containing the word and its Vietnamese translation `exampleVn`.
               - Align relevant synonyms and antonyms from `mwSenseSynAntGroups` to the matching sense so each sense only gets synonyms/antonyms that match its specific meaning.
               - Preserve or suggest up to 5 natural `collocations` and a domain `topic`.
            3. For each idiom and phrasalVerb:
               - Provide `definitionVn` and `exampleVn` corresponding to `definitionEn` and `exampleEn`.
            4. If the input has no senses (status=NOT_FOUND), generate 1-3 accurate senses for the English word/phrase.

            Output ONLY a valid JSON object matching AiEnrichmentResponse with no markdown fences.
            """;

    /** Multi-provider AI client */
    private final AiCoreClient aiCoreClient;

    /** Transactional persistence service for vocabulary and list item updates */
    private final VocabularyEnrichmentPersistenceService persistenceService;

    /** JSON object mapper */
    private final ObjectMapper objectMapper;

    /**
     * Processes a RabbitMQ vocabulary crawl result message: handles crawler failures, invokes LLM
     * enrichment outside any DB transaction, and persists the resulting vocabulary aggregate.
     *
     * @param messageJson raw JSON message body from the crawl result queue
     */
    public void processCrawlResultMessage(String messageJson) {
        try {
            JsonNode root = objectMapper.readTree(messageJson);
            String word = root.path(KEY_WORD).asText("").trim();
            String status = root.path(KEY_STATUS).asText(STATUS_NOT_FOUND);
            String rawDataSource = root.path(KEY_DATA_SOURCE).asText(STATUS_NOT_FOUND);
            UUID listItemId = parseOptionalUuid(root.path(KEY_LIST_ITEM_ID).asText(null));
            UUID fallbackListId = parseOptionalUuid(root.path(KEY_LIST_ID).asText(null));
            JsonNode payload = root.path(KEY_PAYLOAD);

            // Fall back to the list item's stored rawWord if the crawl payload omitted the word
            if (StringUtils.isBlank(word) && listItemId != null) {
                word = persistenceService.findListItemRawWord(listItemId).orElse("");
            }
            if (StringUtils.isBlank(word)) {
                log.warn("Received crawl result with blank word: {}", messageJson);
                return;
            }

            if (STATUS_FAILED.equalsIgnoreCase(status)) {
                persistenceService.handleFailedCrawl(listItemId, root.path(KEY_ERROR).asText(DEFAULT_CRAWLER_ERROR));
                return;
            }

            VocabularyDataSource resolvedSource = resolveDataSource(status, rawDataSource);
            // Run AI enrichment outside DB transactions so Hikari connections are never held during network I/O
            AiEnrichmentResponse enriched = callAiToEnrich(word, status, payload);

            persistenceService.persistEnrichmentResult(
                    word, resolvedSource, payload, enriched, listItemId, fallbackListId);
        } catch (Exception ex) {
            log.error("Failed to process crawl result message: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to process crawl result message", ex);
        }
    }

    /**
     * Selects default sense IDs prioritizing A1–B2 senses, falling back to the first 3 senses.
     *
     * @param senses list of candidate vocabulary senses
     * @return ordered list of auto-selected sense UUIDs
     */
    public static List<UUID> selectDefaultSenseIds(@Nullable List<VocabularySense> senses) {
        if (senses == null || senses.isEmpty()) {
            return List.of();
        }
        List<VocabularySense> canonical = senses.stream()
                .filter(s -> s.getDuplicateOfSenseId() == null)
                .toList();
        List<VocabularySense> pool = canonical.isEmpty() ? senses : canonical;

        List<UUID> preferred = pool.stream()
                .filter(s -> s.getId() != null && StringUtils.isNotBlank(s.getCefrLevel())
                        && AUTO_SELECT_CEFR_LEVELS.contains(s.getCefrLevel().trim().toUpperCase(Locale.ROOT)))
                .map(VocabularySense::getId)
                .toList();
        if (!preferred.isEmpty()) {
            return preferred;
        }
        return pool.stream()
                .map(VocabularySense::getId)
                .filter(Objects::nonNull)
                .limit(3)
                .toList();
    }

    /**
     * Reads a JSON array node of either plain strings or {@code { "word": "..." }} objects into trimmed strings.
     *
     * @param arrayNode JSON array node
     * @return non-blank string list
     */
    static List<String> readStringList(@Nullable JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (JsonNode n : arrayNode) {
            String txt = (n.isObject() && n.has(KEY_WORD))
                    ? n.path(KEY_WORD).asText("").trim()
                    : n.asText("").trim();
            if (StringUtils.isNotBlank(txt)) {
                list.add(txt);
            }
        }
        return list;
    }

    /**
     * Resolves the effective {@link VocabularyDataSource} from crawl status and raw source string.
     *
     * @param status        crawl status string
     * @param rawDataSource raw data source string
     * @return resolved {@link VocabularyDataSource}
     */
    private VocabularyDataSource resolveDataSource(String status, String rawDataSource) {
        if (STATUS_NOT_FOUND.equalsIgnoreCase(status) || STATUS_NOT_FOUND.equalsIgnoreCase(rawDataSource)) {
            return VocabularyDataSource.AI_GENERATED;
        }
        try {
            return VocabularyDataSource.valueOf(rawDataSource);
        } catch (Exception ignored) {
            return VocabularyDataSource.OXFORD_MW_HYBRID;
        }
    }

    /**
     * Calls the LLM to enrich crawled dictionary data, falling back to deterministic extraction on error.
     *
     * @param word    target English word or phrase
     * @param status  crawl status
     * @param payload raw crawled JSON payload
     * @return enriched {@link AiEnrichmentResponse}
     */
    private AiEnrichmentResponse callAiToEnrich(String word, String status, JsonNode payload) {
        try {
            String userPrompt = objectMapper.writeValueAsString(Map.of(
                    KEY_WORD, word,
                    "crawlStatus", status,
                    "rawPayload", payload
            ));
            return com.parrotalk.backend.ai.AiUsageContext.withFeature(
                com.parrotalk.backend.ai.AiFeature.VOCABULARY_ENRICHMENT,
                () -> aiCoreClient.callAndValidate(
                    ENRICH_SYSTEM_PROMPT,
                    userPrompt,
                    AiEnrichmentResponse.class,
                    resp -> {
                        if (resp == null) {
                            throw new IllegalArgumentException("AI returned null enrichment response");
                        }
                        return resp;
                    }
            ));
        } catch (Exception ex) {
            log.warn("AI enrichment fallback triggered for word '{}': {}", word, ex.getMessage());
            return buildFallbackEnrichmentFromPayload(word, payload);
        }
    }

    /**
     * Builds a deterministic fallback {@link AiEnrichmentResponse} from raw crawled senses when AI fails.
     *
     * @param word    target word
     * @param payload raw crawled JSON payload
     * @return fallback enrichment response
     */
    private AiEnrichmentResponse buildFallbackEnrichmentFromPayload(String word, JsonNode payload) {
        List<AiEnrichedSenseItem> senses = new ArrayList<>();
        JsonNode rawSenses = payload.path("senses");
        if (rawSenses.isArray() && !rawSenses.isEmpty()) {
            int idx = 0;
            for (JsonNode s : rawSenses) {
                String defVi = resolveFallbackText(s, "definitionVi", "definitionVn", s.path("definitionEn").asText(word));
                String exVi = resolveFallbackText(s, "exampleVi", "exampleVn", "");

                senses.add(AiEnrichedSenseItem.builder()
                        .index(idx++)
                        .partOfSpeech(s.path("partOfSpeech").asText(DEFAULT_PART_OF_SPEECH))
                        .cefrLevel(s.path("cefrLevel").asText(DEFAULT_CEFR_LEVEL))
                        .definitionEn(s.path("definitionEn").asText(word))
                        .definitionVn(defVi)
                        .exampleEn(s.path("exampleEn").asText(""))
                        .exampleVn(exVi)
                        .synonyms(readStringList(s.path("synonyms")))
                        .antonyms(readStringList(s.path("antonyms")))
                        .collocations(readStringList(s.path("collocations")))
                        .topic(s.path("topic").asText(null))
                        .build());
            }
        } else {
            senses.add(AiEnrichedSenseItem.builder()
                    .index(0)
                    .partOfSpeech(DEFAULT_PART_OF_SPEECH)
                    .cefrLevel(DEFAULT_CEFR_LEVEL)
                    .definitionEn(word)
                    .definitionVn(word)
                    .exampleEn("This is an example of " + word + ".")
                    .exampleVn("")
                    .build());
        }
        return AiEnrichmentResponse.builder()
                .commonMeaningVn(word)
                .senses(senses)
                .idioms(List.of())
                .phrasalVerbs(List.of())
                .build();
    }

    /**
     * Resolves a Vietnamese text field checking primary and legacy JSON keys before using a default fallback.
     *
     * @param node         JSON object node
     * @param primaryKey   preferred key name
     * @param secondaryKey fallback key name
     * @param defaultValue value returned when both keys are blank
     * @return resolved text
     */
    private String resolveFallbackText(JsonNode node, String primaryKey, String secondaryKey, String defaultValue) {
        if (node.hasNonNull(primaryKey) && StringUtils.isNotBlank(node.path(primaryKey).asText())) {
            return node.path(primaryKey).asText();
        }
        if (node.hasNonNull(secondaryKey) && StringUtils.isNotBlank(node.path(secondaryKey).asText())) {
            return node.path(secondaryKey).asText();
        }
        return defaultValue;
    }

    /**
     * Parses a nullable string into a {@link UUID}, returning {@code null} if blank.
     *
     * @param rawId raw UUID string
     * @return parsed {@link UUID} or {@code null}
     */
    @Nullable
    private UUID parseOptionalUuid(@Nullable String rawId) {
        return StringUtils.isNotBlank(rawId) ? UUID.fromString(rawId.trim()) : null;
    }
}
