package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.CustomListQuestionProperties;
import com.parrotalk.backend.constant.McqQuestionCategory;
import com.parrotalk.backend.constant.QuestionGenerationSource;
import com.parrotalk.backend.constant.UserNotificationType;
import com.parrotalk.backend.constant.VocabularyListStatus;
import com.parrotalk.backend.dto.ai.AiCallResult;
import com.parrotalk.backend.entity.GrammarMultipleChoiceQuestion;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.SenseAntonym;
import com.parrotalk.backend.entity.SenseCollocation;
import com.parrotalk.backend.entity.SenseSynonym;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.GrammarMultipleChoiceQuestionRepository;
import com.parrotalk.backend.repository.IdiomRepository;
import com.parrotalk.backend.repository.PhrasalVerbRepository;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularySenseRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CustomListQuestionBatchServiceTest {

    @Mock
    private AiCoreClient aiCoreClient;
    @Mock
    private GrammarMultipleChoiceQuestionRepository mcqRepository;
    @Mock
    private VocabularyListRepository listRepository;
    @Mock
    private VocabularyListItemRepository listItemRepository;
    @Mock
    private VocabularySenseRepository senseRepository;
    @Mock
    private IdiomRepository idiomRepository;
    @Mock
    private PhrasalVerbRepository phrasalVerbRepository;
    @Mock
    private UserNotificationService notificationService;

    private CustomListQuestionProperties properties;
    private CustomListQuestionQuotaService quotaService;
    private CustomListQuestionBatchService batchService;

    @BeforeEach
    void setUp() {
        properties = new CustomListQuestionProperties();
        properties.setDelayBetweenCallsMs(0L);
        quotaService = new CustomListQuestionQuotaService(properties, new ObjectMapper(), null);
        batchService = createBatchService(properties, quotaService);
    }

    private CustomListQuestionBatchService createBatchService(
            CustomListQuestionProperties props, CustomListQuestionQuotaService quota) {
        return new CustomListQuestionBatchService(
                aiCoreClient,
                mcqRepository,
                listRepository,
                listItemRepository,
                senseRepository,
                idiomRepository,
                phrasalVerbRepository,
                notificationService,
                new ObjectMapper(),
                props,
                quota
        );
    }

    @Test
    void determineRequiredCategoriesShouldAdaptToSenseData() {
        Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("resilient").build();
        VocabularySense richSense = VocabularySense.builder()
                .id(UUID.randomUUID())
                .vocabulary(vocab)
                .partOfSpeech("adjective")
                .cefrLevel("B2")
                .definitionEn("able to recover quickly")
                .build();
        richSense.getSynonyms().add(SenseSynonym.builder().sense(richSense).synonymWord("tough").build());
        richSense.getAntonyms().add(SenseAntonym.builder().sense(richSense).antonymWord("fragile").build());
        richSense.getCollocations().add(SenseCollocation.builder().sense(richSense).collocationWord("resilient economy").build());

        Set<McqQuestionCategory> categories = batchService.determineRequiredCategories(richSense);
        assertThat(categories).containsExactlyInAnyOrder(
                McqQuestionCategory.CONTEXTUAL_CLOZE,
                McqQuestionCategory.CONFUSING_NUANCE,
                McqQuestionCategory.WORD_FORM,
                McqQuestionCategory.GRAMMAR_PATTERN,
                McqQuestionCategory.COLLOCATION_PREPOSITION,
                McqQuestionCategory.SYNONYM_IN_CONTEXT,
                McqQuestionCategory.ANTONYM_IN_CONTEXT
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void finalizeListShouldBundleFourTargetsIntoSingleCallAndRespectProviderOrderAndCapCalls() {
        UUID listId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        User owner = User.builder().id(ownerId).email("owner@test.com").fullName("Owner").build();

        VocabularyList list = VocabularyList.builder()
                .id(listId).owner(owner).title("Batch List").status(VocabularyListStatus.DRAFT).build();

        // 6 pending targets across items (default targetsPerCall=4, maxCallsPerTrigger=1 -> only 1 AI call!)
        List<VocabularyListItem> items = new ArrayList<>();
        List<VocabularySense> allSenses = new ArrayList<>();
        List<UUID> senseIds = new ArrayList<>();

        for (int i = 0; i < 6; i++) {
            String word = "word" + i;
            Vocabulary vocab = Vocabulary.builder()
                    .id(UUID.randomUUID())
                    .word(word)
                    .normalizedWord(word)
                    .wordForms(List.of(word, word + "s", word + "ed"))
                    .build();
            UUID senseId = UUID.randomUUID();
            VocabularySense sense = VocabularySense.builder()
                    .id(senseId)
                    .vocabulary(vocab)
                    .partOfSpeech("verb")
                    .cefrLevel("B2")
                    .definitionEn("def " + i)
                    .relatedWords(List.of(Map.of("word", "distractor" + i, "meaningVn", "nhiễu")))
                    .build();
            vocab.getSenses().add(sense);
            VocabularyListItem item = VocabularyListItem.builder()
                    .id(UUID.randomUUID())
                    .vocabularyList(list)
                    .vocabulary(vocab)
                    .rawWord(word)
                    .normalizedWord(word)
                    .build();
            item.setSelectedSenseIds(List.of(senseId));
            items.add(item);
            allSenses.add(sense);
            senseIds.add(senseId);
        }

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(listItemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(items);
        when(mcqRepository.countGroupedBySenseIdIn(any())).thenReturn(List.of());
        when(mcqRepository.findBySenseIdIn(any())).thenReturn(List.of());
        when(senseRepository.findAllById(any())).thenReturn(allSenses.subList(0, 4));
        when(senseRepository.findById(senseIds.get(0))).thenReturn(Optional.of(allSenses.get(0)));
        when(mcqRepository.existsByContentHash(anyString())).thenReturn(false);

        CustomListQuestionBatchService.AiMcqBatchResponse multiTargetResp =
                CustomListQuestionBatchService.AiMcqBatchResponse.builder()
                        .questions(List.of(
                                CustomListQuestionBatchService.AiMcqItem.builder()
                                        .targetId(senseIds.get(0).toString())
                                        .questionCategory("CONTEXTUAL_CLOZE")
                                        .difficulty("B2")
                                        .questionText("The team will ____ the challenge together.")
                                        .options(List.of("word0", "other1", "other2", "other3"))
                                        .correctAnswer("word0")
                                        .completedSentence("The team will word0 the challenge together.")
                                        .explanationEn("Correct usage.")
                                        .explanationVn("Dùng đúng ngữ cảnh.")
                                        .build(),
                                CustomListQuestionBatchService.AiMcqItem.builder()
                                        .targetId(senseIds.get(1).toString())
                                        .questionCategory("CONTEXTUAL_CLOZE")
                                        .difficulty("B2")
                                        .questionText("She decided to word1 the ____ immediately.")
                                        .options(List.of("word1", "otherA", "otherB", "otherC"))
                                        .correctAnswer("word1") // LEAKS word1 in questionText -> MUST BE REJECTED!
                                        .completedSentence("She decided to word1 the word1 immediately.")
                                        .explanationEn("Leaky.")
                                        .explanationVn("Lộ đáp án.")
                                        .build()
                        ))
                        .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                eq(List.of("groq", "gemini-vocab", "gemini")),
                anyString(),
                anyString(),
                eq(CustomListQuestionBatchService.AiMcqBatchResponse.class),
                any(Function.class)
        )).thenReturn(new AiCallResult<>(multiTargetResp, "groq:openai/gpt-oss-120b"));

        int generated = batchService.runFinalizeBatchSync(listId, ownerId);
        assertThat(generated).isEqualTo(1);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiCoreClient, times(1)).callAndValidateWithMetadata(
                eq(List.of("groq", "gemini-vocab", "gemini")),
                anyString(),
                promptCaptor.capture(),
                eq(CustomListQuestionBatchService.AiMcqBatchResponse.class),
                any(Function.class)
        );
        assertThat(promptCaptor.getValue())
                .contains("Word Forms: [word0, word0s, word0ed]")
                .contains("distractor0");

        ArgumentCaptor<GrammarMultipleChoiceQuestion> savedCaptor =
                ArgumentCaptor.forClass(GrammarMultipleChoiceQuestion.class);
        verify(mcqRepository, times(1)).save(savedCaptor.capture());
        assertThat(savedCaptor.getValue().getAiProviderModel()).isEqualTo("groq:openai/gpt-oss-120b");
        assertThat(savedCaptor.getValue().getGenerationSource())
                .isEqualTo(QuestionGenerationSource.USER_LIST_FINALIZE_AI);

        verify(notificationService).notifyUser(
                eq(owner), eq(UserNotificationType.LIST_QUESTIONS_READY),
                anyString(), anyString(), eq(listId), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void finalizeListShouldAbortAfterConsecutiveFailuresWhenMultiCallConfigured() {
        CustomListQuestionProperties multiProps = new CustomListQuestionProperties();
        multiProps.setTargetsPerCall(1);
        multiProps.setMaxCallsPerTrigger(5);
        multiProps.setConsecutiveFailuresToAbort(2);
        multiProps.setDelayBetweenCallsMs(0L);
        CustomListQuestionQuotaService quota = new CustomListQuestionQuotaService(multiProps, new ObjectMapper(), null);
        CustomListQuestionBatchService multiBatch = createBatchService(multiProps, quota);

        UUID listId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        User owner = User.builder().id(ownerId).email("owner@test.com").fullName("Owner").build();
        VocabularyList list = VocabularyList.builder()
                .id(listId).owner(owner).title("Fail Fast List").status(VocabularyListStatus.DRAFT).build();

        List<VocabularyListItem> items = new ArrayList<>();
        List<VocabularySense> allSenses = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("w" + i).normalizedWord("w" + i).build();
            UUID senseId = UUID.randomUUID();
            VocabularySense sense = VocabularySense.builder()
                    .id(senseId).vocabulary(vocab).partOfSpeech("noun").cefrLevel("B1").definitionEn("d" + i).build();
            VocabularyListItem item = VocabularyListItem.builder()
                    .id(UUID.randomUUID()).vocabularyList(list).vocabulary(vocab).rawWord("w" + i).normalizedWord("w" + i).build();
            item.setSelectedSenseIds(List.of(senseId));
            items.add(item);
            allSenses.add(sense);
        }

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(listItemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId)).thenReturn(items);
        when(mcqRepository.countGroupedBySenseIdIn(any())).thenReturn(List.of());
        when(mcqRepository.findBySenseIdIn(any())).thenReturn(List.of());
        when(senseRepository.findAllById(any())).thenReturn(allSenses);
        when(aiCoreClient.callAndValidateWithMetadata(
                any(), anyString(), anyString(),
                eq(CustomListQuestionBatchService.AiMcqBatchResponse.class), any(Function.class)
        )).thenThrow(new RuntimeException("429 Too Many Requests"));

        int generated = multiBatch.runFinalizeBatchSync(listId, ownerId);
        assertThat(generated).isZero();
        // Should abort after 2 consecutive failures instead of calling 4 times
        verify(aiCoreClient, times(2)).callAndValidateWithMetadata(
                any(), anyString(), anyString(),
                eq(CustomListQuestionBatchService.AiMcqBatchResponse.class), any(Function.class));
        assertThat(list.getStatus()).isEqualTo(VocabularyListStatus.PARTIAL_ERROR);
    }

    @Test
    @SuppressWarnings("unchecked")
    void generateMoreQuestionsShouldUseMoreAiSourceFlagAndEnforceMaxCap() {
        UUID listId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID senseId = UUID.randomUUID();

        Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("resilient").normalizedWord("resilient").build();
        VocabularySense sense = VocabularySense.builder()
                .id(senseId)
                .vocabulary(vocab)
                .partOfSpeech("adjective")
                .cefrLevel("B2")
                .definitionEn("able to recover quickly")
                .build();

        when(senseRepository.findById(senseId)).thenReturn(Optional.of(sense));
        when(mcqRepository.findBySenseIdIn(List.of(senseId))).thenReturn(List.of());
        when(mcqRepository.existsByContentHash(anyString())).thenReturn(false);

        CustomListQuestionBatchService.AiMcqBatchResponse aiResp =
                CustomListQuestionBatchService.AiMcqBatchResponse.builder()
                        .questions(List.of(
                                CustomListQuestionBatchService.AiMcqItem.builder()
                                        .targetId(senseId.toString())
                                        .questionCategory("WORD_FORM")
                                        .grammarTopic("word_form")
                                        .difficulty("B2")
                                        .questionText("Her ____ helped her overcome the injury.")
                                        .options(List.of("resilience", "resilient", "resiliently", "resiliency"))
                                        .correctAnswer("resilience")
                                        .completedSentence("Her resilience helped her overcome the injury.")
                                        .explanationEn("After possessive determiner 'Her', a noun is required.")
                                        .explanationVn("Sau tính từ sở hữu 'Her' cần một danh từ.")
                                        .build()
                        ))
                        .build();

        when(aiCoreClient.callAndValidateWithMetadata(
                eq(List.of("groq", "gemini-vocab", "gemini")),
                anyString(),
                anyString(),
                eq(CustomListQuestionBatchService.AiMcqBatchResponse.class),
                any(Function.class)
        )).thenReturn(new AiCallResult<>(aiResp, "groq:qwen/qwen3.8-27b"));

        int generated = batchService.generateMoreForSenseSync(listId, ownerId, senseId, 3);
        assertThat(generated).isEqualTo(1);

        ArgumentCaptor<GrammarMultipleChoiceQuestion> captor =
                ArgumentCaptor.forClass(GrammarMultipleChoiceQuestion.class);
        verify(mcqRepository).save(captor.capture());
        assertThat(captor.getValue().getGenerationSource()).isEqualTo(QuestionGenerationSource.USER_LIST_MORE_AI);
        assertThat(captor.getValue().getQuestionCategory()).isEqualTo(McqQuestionCategory.WORD_FORM);
        assertThat(captor.getValue().getAiProviderModel()).isEqualTo("groq:qwen/qwen3.8-27b");

        // Enforce cap at 9 questions per sense
        List<GrammarMultipleChoiceQuestion> maxedOut = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            maxedOut.add(GrammarMultipleChoiceQuestion.builder().id(UUID.randomUUID()).sense(sense).build());
        }
        when(mcqRepository.findBySenseIdIn(List.of(senseId))).thenReturn(maxedOut);
        assertThatThrownBy(() -> batchService.generateMoreForSenseSync(listId, ownerId, senseId, 3))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400 BAD_REQUEST");
    }

    @Test
    @SuppressWarnings("unchecked")
    void generateMoreForSense_shouldRejectWhenListLockedOrDuplicateAndRefundQuotaOnFailure() {
        UUID listId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID canonicalSenseId = UUID.randomUUID();
        UUID dupSenseId = UUID.randomUUID();

        Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("resilient").normalizedWord("resilient").build();
        VocabularySense canonical = VocabularySense.builder()
                .id(canonicalSenseId).vocabulary(vocab).partOfSpeech("adjective").cefrLevel("B2").definitionEn("def").build();
        VocabularySense duplicate = VocabularySense.builder()
                .id(dupSenseId).vocabulary(vocab).duplicateOfSenseId(canonicalSenseId).build();

        // 1. Duplicate sense -> 400 BAD_REQUEST
        when(senseRepository.findById(dupSenseId)).thenReturn(Optional.of(duplicate));
        assertThatThrownBy(() -> batchService.generateMoreForSenseSync(listId, ownerId, dupSenseId, 3))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400 BAD_REQUEST");

        // 2. Locked list -> 409 CONFLICT
        when(senseRepository.findById(canonicalSenseId)).thenReturn(Optional.of(canonical));
        when(mcqRepository.findBySenseIdIn(List.of(canonicalSenseId))).thenReturn(List.of());
        String heldToken = quotaService.tryAcquireListLockWithToken(listId);
        assertThatThrownBy(() -> batchService.generateMoreForSenseSync(listId, ownerId, canonicalSenseId, 3))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409 CONFLICT");
        quotaService.releaseListLock(listId, heldToken);

        // 3. AI failure -> refunds daily quota and unlocks list
        int beforeRemaining = quotaService.getDailyCallsRemaining(ownerId);
        when(aiCoreClient.callAndValidateWithMetadata(
                any(), anyString(), anyString(),
                eq(CustomListQuestionBatchService.AiMcqBatchResponse.class), any(Function.class)))
                .thenThrow(new RuntimeException("Upstream timeout"));
        assertThatThrownBy(() -> batchService.generateMoreForSenseSync(listId, ownerId, canonicalSenseId, 3))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("503 SERVICE_UNAVAILABLE");
        assertThat(quotaService.getDailyCallsRemaining(ownerId)).isEqualTo(beforeRemaining);
        assertThat(quotaService.isListLocked(listId)).isFalse();
    }

    @Test
    void persistValidatedQuestions_shouldSkipSoftDeletedHashAndDataIntegrityViolationWithoutFailingChunk() {
        GrammarMultipleChoiceQuestion qSoftDeleted = GrammarMultipleChoiceQuestion.builder()
                .contentHash("soft_deleted_hash")
                .build();
        GrammarMultipleChoiceQuestion qRaceCollide = GrammarMultipleChoiceQuestion.builder()
                .contentHash("race_hash")
                .build();
        GrammarMultipleChoiceQuestion qValid = GrammarMultipleChoiceQuestion.builder()
                .contentHash("valid_hash")
                .build();

        when(mcqRepository.existsByContentHash("soft_deleted_hash")).thenReturn(false);
        when(mcqRepository.countAnyByContentHashNative("soft_deleted_hash")).thenReturn(1L);

        when(mcqRepository.existsByContentHash("race_hash")).thenReturn(false);
        when(mcqRepository.countAnyByContentHashNative("race_hash")).thenReturn(0L);
        when(mcqRepository.save(qRaceCollide)).thenThrow(new DataIntegrityViolationException("uq_grammar_mcq_content_hash"));

        when(mcqRepository.existsByContentHash("valid_hash")).thenReturn(false);
        when(mcqRepository.countAnyByContentHashNative("valid_hash")).thenReturn(0L);
        when(mcqRepository.save(qValid)).thenReturn(qValid);

        int saved = batchService.persistValidatedQuestions(List.of(qSoftDeleted, qRaceCollide, qValid));
        assertThat(saved).isEqualTo(1);
        verify(mcqRepository, times(1)).save(qValid);
    }
}
