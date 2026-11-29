package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.VocabularyDataSource;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CollocationItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CuratedPhraseItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.CuratedSenseItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.ExtraExampleItem;
import com.parrotalk.backend.dto.lookup.VocabCurationAiResponse.WordMeaningItem;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.PhrasalVerb;
import com.parrotalk.backend.entity.SenseAntonym;
import com.parrotalk.backend.entity.Topic;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.TopicRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import com.parrotalk.backend.dto.lookup.CrawlResponse;
import com.parrotalk.backend.dto.lookup.CurationResult;
import com.parrotalk.backend.util.WordNormalizer;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VocabularyLookupCurationServiceTest {

    @Mock
    private AiCoreClient aiCoreClient;

    @Mock
    private VocabularyRepository vocabularyRepository;

    @Mock
    private TopicRepository topicRepository;

    private ObjectMapper objectMapper;
    private VocabularyLookupCurationService service;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        VocabularyLookupCurationPersistenceService persistenceService =
                new VocabularyLookupCurationPersistenceService(
                        vocabularyRepository,
                        topicRepository,
                        objectMapper,
                        new VocabularyCurationGuardrailService()
                );
        service = new VocabularyLookupCurationService(
                aiCoreClient,
                objectMapper,
                new WordNormalizer(),
                persistenceService
        );
    }

    @Test
    void curateExistingVocabulary_PreservesAllUuidsInPlaceSyncsWordFormsAndNeverCreatesTopics() {
        UUID vocabId = UUID.randomUUID();
        UUID sense1Id = UUID.randomUUID();
        UUID sense2Id = UUID.randomUUID();
        UUID idiomId = UUID.randomUUID();
        UUID pvId = UUID.randomUUID();

        Topic educationTopic = Topic.builder().id(UUID.randomUUID()).name("Giáo dục & Học tập").build();
        when(topicRepository.findAll()).thenReturn(List.of(educationTopic));

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("resilient")
                .normalizedWord("resilient")
                .wordForms(List.of("Resilient"))
                .isAiCurated(false)
                .build();

        VocabularySense s1 = VocabularySense.builder()
                .id(sense1Id)
                .vocabulary(vocab)
                .partOfSpeech("adjective")
                .cefrLevel("B2")
                .definitionEn("able to recover quickly")
                .build();
        VocabularySense s2 = VocabularySense.builder()
                .id(sense2Id)
                .vocabulary(vocab)
                .partOfSpeech("adjective")
                .cefrLevel("C2")
                .definitionEn("springing back into shape")
                .build();
        vocab.getSenses().add(s1);
        vocab.getSenses().add(s2);

        Idiom idiom = Idiom.builder()
                .id(idiomId)
                .vocabulary(vocab)
                .phrase("resilient under pressure")
                .definition("staying strong during difficulty")
                .build();
        vocab.getIdioms().add(idiom);

        PhrasalVerb pv = PhrasalVerb.builder()
                .id(pvId)
                .vocabulary(vocab)
                .phrase("bounce back")
                .definition("recover")
                .build();
        vocab.getPhrasalVerbs().add(pv);

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));

        VocabCurationAiResponse aiResp = VocabCurationAiResponse.builder()
                .commonMeaningVn("kiên cường, hồi phục nhanh")
                .wordForms(List.of("Resiliently", "resilience"))
                .senses(List.of(
                        CuratedSenseItem.builder()
                                .index(0)
                                .recommended(true)
                                .priorityOrder(1)
                                .definitionVn("kiên cường, nhanh chóng hồi phục sau khó khăn")
                                .usageContextVn("Thường dùng cho con người hoặc nền kinh tế")
                                .exampleEn("Children are remarkably resilient.")
                                .exampleVn("Trẻ em có khả năng phục hồi đáng kinh ngạc.")
                                .extraExamples(List.of(new ExtraExampleItem("A resilient economy recovers fast.", "Nền kinh tế vững vàng phục hồi nhanh.")))
                                .collocations(List.of(new CollocationItem("resilient economy", "nền kinh tế vững vàng")))
                                .synonyms(List.of(new WordMeaningItem("adaptable", "dễ thích nghi")))
                                .antonyms(List.of(new WordMeaningItem("fragile", "mong manh")))
                                .topic("giáo dục & học tập")
                                .build(),
                        // Sense 1 omitted or assigned invented topic -> invented topic must NOT be inserted
                        CuratedSenseItem.builder()
                                .index(1)
                                .recommended(false)
                                .priorityOrder(100)
                                .definitionVn("đàn hồi")
                                .topic("Invented Nonexistent Topic")
                                .build()
                ))
                .idioms(List.of(CuratedPhraseItem.builder()
                        .index(0)
                        .recommended(true)
                        .definitionVn("kiên cường trước áp lực")
                        .usageContextVn("Dùng trong ngữ cảnh trang trọng/IELTS")
                        .build()))
                .phrasalVerbs(List.of(CuratedPhraseItem.builder()
                        .index(0)
                        .recommended(true)
                        .definitionVn("vực dậy nhanh chóng")
                        .build()))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(),
                anyString(),
                anyString(),
                eq(VocabCurationAiResponse.class),
                any(Function.class)
        )).thenReturn(new AiCallResult<>(aiResp, "groq:openai/gpt-oss-120b"));

        CurationResult result = service.curateExistingVocabulary(vocabId);

        assertThat(result.aiCurated()).isTrue();
        assertThat(vocab.getSenses()).hasSize(2);
        // Same exact object instances & UUIDs preserved!
        assertThat(vocab.getSenses().get(0)).isSameAs(s1);
        assertThat(vocab.getSenses().get(0).getId()).isEqualTo(sense1Id);
        assertThat(vocab.getSenses().get(1)).isSameAs(s2);
        assertThat(vocab.getSenses().get(1).getId()).isEqualTo(sense2Id);
        assertThat(vocab.getIdioms().get(0)).isSameAs(idiom);
        assertThat(vocab.getIdioms().get(0).getId()).isEqualTo(idiomId);
        assertThat(vocab.getPhrasalVerbs().get(0)).isSameAs(pv);
        assertThat(vocab.getPhrasalVerbs().get(0).getId()).isEqualTo(pvId);

        assertThat(s1.getIsRecommended()).isTrue();
        assertThat(s1.getPriorityOrder()).isEqualTo(1);
        assertThat(s1.getUsageContextVn()).contains("con người");
        assertThat(s1.getExtraExamples()).hasSize(1);
        assertThat(s1.getCollocations().get(0).getCollocationVn()).isEqualTo("nền kinh tế vững vàng");
        assertThat(s1.getTopic()).isEqualTo(educationTopic);

        assertThat(s2.getIsRecommended()).isFalse();
        assertThat(s2.getPriorityOrder()).isEqualTo(100);
        assertThat(s2.getTopic()).isNull();
        verify(topicRepository, never()).save(any());

        // Dual word_forms sync
        assertThat(vocab.getWordForms()).containsExactly("resilient", "resiliently", "resilience");
        assertThat(vocab.getWordFormsJson()).contains("resiliently").contains("resilience");
        assertThat(vocab.getIsAiCurated()).isTrue();
        assertThat(vocab.getCuratedByModel()).isEqualTo("groq:openai/gpt-oss-120b");
        assertThat(vocab.getCurationVersion()).isEqualTo(1);
    }

    @Test
    void curateAndPersistCrawledWord_WhenAllProvidersFail_PersistsRawWithAiCuratedFalse() throws Exception {
        when(topicRepository.findAll()).thenReturn(List.of());
        when(vocabularyRepository.findByNormalizedWord("ephemeral")).thenReturn(Optional.empty());
        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(),
                anyString(),
                anyString(),
                eq(VocabCurationAiResponse.class),
                any(Function.class)
        )).thenThrow(new RuntimeException("All AI providers failed"));

        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> {
            Vocabulary v = inv.getArgument(0);
            if (v.getId() == null) {
                v.setId(UUID.randomUUID());
            }
            return v;
        });

        JsonNode payload = objectMapper.valueToTree(Map.of(
                "word", "ephemeral",
                "wordForms", List.of(Map.of("word", "Ephemerally", "partOfSpeech", "adverb")),
                "pronunciations", List.of(Map.of("accent", "US", "ipa", "/ɪˈfem.ər.əl/", "audioUrl", "")),
                "senses", List.of(Map.of(
                        "partOfSpeech", "adjective",
                        "cefrLevel", "C2",
                        "definitionEn", "lasting for a very short time",
                        "exampleEn", "Fame is ephemeral."
                ))
        ));
        CrawlResponse crawlResponse = new CrawlResponse("ephemeral", "SUCCESS", "OXFORD_CRAWLER", null, payload);

        CurationResult result = service.curateAndPersistCrawledWord("ephemeral", crawlResponse);

        assertThat(result.aiCurated()).isFalse();
        assertThat(result.notice()).isNotBlank();

        ArgumentCaptor<Vocabulary> captor = ArgumentCaptor.forClass(Vocabulary.class);
        verify(vocabularyRepository).save(captor.capture());
        Vocabulary saved = captor.getValue();

        assertThat(saved.getIsAiCurated()).isFalse();
        assertThat(saved.getCurationVersion()).isZero();
        assertThat(saved.getDataSource()).isEqualTo(VocabularyDataSource.OXFORD_CRAWLER);
        assertThat(saved.getWordForms()).containsExactly("ephemerally");
        assertThat(saved.getWordFormsJson()).contains("ephemerally");
        assertThat(saved.getSenses()).hasSize(1);
        assertThat(saved.getSenses().get(0).getIsRecommended()).isFalse();
    }

    @Test
    void curateAndPersistCrawledWord_RedirectedWordUsesCanonicalNormalizedWordAndClampsMeaningAndPreservesExamplesEn()
            throws Exception {
        UUID existingMitigateId = UUID.randomUUID();
        Vocabulary existingMitigate = Vocabulary.builder()
                .id(existingMitigateId)
                .word("mitigate")
                .normalizedWord("mitigate")
                .wordForms(List.of("mitigates"))
                .isAiCurated(true)
                .build();

        when(topicRepository.findAll()).thenReturn(List.of());
        when(vocabularyRepository.findByNormalizedWord("mitigate")).thenReturn(Optional.of(existingMitigate));
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));
        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenThrow(new RuntimeException("AI unavailable"));

        JsonNode payload = objectMapper.valueToTree(Map.of(
                "word", "mitigate",
                "wordForms", List.of("mitigating"),
                "senses", List.of(Map.of(
                        "partOfSpeech", "verb",
                        "definitionEn", "make less severe",
                        "examplesEn", List.of("Ex 1", "Ex 2", "Ex 3", "Ex 4")
                ))
        ));
        CrawlResponse redirected = new CrawlResponse("mitigate", "SUCCESS", "OXFORD_CRAWLER", null, payload);

        CurationResult existingResult = service.curateAndPersistCrawledWord("mitigated", redirected);
        assertThat(existingResult.vocabularyId()).isEqualTo(existingMitigateId);
        assertThat(existingResult.aiCurated()).isTrue();
        assertThat(existingMitigate.getWordForms()).contains("mitigates", "mitigating", "mitigated");
        verify(vocabularyRepository).findByNormalizedWord("mitigate");
        verify(vocabularyRepository, never()).findByNormalizedWord("mitigated");

        // Now test fresh insert on AI failure preserves up to 3 crawled examplesEn + AI >500 char clamp
        when(vocabularyRepository.findByNormalizedWord("alleviate")).thenReturn(Optional.empty());
        JsonNode alleviatePayload = objectMapper.valueToTree(Map.of(
                "word", "alleviate",
                "senses", List.of(Map.of(
                        "partOfSpeech", "verb",
                        "definitionEn", "make suffering less severe",
                        "examplesEn", List.of("Ex A", "Ex B", "Ex C", "Ex D")
                ))
        ));
        CrawlResponse alleviateCrawl = new CrawlResponse("alleviate", "SUCCESS", "OXFORD_CRAWLER", null, alleviatePayload);
        service.curateAndPersistCrawledWord("alleviated", alleviateCrawl);

        ArgumentCaptor<Vocabulary> savedCaptor = ArgumentCaptor.forClass(Vocabulary.class);
        verify(vocabularyRepository, org.mockito.Mockito.times(2)).save(savedCaptor.capture());
        Vocabulary newlySaved = savedCaptor.getAllValues().get(1);
        assertThat(newlySaved.getNormalizedWord()).isEqualTo("alleviate");
        assertThat(newlySaved.getWordForms()).contains("alleviated");
        assertThat(newlySaved.getSenses().get(0).getExampleEn()).isEqualTo("Ex A");
        assertThat(newlySaved.getSenses().get(0).getExtraExamples())
                .extracting(m -> m.get("en"))
                .containsExactly("Ex B", "Ex C");

        // Test commonMeaningVn clamp to 500 chars
        UUID longVocabId = UUID.randomUUID();
        Vocabulary rawLong = Vocabulary.builder()
                .id(longVocabId)
                .word("testword")
                .normalizedWord("testword")
                .isAiCurated(false)
                .build();
        when(vocabularyRepository.findByIdWithGraph(longVocabId)).thenReturn(Optional.of(rawLong));
        String over500 = "x".repeat(620);
        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenReturn(new AiCallResult<>(
                        VocabCurationAiResponse.builder().commonMeaningVn(over500).build(),
                        "groq:openai/gpt-oss-120b"));

        service.curateExistingVocabulary(longVocabId);
        assertThat(rawLong.getCommonMeaningVn()).hasSize(500);
    }

    @Test
    void curateExistingVocabulary_MarksDuplicateSensesWithoutDeletingUuidsAndCleansPunctuation() {
        UUID vocabId = UUID.randomUUID();
        UUID s0Id = UUID.randomUUID();
        UUID s1Id = UUID.randomUUID();
        UUID s2Id = UUID.randomUUID();
        UUID s3Id = UUID.randomUUID();
        UUID s4Id = UUID.randomUUID();

        when(topicRepository.findAll()).thenReturn(List.of());

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("pupil")
                .normalizedWord("pupil")
                .isAiCurated(false)
                .build();

        VocabularySense s0 = VocabularySense.builder()
                .id(s0Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("a person who is being taught , especially a child in a school")
                .build();
        VocabularySense s1 = VocabularySense.builder()
                .id(s1Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("a person who is taught art or music by an expert")
                .build();
        VocabularySense s2 = VocabularySense.builder()
                .id(s2Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("the small round black area at the centre of the eye")
                .build();
        VocabularySense s3 = VocabularySense.builder()
                .id(s3Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("a child in school who is being taught")
                .build();
        VocabularySense s4 = VocabularySense.builder()
                .id(s4Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("the small round black area at the center of the eye")
                .build();
        vocab.getSenses().addAll(List.of(s0, s1, s2, s3, s4));

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));

        VocabCurationAiResponse aiResponse = VocabCurationAiResponse.builder()
                .commonMeaningVn("học sinh; đồng tử mắt")
                .senses(List.of(
                        CuratedSenseItem.builder()
                                .index(0).recommended(true).priorityOrder(1)
                                .definitionVn("học sinh")
                                .build(),
                        CuratedSenseItem.builder()
                                .index(1).recommended(true).priorityOrder(2)
                                .definitionVn("học trò nghệ thuật hoặc âm nhạc")
                                .build(),
                        CuratedSenseItem.builder()
                                .index(2).recommended(true).priorityOrder(3)
                                .definitionVn("đồng tử (con ngươi)")
                                .build(),
                        CuratedSenseItem.builder()
                                .index(3).duplicateOfIndex(0).recommended(true).priorityOrder(4)
                                .definitionVn("học sinh")
                                .build(),
                        CuratedSenseItem.builder()
                                .index(4).duplicateOfIndex(2).recommended(false).priorityOrder(100)
                                .definitionVn("đồng tử")
                                .build()
                ))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenReturn(new AiCallResult<>(aiResponse, "gemini-vocab:gemini-3.1-flash-lite"));

        CurationResult result = service.curateExistingVocabulary(vocabId);

        assertThat(result.aiCurated()).isTrue();
        assertThat(vocab.getSenses()).hasSize(5);
        assertThat(vocab.getSenses())
                .extracting(VocabularySense::getId)
                .containsExactly(s0Id, s1Id, s2Id, s3Id, s4Id);

        assertThat(s0.getDefinitionEn()).isEqualTo("a person who is being taught, especially a child in a school");
        assertThat(s0.getDuplicateOfSenseId()).isNull();
        assertThat(s1.getDuplicateOfSenseId()).isNull();
        assertThat(s2.getDuplicateOfSenseId()).isNull();

        assertThat(s3.getDuplicateOfSenseId()).isEqualTo(s0Id);
        assertThat(s3.getIsRecommended()).isFalse();
        assertThat(s3.getPriorityOrder()).isEqualTo(100);

        assertThat(s4.getDuplicateOfSenseId()).isEqualTo(s2Id);
        assertThat(s4.getIsRecommended()).isFalse();
        assertThat(s4.getPriorityOrder()).isEqualTo(100);
    }

    @Test
    void curateExistingVocabulary_ClearsStaleAntonymsOnEmptyListAndPersistsRelatedWords() {
        UUID vocabId = UUID.randomUUID();
        UUID eyeSenseId = UUID.randomUUID();

        when(topicRepository.findAll()).thenReturn(List.of());

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("pupil")
                .normalizedWord("pupil")
                .isAiCurated(false)
                .build();

        VocabularySense eyeSense = VocabularySense.builder()
                .id(eyeSenseId)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("the small round black area at the centre of the eye")
                .build();
        eyeSense.getAntonyms().add(SenseAntonym.builder()
                .sense(eyeSense)
                .antonymWord("cornea")
                .build());
        vocab.getSenses().add(eyeSense);

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));

        VocabCurationAiResponse aiResponse = VocabCurationAiResponse.builder()
                .commonMeaningVn("đồng tử")
                .senses(List.of(
                        CuratedSenseItem.builder()
                                .index(0)
                                .recommended(true)
                                .priorityOrder(1)
                                .definitionVn("đồng tử (con ngươi)")
                                .antonyms(List.of())
                                .relatedWords(List.of(
                                        WordMeaningItem.builder().word("iris").meaningVn("mống mắt").build(),
                                        WordMeaningItem.builder().word("cornea").meaningVn("giác mạc").build()
                                ))
                                .build()
                ))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenReturn(new AiCallResult<>(aiResponse, "gemini-vocab:gemini-3.1-flash-lite"));

        service.curateExistingVocabulary(vocabId);

        assertThat(eyeSense.getAntonyms()).isEmpty();
        assertThat(eyeSense.getRelatedWords()).hasSize(2);
        assertThat(eyeSense.getRelatedWords())
                .extracting(m -> m.get("word"))
                .containsExactly("iris", "cornea");
        assertThat(eyeSense.getRelatedWords())
                .extracting(m -> m.get("meaningVn"))
                .containsExactly("mống mắt", "giác mạc");
    }

    @Test
    void curateExistingVocabulary_BreaksCyclicDuplicateLinksSafely() {
        UUID vocabId = UUID.randomUUID();
        UUID s0Id = UUID.randomUUID();
        UUID s1Id = UUID.randomUUID();

        when(topicRepository.findAll()).thenReturn(List.of());

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("pupil")
                .normalizedWord("pupil")
                .isAiCurated(false)
                .build();

        VocabularySense s0 = VocabularySense.builder()
                .id(s0Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("a child in school")
                .build();
        VocabularySense s1 = VocabularySense.builder()
                .id(s1Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("a school child")
                .build();
        vocab.getSenses().addAll(List.of(s0, s1));

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));

        VocabCurationAiResponse aiResponse = VocabCurationAiResponse.builder()
                .commonMeaningVn("học sinh")
                .senses(List.of(
                        CuratedSenseItem.builder()
                                .index(0).duplicateOfIndex(1).recommended(false).priorityOrder(100)
                                .definitionVn("học sinh")
                                .build(),
                        CuratedSenseItem.builder()
                                .index(1).duplicateOfIndex(0).recommended(false).priorityOrder(100)
                                .definitionVn("học sinh")
                                .build()
                ))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenReturn(new AiCallResult<>(aiResponse, "gemini-vocab:gemini-3.1-flash-lite"));

        service.curateExistingVocabulary(vocabId);

        assertThat(s0.getDuplicateOfSenseId()).isNull();
        assertThat(s1.getDuplicateOfSenseId()).isEqualTo(s0Id);
    }

    @Test
    void curateExistingVocabulary_BreaksSixNodeCycleSafely() {
        UUID vocabId = UUID.randomUUID();
        when(topicRepository.findAll()).thenReturn(List.of());

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("set")
                .normalizedWord("set")
                .isAiCurated(false)
                .build();

        List<UUID> senseIds = new java.util.ArrayList<>();
        for (int i = 0; i < 7; i++) {
            UUID id = UUID.randomUUID();
            senseIds.add(id);
            vocab.getSenses().add(VocabularySense.builder()
                    .id(id)
                    .vocabulary(vocab)
                    .partOfSpeech("noun")
                    .definitionEn("distinct definition " + i)
                    .build());
        }

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));

        VocabCurationAiResponse aiResponse = VocabCurationAiResponse.builder()
                .commonMeaningVn("bộ")
                .senses(List.of(
                        CuratedSenseItem.builder().index(0).duplicateOfIndex(1).recommended(false).priorityOrder(100).build(),
                        CuratedSenseItem.builder().index(1).duplicateOfIndex(2).recommended(false).priorityOrder(100).build(),
                        CuratedSenseItem.builder().index(2).duplicateOfIndex(3).recommended(false).priorityOrder(100).build(),
                        CuratedSenseItem.builder().index(3).duplicateOfIndex(4).recommended(false).priorityOrder(100).build(),
                        CuratedSenseItem.builder().index(4).duplicateOfIndex(5).recommended(false).priorityOrder(100).build(),
                        CuratedSenseItem.builder().index(5).duplicateOfIndex(0).recommended(false).priorityOrder(100).build(),
                        CuratedSenseItem.builder().index(6).recommended(true).priorityOrder(1).definitionVn("tập hợp").build()
                ))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenReturn(new AiCallResult<>(aiResponse, "gemini-vocab:gemini-3.1-flash-lite"));

        service.curateExistingVocabulary(vocabId);

        assertThat(vocab.getSenses().get(0).getDuplicateOfSenseId()).isNull();
        for (int i = 1; i <= 5; i++) {
            assertThat(vocab.getSenses().get(i).getDuplicateOfSenseId()).isEqualTo(senseIds.get(0));
        }
        assertThat(vocab.getSenses().get(6).getDuplicateOfSenseId()).isNull();
    }

    @Test
    void curateExistingVocabulary_AppliesExactDuplicateFallbackWhenAiOmitsDuplicateOfIndex() {
        UUID vocabId = UUID.randomUUID();
        UUID s0Id = UUID.randomUUID();
        UUID s1Id = UUID.randomUUID();
        when(topicRepository.findAll()).thenReturn(List.of());

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("pupil")
                .normalizedWord("pupil")
                .isAiCurated(false)
                .build();

        VocabularySense s0 = VocabularySense.builder()
                .id(s0Id).vocabulary(vocab).partOfSpeech("noun").cefrLevel("B2")
                .definitionEn("the circular black area in the centre of an eye")
                .build();
        VocabularySense s1 = VocabularySense.builder()
                .id(s1Id).vocabulary(vocab).partOfSpeech("noun")
                .definitionEn("the circular black area in the center of an eye")
                .build();
        vocab.getSenses().addAll(List.of(s0, s1));

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));

        VocabCurationAiResponse aiResponse = VocabCurationAiResponse.builder()
                .commonMeaningVn("đồng tử")
                .senses(List.of(
                        CuratedSenseItem.builder().index(0).recommended(true).priorityOrder(1).definitionVn("đồng tử").build(),
                        CuratedSenseItem.builder().index(1).recommended(false).priorityOrder(100).definitionVn("đồng tử").build()
                ))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenReturn(new AiCallResult<>(aiResponse, "groq:openai/gpt-oss-120b"));

        service.curateExistingVocabulary(vocabId);

        assertThat(s0.getDuplicateOfSenseId()).isNull();
        assertThat(s1.getDuplicateOfSenseId()).isEqualTo(s0Id);
    }

    @Test
    void curateAndPersistCrawledWord_FlushesBrandNewVocabBeforeSettingDuplicateOfSenseId() {
        when(topicRepository.findAll()).thenReturn(List.of());
        when(vocabularyRepository.findByNormalizedWord("pupil")).thenReturn(Optional.empty());
        when(vocabularyRepository.saveAndFlush(any(Vocabulary.class))).thenAnswer(inv -> {
            Vocabulary v = inv.getArgument(0);
            if (v.getId() == null) {
                v.setId(UUID.randomUUID());
            }
            for (VocabularySense sense : v.getSenses()) {
                if (sense.getId() == null) {
                    sense.setId(UUID.randomUUID());
                }
            }
            return v;
        });
        when(vocabularyRepository.save(any(Vocabulary.class))).thenAnswer(inv -> inv.getArgument(0));

        JsonNode payload = objectMapper.valueToTree(Map.of(
                "word", "pupil",
                "senses", List.of(
                        Map.of("partOfSpeech", "noun", "definitionEn", "a child at school"),
                        Map.of("partOfSpeech", "noun", "definitionEn", "a school child")
                )
        ));
        CrawlResponse crawlResponse = new CrawlResponse("pupil", "SUCCESS", "OXFORD_CRAWLER", null, payload);

        VocabCurationAiResponse aiResponse = VocabCurationAiResponse.builder()
                .commonMeaningVn("học sinh")
                .senses(List.of(
                        CuratedSenseItem.builder().index(0).recommended(true).priorityOrder(1).definitionVn("học sinh").build(),
                        CuratedSenseItem.builder().index(1).duplicateOfIndex(0).recommended(false).priorityOrder(100).definitionVn("học sinh").build()
                ))
                .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                anyList(), anyString(), anyString(), eq(VocabCurationAiResponse.class), any(Function.class)))
                .thenReturn(new AiCallResult<>(aiResponse, "gemini-vocab:gemini-3.1-flash-lite"));

        service.curateAndPersistCrawledWord("pupil", crawlResponse);

        verify(vocabularyRepository).saveAndFlush(any(Vocabulary.class));
        ArgumentCaptor<Vocabulary> captor = ArgumentCaptor.forClass(Vocabulary.class);
        verify(vocabularyRepository).save(captor.capture());
        Vocabulary saved = captor.getValue();
        UUID canonicalId = saved.getSenses().get(0).getId();
        assertThat(canonicalId).isNotNull();
        assertThat(saved.getSenses().get(1).getDuplicateOfSenseId()).isEqualTo(canonicalId);
    }
}
