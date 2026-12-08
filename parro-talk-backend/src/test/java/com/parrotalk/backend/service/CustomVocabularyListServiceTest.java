package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.config.CustomListQuestionProperties;
import com.parrotalk.backend.constant.VocabularyCrawlStatus;
import com.parrotalk.backend.constant.VocabularyListStatus;
import com.parrotalk.backend.constant.VocabularyListVisibility;
import com.parrotalk.backend.dto.vocablist.AddVocabularyListItemRequest;
import com.parrotalk.backend.dto.vocablist.GenerateMoreQuestionsRequest;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerRequest;
import com.parrotalk.backend.dto.vocablist.VocabularyListDetailDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListItemDto;
import com.parrotalk.backend.dto.vocablist.VocabularyListSummaryDto;
import com.parrotalk.backend.entity.GrammarMultipleChoiceQuestion;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularyPronunciation;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.GrammarMultipleChoiceQuestionRepository;
import com.parrotalk.backend.repository.UserRepository;
import com.parrotalk.backend.repository.UserVocabularyListProgressRepository;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularyListShareRepository;
import com.parrotalk.backend.repository.VocabularyRepository;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CustomVocabularyListServiceTest {

    @Mock
    private VocabularyListRepository listRepository;

    @Mock
    private VocabularyListItemRepository itemRepository;

    @Mock
    private VocabularyListShareRepository shareRepository;

    @Mock
    private UserVocabularyListProgressRepository progressRepository;

    @Mock
    private VocabularyRepository vocabularyRepository;

    @Mock
    private GrammarMultipleChoiceQuestionRepository mcqRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private VocabCrawlTaskProducer crawlTaskProducer;

    @Mock
    private CustomListQuestionBatchService questionBatchService;

    @Mock
    private UserNotificationService notificationService;

    private CustomListQuestionProperties questionProperties;
    private CustomListQuestionQuotaService quotaService;
    private CustomVocabularyListReadService readService;
    private CustomVocabularyListService service;

    @BeforeEach
    void setUp() {
        questionProperties = new CustomListQuestionProperties();
        quotaService = new CustomListQuestionQuotaService(questionProperties, new ObjectMapper(), null);
        readService = new CustomVocabularyListReadService(listRepository, itemRepository);
        service = new CustomVocabularyListService(
                listRepository,
                itemRepository,
                shareRepository,
                progressRepository,
                vocabularyRepository,
                mcqRepository,
                userRepository,
                crawlTaskProducer,
                questionBatchService,
                notificationService,
                readService,
                new ObjectMapper(),
                null,
                new CustomListSrsService(),
                quotaService,
                questionProperties,
                null
        );
    }

    @Test
    void shouldRejectUnauthorizedUserAccessingPrivateList() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        User stranger = User.builder().id(UUID.randomUUID()).email("stranger@test.com").fullName("Stranger").build();

        VocabularyList list = VocabularyList.builder()
                .id(listId)
                .owner(owner)
                .title("Secret List")
                .visibility(VocabularyListVisibility.PRIVATE)
                .shareToken("secret_token")
                .build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(shareRepository.existsByVocabularyListIdAndSharedWithUserId(listId, stranger.getId())).thenReturn(false);

        assertThatThrownBy(() -> service.getListDetail(stranger, listId, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("403 FORBIDDEN");
    }

    @Test
    void shouldAllowAccessWithValidShareTokenAndSupportCloning() {
        UUID listId = UUID.randomUUID();
        UUID senseId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        User viewer = User.builder().id(UUID.randomUUID()).email("viewer@test.com").fullName("Viewer").build();

        Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("resilient").normalizedWord("resilient").build();
        vocab.getPronunciations().add(VocabularyPronunciation.builder()
                .vocabulary(vocab).accent("UK").ipa("/rɪˈzɪl.i.ənt/").audioUrl("https://cdn.example.com/uk.mp3").build());
        vocab.getPronunciations().add(VocabularyPronunciation.builder()
                .vocabulary(vocab).accent("US").ipa("/rɪˈzɪl.jənt/").audioUrl("https://cdn.example.com/us.mp3").build());
        VocabularySense sense = VocabularySense.builder().id(senseId).vocabulary(vocab).cefrLevel("B2").definitionEn("def").build();
        vocab.getSenses().add(sense);

        VocabularyList list = VocabularyList.builder()
                .id(listId)
                .owner(owner)
                .title("Shared IELTS List")
                .visibility(VocabularyListVisibility.SHARED_LINK)
                .shareToken("valid_share_token")
                .build();

        VocabularyListItem item = VocabularyListItem.builder()
                .id(UUID.randomUUID())
                .vocabularyList(list)
                .vocabulary(vocab)
                .rawWord("resilient")
                .normalizedWord("resilient")
                .crawlStatus(VocabularyCrawlStatus.COMPLETED)
                .build();
        item.setSelectedSenseIds(List.of(senseId));

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId)).thenReturn(List.of(item));
        when(shareRepository.findByVocabularyListIdOrderByCreatedAtDesc(listId)).thenReturn(List.of());
        when(progressRepository.findByUserIdAndVocabularyListId(viewer.getId(), listId)).thenReturn(List.of());

        VocabularyListDetailDto detail = service.getListDetail(viewer, listId, "valid_share_token");
        assertThat(detail.title()).isEqualTo("Shared IELTS List");
        assertThat(detail.isOwner()).isFalse();
        assertThat(detail.items().get(0).phoneticUk()).isEqualTo("/rɪˈzɪl.i.ənt/");
        assertThat(detail.items().get(0).phoneticUs()).isEqualTo("/rɪˈzɪl.jənt/");
        assertThat(detail.items().get(0).audioUkUrl()).isEqualTo("https://cdn.example.com/uk.mp3");
        assertThat(detail.items().get(0).audioUsUrl()).isEqualTo("https://cdn.example.com/us.mp3");

        when(listRepository.save(any(VocabularyList.class))).thenAnswer(inv -> {
            VocabularyList cloned = inv.getArgument(0);
            cloned.setId(UUID.randomUUID());
            return cloned;
        });

        VocabularyListDetailDto clonedDetail = service.cloneList(viewer, listId, "valid_share_token");
        assertThat(clonedDetail.isOwner()).isTrue();
        assertThat(clonedDetail.clonedFromListId()).isEqualTo(listId);
        verify(itemRepository).saveAll(any());
    }

    @Test
    void addWordsShouldDispatchCrawlJobWhenExternalCrawlOptionSelectedOrWordMissingInDb() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(owner).title("List").build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdAndNormalizedWordIn(listId, List.of("ephemeral")))
                .thenReturn(List.of());
        when(itemRepository.save(any(VocabularyListItem.class))).thenAnswer(inv -> {
            VocabularyListItem it = inv.getArgument(0);
            it.setId(UUID.randomUUID());
            return it;
        });

        AddVocabularyListItemRequest req = new AddVocabularyListItemRequest(
                List.of("ephemeral"),
                "EXTERNAL_CRAWL",
                "Need Oxford + MW data"
        );

        service.addWordsToList(owner, listId, req);

        verify(crawlTaskProducer).sendCrawlTask(eq(listId), any(UUID.class), eq(owner.getId()), eq("ephemeral"));
    }

    @Test
    void searchWords_shouldReturnMatchingVocabularyDtos() {
        Vocabulary vocab = Vocabulary.builder()
                .id(UUID.randomUUID())
                .word("resilient")
                .normalizedWord("resilient")
                .build();
        when(vocabularyRepository.findByNormalizedWordStartingWith(eq("resil"), any()))
                .thenReturn(new PageImpl<>(List.of(vocab)));

        List<VocabularyListItemDto> results = service.searchWords("resil");
        assertThat(results).isNotEmpty();
        assertThat(results.get(0).normalizedWord()).isEqualTo("resilient");
    }

    @Test
    void addWordsToList_withSingleRawWord_shouldSucceed() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(owner).title("List").build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdAndNormalizedWordIn(listId, List.of("serendipity")))
                .thenReturn(List.of());
        when(vocabularyRepository.findByNormalizedWordIn(List.of("serendipity"))).thenReturn(List.of());
        when(itemRepository.save(any(VocabularyListItem.class))).thenAnswer(inv -> {
            VocabularyListItem it = inv.getArgument(0);
            it.setId(UUID.randomUUID());
            return it;
        });

        AddVocabularyListItemRequest req = new AddVocabularyListItemRequest(
                null,
                "serendipity",
                null,
                "DB_EXISTING",
                "My note"
        );

        List<VocabularyListItemDto> dtos = service.addWordsToList(owner, listId, req);
        assertThat(dtos).hasSize(1);
        assertThat(dtos.get(0).normalizedWord()).isEqualTo("serendipity");
    }

    @Test
    void recordAnswerProgress_withQuestionIdOnly_shouldFindItemAndRecordProgress() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("learner@test.com").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(user).build();

        UUID questionId = UUID.randomUUID();
        UUID senseId = UUID.randomUUID();
        GrammarMultipleChoiceQuestion q = GrammarMultipleChoiceQuestion.builder()
                .id(questionId)
                .sense(VocabularySense.builder().id(senseId).build())
                .build();

        VocabularyListItem item = VocabularyListItem.builder()
                .id(UUID.randomUUID())
                .vocabularyList(list)
                .build();
        item.setSelectedSenseIds(List.of(senseId));

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(mcqRepository.findById(questionId)).thenReturn(Optional.of(q));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(List.of(item));
        when(progressRepository.findByUserIdAndListItemId(user.getId(), item.getId()))
                .thenReturn(Optional.empty());

        SubmitCustomListAnswerRequest req = new SubmitCustomListAnswerRequest(null, questionId, true);
        service.recordAnswerProgress(user, listId, req);

        verify(progressRepository).save(any());
    }

    @Test
    void getMyLists_shouldUseBatchItemCountsWithoutLazyItemsLoad() {
        UUID listId1 = UUID.randomUUID();
        UUID listId2 = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        VocabularyList l1 = VocabularyList.builder().id(listId1).owner(owner).title("List 1").build();
        VocabularyList l2 = VocabularyList.builder().id(listId2).owner(owner).title("List 2").build();

        when(listRepository.findByOwnerIdOrderByCreatedAtDesc(owner.getId())).thenReturn(List.of(l1, l2));
        when(itemRepository.countGroupedByVocabularyListIdIn(Set.of(listId1, listId2)))
                .thenReturn(Collections.singletonList(new Object[]{listId1, 7L}));

        List<VocabularyListSummaryDto> summaries = service.getMyLists(owner);

        assertThat(summaries).hasSize(2);
        assertThat(summaries.get(0).wordCount()).isEqualTo(7);
        assertThat(summaries.get(1).wordCount()).isEqualTo(0);
    }

    @Test
    void finalizeAndGenerateQuestions_shouldUpdateStatusAndTriggerBatchAsync() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(owner).title("List").build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(questionBatchService.computeCoverage(listId))
                .thenReturn(new CustomListQuestionBatchService.CoverageSummary(2, 0, 2, 0L, 0));

        Map<String, Object> result = service.finalizeAndGenerateQuestions(owner, listId);

        assertThat(list.getStatus()).isEqualTo(VocabularyListStatus.GENERATING_QUESTIONS);
        assertThat(result.get("status")).isEqualTo("GENERATING_QUESTIONS");
        verify(listRepository).save(list);
        verify(questionBatchService).triggerFinalizeBatchAsync(eq(listId), eq(owner.getId()), anyString());
    }

    @Test
    void generateMoreQuestions_shouldResolveSenseIdsAndGenerateOutsideTransaction() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(owner).title("List").build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(List.of());
        when(questionBatchService.runGenerateMoreBulkSync(listId, owner.getId())).thenReturn(2);

        Map<String, Object> result = service.generateMoreQuestions(
                owner, listId, new GenerateMoreQuestionsRequest(null, null, null, null));

        assertThat(result.get("generatedCount")).isEqualTo(2);
        verify(questionBatchService).runGenerateMoreBulkSync(listId, owner.getId());
    }

    @Test
    void getListDetail_shouldExcludeDuplicateSensesAndComputeSrsMetrics() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("quick").normalizedWord("quick").build();
        UUID canonicalId = UUID.randomUUID();
        VocabularySense canonical = VocabularySense.builder()
                .id(canonicalId).vocabulary(vocab).cefrLevel("A1").definitionEn("fast").build();
        VocabularySense duplicate = VocabularySense.builder()
                .id(UUID.randomUUID()).vocabulary(vocab).cefrLevel("A1").definitionEn("fast dup")
                .duplicateOfSenseId(canonicalId).build();
        vocab.getSenses().add(canonical);
        vocab.getSenses().add(duplicate);

        VocabularyList list = VocabularyList.builder().id(listId).owner(owner).title("List").build();
        VocabularyListItem item = VocabularyListItem.builder()
                .id(UUID.randomUUID()).vocabularyList(list).vocabulary(vocab)
                .rawWord("quick").normalizedWord("quick").crawlStatus(VocabularyCrawlStatus.COMPLETED).build();
        item.setSelectedSenseIds(List.of(canonicalId));

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId)).thenReturn(List.of(item));
        when(shareRepository.findByVocabularyListIdOrderByCreatedAtDesc(listId)).thenReturn(List.of());
        when(progressRepository.findByUserIdAndVocabularyListId(owner.getId(), listId)).thenReturn(List.of());

        VocabularyListDetailDto detail = service.getListDetail(owner, listId, null);
        assertThat(detail.newCount()).isEqualTo(1);
        assertThat(detail.items().get(0).availableSenses()).hasSize(1);
        assertThat(detail.items().get(0).availableSenses().get(0).id()).isEqualTo(canonicalId);
    }

    @Test
    void generateMoreQuestions_shouldRejectForeignSenseAndDuplicateSenseWithoutConsumingCooldown() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(owner).title("List").build();

        UUID ownedSenseId = UUID.randomUUID();
        UUID duplicateSenseId = UUID.randomUUID();
        UUID foreignSenseId = UUID.randomUUID();

        Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("quick").normalizedWord("quick").build();
        VocabularySense canonical = VocabularySense.builder()
                .id(ownedSenseId).vocabulary(vocab).cefrLevel("A1").definitionEn("fast").build();
        VocabularySense dup = VocabularySense.builder()
                .id(duplicateSenseId).vocabulary(vocab).cefrLevel("A1").definitionEn("fast dup")
                .duplicateOfSenseId(ownedSenseId).build();
        vocab.getSenses().add(canonical);
        vocab.getSenses().add(dup);

        VocabularyListItem item = VocabularyListItem.builder()
                .id(UUID.randomUUID()).vocabularyList(list).vocabulary(vocab)
                .rawWord("quick").normalizedWord("quick").build();
        item.setSelectedSenseIds(List.of(ownedSenseId));

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(List.of(item));

        assertThatThrownBy(() -> service.generateMoreQuestions(
                owner, listId, new GenerateMoreQuestionsRequest(foreignSenseId, null, null, 3)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("403 FORBIDDEN");

        assertThatThrownBy(() -> service.generateMoreQuestions(
                owner, listId, new GenerateMoreQuestionsRequest(duplicateSenseId, null, null, 3)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400 BAD_REQUEST");

        assertThat(quotaService.getCooldownRemainingSeconds(owner.getId(), listId)).isZero();
    }

    @Test
    void getMyLists_shouldExcludeDuplicateSensesAndFailedItemsFromSummaryMetrics() {
        UUID listId = UUID.randomUUID();
        User owner = User.builder().id(UUID.randomUUID()).email("owner@test.com").fullName("Owner").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(owner).title("Summary List").build();

        UUID canonicalId = UUID.randomUUID();
        UUID duplicateId = UUID.randomUUID();
        Vocabulary vocab = Vocabulary.builder().id(UUID.randomUUID()).word("quick").normalizedWord("quick").build();
        vocab.getSenses().add(VocabularySense.builder().id(canonicalId).vocabulary(vocab).build());
        vocab.getSenses().add(VocabularySense.builder().id(duplicateId).vocabulary(vocab).duplicateOfSenseId(canonicalId).build());

        VocabularyListItem playableItem = VocabularyListItem.builder()
                .id(UUID.randomUUID()).vocabularyList(list).vocabulary(vocab)
                .rawWord("quick").normalizedWord("quick").crawlStatus(VocabularyCrawlStatus.COMPLETED).build();
        playableItem.setSelectedSenseIds(List.of(canonicalId, duplicateId));

        VocabularyListItem failedItem = VocabularyListItem.builder()
                .id(UUID.randomUUID()).vocabularyList(list).vocabulary(null)
                .rawWord("badword").normalizedWord("badword").crawlStatus(VocabularyCrawlStatus.FAILED).build();

        when(listRepository.findByOwnerIdOrderByCreatedAtDesc(owner.getId())).thenReturn(List.of(list));
        when(itemRepository.countGroupedByVocabularyListIdIn(Set.of(listId)))
                .thenReturn(Collections.singletonList(new Object[]{listId, 2L}));
        when(itemRepository.findByVocabularyListIdIn(Set.of(listId)))
                .thenReturn(List.of(playableItem, failedItem));
        when(progressRepository.findByUserIdAndVocabularyListIdIn(owner.getId(), Set.of(listId)))
                .thenReturn(List.of());
        when(mcqRepository.countGroupedBySenseIdIn(Set.of(canonicalId)))
                .thenReturn(Collections.singletonList(new Object[]{canonicalId, 3L}));

        List<VocabularyListSummaryDto> summaries = service.getMyLists(owner);
        assertThat(summaries).hasSize(1);
        VocabularyListSummaryDto summary = summaries.get(0);
        assertThat(summary.newCount()).isEqualTo(1);
        assertThat(summary.totalTargetCount()).isEqualTo(1);
        assertThat(summary.coveredTargetCount()).isEqualTo(1);
    }
}
