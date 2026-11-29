## 2026-10-05T13:01:28Z
You are the Backend Implementation Worker (worker_m1_1).
Your working directory is d:\Projects\english-dictation\.agents\teamwork\worker_m1_1.

CRITICAL INSTRUCTIONS:
1. You MUST read the original user request from:
   d:\Projects\english-dictation\.agents\teamwork\ORIGINAL_REQUEST.md
   under header `## Follow-up — 2026-10-05T12:43:49Z`.
2. You MUST read the scope document and explorer reports:
   - `d:\Projects\english-dictation\.agents\teamwork\orchestrator_3\SCOPE.md`
   - `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_backend_1\analysis.md`
   - `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_test_1\analysis.md`

MANDATORY INTEGRITY WARNING:
> DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

EXCLUSIVE WRITE OWNERSHIP:
You own and may modify only backend files in `d:\Projects\english-dictation\parro-talk-backend`:
- `src/main/resources/db/migration/V20261005_01__add_topic_practice_sentences.sql`
- `src/main/java/com/parrotalk/backend/entity/TopicPracticeSentence.java`
- `src/main/java/com/parrotalk/backend/repository/TopicPracticeSentenceRepository.java`
- `src/main/java/com/parrotalk/backend/service/TopicPracticeSentenceAiService.java`
- `src/main/java/com/parrotalk/backend/dto/practice/FillBlankQuestionDto.java`
- `src/main/java/com/parrotalk/backend/dto/practice/LearnWordDto.java`
- `src/main/java/com/parrotalk/backend/dto/practice/MultipleChoiceQuestionDto.java`
- `src/main/java/com/parrotalk/backend/dto/practice/TypeWordQuestionDto.java`
- `src/main/java/com/parrotalk/backend/service/VocabularyPracticeService.java`
- `src/main/java/com/parrotalk/backend/controller/VocabularyPracticeController.java`
- `src/main/resources/application.yml` (whitelist `/api/vocabulary/practice/**`)
- `src/test/java/com/parrotalk/backend/service/VocabularyPracticeServiceTest.java`

TASKS:
1. Create Flyway migration `V20261005_01__add_topic_practice_sentences.sql` with table `topic_practice_sentences` (columns: id, topic_id, vocabulary_id, target_word, target_form, sentence_with_blank, completed_sentence, sentence_vn, grammar_context_tip, explanation, created_at, updated_at, indexes on (topic_id, vocabulary_id) and (target_word)).
2. Implement entity `TopicPracticeSentence.java` and repository `TopicPracticeSentenceRepository.java`.
3. Implement `TopicPracticeSentenceAiService.java` that uses `AiCoreClient` to prompt for topic-contextual sentences with blanks, Vietnamese translation, grammatical context tip, and grammar explanation. Validate output and persist new entities into `TopicPracticeSentenceRepository`. Provide graceful fallback to `VocabularySense.exampleEn` if AI client is unreachable.
4. Implement DTOs in `com.parrotalk.backend.dto.practice`: `FillBlankQuestionDto`, `LearnWordDto` (including phonetic, US/UK audio URLs, CEFR level, EN/VI definitions and examples, synonyms, antonyms, collocations for the Flashcards EN ↔ VI flip), `MultipleChoiceQuestionDto` (with topic distractors and correct answer), `TypeWordQuestionDto`.
5. Enhance `VocabularyPracticeService.java`:
   - Implement `getFillBlankQuestions(String topicName, int limit)` adhering strictly to R1 Hybrid Flow: query DB first via `TopicPracticeSentenceRepository`; if absent, generate on-demand via `TopicPracticeSentenceAiService`, persist to DB, and return to user.
   - Implement `getLearnWordCards(String topicName, int limit)`.
   - Implement `getMultipleChoiceQuestions(String topicName, int limit)`.
   - Implement `getTypeWordQuestions(String topicName, int limit)`.
   - Ensure backward compatibility for `getPracticeQuestions(String topicName, int count)`.
6. Expose endpoints in `VocabularyPracticeController.java`:
   - `GET /api/vocabulary/practice/fill-blank`
   - `GET /api/vocabulary/practice/learn-words`
   - `GET /api/vocabulary/practice/multiple-choice`
   - `GET /api/vocabulary/practice/type-word`
   - Update `GET /api/vocabulary/practice/questions?topic=...&mode=...`
7. Whitelist `/api/vocabulary/practice/**` in `src/main/resources/application.yml` under `application.security.public-endpoints`.
8. Write comprehensive unit test suite in `VocabularyPracticeServiceTest.java`:
   - Test DB hit: returns pre-existing sentence from repository without calling AI.
   - Test DB miss: calls AI service, persists newly generated sentence to repository, and returns it.
   - Test fallback when AI fails: returns parsed sense example with grammar context.
   - Test learn-words, multiple-choice, type-word generation.
9. Execute `.\mvnw.cmd test -Dtest=VocabularyPracticeServiceTest` and `.\mvnw.cmd test -Dtest=VocabularyServiceTest` to verify that tests pass cleanly.
