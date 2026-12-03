package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.ErrorCode;
import com.parrotalk.backend.constant.VocabularyDataSource;
import com.parrotalk.backend.dto.lookup.CrawlResponse;
import com.parrotalk.backend.dto.lookup.CurationResult;
import com.parrotalk.backend.dto.lookup.LookupProgressEvent;
import com.parrotalk.backend.dto.lookup.RateLimitResult;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyRequest;
import com.parrotalk.backend.dto.lookup.SaveLookupVocabularyResponse;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.LookupSenseDto;
import com.parrotalk.backend.dto.lookup.VocabularyLookupResponse.RelatedWordItemDto;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.exception.ParroTalkException;
import com.parrotalk.backend.exception.VocabularyNotFoundException;
import com.parrotalk.backend.ratelimit.VocabularyLookupRateLimiter;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import com.parrotalk.backend.util.WordNormalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VocabularyLookupServiceTest {

    @Mock
    private VocabularyRepository vocabularyRepository;

    @Mock
    private VocabularyListRepository listRepository;

    @Mock
    private VocabularyListItemRepository itemRepository;

    @Mock
    private VocabCrawlerHttpClient crawlerHttpClient;

    @Mock
    private VocabularyLookupCurationService curationService;

    @Mock
    private VocabularyLookupRateLimiter rateLimiter;

    @Mock
    private WritingTtsService writingTtsService;

    private VocabularyLookupService service;

    @BeforeEach
    void setUp() {
        VocabularyLookupReadService lookupReadService = new VocabularyLookupReadService(
                vocabularyRepository,
                listRepository,
                itemRepository,
                writingTtsService
        );
        service = new VocabularyLookupService(
                vocabularyRepository,
                listRepository,
                itemRepository,
                crawlerHttpClient,
                curationService,
                rateLimiter,
                writingTtsService,
                new WordNormalizer(),
                lookupReadService
        );
    }

    @Test
    void lookup_CacheHit_WorksForAuthenticatedUserWithoutRateLimitOrLlm() {
        UUID vocabId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("story")
                .normalizedWord("story")
                .commonMeaningVn("câu chuyện")
                .isAiCurated(true)
                .curatedByModel("groq:openai/gpt-oss-120b")
                .dataSource(VocabularyDataSource.IMPORT_JSON)
                .build();
        vocab.getPronunciations().add(VocabularyPronunciation.builder()
                .vocabulary(vocab)
                .accent("US")
                .ipa("/ˈstɔːr.i/")
                .audioUrl("https://dictionary.cambridge.org/blocked.mp3")
                .build());
        vocab.getSenses().add(VocabularySense.builder()
                .id(UUID.randomUUID())
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("a description of events")
                .definitionVn("câu chuyện")
                .isRecommended(true)
                .priorityOrder(1)
                .build());

        when(vocabularyRepository.findByNormalizedWord("story")).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(itemRepository.findByListOwnerIdAndVocabularyId(user.getId(), vocabId)).thenReturn(List.of());
        when(writingTtsService.resolvePronunciationAudioUrl("story", "US", "https://dictionary.cambridge.org/blocked.mp3"))
                .thenReturn("/api/writing/tts?text=story&accent=US");

        VocabularyLookupResponse response = service.lookup("Story!", null, user, null);

        assertThat(response.aiCurated()).isTrue();
        assertThat(response.pronunciations().get(0).audioUrl())
                .isEqualTo("/api/writing/tts?text=story&accent=US");
        verifyNoInteractions(rateLimiter, crawlerHttpClient, curationService);
    }

    @Test
    void lookup_RawDbRow_CuratesInPlaceWithoutCrawler() {
        UUID vocabId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        Vocabulary raw = Vocabulary.builder()
                .id(vocabId)
                .word("serendipity")
                .normalizedWord("serendipity")
                .isAiCurated(false)
                .build();
        Vocabulary curated = Vocabulary.builder()
                .id(vocabId)
                .word("serendipity")
                .normalizedWord("serendipity")
                .commonMeaningVn("sự tình cờ may mắn")
                .isAiCurated(true)
                .curatedByModel("groq:openai/gpt-oss-120b")
                .build();

        when(vocabularyRepository.findByNormalizedWord("serendipity"))
                .thenReturn(Optional.of(raw))
                .thenReturn(Optional.of(raw));
        when(rateLimiter.tryConsume(user.getId())).thenReturn(new RateLimitResult(true, 0L));
        when(curationService.curateExistingVocabulary(vocabId))
                .thenReturn(new CurationResult(vocabId, true, null));
        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(curated));
        when(itemRepository.findByListOwnerIdAndVocabularyId(user.getId(), vocabId)).thenReturn(List.of());

        VocabularyLookupResponse response = service.lookup("serendipity", null, user, null);

        assertThat(response.commonMeaningVn()).isEqualTo("sự tình cờ may mắn");
        verifyNoInteractions(crawlerHttpClient);
        verify(curationService, times(1)).curateExistingVocabulary(vocabId);
    }

    @Test
    void lookup_NotFoundFromCrawler_NeverCallsLlmAndReturnsSuggestions() throws Exception {
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        when(vocabularyRepository.findByNormalizedWord("resilint")).thenReturn(Optional.empty());
        when(vocabularyRepository.findFirstByWordForm("resilint")).thenReturn(Optional.empty());
        when(rateLimiter.tryConsume(user.getId())).thenReturn(new RateLimitResult(true, 0L));

        JsonNode emptyPayload = new ObjectMapper().createObjectNode();
        when(crawlerHttpClient.crawlWord("resilint"))
                .thenReturn(new CrawlResponse("resilint", "NOT_FOUND", "NOT_FOUND", null, emptyPayload));
        when(vocabularyRepository.findTop5ByNormalizedWordStartingWithOrderByNormalizedWordAsc(anyString()))
                .thenReturn(List.of(Vocabulary.builder().word("resilient").normalizedWord("resilient").build()));
        lenient().when(vocabularyRepository.findTop5ByNormalizedWordContainingOrderByNormalizedWordAsc(anyString()))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.lookup("resilint", null, user, null))
                .isInstanceOf(VocabularyNotFoundException.class)
                .satisfies(ex -> assertThat(((VocabularyNotFoundException) ex).getSuggestions())
                        .containsExactly("resilient"));
        verifyNoInteractions(curationService);
    }

    @Test
    void lookup_SingleFlightDeduplicatesConcurrentCacheMisses() throws Exception {
        UUID vocabId = UUID.randomUUID();
        User user1 = User.builder().id(UUID.randomUUID()).email("u1@test.com").build();
        User user2 = User.builder().id(UUID.randomUUID()).email("u2@test.com").build();

        Vocabulary curated = Vocabulary.builder()
                .id(vocabId)
                .word("ubiquitous")
                .normalizedWord("ubiquitous")
                .commonMeaningVn("phổ biến khắp nơi")
                .isAiCurated(true)
                .build();

        when(vocabularyRepository.findByNormalizedWord("ubiquitous")).thenReturn(Optional.empty());
        when(vocabularyRepository.findFirstByWordForm("ubiquitous")).thenReturn(Optional.empty());
        when(rateLimiter.tryConsume(any())).thenReturn(new RateLimitResult(true, 0L));

        CountDownLatch crawlerEntered = new CountDownLatch(1);
        CountDownLatch releaseCrawler = new CountDownLatch(1);
        JsonNode payload = new ObjectMapper().createObjectNode();
        when(crawlerHttpClient.crawlWord("ubiquitous")).thenAnswer(inv -> {
            crawlerEntered.countDown();
            releaseCrawler.await();
            return new CrawlResponse("ubiquitous", "SUCCESS", "OXFORD_CRAWLER", null, payload);
        });
        when(curationService.curateAndPersistCrawledWord(anyString(), any()))
                .thenReturn(new CurationResult(vocabId, true, null));
        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(curated));
        when(itemRepository.findByListOwnerIdAndVocabularyId(any(), any())).thenReturn(List.of());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<LookupProgressEvent> user1Events = Collections.synchronizedList(new ArrayList<>());
        List<LookupProgressEvent> user2Events = Collections.synchronizedList(new ArrayList<>());
        try {
            Future<VocabularyLookupResponse> f1 = pool.submit(() -> service.lookup("ubiquitous", null, user1, user1Events::add));
            crawlerEntered.await();
            Future<VocabularyLookupResponse> f2 = pool.submit(() -> service.lookup("ubiquitous", null, user2, user2Events::add));
            Thread.sleep(50);
            releaseCrawler.countDown();

            VocabularyLookupResponse o1 = f1.get();
            VocabularyLookupResponse o2 = f2.get();
            assertThat(o1.word()).isEqualTo("ubiquitous");
            assertThat(o2.word()).isEqualTo("ubiquitous");
            verify(crawlerHttpClient, times(1)).crawlWord("ubiquitous");
            verify(curationService, times(1)).curateAndPersistCrawledWord(anyString(), any());
            // Coalesced waiter (user2) must NOT double-burn rate limit quota
            verify(rateLimiter, times(1)).tryConsume(user1.getId());
            verify(rateLimiter, never()).tryConsume(user2.getId());
            // Waiter must also receive broadcast progress events
            assertThat(user2Events).extracting(LookupProgressEvent::step)
                    .contains("LOOKUP_DB", "CRAWLING", "CURATING_AI", "DONE");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void lookup_RejectsControlCharsAndMasksWaiterExecutionException() throws Exception {
        User caller = User.builder().id(UUID.randomUUID()).email("caller@test.com").build();
        assertThatThrownBy(() -> service.lookup("hello\nworld", null, caller, null))
                .isInstanceOf(ParroTalkException.class)
                .satisfies(ex -> assertThat(((ParroTalkException) ex).getHttpStatusCode().value()).isEqualTo(400));
        assertThatThrownBy(() -> service.lookup("hello\u0000", null, caller, null))
                .isInstanceOf(ParroTalkException.class)
                .satisfies(ex -> assertThat(((ParroTalkException) ex).getHttpStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(vocabularyRepository, crawlerHttpClient);

        User user1 = User.builder().id(UUID.randomUUID()).email("u1@test.com").build();
        User user2 = User.builder().id(UUID.randomUUID()).email("u2@test.com").build();
        when(vocabularyRepository.findByNormalizedWord("failword")).thenReturn(Optional.empty());
        when(vocabularyRepository.findFirstByWordForm("failword")).thenReturn(Optional.empty());
        when(rateLimiter.tryConsume(user1.getId())).thenReturn(new RateLimitResult(true, 0L));

        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(crawlerHttpClient.crawlWord("failword")).thenAnswer(inv -> {
            entered.countDown();
            release.await();
            return new CrawlResponse("failword", "SUCCESS", "OXFORD_CRAWLER", null, new ObjectMapper().createObjectNode());
        });
        when(curationService.curateAndPersistCrawledWord(anyString(), any()))
                .thenThrow(new RuntimeException("JDBC connection refused: jdbc:postgresql://internal:5432/db"));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<VocabularyLookupResponse> f1 = pool.submit(() -> service.lookup("failword", null, user1, null));
            entered.await();
            Future<VocabularyLookupResponse> f2 = pool.submit(() -> service.lookup("failword", null, user2, null));
            Thread.sleep(50);
            release.countDown();

            assertThatThrownBy(f2::get)
                    .hasCauseInstanceOf(ParroTalkException.class)
                    .satisfies(ex -> {
                        ParroTalkException pex = (ParroTalkException) ex.getCause();
                        assertThat(pex.getHttpStatusCode().value()).isEqualTo(502);
                        assertThat(pex.getMessage()).doesNotContain("JDBC").doesNotContain("postgresql");
                        assertThat(pex.getMessage()).isEqualTo(ErrorCode.VOCABULARY_LOOKUP_ERROR.getMessage());
                    });
            assertThatThrownBy(f1::get).hasCauseInstanceOf(RuntimeException.class);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void saveLookedUpVocabulary_CreatesDefaultListAndUpsertsWithoutGeneratingMcqs() {
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        UUID vocabId = UUID.randomUUID();
        UUID senseId = UUID.randomUUID();

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("mitigate")
                .normalizedWord("mitigate")
                .commonMeaningVn("giảm nhẹ")
                .build();
        vocab.getPronunciations().add(VocabularyPronunciation.builder()
                .vocabulary(vocab)
                .accent("UK")
                .ipa("/ˈmɪt.ɪ.ɡeɪt/")
                .audioUrl("https://res.cloudinary.com/demo/uk.mp3")
                .build());
        vocab.getPronunciations().add(VocabularyPronunciation.builder()
                .vocabulary(vocab)
                .accent("US")
                .ipa("/ˈmɪt̬.ə.ɡeɪt/")
                .audioUrl("https://dictionary.cambridge.org/blocked.mp3")
                .build());
        vocab.getSenses().add(VocabularySense.builder()
                .id(senseId)
                .vocabulary(vocab)
                .partOfSpeech("verb")
                .definitionEn("make less severe")
                .isRecommended(true)
                .build());

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(writingTtsService.resolvePronunciationAudioUrl("mitigate", "UK", "https://res.cloudinary.com/demo/uk.mp3"))
                .thenReturn("https://res.cloudinary.com/demo/uk.mp3");
        when(writingTtsService.resolvePronunciationAudioUrl("mitigate", "US", "https://dictionary.cambridge.org/blocked.mp3"))
                .thenReturn("/api/writing/tts?text=mitigate&accent=US");
        when(listRepository.findByOwnerIdOrderByCreatedAtDesc(user.getId())).thenReturn(List.of());
        when(listRepository.save(any(VocabularyList.class))).thenAnswer(inv -> {
            VocabularyList l = inv.getArgument(0);
            l.setId(UUID.randomUUID());
            return l;
        });
        when(itemRepository.findByVocabularyListIdAndNormalizedWord(any(), any())).thenReturn(Optional.empty());
        when(itemRepository.save(any(VocabularyListItem.class))).thenAnswer(inv -> {
            VocabularyListItem it = inv.getArgument(0);
            it.setId(UUID.randomUUID());
            return it;
        });

        SaveLookupVocabularyRequest req = new SaveLookupVocabularyRequest(
                vocabId, null, null, List.of(senseId), List.of(), List.of(), "Important IELTS verb");

        SaveLookupVocabularyResponse res = service.saveLookedUpVocabulary(user, req);

        assertThat(res.createdNewList()).isTrue();
        assertThat(res.updatedExistingItem()).isFalse();
        assertThat(res.selectedCount()).isEqualTo(1);
        assertThat(res.listTitle()).isEqualTo("Từ vựng của tôi");
        assertThat(res.item().sourceOption()).isEqualTo("LOOKUP_CURATED");
        assertThat(res.item().selectedSenseIds()).containsExactly(senseId);
        assertThat(res.item().userNote()).isEqualTo("Important IELTS verb");
        assertThat(res.item().phoneticUk()).isEqualTo("/ˈmɪt.ɪ.ɡeɪt/");
        assertThat(res.item().phoneticUs()).isEqualTo("/ˈmɪt̬.ə.ɡeɪt/");
        assertThat(res.item().audioUkUrl()).isEqualTo("https://res.cloudinary.com/demo/uk.mp3");
        assertThat(res.item().audioUsUrl()).isEqualTo("/api/writing/tts?text=mitigate&accent=US");

        // Updating an existing item in a list sets updatedExistingItem=true
        VocabularyList existingList = VocabularyList.builder().id(res.listId()).owner(user).title("Từ vựng của tôi").build();
        VocabularyListItem existingItem = VocabularyListItem.builder()
                .id(UUID.randomUUID()).vocabularyList(existingList).normalizedWord("mitigate").build();
        when(listRepository.findById(res.listId())).thenReturn(Optional.of(existingList));
        when(itemRepository.findByVocabularyListIdAndNormalizedWord(res.listId(), "mitigate"))
                .thenReturn(Optional.of(existingItem));

        SaveLookupVocabularyResponse updateRes = service.saveLookedUpVocabulary(user, new SaveLookupVocabularyRequest(
                vocabId, res.listId(), null, List.of(senseId), List.of(), List.of(), "Updated"));
        assertThat(updateRes.updatedExistingItem()).isTrue();
        assertThat(updateRes.createdNewList()).isFalse();
        assertThat(updateRes.selectedCount()).isEqualTo(1);
    }

    @Test
    void saveLookedUpVocabulary_RejectsForeignSenseId() {
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        UUID vocabId = UUID.randomUUID();
        Vocabulary vocab = Vocabulary.builder().id(vocabId).word("mitigate").normalizedWord("mitigate").build();
        vocab.getSenses().add(VocabularySense.builder().id(UUID.randomUUID()).vocabulary(vocab).build());

        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));

        SaveLookupVocabularyRequest req = new SaveLookupVocabularyRequest(
                vocabId, null, null, List.of(UUID.randomUUID()), List.of(), List.of(), null);

        assertThatThrownBy(() -> service.saveLookedUpVocabulary(user, req))
                .isInstanceOf(ParroTalkException.class)
                .hasMessageContaining("does not belong to target vocabulary");
        verify(itemRepository, never()).save(any());
    }

    @Test
    void lookup_HidesDuplicateSensesAndMapsRelatedWords() {
        UUID vocabId = UUID.randomUUID();
        UUID canonicalSense1Id = UUID.randomUUID();
        UUID canonicalSense2Id = UUID.randomUUID();
        UUID duplicateSenseId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("pupil")
                .normalizedWord("pupil")
                .commonMeaningVn("học sinh / đồng tử")
                .isAiCurated(true)
                .curatedByModel("groq:openai/gpt-oss-120b")
                .dataSource(VocabularyDataSource.IMPORT_JSON)
                .build();

        VocabularySense canonicalSense1 = VocabularySense.builder()
                .id(canonicalSense1Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("the dark circular opening in the centre of the eye")
                .definitionVn("đồng tử, con ngươi")
                .isRecommended(true)
                .priorityOrder(1)
                .relatedWords(List.of(Map.of("word", "iris", "meaningVn", "mống mắt")))
                .build();
        VocabularySense canonicalSense2 = VocabularySense.builder()
                .id(canonicalSense2Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("a child at school")
                .definitionVn("học sinh")
                .isRecommended(false)
                .priorityOrder(2)
                .relatedWords(null)
                .build();
        VocabularySense duplicateSense = VocabularySense.builder()
                .id(duplicateSenseId)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("opening of the eye")
                .definitionVn("con ngươi")
                .isRecommended(false)
                .priorityOrder(3)
                .duplicateOfSenseId(canonicalSense1Id)
                .build();

        vocab.getSenses().addAll(List.of(canonicalSense1, canonicalSense2, duplicateSense));

        when(vocabularyRepository.findByNormalizedWord("pupil")).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(itemRepository.findByListOwnerIdAndVocabularyId(user.getId(), vocabId)).thenReturn(List.of());

        VocabularyLookupResponse response = service.lookup("pupil", null, user, null);

        assertThat(response.senses())
                .extracting(LookupSenseDto::id)
                .containsExactly(canonicalSense1Id, canonicalSense2Id);
        assertThat(response.senses().get(0).relatedWords())
                .containsExactly(RelatedWordItemDto.builder()
                        .word("iris")
                        .meaningVn("mống mắt")
                        .build());
        assertThat(response.senses().get(1).relatedWords()).isNotNull().isEmpty();
    }

    @Test
    void lookup_FallsBackToAllSensesIfAllMarkedDuplicate() {
        UUID vocabId = UUID.randomUUID();
        UUID sense1Id = UUID.randomUUID();
        UUID sense2Id = UUID.randomUUID();
        UUID externalCanonicalId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("test")
                .normalizedWord("test")
                .commonMeaningVn("kiểm tra")
                .isAiCurated(true)
                .curatedByModel("groq:openai/gpt-oss-120b")
                .dataSource(VocabularyDataSource.IMPORT_JSON)
                .build();

        VocabularySense sense1 = VocabularySense.builder()
                .id(sense1Id)
                .vocabulary(vocab)
                .partOfSpeech("noun")
                .definitionEn("an examination")
                .definitionVn("bài kiểm tra")
                .isRecommended(true)
                .priorityOrder(1)
                .duplicateOfSenseId(externalCanonicalId)
                .build();
        VocabularySense sense2 = VocabularySense.builder()
                .id(sense2Id)
                .vocabulary(vocab)
                .partOfSpeech("verb")
                .definitionEn("to examine")
                .definitionVn("kiểm tra")
                .isRecommended(false)
                .priorityOrder(2)
                .duplicateOfSenseId(sense1Id)
                .build();

        vocab.getSenses().addAll(List.of(sense1, sense2));

        when(vocabularyRepository.findByNormalizedWord("test")).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(itemRepository.findByListOwnerIdAndVocabularyId(user.getId(), vocabId)).thenReturn(List.of());

        VocabularyLookupResponse response = service.lookup("test", null, user, null);

        assertThat(response.senses())
                .extracting(LookupSenseDto::id)
                .containsExactly(sense1Id, sense2Id);
    }

    @Test
    void lookup_KeepsHiddenDuplicateSenseVisibleWhenUserAlreadySelectedIt() {
        UUID vocabId = UUID.randomUUID();
        UUID canonicalId = UUID.randomUUID();
        UUID userSelectedDupId = UUID.randomUUID();
        UUID unselectedDupId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder().id(UUID.randomUUID()).owner(user).title("Saved").build();

        Vocabulary vocab = Vocabulary.builder()
                .id(vocabId)
                .word("pupil")
                .normalizedWord("pupil")
                .isAiCurated(true)
                .dataSource(VocabularyDataSource.IMPORT_JSON)
                .build();

        VocabularySense canonical = VocabularySense.builder()
                .id(canonicalId).vocabulary(vocab).partOfSpeech("noun")
                .definitionEn("school child").isRecommended(true).priorityOrder(1).build();
        VocabularySense selectedDup = VocabularySense.builder()
                .id(userSelectedDupId).vocabulary(vocab).partOfSpeech("noun")
                .definitionEn("child taught at school").isRecommended(false).priorityOrder(100)
                .duplicateOfSenseId(canonicalId).build();
        VocabularySense unselectedDup = VocabularySense.builder()
                .id(unselectedDupId).vocabulary(vocab).partOfSpeech("noun")
                .definitionEn("eye opening").isRecommended(false).priorityOrder(100)
                .duplicateOfSenseId(canonicalId).build();
        vocab.getSenses().addAll(List.of(canonical, selectedDup, unselectedDup));

        VocabularyListItem membership = VocabularyListItem.builder()
                .id(UUID.randomUUID())
                .vocabularyList(list)
                .vocabulary(vocab)
                .rawWord("pupil")
                .normalizedWord("pupil")
                .build();
        membership.setSelectedSenseIds(List.of(userSelectedDupId));

        when(vocabularyRepository.findByNormalizedWord("pupil")).thenReturn(Optional.of(vocab));
        when(vocabularyRepository.findByIdWithGraph(vocabId)).thenReturn(Optional.of(vocab));
        when(itemRepository.findByListOwnerIdAndVocabularyId(user.getId(), vocabId)).thenReturn(List.of(membership));

        VocabularyLookupResponse response = service.lookup("pupil", null, user, null);

        assertThat(response.senses())
                .extracting(LookupSenseDto::id)
                .containsExactly(canonicalId, userSelectedDupId);
    }
}
