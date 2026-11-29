package com.parrotalk.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.VocabularyDataSource;
import com.parrotalk.backend.dto.lookup.AiOutcome;
import com.parrotalk.backend.dto.lookup.CrawledPayloadSnapshot;
import com.parrotalk.backend.dto.lookup.CrawledPronunciation;
import com.parrotalk.backend.dto.lookup.CurationResult;
import com.parrotalk.backend.dto.lookup.PromptPhraseInput;
import com.parrotalk.backend.dto.lookup.PromptSenseInput;
import com.parrotalk.backend.dto.lookup.PromptSnapshot;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CollocationItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CuratedPhraseItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CuratedSenseItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.ExtraExampleItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.WordMeaningItem;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.SenseAntonym;
import com.parrotalk.backend.entity.SenseCollocation;
import com.parrotalk.backend.entity.SenseSynonym;
import com.parrotalk.backend.entity.Topic;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.TopicRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import java.time.LocalDateTime;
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
import java.util.UUID;
import java.util.function.IntFunction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spring Data JPA transactional persistence service supporting {@link VocabularyLookupCurationService}.
 * Handles read-only prompt snapshot loading and transactional in-place/crawled curation persistence
 * so external LLM calls stay outside database transaction boundaries.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VocabularyLookupCurationPersistenceService {

    /** Maximum number of senses included in a curation prompt */
    static final int MAX_PROMPT_SENSES = 15;

    /** Maximum number of idioms included in a curation prompt */
    static final int MAX_PROMPT_IDIOMS = 10;

    /** Maximum number of phrasal verbs included in a curation prompt */
    static final int MAX_PROMPT_PHRASAL_VERBS = 10;

    /** Maximum number of recommended senses allowed per vocabulary */
    static final int MAX_RECOMMENDED_SENSES = 4;

    /** Maximum number of recommended idioms or phrasal verbs allowed per vocabulary */
    static final int MAX_RECOMMENDED_PHRASES = 3;

    /** Default priority order assigned to non-recommended senses */
    private static final int DEFAULT_PRIORITY_ORDER = 100;

    /** Maximum character length for {@code commonMeaningVn} */
    private static final int MAX_COMMON_MEANING_LENGTH = 500;

    /** Maximum character length for collocation, synonym, and antonym Vietnamese meanings */
    private static final int MAX_RELATION_MEANING_LENGTH = 255;

    /** Allowed CEFR proficiency levels */
    private static final Set<String> VALID_CEFR = Set.of("A1", "A2", "B1", "B2", "C1", "C2");

    /** Notice returned when AI curation fails and raw dictionary data is served */
    private static final String CURATION_FALLBACK_NOTICE =
            "AI curation temporarily unavailable; showing raw dictionary data.";

    /** Repository for vocabulary entities and full graphs */
    private final VocabularyRepository vocabularyRepository;

    /** Repository for allowed vocabulary topics */
    private final TopicRepository topicRepository;

    /** JSON serializer for legacy {@code wordFormsJson} compatibility */
    private final ObjectMapper objectMapper;

    /** Deterministic curation guardrail service for text cleanup, duplicate hints, and relation sanitization */
    private final VocabularyCurationGuardrailService guardrailService;

    /**
     * Loads a raw vocabulary entry from the database and builds a read-only prompt snapshot.
     *
     * @param vocabularyId target vocabulary UUID
     * @return {@link PromptSnapshot} containing the prompt payload or already-curated flag
     */
    @Transactional(readOnly = true)
    public PromptSnapshot loadPromptSnapshotFromDb(UUID vocabularyId) {
        Vocabulary vocab = vocabularyRepository.findByIdWithGraph(vocabularyId)
                .orElseThrow(() -> new IllegalStateException("Vocabulary not found: " + vocabularyId));

        // Short-circuit if another concurrent worker already curated this entry
        if (Boolean.TRUE.equals(vocab.getIsAiCurated())) {
            return new PromptSnapshot(vocab.getId(), true, Map.of());
        }

        List<PromptSenseInput> senseInputs = new ArrayList<>();
        List<VocabularySense> senses = vocab.getSenses();
        for (int i = 0; i < Math.min(MAX_PROMPT_SENSES, senses.size()); i++) {
            VocabularySense s = senses.get(i);
            senseInputs.add(new PromptSenseInput(
                    i,
                    s.getPartOfSpeech(),
                    s.getCefrLevel(),
                    s.getDefinitionEn(),
                    s.getDefinitionVn(),
                    s.getExampleEn(),
                    readExtraExampleStrings(s.getExtraExamples()),
                    s.getSynonyms().stream().map(SenseSynonym::getSynonymWord).filter(Objects::nonNull).toList(),
                    s.getAntonyms().stream().map(SenseAntonym::getAntonymWord).filter(Objects::nonNull).toList(),
                    s.getCollocations().stream().map(SenseCollocation::getCollocationWord).filter(Objects::nonNull).toList(),
                    s.getTopic() != null ? s.getTopic().getName() : null
            ));
        }

        List<PromptPhraseInput> idiomInputs = new ArrayList<>();
        List<Idiom> idioms = vocab.getIdioms();
        for (int i = 0; i < Math.min(MAX_PROMPT_IDIOMS, idioms.size()); i++) {
            Idiom idm = idioms.get(i);
            idiomInputs.add(new PromptPhraseInput(i, idm.getPhrase(), idm.getDefinition(), idm.getExample()));
        }

        List<PromptPhraseInput> pvInputs = new ArrayList<>();
        List<PhrasalVerb> pvs = vocab.getPhrasalVerbs();
        for (int i = 0; i < Math.min(MAX_PROMPT_PHRASAL_VERBS, pvs.size()); i++) {
            PhrasalVerb pv = pvs.get(i);
            pvInputs.add(new PromptPhraseInput(i, pv.getPhrase(), pv.getDefinition(), pv.getExample()));
        }

        List<String> allowedTopicNames = loadAllowedTopicNames();
        List<String> existingForms = collectExistingWordForms(vocab);
        Map<String, Object> promptPayload = buildPromptPayload(
                vocab.getWord(),
                existingForms,
                senseInputs,
                idiomInputs,
                pvInputs,
                List.of(),
                allowedTopicNames
        );
        return new PromptSnapshot(vocab.getId(), false, promptPayload);
    }

    /**
     * Loads sorted non-null topic names allowed for sense classification.
     *
     * @return sorted list of allowed topic names
     */
    @Transactional(readOnly = true)
    public List<String> loadAllowedTopicNames() {
        return topicRepository.findAll().stream()
                .map(Topic::getName)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
    }

    /**
     * Persists the AI curation outcome onto an existing database vocabulary entry in-place.
     *
     * @param vocabularyId target vocabulary UUID
     * @param aiOutcome    result of the AI curation call
     * @return {@link CurationResult} reflecting persisted state
     */
    @Transactional
    public CurationResult persistExistingVocabularyCuration(UUID vocabularyId, AiOutcome aiOutcome) {
        Vocabulary vocab = vocabularyRepository.findByIdWithGraph(vocabularyId)
                .orElseThrow(() -> new IllegalStateException("Vocabulary not found: " + vocabularyId));

        // Avoid overwriting if another request completed curation first
        if (Boolean.TRUE.equals(vocab.getIsAiCurated())) {
            return new CurationResult(vocab.getId(), true, null);
        }

        if (aiOutcome.success() && aiOutcome.response() != null) {
            Map<String, Topic> allowedTopics = loadAllowedTopicsByLowerName();
            applyCurationInPlace(vocab, aiOutcome.response(), aiOutcome.providerModel(), allowedTopics, List.of());
            Vocabulary saved = vocabularyRepository.save(vocab);
            return new CurationResult(saved.getId(), true, null);
        }

        // Fallback: preserve raw row and mark as uncurated so future lookups can retry
        syncWordForms(vocab, List.of(), List.of());
        vocab.setIsAiCurated(false);
        Vocabulary saved = vocabularyRepository.save(vocab);
        return new CurationResult(saved.getId(), false, CURATION_FALLBACK_NOTICE);
    }

    /**
     * Persists a freshly crawled vocabulary entry (or merges into an existing canonical row)
     * along with the AI curation outcome.
     *
     * @param crawled   parsed crawler payload snapshot
     * @param aiOutcome result of the AI curation call
     * @return {@link CurationResult} reflecting persisted state
     */
    @Transactional
    public CurationResult persistCrawledVocabularyCuration(CrawledPayloadSnapshot crawled, AiOutcome aiOutcome) {
        Vocabulary existing = vocabularyRepository.findByNormalizedWord(crawled.normalizedWord()).orElse(null);

        // Case 1: Canonical word already exists in DB (e.g. crawled via an inflected form)
        if (existing != null) {
            if (Boolean.TRUE.equals(existing.getIsAiCurated())) {
                if (syncWordForms(existing, crawled.wordForms(), List.of())) {
                    vocabularyRepository.save(existing);
                }
                return new CurationResult(existing.getId(), true, null);
            }
            if (aiOutcome.success() && aiOutcome.response() != null) {
                Map<String, Topic> allowedTopics = loadAllowedTopicsByLowerName();
                applyCurationInPlace(existing, aiOutcome.response(), aiOutcome.providerModel(),
                        allowedTopics, crawled.wordForms());
                Vocabulary saved = vocabularyRepository.save(existing);
                return new CurationResult(saved.getId(), true, null);
            }
            if (syncWordForms(existing, crawled.wordForms(), List.of())) {
                vocabularyRepository.save(existing);
            }
            return new CurationResult(existing.getId(), false, CURATION_FALLBACK_NOTICE);
        }

        // Case 2: Brand-new vocabulary entry created from crawled data
        Vocabulary vocab = createVocabularyFromCrawled(crawled);
        if (aiOutcome.success() && aiOutcome.response() != null) {
            Map<String, Topic> allowedTopics = loadAllowedTopicsByLowerName();
            applyCurationInPlace(vocab, aiOutcome.response(), aiOutcome.providerModel(),
                    allowedTopics, crawled.wordForms());
            Vocabulary saved = vocabularyRepository.save(vocab);
            return new CurationResult(saved.getId(), true, null);
        }

        // Fallback: persist raw crawled data so the user still gets dictionary definitions
        vocab.setIsAiCurated(false);
        vocab.setCurationVersion(0);
        syncWordForms(vocab, crawled.wordForms(), List.of());
        Vocabulary saved = vocabularyRepository.save(vocab);
        return new CurationResult(saved.getId(), false, CURATION_FALLBACK_NOTICE);
    }

    /**
     * Builds the structured JSON-serializable prompt payload map for the AI model.
     *
     * @param word          target word
     * @param wordForms     known inflected/derived forms
     * @param senses        candidate senses
     * @param idioms        candidate idioms
     * @param phrasalVerbs  candidate phrasal verbs
     * @param mwGroups      optional Merriam-Webster synonym/antonym groups
     * @param allowedTopics allowed topic names from DB
     * @return ordered payload map
     */
    public Map<String, Object> buildPromptPayload(
            String word,
            List<String> wordForms,
            List<PromptSenseInput> senses,
            List<PromptPhraseInput> idioms,
            List<PromptPhraseInput> phrasalVerbs,
            List<Map<String, Object>> mwGroups,
            List<String> allowedTopics) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("word", word);
        payload.put("wordForms", wordForms);
        payload.put("senses", senses);
        Map<Integer, Integer> dupHints = guardrailService.detectDuplicateHints(senses);
        if (!dupHints.isEmpty()) {
            payload.put("possibleDuplicates", dupHints);
        }
        payload.put("idioms", idioms);
        payload.put("phrasalVerbs", phrasalVerbs);
        if (mwGroups != null && !mwGroups.isEmpty()) {
            payload.put("mwSenseSynAntGroups", mwGroups.stream().limit(MAX_PROMPT_SENSES).toList());
        }
        payload.put("allowedTopics", allowedTopics);
        return payload;
    }

    /**
     * Extracts string values from a JSON array of strings or {@code {"word": "..."}} objects.
     *
     * @param arrayNode JSON array node
     * @return list of trimmed non-blank strings
     */
    static List<String> readWordFormStrings(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (JsonNode n : arrayNode) {
            String txt = (n.isObject() && n.has("word"))
                    ? n.path("word").asText("").trim()
                    : n.asText("").trim();
            if (StringUtils.isNotBlank(txt)) {
                list.add(txt);
            }
        }
        return list;
    }

    /**
     * Adds a trimmed lowercase candidate word form into the target set when non-blank.
     *
     * @param target    destination set
     * @param candidate candidate word form
     */
    static void addLowerForm(Set<String> target, String candidate) {
        if (StringUtils.isNotBlank(candidate)) {
            target.add(candidate.trim().toLowerCase(Locale.ROOT));
        }
    }

    /**
     * Applies AI curation results onto a {@link Vocabulary} entity in-place, preserving existing UUIDs.
     *
     * @param vocab                    target vocabulary entity
     * @param ai                       parsed AI curation payload
     * @param providerModel            provider/model identifier that generated the curation
     * @param allowedTopicsByLowerName map of lowercase topic name to {@link Topic} entity
     * @param crawledWordForms         additional word forms discovered during crawling
     */
    private void applyCurationInPlace(
            Vocabulary vocab,
            VocabCurationAiResponse ai,
            String providerModel,
            Map<String, Topic> allowedTopicsByLowerName,
            List<String> crawledWordForms) {

        if (StringUtils.isNotBlank(ai.getCommonMeaningVn())) {
            vocab.setCommonMeaningVn(StringUtils.left(ai.getCommonMeaningVn().trim(), MAX_COMMON_MEANING_LENGTH));
        }
        syncWordForms(vocab, crawledWordForms, ai.getWordForms() != null ? ai.getWordForms() : List.of());

        Map<Integer, Integer> resolvedDuplicates = applyCuratedSensesInPlace(
                vocab, ai.getSenses(), allowedTopicsByLowerName);
        applyCuratedIdiomsInPlace(vocab, ai.getIdioms());
        applyCuratedPhrasalVerbsInPlace(vocab, ai.getPhrasalVerbs());

        vocab.setIsAiCurated(true);
        vocab.setCuratedAt(LocalDateTime.now());
        vocab.setCuratedByModel(providerModel);
        vocab.setCurationVersion((vocab.getCurationVersion() != null ? vocab.getCurationVersion() : 0) + 1);

        // Assign duplicateOfSenseId links last (flushing brand-new vocab once so canonical UUIDs exist)
        if (!resolvedDuplicates.isEmpty()) {
            List<VocabularySense> senses = vocab.getSenses();
            boolean needsFlushForIds = resolvedDuplicates.values().stream()
                    .anyMatch(canonIdx -> senses.get(canonIdx).getId() == null);
            if (needsFlushForIds) {
                vocabularyRepository.saveAndFlush(vocab);
            }
            for (Map.Entry<Integer, Integer> entry : resolvedDuplicates.entrySet()) {
                UUID canonicalId = senses.get(entry.getValue()).getId();
                senses.get(entry.getKey()).setDuplicateOfSenseId(canonicalId);
            }
        }
    }

    /**
     * Updates existing senses in-place (or creates up to 4 senses when the raw entry had none).
     *
     * @param vocab                    target vocabulary entity
     * @param aiSenses                 curated sense items returned by AI
     * @param allowedTopicsByLowerName map of lowercase topic name to {@link Topic} entity
     */
    private Map<Integer, Integer> applyCuratedSensesInPlace(
            Vocabulary vocab,
            List<CuratedSenseItem> aiSenses,
            Map<String, Topic> allowedTopicsByLowerName) {

        List<VocabularySense> existingSenses = vocab.getSenses();
        int cappedCount = Math.min(MAX_PROMPT_SENSES, existingSenses.size());

        // If vocabulary had 0 senses (e.g. sparse MW result), allow creating up to 4 curated senses
        if (existingSenses.isEmpty() && aiSenses != null && !aiSenses.isEmpty()) {
            int order = 1;
            for (CuratedSenseItem item : aiSenses) {
                if (order > MAX_RECOMMENDED_SENSES) {
                    break;
                }
                String cleanedDefEn = StringUtils.isNotBlank(item.getDefinitionEn())
                        ? guardrailService.cleanDisplayText(item.getDefinitionEn())
                        : item.getDefinitionEn();
                VocabularySense sense = VocabularySense.builder()
                        .vocabulary(vocab)
                        .partOfSpeech(StringUtils.defaultIfBlank(StringUtils.trimToNull(item.getPartOfSpeech()), "noun"))
                        .cefrLevel(resolveCefr(item.getCefrLevel(), "B1"))
                        .isAiCefr(true)
                        .dataSource(vocab.getDataSource() != null ? vocab.getDataSource() : VocabularyDataSource.AI_GENERATED)
                        .definitionEn(cleanedDefEn)
                        .definitionVn(item.getDefinitionVn())
                        .exampleEn(item.getExampleEn())
                        .exampleVn(item.getExampleVn())
                        .isRecommended(true)
                        .priorityOrder(order++)
                        .usageContextVn(StringUtils.trimToNull(item.getUsageContextVn()))
                        .extraExamples(toExtraExamples(item.getExtraExamples()))
                        .topic(matchExistingTopic(item.getTopic(), allowedTopicsByLowerName))
                        .build();
                syncSenseLexicalRelations(sense, item);
                vocab.getSenses().add(sense);
            }
            return Map.of();
        }

        // Align AI senses to existing sense indices
        Map<Integer, CuratedSenseItem> matchedByIndex = new LinkedHashMap<>();
        if (aiSenses != null) {
            Set<Integer> usedIndices = new HashSet<>();
            for (CuratedSenseItem item : aiSenses) {
                Integer idx = resolveSenseIndex(item, existingSenses, cappedCount, usedIndices);
                if (idx != null) {
                    usedIndices.add(idx);
                    matchedByIndex.put(idx, item);
                }
            }
        }

        // Conservative exact-duplicate fallback hints if AI omitted duplicateOfIndex
        List<PromptSenseInput> cappedInputs = new ArrayList<>(cappedCount);
        for (int i = 0; i < cappedCount; i++) {
            VocabularySense s = existingSenses.get(i);
            cappedInputs.add(new PromptSenseInput(
                    i, s.getPartOfSpeech(), s.getCefrLevel(), s.getDefinitionEn(),
                    null, null, List.of(), List.of(), List.of(), List.of(), null));
        }
        Map<Integer, Integer> exactDupHints = guardrailService.detectExactDuplicateHints(cappedInputs);

        // Resolve transitive duplicate chains safely (preventing self-links, cycles, and hiding all senses)
        Map<Integer, Integer> resolvedDuplicates = resolveDuplicateTargets(
                matchedByIndex, exactDupHints, cappedCount, existingSenses.size());

        // Enforce max 4 recommended non-duplicate senses ordered by priorityOrder
        List<Map.Entry<Integer, CuratedSenseItem>> recommendedEntries = matchedByIndex.entrySet().stream()
                .filter(e -> !resolvedDuplicates.containsKey(e.getKey()))
                .filter(e -> Boolean.TRUE.equals(e.getValue().getRecommended()))
                .sorted(Comparator.comparingInt(e -> {
                    Integer p = e.getValue().getPriorityOrder();
                    return p != null && p > 0 ? p : DEFAULT_PRIORITY_ORDER;
                }))
                .toList();

        Map<Integer, Integer> assignedPriorityByIndex = new HashMap<>();
        for (int i = 0; i < Math.min(MAX_RECOMMENDED_SENSES, recommendedEntries.size()); i++) {
            assignedPriorityByIndex.put(recommendedEntries.get(i).getKey(), i + 1);
        }

        // Apply curated fields in-place to each existing sense
        for (int i = 0; i < existingSenses.size(); i++) {
            VocabularySense sense = existingSenses.get(i);
            if (StringUtils.isNotBlank(sense.getDefinitionEn())) {
                sense.setDefinitionEn(guardrailService.cleanDisplayText(sense.getDefinitionEn()));
            }
            CuratedSenseItem curated = (i < cappedCount) ? matchedByIndex.get(i) : null;
            if (curated == null) {
                // Omitted or over-cap rows stay untouched with non-recommended defaults
                sense.setIsRecommended(false);
                sense.setPriorityOrder(DEFAULT_PRIORITY_ORDER);
                sense.setDuplicateOfSenseId(null);
                continue;
            }

            boolean isDuplicate = resolvedDuplicates.containsKey(i);
            Integer recOrder = isDuplicate ? null : assignedPriorityByIndex.get(i);
            boolean isRec = recOrder != null;
            sense.setIsRecommended(isRec);
            sense.setPriorityOrder(isRec ? recOrder : DEFAULT_PRIORITY_ORDER);
            if (!isDuplicate) {
                sense.setDuplicateOfSenseId(null);
            }

            if (StringUtils.isNotBlank(curated.getDefinitionVn())) {
                sense.setDefinitionVn(curated.getDefinitionVn().trim());
            }
            if (isRec && StringUtils.isNotBlank(curated.getUsageContextVn())) {
                sense.setUsageContextVn(curated.getUsageContextVn().trim());
            } else if (!isRec) {
                sense.setUsageContextVn(StringUtils.trimToNull(curated.getUsageContextVn()));
            }
            if (StringUtils.isNotBlank(curated.getExampleEn())) {
                sense.setExampleEn(curated.getExampleEn().trim());
            }
            if (StringUtils.isNotBlank(curated.getExampleVn())) {
                sense.setExampleVn(curated.getExampleVn().trim());
            }
            if (StringUtils.isNotBlank(curated.getCefrLevel())
                    && VALID_CEFR.contains(curated.getCefrLevel().trim().toUpperCase(Locale.ROOT))) {
                if (StringUtils.isBlank(sense.getCefrLevel()) || Boolean.TRUE.equals(sense.getIsAiCefr())) {
                    sense.setCefrLevel(curated.getCefrLevel().trim().toUpperCase(Locale.ROOT));
                    sense.setIsAiCefr(true);
                }
            }
            if (isRec) {
                sense.setExtraExamples(toExtraExamples(curated.getExtraExamples()));
            } else {
                sense.setExtraExamples(new ArrayList<>());
            }

            Topic matchedTopic = matchExistingTopic(curated.getTopic(), allowedTopicsByLowerName);
            if (matchedTopic != null) {
                sense.setTopic(matchedTopic);
            }

            syncSenseLexicalRelations(sense, curated);
        }

        return resolvedDuplicates;
    }

    /**
     * Resolves {@code duplicateOfIndex} references (with conservative exact-duplicate fallback for
     * unrecommended senses) into root canonical indices while safely breaking self-links, transitive
     * chains up to {@code cappedCount}, cycles (keeping the lowest cycle index canonical), and guarding
     * against hiding every sense.
     *
     * @param matchedByIndex  curated sense items keyed by existing sense index
     * @param exactDupHints   conservative exact normalized duplicate hints
     * @param cappedCount     number of senses exposed to AI
     * @param totalSenseCount total number of existing senses on the vocabulary
     * @return map of {@code duplicateIndex -> canonicalRootIndex}
     */
    private Map<Integer, Integer> resolveDuplicateTargets(
            Map<Integer, CuratedSenseItem> matchedByIndex,
            Map<Integer, Integer> exactDupHints,
            int cappedCount,
            int totalSenseCount) {
        Map<Integer, Integer> rawParent = new LinkedHashMap<>();
        for (int idx = 0; idx < cappedCount; idx++) {
            CuratedSenseItem item = matchedByIndex.get(idx);
            Integer dupIdx = item != null ? item.getDuplicateOfIndex() : null;
            if (dupIdx != null && dupIdx >= 0 && dupIdx < cappedCount && dupIdx != idx) {
                rawParent.put(idx, dupIdx);
            } else if ((item == null || !Boolean.TRUE.equals(item.getRecommended()))
                    && exactDupHints.containsKey(idx)) {
                int exactCanon = exactDupHints.get(idx);
                if (exactCanon >= 0 && exactCanon < cappedCount && exactCanon != idx) {
                    rawParent.put(idx, exactCanon);
                }
            }
        }
        if (rawParent.isEmpty()) {
            return Map.of();
        }

        Map<Integer, Integer> resolved = new LinkedHashMap<>();
        for (Integer start : rawParent.keySet()) {
            List<Integer> path = new ArrayList<>();
            path.add(start);
            int curr = start;
            int depth = 0;
            Integer target = null;

            while (depth < cappedCount && rawParent.containsKey(curr)) {
                int next = rawParent.get(curr);
                int cycleStart = path.indexOf(next);
                if (cycleStart >= 0) {
                    int lowestInCycle = Integer.MAX_VALUE;
                    for (int k = cycleStart; k < path.size(); k++) {
                        lowestInCycle = Math.min(lowestInCycle, path.get(k));
                    }
                    target = (start == lowestInCycle) ? null : lowestInCycle;
                    break;
                }
                path.add(next);
                curr = next;
                depth++;
                target = curr;
            }

            if (target != null && !target.equals(start)) {
                resolved.put(start, target);
            }
        }

        // Defensive guard: never allow all senses to be marked as duplicates
        if (totalSenseCount > 0 && resolved.size() >= totalSenseCount) {
            resolved.remove(0);
        }
        return resolved;
    }

    /**
     * Resolves the target index of an AI-curated sense by explicit index or exact English definition match.
     *
     * @param item           AI-curated sense item
     * @param existingSenses existing vocabulary senses
     * @param cappedCount    maximum aligned index bound
     * @param usedIndices    set of already matched indices
     * @return matched index, or {@code null} if no match found
     */
    private Integer resolveSenseIndex(
            CuratedSenseItem item,
            List<VocabularySense> existingSenses,
            int cappedCount,
            Set<Integer> usedIndices) {
        if (item == null) {
            return null;
        }
        // Prefer explicit index returned by AI
        Integer idx = item.getIndex();
        if (idx != null && idx >= 0 && idx < cappedCount && !usedIndices.contains(idx)) {
            return idx;
        }
        // Fallback to exact English definition matching
        if (StringUtils.isNotBlank(item.getDefinitionEn())) {
            String targetDef = item.getDefinitionEn().trim().toLowerCase(Locale.ROOT);
            for (int i = 0; i < cappedCount; i++) {
                if (usedIndices.contains(i)) {
                    continue;
                }
                String existingDef = existingSenses.get(i).getDefinitionEn();
                if (existingDef != null && existingDef.trim().toLowerCase(Locale.ROOT).equals(targetDef)) {
                    return i;
                }
            }
        }
        return null;
    }

    /**
     * Synchronizes collocations, synonyms, antonyms, and related words onto a sense while preserving existing child rows.
     *
     * @param sense   target vocabulary sense entity
     * @param curated AI-curated sense item
     */
    private void syncSenseLexicalRelations(VocabularySense sense, CuratedSenseItem curated) {
        VocabularyCurationGuardrailService.SanitizedRelations cleaned = guardrailService.sanitizeRelations(
                sense.getVocabulary() != null ? sense.getVocabulary().getWord() : null,
                curated);

        // Sync collocations (empty list clears stale values; null leaves untouched)
        if (cleaned.collocations() != null) {
            Map<String, SenseCollocation> existingByPhrase = new LinkedHashMap<>();
            for (SenseCollocation col : sense.getCollocations()) {
                if (col.getCollocationWord() != null) {
                    existingByPhrase.putIfAbsent(col.getCollocationWord().trim().toLowerCase(Locale.ROOT), col);
                }
            }
            List<SenseCollocation> updated = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (CollocationItem item : cleaned.collocations()) {
                if (item == null || StringUtils.isBlank(item.getPhrase())) {
                    continue;
                }
                String phrase = item.getPhrase().trim();
                String key = phrase.toLowerCase(Locale.ROOT);
                if (!seen.add(key)) {
                    continue;
                }
                SenseCollocation entity = existingByPhrase.get(key);
                if (entity != null) {
                    entity.setCollocationWord(phrase);
                    if (StringUtils.isNotBlank(item.getMeaningVn())) {
                        entity.setCollocationVn(StringUtils.left(item.getMeaningVn().trim(), MAX_RELATION_MEANING_LENGTH));
                    }
                    updated.add(entity);
                } else {
                    updated.add(SenseCollocation.builder()
                            .sense(sense)
                            .collocationWord(phrase)
                            .collocationVn(StringUtils.left(StringUtils.trimToNull(item.getMeaningVn()), MAX_RELATION_MEANING_LENGTH))
                            .build());
                }
            }
            sense.getCollocations().clear();
            sense.getCollocations().addAll(updated);
        }

        // Sync synonyms (empty list clears stale values; null leaves untouched)
        if (cleaned.synonyms() != null) {
            Map<String, SenseSynonym> existingByWord = new LinkedHashMap<>();
            for (SenseSynonym syn : sense.getSynonyms()) {
                if (syn.getSynonymWord() != null) {
                    existingByWord.putIfAbsent(syn.getSynonymWord().trim().toLowerCase(Locale.ROOT), syn);
                }
            }
            List<SenseSynonym> updated = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (WordMeaningItem item : cleaned.synonyms()) {
                if (item == null || StringUtils.isBlank(item.getWord())) {
                    continue;
                }
                String w = item.getWord().trim();
                String key = w.toLowerCase(Locale.ROOT);
                if (!seen.add(key)) {
                    continue;
                }
                SenseSynonym entity = existingByWord.get(key);
                if (entity != null) {
                    entity.setSynonymWord(w);
                    if (StringUtils.isNotBlank(item.getMeaningVn())) {
                        entity.setSynonymVn(StringUtils.left(item.getMeaningVn().trim(), MAX_RELATION_MEANING_LENGTH));
                    }
                    updated.add(entity);
                } else {
                    updated.add(SenseSynonym.builder()
                            .sense(sense)
                            .synonymWord(w)
                            .synonymVn(StringUtils.left(StringUtils.trimToNull(item.getMeaningVn()), MAX_RELATION_MEANING_LENGTH))
                            .build());
                }
            }
            sense.getSynonyms().clear();
            sense.getSynonyms().addAll(updated);
        }

        // Sync antonyms (empty list clears stale values; null leaves untouched)
        if (cleaned.antonyms() != null) {
            Map<String, SenseAntonym> existingByWord = new LinkedHashMap<>();
            for (SenseAntonym ant : sense.getAntonyms()) {
                if (ant.getAntonymWord() != null) {
                    existingByWord.putIfAbsent(ant.getAntonymWord().trim().toLowerCase(Locale.ROOT), ant);
                }
            }
            List<SenseAntonym> updated = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (WordMeaningItem item : cleaned.antonyms()) {
                if (item == null || StringUtils.isBlank(item.getWord())) {
                    continue;
                }
                String w = item.getWord().trim();
                String key = w.toLowerCase(Locale.ROOT);
                if (!seen.add(key)) {
                    continue;
                }
                SenseAntonym entity = existingByWord.get(key);
                if (entity != null) {
                    entity.setAntonymWord(w);
                    if (StringUtils.isNotBlank(item.getMeaningVn())) {
                        entity.setAntonymVn(StringUtils.left(item.getMeaningVn().trim(), MAX_RELATION_MEANING_LENGTH));
                    }
                    updated.add(entity);
                } else {
                    updated.add(SenseAntonym.builder()
                            .sense(sense)
                            .antonymWord(w)
                            .antonymVn(StringUtils.left(StringUtils.trimToNull(item.getMeaningVn()), MAX_RELATION_MEANING_LENGTH))
                            .build());
                }
            }
            sense.getAntonyms().clear();
            sense.getAntonyms().addAll(updated);
        }

        // Sync related words (empty list clears stale values; null leaves untouched)
        if (cleaned.relatedWords() != null) {
            List<Map<String, String>> mapped = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (WordMeaningItem item : cleaned.relatedWords()) {
                if (item == null || StringUtils.isBlank(item.getWord())) {
                    continue;
                }
                String w = item.getWord().trim();
                String key = w.toLowerCase(Locale.ROOT);
                if (!seen.add(key)) {
                    continue;
                }
                Map<String, String> entry = new LinkedHashMap<>();
                entry.put("word", w);
                entry.put("meaningVn", StringUtils.defaultString(item.getMeaningVn()).trim());
                mapped.add(entry);
            }
            sense.setRelatedWords(mapped);
        }
    }

    /**
     * Applies AI curation onto existing idioms in-place, capping recommended items.
     *
     * @param vocab    target vocabulary entity
     * @param aiIdioms curated idiom items returned by AI
     */
    private void applyCuratedIdiomsInPlace(Vocabulary vocab, List<CuratedPhraseItem> aiIdioms) {
        List<Idiom> existing = vocab.getIdioms();
        int cappedCount = Math.min(MAX_PROMPT_IDIOMS, existing.size());
        if (existing.isEmpty()) {
            return;
        }
        Map<Integer, CuratedPhraseItem> matched = matchPhrasesByIndexOrText(
                aiIdioms,
                cappedCount,
                idx -> existing.get(idx).getPhrase());

        int recommendedCount = 0;
        for (int i = 0; i < existing.size(); i++) {
            Idiom idiom = existing.get(i);
            CuratedPhraseItem curated = (i < cappedCount) ? matched.get(i) : null;
            if (curated == null) {
                idiom.setIsRecommended(false);
                continue;
            }
            boolean isRec = Boolean.TRUE.equals(curated.getRecommended()) && recommendedCount < MAX_RECOMMENDED_PHRASES;
            if (isRec) {
                recommendedCount++;
            }
            idiom.setIsRecommended(isRec);
            if (StringUtils.isNotBlank(curated.getDefinitionVn())) {
                idiom.setDefinitionVn(curated.getDefinitionVn().trim());
            }
            if (StringUtils.isNotBlank(curated.getUsageContextVn())) {
                idiom.setUsageContextVn(curated.getUsageContextVn().trim());
            }
            if (StringUtils.isNotBlank(curated.getExampleEn())) {
                idiom.setExample(curated.getExampleEn().trim());
            }
            if (StringUtils.isNotBlank(curated.getExampleVn())) {
                idiom.setExampleVn(curated.getExampleVn().trim());
            }
        }
    }

    /**
     * Applies AI curation onto existing phrasal verbs in-place, capping recommended items.
     *
     * @param vocab target vocabulary entity
     * @param aiPvs curated phrasal verb items returned by AI
     */
    private void applyCuratedPhrasalVerbsInPlace(Vocabulary vocab, List<CuratedPhraseItem> aiPvs) {
        List<PhrasalVerb> existing = vocab.getPhrasalVerbs();
        int cappedCount = Math.min(MAX_PROMPT_PHRASAL_VERBS, existing.size());
        if (existing.isEmpty()) {
            return;
        }
        Map<Integer, CuratedPhraseItem> matched = matchPhrasesByIndexOrText(
                aiPvs,
                cappedCount,
                idx -> existing.get(idx).getPhrase());

        int recommendedCount = 0;
        for (int i = 0; i < existing.size(); i++) {
            PhrasalVerb pv = existing.get(i);
            CuratedPhraseItem curated = (i < cappedCount) ? matched.get(i) : null;
            if (curated == null) {
                pv.setIsRecommended(false);
                continue;
            }
            boolean isRec = Boolean.TRUE.equals(curated.getRecommended()) && recommendedCount < MAX_RECOMMENDED_PHRASES;
            if (isRec) {
                recommendedCount++;
            }
            pv.setIsRecommended(isRec);
            if (StringUtils.isNotBlank(curated.getDefinitionVn())) {
                pv.setDefinitionVn(curated.getDefinitionVn().trim());
            }
            if (StringUtils.isNotBlank(curated.getUsageContextVn())) {
                pv.setUsageContextVn(curated.getUsageContextVn().trim());
            }
            if (StringUtils.isNotBlank(curated.getExampleEn())) {
                pv.setExample(curated.getExampleEn().trim());
            }
            if (StringUtils.isNotBlank(curated.getExampleVn())) {
                pv.setExampleVn(curated.getExampleVn().trim());
            }
        }
    }

    /**
     * Aligns AI-curated phrase items to existing phrase indices by index or case-insensitive text match.
     *
     * @param aiItems          AI-curated phrase items
     * @param cappedCount      maximum index bound
     * @param existingPhraseAt lookup function returning the existing phrase text at an index
     * @return map of aligned index to curated phrase item
     */
    private Map<Integer, CuratedPhraseItem> matchPhrasesByIndexOrText(
            List<CuratedPhraseItem> aiItems,
            int cappedCount,
            IntFunction<String> existingPhraseAt) {
        Map<Integer, CuratedPhraseItem> matched = new LinkedHashMap<>();
        if (aiItems == null || aiItems.isEmpty()) {
            return matched;
        }
        Set<Integer> used = new HashSet<>();
        for (CuratedPhraseItem item : aiItems) {
            if (item == null) {
                continue;
            }
            Integer idx = item.getIndex();
            if (idx != null && idx >= 0 && idx < cappedCount && !used.contains(idx)) {
                used.add(idx);
                matched.put(idx, item);
                continue;
            }
            if (StringUtils.isNotBlank(item.getPhrase())) {
                String target = item.getPhrase().trim().toLowerCase(Locale.ROOT);
                for (int i = 0; i < cappedCount; i++) {
                    if (used.contains(i)) {
                        continue;
                    }
                    String existing = existingPhraseAt.apply(i);
                    if (existing != null && existing.trim().toLowerCase(Locale.ROOT).equals(target)) {
                        used.add(i);
                        matched.put(i, item);
                        break;
                    }
                }
            }
        }
        return matched;
    }

    /**
     * Instantiates a new {@link Vocabulary} aggregate graph from a parsed crawler payload snapshot.
     *
     * @param crawled parsed crawler snapshot
     * @return unsaved {@link Vocabulary} entity populated with pronunciations, senses, idioms, and phrasal verbs
     */
    private Vocabulary createVocabularyFromCrawled(CrawledPayloadSnapshot crawled) {
        Vocabulary vocab = Vocabulary.builder()
                .word(crawled.word())
                .normalizedWord(crawled.normalizedWord())
                .dataSource(crawled.dataSource())
                .build();

        // Populate deduplicated pronunciations by accent
        Set<String> seenAccents = new HashSet<>();
        for (CrawledPronunciation p : crawled.pronunciations()) {
            if (seenAccents.add(p.accent())) {
                vocab.getPronunciations().add(VocabularyPronunciation.builder()
                        .vocabulary(vocab)
                        .accent(p.accent())
                        .ipa(p.ipa())
                        .audioUrl(p.audioUrl())
                        .build());
            }
        }

        // Populate raw senses and lexical relations
        for (PromptSenseInput s : crawled.senses()) {
            boolean hasRawCefr = StringUtils.isNotBlank(s.cefrLevel());
            List<Map<String, String>> rawExtraExamples = new ArrayList<>();
            if (s.extraExamplesEn() != null) {
                for (String ex : s.extraExamplesEn()) {
                    if (StringUtils.isNotBlank(ex)) {
                        Map<String, String> exMap = new LinkedHashMap<>();
                        exMap.put("en", ex.trim());
                        exMap.put("vn", "");
                        rawExtraExamples.add(exMap);
                    }
                }
            }
            VocabularySense sense = VocabularySense.builder()
                    .vocabulary(vocab)
                    .partOfSpeech(StringUtils.defaultIfBlank(s.partOfSpeech(), "noun"))
                    .cefrLevel(hasRawCefr ? s.cefrLevel().toUpperCase(Locale.ROOT) : null)
                    .isAiCefr(!hasRawCefr)
                    .dataSource(crawled.dataSource())
                    .definitionEn(s.definitionEn())
                    .definitionVn(s.definitionVn())
                    .exampleEn(s.exampleEn())
                    .extraExamples(rawExtraExamples)
                    .isRecommended(false)
                    .priorityOrder(DEFAULT_PRIORITY_ORDER)
                    .build();

            for (String syn : s.synonyms()) {
                sense.getSynonyms().add(SenseSynonym.builder().sense(sense).synonymWord(syn).build());
            }
            for (String ant : s.antonyms()) {
                sense.getAntonyms().add(SenseAntonym.builder().sense(sense).antonymWord(ant).build());
            }
            for (String col : s.collocations()) {
                sense.getCollocations().add(SenseCollocation.builder().sense(sense).collocationWord(col).build());
            }
            vocab.getSenses().add(sense);
        }

        // Populate raw idioms
        for (PromptPhraseInput idm : crawled.idioms()) {
            vocab.getIdioms().add(Idiom.builder()
                    .vocabulary(vocab)
                    .phrase(idm.phrase())
                    .definition(idm.definitionEn())
                    .example(idm.exampleEn())
                    .dataSource(crawled.dataSource())
                    .isRecommended(false)
                    .build());
        }

        // Populate raw phrasal verbs
        for (PromptPhraseInput pv : crawled.phrasalVerbs()) {
            vocab.getPhrasalVerbs().add(PhrasalVerb.builder()
                    .vocabulary(vocab)
                    .phrase(pv.phrase())
                    .definition(pv.definitionEn())
                    .example(pv.exampleEn())
                    .dataSource(crawled.dataSource())
                    .isRecommended(false)
                    .build());
        }

        return vocab;
    }

    /**
     * Merges existing, crawled, and AI-discovered word forms into both {@code wordForms} and {@code wordFormsJson}.
     *
     * @param vocab       target vocabulary entity
     * @param extraFormsA first additional form list
     * @param extraFormsB second additional form list
     * @return {@code true} if the merged form list changed
     */
    private boolean syncWordForms(Vocabulary vocab, List<String> extraFormsA, List<String> extraFormsB) {
        List<String> previous = vocab.getWordForms() != null ? vocab.getWordForms() : List.of();
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        for (String existing : collectExistingWordForms(vocab)) {
            addLowerForm(merged, existing);
        }
        if (extraFormsA != null) {
            extraFormsA.forEach(f -> addLowerForm(merged, f));
        }
        if (extraFormsB != null) {
            extraFormsB.forEach(f -> addLowerForm(merged, f));
        }
        List<String> flat = new ArrayList<>(merged);
        boolean changed = !flat.equals(previous);
        vocab.setWordForms(flat);
        try {
            vocab.setWordFormsJson(objectMapper.writeValueAsString(flat));
        } catch (Exception e) {
            log.warn("Failed to serialize wordFormsJson for '{}': {}", vocab.getNormalizedWord(), e.getMessage());
        }
        return changed;
    }

    /**
     * Collects existing lowercase word forms from both {@code wordForms} and legacy {@code wordFormsJson}.
     *
     * @param vocab vocabulary entity
     * @return deduplicated list of existing lowercase word forms
     */
    private List<String> collectExistingWordForms(Vocabulary vocab) {
        LinkedHashSet<String> forms = new LinkedHashSet<>();
        if (vocab.getWordForms() != null) {
            vocab.getWordForms().forEach(f -> addLowerForm(forms, f));
        }
        if (StringUtils.isNotBlank(vocab.getWordFormsJson())) {
            try {
                JsonNode node = objectMapper.readTree(vocab.getWordFormsJson());
                readWordFormStrings(node).forEach(f -> addLowerForm(forms, f));
            } catch (Exception ignored) {
            }
        }
        return new ArrayList<>(forms);
    }

    /**
     * Loads all allowed topics indexed by lowercase topic name.
     *
     * @return map of lowercase topic name to {@link Topic} entity
     */
    private Map<String, Topic> loadAllowedTopicsByLowerName() {
        Map<String, Topic> map = new HashMap<>();
        for (Topic topic : topicRepository.findAll()) {
            if (topic != null && StringUtils.isNotBlank(topic.getName())) {
                map.putIfAbsent(topic.getName().trim().toLowerCase(Locale.ROOT), topic);
            }
        }
        return map;
    }

    /**
     * Matches a candidate topic name against allowed database topics without ever creating new topics.
     *
     * @param candidateTopic           topic name returned by AI
     * @param allowedTopicsByLowerName map of allowed topics
     * @return matched {@link Topic} entity, or {@code null}
     */
    private static Topic matchExistingTopic(String candidateTopic, Map<String, Topic> allowedTopicsByLowerName) {
        if (StringUtils.isBlank(candidateTopic) || allowedTopicsByLowerName == null) {
            return null;
        }
        return allowedTopicsByLowerName.get(candidateTopic.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Converts AI extra-example DTOs into JSONB-compatible maps.
     *
     * @param items extra example items
     * @return list of {@code {"en": ..., "vn": ...}} maps
     */
    private static List<Map<String, String>> toExtraExamples(List<ExtraExampleItem> items) {
        if (items == null || items.isEmpty()) {
            return new ArrayList<>();
        }
        List<Map<String, String>> result = new ArrayList<>();
        for (ExtraExampleItem item : items) {
            if (item == null || StringUtils.isBlank(item.getEn())) {
                continue;
            }
            Map<String, String> map = new LinkedHashMap<>();
            map.put("en", item.getEn().trim());
            map.put("vn", StringUtils.defaultString(StringUtils.trimToNull(item.getVn())));
            result.add(map);
        }
        return result;
    }

    /**
     * Validates a candidate CEFR level string and falls back if invalid.
     *
     * @param candidate raw CEFR string
     * @param fallback  fallback CEFR level
     * @return validated CEFR level
     */
    private static String resolveCefr(String candidate, String fallback) {
        if (StringUtils.isNotBlank(candidate)) {
            String upper = candidate.trim().toUpperCase(Locale.ROOT);
            if (VALID_CEFR.contains(upper)) {
                return upper;
            }
        }
        return fallback;
    }

    /**
     * Extracts English sentences from persisted extra-example JSONB maps.
     *
     * @param extraExamples persisted extra-example map list
     * @return list of trimmed English example strings
     */
    private static List<String> readExtraExampleStrings(List<Map<String, String>> extraExamples) {
        if (extraExamples == null || extraExamples.isEmpty()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (Map<String, String> ex : extraExamples) {
            if (ex != null && StringUtils.isNotBlank(ex.get("en"))) {
                list.add(ex.get("en").trim());
            }
        }
        return list;
    }
}
