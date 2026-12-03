package com.parrotalk.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.UserNotificationType;
import com.parrotalk.backend.constant.VocabularyCrawlStatus;
import com.parrotalk.backend.constant.VocabularyDataSource;
import com.parrotalk.backend.dto.enrichment.AiEnrichedPhraseItem;
import com.parrotalk.backend.dto.enrichment.AiEnrichedSenseItem;
import com.parrotalk.backend.dto.enrichment.AiEnrichmentResponse;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.SenseAntonym;
import com.parrotalk.backend.entity.SenseCollocation;
import com.parrotalk.backend.entity.SenseSynonym;
import com.parrotalk.backend.entity.Topic;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.TopicRepository;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional persistence service for vocabulary crawl enrichment results, keeping all
 * Spring Data JPA reads and writes separate from external LLM calls.
 *
 * @author MinhTuMTN
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VocabularyEnrichmentPersistenceService {

    /** Default part of speech when neither raw payload nor AI provides one */
    private static final String DEFAULT_PART_OF_SPEECH = "noun";

    /** Default CEFR level when neither raw payload nor AI provides one */
    private static final String DEFAULT_CEFR_LEVEL = "B1";

    /** Default pronunciation accent */
    private static final String DEFAULT_ACCENT = "US";

    /** JSON field names used when reading raw crawler payloads */
    private static final String KEY_WORD = "word";
    private static final String KEY_WORD_FORMS = "wordForms";
    private static final String KEY_PRONUNCIATIONS = "pronunciations";
    private static final String KEY_SENSES = "senses";
    private static final String KEY_ACCENT = "accent";
    private static final String KEY_IPA = "ipa";
    private static final String KEY_AUDIO_URL = "audioUrl";
    private static final String KEY_CEFR_LEVEL = "cefrLevel";
    private static final String KEY_SYNONYMS = "synonyms";
    private static final String KEY_ANTONYMS = "antonyms";
    private static final String KEY_COLLOCATIONS = "collocations";

    /** Repository for persisting vocabulary aggregates */
    private final VocabularyRepository vocabularyRepository;

    /** Repository for looking up or creating sense topics */
    private final TopicRepository topicRepository;

    /** Repository for updating custom list item crawl status and selections */
    private final VocabularyListItemRepository listItemRepository;

    /** Notification service for informing list owners of crawl completion or failure */
    private final UserNotificationService userNotificationService;

    /** JSON mapper for serializing normalized word forms */
    private final ObjectMapper objectMapper;

    /**
     * Resolves the raw word from an existing list item when the crawl message omitted the word field.
     *
     * @param listItemId optional list item UUID
     * @return optional raw word stored on the list item
     */
    @Transactional(readOnly = true)
    public Optional<String> findListItemRawWord(@Nullable UUID listItemId) {
        if (listItemId == null) {
            return Optional.empty();
        }
        return listItemRepository.findById(listItemId)
                .map(VocabularyListItem::getRawWord)
                .filter(StringUtils::isNotBlank);
    }

    /**
     * Marks a failed crawl job on the associated list item and notifies the list owner.
     *
     * @param listItemId optional list item UUID
     * @param errorMsg   failure reason reported by the crawler
     */
    @Transactional
    public void handleFailedCrawl(@Nullable UUID listItemId, String errorMsg) {
        if (listItemId == null) {
            return;
        }
        VocabularyListItem listItem = listItemRepository.findById(listItemId).orElse(null);
        if (listItem == null) {
            return;
        }

        listItem.setCrawlStatus(VocabularyCrawlStatus.FAILED);
        listItem.setCrawlErrorMessage(errorMsg);
        listItemRepository.save(listItem);

        VocabularyList vocabList = listItem.getVocabularyList();
        if (vocabList != null && vocabList.getOwner() != null) {
            userNotificationService.notifyUser(
                    vocabList.getOwner(),
                    UserNotificationType.VOCAB_CRAWL_FAILED,
                    "Không thể thu thập từ '" + listItem.getRawWord() + "'",
                    "Quá trình thu thập từ '" + listItem.getRawWord() + "' gặp lỗi: " + errorMsg,
                    vocabList.getId(),
                    Map.of(KEY_WORD, listItem.getRawWord(), "error", errorMsg)
            );
        }
    }

    /**
     * Persists an enriched vocabulary aggregate, updates any referencing list item, and notifies the owner.
     *
     * @param word           trimmed headword
     * @param resolvedSource resolved {@link VocabularyDataSource}
     * @param payload        raw crawler payload JSON
     * @param enriched       AI-enriched response
     * @param listItemId     optional list item UUID that triggered the crawl
     * @param fallbackListId optional list ID parsed from the crawl message
     * @return saved {@link Vocabulary} entity
     * @throws JsonProcessingException if word forms serialization fails
     */
    @Transactional
    public Vocabulary persistEnrichmentResult(
            String word,
            VocabularyDataSource resolvedSource,
            JsonNode payload,
            AiEnrichmentResponse enriched,
            @Nullable UUID listItemId,
            @Nullable UUID fallbackListId) throws JsonProcessingException {
        Vocabulary savedVocab = upsertVocabulary(word, resolvedSource, payload, enriched);

        if (listItemId == null) {
            return savedVocab;
        }

        VocabularyListItem listItem = listItemRepository.findById(listItemId).orElse(null);
        if (listItem == null) {
            return savedVocab;
        }

        listItem.setVocabulary(savedVocab);
        listItem.setCrawlStatus(VocabularyCrawlStatus.COMPLETED);
        listItem.setCrawlErrorMessage(null);
        listItem.setSelectedSenseIds(VocabularyEnrichmentAiService.selectDefaultSenseIds(savedVocab.getSenses()));
        listItem.setSelectedIdiomIds(
                savedVocab.getIdioms().stream().map(Idiom::getId).filter(Objects::nonNull).toList());
        listItem.setSelectedPhrasalVerbIds(
                savedVocab.getPhrasalVerbs().stream().map(PhrasalVerb::getId).filter(Objects::nonNull).toList());
        listItemRepository.save(listItem);

        VocabularyList vocabList = listItem.getVocabularyList();
        User owner = vocabList != null ? vocabList.getOwner() : null;
        UUID refListId = vocabList != null ? vocabList.getId() : fallbackListId;

        if (owner != null) {
            userNotificationService.notifyUser(
                    owner,
                    UserNotificationType.VOCAB_CRAWL_COMPLETED,
                    "Đã thu thập xong từ '" + savedVocab.getWord() + "'",
                    "Từ '" + savedVocab.getWord() + "' đã được thu thập (" + resolvedSource.name()
                            + ") và bổ sung " + savedVocab.getSenses().size() + " nghĩa vào danh sách của bạn.",
                    refListId,
                    Map.of(
                            KEY_WORD, savedVocab.getWord(),
                            "vocabularyId", savedVocab.getId() != null ? savedVocab.getId().toString() : "",
                            "listItemId", listItem.getId() != null ? listItem.getId().toString() : "",
                            "dataSource", resolvedSource.name(),
                            "senseCount", savedVocab.getSenses().size()
                    )
            );
        }

        return savedVocab;
    }

    /**
     * Upserts the {@link Vocabulary} entity and merges pronunciations, senses, idioms, and phrasal verbs
     * without removing existing child IDs.
     *
     * @param word           trimmed headword
     * @param resolvedSource resolved data source
     * @param payload        raw crawler JSON payload
     * @param enriched       AI enrichment payload
     * @return saved {@link Vocabulary}
     * @throws JsonProcessingException if word forms serialization fails
     */
    private Vocabulary upsertVocabulary(
            String word,
            VocabularyDataSource resolvedSource,
            JsonNode payload,
            AiEnrichmentResponse enriched) throws JsonProcessingException {
        String normalizedWord = word.trim().toLowerCase(Locale.ROOT);
        List<Vocabulary> existingList = vocabularyRepository.findByNormalizedWordIn(List.of(normalizedWord));
        Vocabulary vocab = existingList.isEmpty() ? new Vocabulary() : existingList.get(0);

        vocab.setWord(word.trim());
        vocab.setNormalizedWord(normalizedWord);
        if (vocab.getId() == null || vocab.getDataSource() == null) {
            vocab.setDataSource(resolvedSource);
        }
        if (StringUtils.isBlank(vocab.getCommonMeaningVn())
                && StringUtils.isNotBlank(enriched.getCommonMeaningVn())) {
            vocab.setCommonMeaningVn(enriched.getCommonMeaningVn().trim());
        }

        List<String> wordForms = VocabularyEnrichmentAiService.readStringList(payload.path(KEY_WORD_FORMS));
        if (wordForms.isEmpty() && enriched.getWordForms() != null) {
            wordForms = enriched.getWordForms();
        }
        if (!wordForms.isEmpty()) {
            List<String> normalizedForms = wordForms.stream()
                    .filter(StringUtils::isNotBlank)
                    .map(f -> f.trim().toLowerCase(Locale.ROOT))
                    .distinct()
                    .toList();
            vocab.setWordForms(new ArrayList<>(normalizedForms));
            vocab.setWordFormsJson(objectMapper.writeValueAsString(normalizedForms));
        }

        mergePronunciations(vocab, payload.path(KEY_PRONUNCIATIONS));
        mergeSenses(vocab, resolvedSource, payload.path(KEY_SENSES), enriched.getSenses());
        mergeIdioms(vocab, resolvedSource, enriched.getIdioms());
        mergePhrasalVerbs(vocab, resolvedSource, enriched.getPhrasalVerbs());

        return vocabularyRepository.save(vocab);
    }

    /**
     * Merges crawled pronunciations into the vocabulary by accent while preserving existing entries.
     *
     * @param vocab    target vocabulary entity
     * @param rawProns JSON array node of pronunciations
     */
    private void mergePronunciations(Vocabulary vocab, JsonNode rawProns) {
        if (!rawProns.isArray() || rawProns.isEmpty()) {
            return;
        }
        Map<String, VocabularyPronunciation> existingByAccent = new HashMap<>();
        for (VocabularyPronunciation existing : vocab.getPronunciations()) {
            if (existing.getAccent() != null) {
                existingByAccent.put(existing.getAccent().toUpperCase(Locale.ROOT), existing);
            }
        }
        for (JsonNode pronNode : rawProns) {
            String accent = pronNode.path(KEY_ACCENT).asText(DEFAULT_ACCENT).trim();
            String ipa = pronNode.path(KEY_IPA).asText("");
            String audioUrl = pronNode.path(KEY_AUDIO_URL).asText("");
            String accentKey = accent.toUpperCase(Locale.ROOT);
            VocabularyPronunciation existing = existingByAccent.get(accentKey);
            if (existing != null) {
                if (StringUtils.isNotBlank(ipa)) {
                    existing.setIpa(ipa);
                }
                if (StringUtils.isNotBlank(audioUrl)) {
                    existing.setAudioUrl(audioUrl);
                }
            } else {
                VocabularyPronunciation pron = VocabularyPronunciation.builder()
                        .vocabulary(vocab)
                        .accent(accent)
                        .ipa(ipa)
                        .audioUrl(audioUrl)
                        .build();
                vocab.getPronunciations().add(pron);
                existingByAccent.put(accentKey, pron);
            }
        }
    }

    /**
     * Appends non-duplicate enriched senses using a per-call {@link Topic} cache to prevent N+1 lookups.
     *
     * @param vocab          target vocabulary entity
     * @param resolvedSource resolved data source
     * @param rawSenses      raw crawled senses JSON node
     * @param enrichedSenses AI-enriched senses
     */
    private void mergeSenses(
            Vocabulary vocab,
            VocabularyDataSource resolvedSource,
            JsonNode rawSenses,
            List<AiEnrichedSenseItem> enrichedSenses) {
        if (enrichedSenses == null || enrichedSenses.isEmpty()) {
            return;
        }

        Set<String> existingDefs = new HashSet<>();
        for (VocabularySense existingSense : vocab.getSenses()) {
            if (existingSense.getDefinitionEn() != null) {
                existingDefs.add(existingSense.getDefinitionEn().trim().toLowerCase(Locale.ROOT));
            }
        }

        // Cache resolved topics within this transaction so repeated topic names do not trigger N+1 queries
        Map<String, Topic> topicCache = new HashMap<>();

        for (int i = 0; i < enrichedSenses.size(); i++) {
            AiEnrichedSenseItem item = enrichedSenses.get(i);
            String defKey = item.getDefinitionEn() != null
                    ? item.getDefinitionEn().trim().toLowerCase(Locale.ROOT)
                    : "";
            if (!defKey.isEmpty() && !existingDefs.add(defKey)) {
                continue;
            }

            JsonNode rawSenseNode = (rawSenses.isArray() && i < rawSenses.size()) ? rawSenses.get(i) : null;
            boolean hadCefrInRaw = rawSenseNode != null
                    && StringUtils.isNotBlank(rawSenseNode.path(KEY_CEFR_LEVEL).asText(""));

            String cefr = StringUtils.isNotBlank(item.getCefrLevel())
                    ? item.getCefrLevel().trim().toUpperCase(Locale.ROOT)
                    : DEFAULT_CEFR_LEVEL;

            VocabularySense sense = VocabularySense.builder()
                    .vocabulary(vocab)
                    .partOfSpeech(item.getPartOfSpeech() != null ? item.getPartOfSpeech() : DEFAULT_PART_OF_SPEECH)
                    .cefrLevel(cefr)
                    .isAiCefr(!hadCefrInRaw)
                    .dataSource(resolvedSource)
                    .definitionEn(item.getDefinitionEn())
                    .definitionVn(item.getDefinitionVn())
                    .exampleEn(item.getExampleEn())
                    .exampleVn(item.getExampleVn())
                    .build();

            if (StringUtils.isNotBlank(item.getTopic())) {
                sense.setTopic(resolveOrCreateTopic(item.getTopic().trim(), topicCache));
            }

            mergeSenseRelations(sense, rawSenseNode, item);
            vocab.getSenses().add(sense);
        }
    }

    /**
     * Resolves a {@link Topic} by exact name from the local cache or database, creating one if absent.
     *
     * @param topicName  trimmed topic name
     * @param topicCache per-invocation topic cache
     * @return persisted or existing {@link Topic}
     */
    private Topic resolveOrCreateTopic(String topicName, Map<String, Topic> topicCache) {
        Topic cached = topicCache.get(topicName);
        if (cached != null) {
            return cached;
        }
        Topic topic = topicRepository.findByName(topicName).orElseGet(() -> {
            Topic newTopic = new Topic();
            newTopic.setName(topicName);
            return topicRepository.save(newTopic);
        });
        topicCache.put(topicName, topic);
        return topic;
    }

    /**
     * Merges synonyms, antonyms, and collocations from both raw payload and AI output onto a sense.
     *
     * @param sense        target sense entity
     * @param rawSenseNode optional raw JSON node for this sense
     * @param item         AI-enriched sense item
     */
    private void mergeSenseRelations(VocabularySense sense, @Nullable JsonNode rawSenseNode, AiEnrichedSenseItem item) {
        Set<String> mergedSyns = mergeDistinctWords(
                rawSenseNode != null ? VocabularyEnrichmentAiService.readStringList(rawSenseNode.path(KEY_SYNONYMS)) : List.of(),
                item.getSynonyms());
        for (String syn : mergedSyns) {
            sense.getSynonyms().add(SenseSynonym.builder().sense(sense).synonymWord(syn).build());
        }

        Set<String> mergedAnts = mergeDistinctWords(
                rawSenseNode != null ? VocabularyEnrichmentAiService.readStringList(rawSenseNode.path(KEY_ANTONYMS)) : List.of(),
                item.getAntonyms());
        for (String ant : mergedAnts) {
            sense.getAntonyms().add(SenseAntonym.builder().sense(sense).antonymWord(ant).build());
        }

        Set<String> mergedCols = mergeDistinctWords(
                rawSenseNode != null ? VocabularyEnrichmentAiService.readStringList(rawSenseNode.path(KEY_COLLOCATIONS)) : List.of(),
                item.getCollocations());
        for (String col : mergedCols) {
            sense.getCollocations().add(SenseCollocation.builder().sense(sense).collocationWord(col).build());
        }
    }

    /**
     * Combines two optional word lists while preserving insertion order and trimming blank entries.
     *
     * @param rawWords raw list from crawler payload
     * @param aiWords  enriched list from AI response
     * @return ordered deduplicated set of trimmed strings
     */
    private Set<String> mergeDistinctWords(List<String> rawWords, @Nullable List<String> aiWords) {
        Set<String> merged = new LinkedHashSet<>();
        for (String w : rawWords) {
            if (StringUtils.isNotBlank(w)) {
                merged.add(w.trim());
            }
        }
        if (aiWords != null) {
            for (String w : aiWords) {
                if (StringUtils.isNotBlank(w)) {
                    merged.add(w.trim());
                }
            }
        }
        return merged;
    }

    /**
     * Appends non-duplicate enriched idioms to the vocabulary.
     *
     * @param vocab          target vocabulary entity
     * @param resolvedSource resolved data source
     * @param idioms         AI-enriched idioms list
     */
    private void mergeIdioms(
            Vocabulary vocab,
            VocabularyDataSource resolvedSource,
            @Nullable List<AiEnrichedPhraseItem> idioms) {
        if (idioms == null || idioms.isEmpty()) {
            return;
        }
        Set<String> existingIdioms = new HashSet<>();
        for (Idiom existingIdm : vocab.getIdioms()) {
            if (existingIdm.getPhrase() != null) {
                existingIdioms.add(existingIdm.getPhrase().trim().toLowerCase(Locale.ROOT));
            }
        }
        for (AiEnrichedPhraseItem idm : idioms) {
            if (StringUtils.isBlank(idm.getPhrase())) {
                continue;
            }
            String phraseKey = idm.getPhrase().trim().toLowerCase(Locale.ROOT);
            if (!existingIdioms.add(phraseKey)) {
                continue;
            }
            vocab.getIdioms().add(Idiom.builder()
                    .vocabulary(vocab)
                    .phrase(idm.getPhrase().trim())
                    .definition(idm.getDefinitionEn())
                    .definitionVn(idm.getDefinitionVn())
                    .example(idm.getExampleEn())
                    .exampleVn(idm.getExampleVn())
                    .dataSource(resolvedSource)
                    .build());
        }
    }

    /**
     * Appends non-duplicate enriched phrasal verbs to the vocabulary.
     *
     * @param vocab          target vocabulary entity
     * @param resolvedSource resolved data source
     * @param phrasalVerbs   AI-enriched phrasal verbs list
     */
    private void mergePhrasalVerbs(
            Vocabulary vocab,
            VocabularyDataSource resolvedSource,
            @Nullable List<AiEnrichedPhraseItem> phrasalVerbs) {
        if (phrasalVerbs == null || phrasalVerbs.isEmpty()) {
            return;
        }
        Set<String> existingPvs = new HashSet<>();
        for (PhrasalVerb existingPv : vocab.getPhrasalVerbs()) {
            if (existingPv.getPhrase() != null) {
                existingPvs.add(existingPv.getPhrase().trim().toLowerCase(Locale.ROOT));
            }
        }
        for (AiEnrichedPhraseItem pv : phrasalVerbs) {
            if (StringUtils.isBlank(pv.getPhrase())) {
                continue;
            }
            String phraseKey = pv.getPhrase().trim().toLowerCase(Locale.ROOT);
            if (!existingPvs.add(phraseKey)) {
                continue;
            }
            vocab.getPhrasalVerbs().add(PhrasalVerb.builder()
                    .vocabulary(vocab)
                    .phrase(pv.getPhrase().trim())
                    .definition(pv.getDefinitionEn())
                    .definitionVn(pv.getDefinitionVn())
                    .example(pv.getExampleEn())
                    .exampleVn(pv.getExampleVn())
                    .dataSource(resolvedSource)
                    .build());
        }
    }
}
