package com.parrotalk.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parrotalk.backend.constant.McqQuestionCategory;
import com.parrotalk.backend.constant.QuestionGenerationSource;
import com.parrotalk.backend.constant.VocabularyListVisibility;
import com.parrotalk.backend.dto.vocablist.CompleteCustomListSessionRequest;
import com.parrotalk.backend.dto.vocablist.CompleteCustomListSessionResponse;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeCardDto;
import com.parrotalk.backend.dto.vocablist.CustomListPracticeSessionDto;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerRequest;
import com.parrotalk.backend.dto.vocablist.SubmitCustomListAnswerResponse;
import com.parrotalk.backend.entity.GrammarMultipleChoiceQuestion;
import com.parrotalk.backend.entity.Idiom;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.UserVocabularyListProgress;
import com.parrotalk.backend.entity.Vocabulary;
import com.parrotalk.backend.entity.VocabularyList;
import com.parrotalk.backend.entity.VocabularyListItem;
import com.parrotalk.backend.entity.VocabularySense;
import com.parrotalk.backend.repository.GrammarMultipleChoiceQuestionRepository;
import com.parrotalk.backend.repository.IdiomRepository;
import com.parrotalk.backend.repository.PhrasalVerbRepository;
import com.parrotalk.backend.repository.UserVocabularyListProgressRepository;
import com.parrotalk.backend.repository.VocabularyListItemRepository;
import com.parrotalk.backend.repository.VocabularyListRepository;
import com.parrotalk.backend.repository.VocabularyListShareRepository;
import com.parrotalk.backend.repository.VocabularySenseRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CustomListPracticeServiceTest {

    @Mock
    private VocabularyListRepository listRepository;
    @Mock
    private VocabularyListItemRepository itemRepository;
    @Mock
    private VocabularyListShareRepository shareRepository;
    @Mock
    private UserVocabularyListProgressRepository progressRepository;
    @Mock
    private GrammarMultipleChoiceQuestionRepository mcqRepository;
    @Mock
    private VocabularySenseRepository senseRepository;
    @Mock
    private IdiomRepository idiomRepository;
    @Mock
    private PhrasalVerbRepository phrasalVerbRepository;
    @Mock
    private UserLearningActivityService userLearningActivityService;

    private CustomListSrsService srsService;
    private CustomListPracticeService practiceService;

    @BeforeEach
    void setUp() {
        srsService = new CustomListSrsService();
        practiceService = new CustomListPracticeService(
                listRepository,
                itemRepository,
                shareRepository,
                progressRepository,
                mcqRepository,
                senseRepository,
                idiomRepository,
                phrasalVerbRepository,
                srsService,
                new ObjectMapper(),
                null,
                userLearningActivityService
        );
    }

    @Test
    void buildPracticeSessionShouldPrioritizeDueThenLearningThenNewThenMasteredAndFilterDueOnly() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder()
                .id(listId).owner(user).title("My List").visibility(VocabularyListVisibility.PRIVATE).build();

        VocabularyListItem masteredItem = buildItem(list, "masteredword", "đã thuộc");
        VocabularyListItem newItem = buildItem(list, "newword", "từ mới");
        VocabularyListItem learningItem = buildItem(list, "learningword", "đang học");
        VocabularyListItem dueItem = buildItem(list, "dueword", "đến hạn");

        LocalDateTime now = LocalDateTime.now();
        UserVocabularyListProgress dueProg = UserVocabularyListProgress.builder()
                .user(user).vocabularyList(list).listItem(dueItem)
                .masteryLevel("REVIEWING").nextReviewAt(now.minusHours(2)).build();
        UserVocabularyListProgress learningProg = UserVocabularyListProgress.builder()
                .user(user).vocabularyList(list).listItem(learningItem)
                .masteryLevel("LEARNING").nextReviewAt(now.plusHours(3)).build();
        UserVocabularyListProgress masteredProg = UserVocabularyListProgress.builder()
                .user(user).vocabularyList(list).listItem(masteredItem)
                .masteryLevel("MASTERED").nextReviewAt(now.plusDays(15)).build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(List.of(masteredItem, newItem, learningItem, dueItem));
        when(progressRepository.findByUserIdAndVocabularyListId(user.getId(), listId))
                .thenReturn(List.of(dueProg, learningProg, masteredProg));

        CustomListPracticeSessionDto session = practiceService.buildPracticeSession(
                user, listId, null, "FLASHCARD", null, false, 15);

        assertThat(session.dueCount()).isEqualTo(1);
        assertThat(session.newCount()).isEqualTo(1);
        assertThat(session.learningCount()).isEqualTo(1);
        assertThat(session.masteredCount()).isEqualTo(1);
        assertThat(session.masteryPercent()).isEqualTo(25);
        assertThat(session.cards()).extracting(CustomListPracticeCardDto::listItemId)
                .containsExactly(dueItem.getId(), learningItem.getId(), newItem.getId(), masteredItem.getId());

        CustomListPracticeSessionDto dueSession = practiceService.buildPracticeSession(
                user, listId, null, "FLASHCARD", null, true, 15);
        assertThat(dueSession.cards()).hasSize(1);
        assertThat(dueSession.cards().get(0).listItemId()).isEqualTo(dueItem.getId());
    }

    @Test
    void buildPracticeSessionShouldProvideDeterministicFallbacksWithZeroAiAndNoSpoilers() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder()
                .id(listId).owner(user).title("0-AI List").visibility(VocabularyListVisibility.PRIVATE).build();

        VocabularyListItem item1 = buildItemWithExampleAndRelated(
                list, "resilient", "kiên cường",
                "able to recover quickly", "She remained resilient under pressure.",
                List.of("resilient", "resilience"), List.of("tough", "fragile", "brittle"));

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(List.of(item1));
        when(progressRepository.findByUserIdAndVocabularyListId(user.getId(), listId)).thenReturn(List.of());

        // Multiple choice 0-AI using relatedWords
        CustomListPracticeSessionDto mcq = practiceService.buildPracticeSession(
                user, listId, null, "MULTIPLE_CHOICE", null, false, 10);
        assertThat(mcq.cards()).hasSize(1);
        CustomListPracticeCardDto mcqCard = mcq.cards().get(0);
        assertThat(mcqCard.source()).isEqualTo("DETERMINISTIC");
        assertThat(mcqCard.options()).contains("resilient").hasSize(4);
        assertThat(mcqCard.flashcardBack()).isNull();
        assertThat(mcqCard.promptText()).doesNotContain("resilient");

        // Fill blank 0-AI masking example sentence without exposing answer
        CustomListPracticeSessionDto fill = practiceService.buildPracticeSession(
                user, listId, null, "FILL_BLANK", null, false, 10);
        assertThat(fill.cards()).hasSize(1);
        CustomListPracticeCardDto fillCard = fill.cards().get(0);
        assertThat(fillCard.cardType()).isEqualTo("FILL_BLANK");
        assertThat(fillCard.source()).isEqualTo("DETERMINISTIC");
        assertThat(fillCard.promptText()).contains("____").doesNotContain("resilient");
        assertThat(fillCard.audioUkUrl()).isNull();

        // Listen & Type 0-AI
        CustomListPracticeSessionDto listen = practiceService.buildPracticeSession(
                user, listId, null, "LISTEN_TYPE", null, false, 10);
        assertThat(listen.cards()).hasSize(1);
        assertThat(listen.cards().get(0).cardType()).isEqualTo("LISTEN_TYPE");
        assertThat(listen.cards().get(0).phoneticUk()).isNull();
    }

    @Test
    void gradeAndRecordAnswerShouldGradeAiAndDeterministicCardsAndSkipSrsOnRetry() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(user).title("List").build();

        VocabularyListItem item = buildItemWithExampleAndRelated(
                list, "resilient", "kiên cường",
                "able to recover quickly", "Her resilience amazed everyone.",
                List.of("resilient", "resilience"), List.of());
        UUID senseId = item.getSelectedSenseIds().get(0);
        VocabularySense sense = item.getVocabulary().getSenses().get(0);

        UUID mcqId = UUID.randomUUID();
        GrammarMultipleChoiceQuestion mcq = GrammarMultipleChoiceQuestion.builder()
                .id(mcqId)
                .vocabulary(item.getVocabulary())
                .sense(sense)
                .questionCategory(McqQuestionCategory.CONTEXTUAL_CLOZE)
                .generationSource(QuestionGenerationSource.USER_LIST_FINALIZE_AI)
                .grammarTopic("cloze")
                .difficulty("B2")
                .questionText("A ____ team adapts fast.")
                .optionsJson("[\"resilient\",\"brittle\",\"lazy\",\"frail\"]")
                .correctIndex((short) 0)
                .correctAnswer("resilient")
                .completedSentence("A resilient team adapts fast.")
                .explanationEn("Resilient means quick to recover.")
                .explanationVn("Kiên cường, hồi phục nhanh.")
                .contentHash("h1")
                .build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findById(item.getId())).thenReturn(Optional.of(item));
        when(mcqRepository.findById(mcqId)).thenReturn(Optional.of(mcq));
        when(senseRepository.findById(senseId)).thenReturn(Optional.of(sense));
        when(progressRepository.findByUserIdAndListItemId(user.getId(), item.getId())).thenReturn(Optional.empty());
        when(progressRepository.save(any(UserVocabularyListProgress.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. AI MCQ graded server-side -> correct & updates SM-2
        SubmitCustomListAnswerResponse aiResp = practiceService.gradeAndRecordAnswer(
                user, listId, null,
                new SubmitCustomListAnswerRequest(
                        item.getId(), mcqId, senseId, null, null,
                        "MULTIPLE_CHOICE", "AI_BANK", null,
                        " Resilient. ", null, false, false, null));
        assertThat(aiResp.isCorrect()).isTrue();
        assertThat(aiResp.srsUpdated()).isTrue();
        assertThat(aiResp.explanationVn()).contains("Kiên cường");
        assertThat(aiResp.repetitions()).isEqualTo(1);

        // 2. Deterministic EXAMPLE_CLOZE accepts wordForms inflection ("resilience")
        SubmitCustomListAnswerResponse clozeResp = practiceService.gradeAndRecordAnswer(
                user, listId, null,
                new SubmitCustomListAnswerRequest(
                        item.getId(), null, senseId, null, null,
                        "FILL_BLANK", "DETERMINISTIC", "EXAMPLE_CLOZE",
                        "resilience", null, true, false, null));
        assertThat(clozeResp.isCorrect()).isTrue();
        assertThat(clozeResp.correctAnswer()).isEqualTo("resilience");

        // 3. Retry attempt skips SM-2 persistence
        SubmitCustomListAnswerResponse retryResp = practiceService.gradeAndRecordAnswer(
                user, listId, null,
                new SubmitCustomListAnswerRequest(
                        item.getId(), mcqId, senseId, null, null,
                        "MULTIPLE_CHOICE", "AI_BANK", null,
                        "resilient", null, false, true, null));
        assertThat(retryResp.isCorrect()).isTrue();
        assertThat(retryResp.srsUpdated()).isFalse();

        verify(progressRepository, org.mockito.Mockito.times(2)).save(any());
    }

    @Test
    void completePracticeSessionShouldRecordStudyDayWhenAnswered() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(user).title("List").build();
        when(listRepository.findById(listId)).thenReturn(Optional.of(list));

        CompleteCustomListSessionResponse zeroResp = practiceService.completePracticeSession(
                user, listId, null, new CompleteCustomListSessionRequest(0, 0, 10));
        assertThat(zeroResp.streakUpdated()).isFalse();
        verify(userLearningActivityService, never()).recordStudyDay(any());

        CompleteCustomListSessionResponse doneResp = practiceService.completePracticeSession(
                user, listId, null, new CompleteCustomListSessionRequest(5, 4, 90));
        assertThat(doneResp.streakUpdated()).isTrue();
        assertThat(doneResp.accuracyPercent()).isEqualTo(80);
        verify(userLearningActivityService).recordStudyDay(user.getId());
    }

    @Test
    void buildPracticeSessionFillBlankShouldRejectNonLexicalPrepositionAiQuestionsAndFallbackToCloze() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(user).title("List").build();

        VocabularyListItem item = buildItemWithExampleAndRelated(
                list, "resilient", "kiên cường",
                "able to recover quickly", "She remained resilient under pressure.",
                List.of("resilient", "resilience"), List.of());
        VocabularySense sense = item.getVocabulary().getSenses().get(0);

        // AI preposition question keeps target word in questionText and asks for preposition "under"
        GrammarMultipleChoiceQuestion prepMcq = GrammarMultipleChoiceQuestion.builder()
                .id(UUID.randomUUID())
                .vocabulary(item.getVocabulary())
                .sense(sense)
                .questionCategory(McqQuestionCategory.COLLOCATION_PREPOSITION)
                .generationSource(QuestionGenerationSource.USER_LIST_FINALIZE_AI)
                .difficulty("B2")
                .questionText("The team remained resilient ____ intense pressure.")
                .optionsJson("[\"under\",\"over\",\"into\",\"between\"]")
                .correctIndex((short) 0)
                .correctAnswer("under")
                .completedSentence("The team remained resilient under intense pressure.")
                .explanationEn("Preposition under pressure.")
                .contentHash("prep-hash")
                .build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(List.of(item));
        when(progressRepository.findByUserIdAndVocabularyListId(user.getId(), listId)).thenReturn(List.of());
        when(mcqRepository.findBySenseIdIn(any())).thenReturn(List.of(prepMcq));

        CustomListPracticeSessionDto session = practiceService.buildPracticeSession(
                user, listId, null, "FILL_BLANK", null, false, 10);
        assertThat(session.cards()).hasSize(1);
        CustomListPracticeCardDto card = session.cards().get(0);
        assertThat(card.source()).isEqualTo("DETERMINISTIC");
        assertThat(card.deterministicSubtype()).isEqualTo("EXAMPLE_CLOZE");
        assertThat(card.promptText()).doesNotContain("resilient");
    }

    @Test
    void buildPracticeSessionListenTypeShouldProvideTtsUrlAndFallbackToTypeWordWhenNoAudio() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(user).title("List").build();

        Vocabulary vocab = Vocabulary.builder()
                .id(UUID.randomUUID()).word("break").normalizedWord("break").build();
        UUID idiomId = UUID.randomUUID();
        Idiom idiom = Idiom.builder()
                .id(idiomId).vocabulary(vocab).phrase("break the ice")
                .definition("make people feel relaxed").definitionVn("phá tan bầu không khí").build();
        vocab.getIdioms().add(idiom);
        VocabularyListItem idiomItem = VocabularyListItem.builder()
                .id(UUID.randomUUID()).vocabularyList(list).vocabulary(vocab)
                .rawWord("break").normalizedWord("break").build();
        idiomItem.setSelectedIdiomIds(List.of(idiomId));

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findByVocabularyListIdOrderByDisplayOrderAscCreatedAtAsc(listId))
                .thenReturn(List.of(idiomItem));
        when(progressRepository.findByUserIdAndVocabularyListId(user.getId(), listId)).thenReturn(List.of());

        // Default resolveSafeAudio synthesizes /api/writing/tts URLs -> LISTEN_TYPE card has playable audio URLs
        CustomListPracticeSessionDto ttsSession = practiceService.buildPracticeSession(
                user, listId, null, "LISTEN_TYPE", null, false, 10);
        assertThat(ttsSession.cards()).hasSize(1);
        assertThat(ttsSession.cards().get(0).cardType()).isEqualTo("LISTEN_TYPE");
        assertThat(ttsSession.cards().get(0).audioUsUrl()).contains("/api/writing/tts");

        // If WritingTtsService returns null for both UK and US -> gracefully falls back to TYPE_WORD
        WritingTtsService nullTts = org.mockito.Mockito.mock(WritingTtsService.class);
        when(nullTts.resolvePronunciationAudioUrl(any(), any(), any())).thenReturn(null);
        CustomListPracticeService noAudioPracticeService = new CustomListPracticeService(
                listRepository, itemRepository, shareRepository, progressRepository, mcqRepository,
                senseRepository, idiomRepository, phrasalVerbRepository, srsService,
                new ObjectMapper(), nullTts, userLearningActivityService);

        CustomListPracticeSessionDto fallbackSession = noAudioPracticeService.buildPracticeSession(
                user, listId, null, "LISTEN_TYPE", null, false, 10);
        assertThat(fallbackSession.cards()).hasSize(1);
        assertThat(fallbackSession.cards().get(0).cardType()).isEqualTo("TYPE_WORD");
    }

    @Test
    void gradeAndRecordAnswerShouldReviveSoftDeletedProgressBeforeInserting() {
        UUID listId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("u@test.com").build();
        VocabularyList list = VocabularyList.builder().id(listId).owner(user).title("List").build();
        VocabularyListItem item = buildItem(list, "resilient", "kiên cường");

        UserVocabularyListProgress revivedRow = UserVocabularyListProgress.builder()
                .id(UUID.randomUUID()).user(user).vocabularyList(list).listItem(item)
                .masteryLevel("LEARNING").correctCount(1).wrongCount(0).easeFactor(2.5)
                .intervalDays(1).repetitions(1).lapses(0).build();

        when(listRepository.findById(listId)).thenReturn(Optional.of(list));
        when(itemRepository.findById(item.getId())).thenReturn(Optional.of(item));
        when(progressRepository.findByUserIdAndListItemId(user.getId(), item.getId()))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(revivedRow));
        when(progressRepository.reviveSoftDeletedByUserIdAndListItemId(user.getId(), item.getId()))
                .thenReturn(1);
        when(progressRepository.save(revivedRow)).thenReturn(revivedRow);

        SubmitCustomListAnswerResponse resp = practiceService.gradeAndRecordAnswer(
                user, listId, null,
                new SubmitCustomListAnswerRequest(
                        item.getId(), null, item.getSelectedSenseIds().get(0), null, null,
                        "TYPE_WORD", "DETERMINISTIC", "TYPE_WORD",
                        "resilient", null, false, false, null));

        assertThat(resp.isCorrect()).isTrue();
        assertThat(resp.srsUpdated()).isTrue();
        assertThat(resp.repetitions()).isEqualTo(2);
        verify(progressRepository).reviveSoftDeletedByUserIdAndListItemId(user.getId(), item.getId());
        verify(progressRepository).save(revivedRow);
    }

    private VocabularyListItem buildItem(VocabularyList list, String word, String vn) {
        return buildItemWithExampleAndRelated(
                list, word, vn, "definition of " + word, "Sample sentence using " + word + ".",
                List.of(word), List.of());
    }

    private VocabularyListItem buildItemWithExampleAndRelated(
            VocabularyList list,
            String word,
            String vn,
            String defEn,
            String exampleEn,
            List<String> wordForms,
            List<String> relatedWords) {
        UUID senseId = UUID.randomUUID();
        Vocabulary vocab = Vocabulary.builder()
                .id(UUID.randomUUID())
                .word(word)
                .normalizedWord(word.toLowerCase())
                .commonMeaningVn(vn)
                .wordForms(wordForms)
                .build();
        VocabularySense sense = VocabularySense.builder()
                .id(senseId)
                .vocabulary(vocab)
                .partOfSpeech("adjective")
                .cefrLevel("B2")
                .definitionEn(defEn)
                .definitionVn(vn)
                .exampleEn(exampleEn)
                .relatedWords(relatedWords.stream().map(w -> Map.of("word", w)).toList())
                .build();
        vocab.getSenses().add(sense);

        VocabularyListItem item = VocabularyListItem.builder()
                .id(UUID.randomUUID())
                .vocabularyList(list)
                .vocabulary(vocab)
                .rawWord(word)
                .normalizedWord(word.toLowerCase())
                .build();
        item.setSelectedSenseIds(List.of(senseId));
        return item;
    }
}
