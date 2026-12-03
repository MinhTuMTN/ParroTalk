# Handoff Report: Topic Details Practice Suite & Hybrid AI Backend Exploration

## 1. Observation
1. **Existing Topic and Vocabulary Domain Entities:**
   - `Topic.java` (`src/main/java/com/parrotalk/backend/entity/Topic.java:20-40`): Table `vocabulary_topics` has `id` (UUID), `name` (String, unique).
   - `Vocabulary.java` (`src/main/java/com/parrotalk/backend/entity/Vocabulary.java:32-82`): Table `vocabularies` has `id`, `word`, `normalized_word`, `common_meaning_vn`, `@OneToMany` relationships to `pronunciations` (`VocabularyPronunciation`), `senses` (`VocabularySense`), `idioms`, `phrasalVerbs`.
   - `VocabularySense.java` (`src/main/java/com/parrotalk/backend/entity/VocabularySense.java:28-101`): Table `vocabulary_senses` has `id`, `vocabulary_id`, `topic_id` (`@ManyToOne` mapped to `Topic`), `part_of_speech`, `cefr_level`, `definition_en`, `definition_vn`, `example_en`, `example_vn`, `synonyms`, `antonyms`, `collocations`.
   - `VocabularyPronunciation.java` (`src/main/java/com/parrotalk/backend/entity/VocabularyPronunciation.java:23-53`): Table `vocabulary_pronunciations` has `vocabulary_id`, `accent` ("US", "UK"), `ipa`, `audio_url`.
   - `TopicRepository.java` (`src/main/java/com/parrotalk/backend/repository/TopicRepository.java:18-35`): Provides `findTopicsWithCounts()` and `countDistinctVocabulariesByTopicId(UUID topicId)`.
   - `VocabularyRepository.java` (`src/main/java/com/parrotalk/backend/repository/VocabularyRepository.java:32-48`): Provides `findIdsByTopicId(UUID topicId, Pageable pageable)` and `findAllByIdWithSenses(Collection<UUID> ids)`.
   - `VocabularyRepositoryImpl.java` (`src/main/java/com/parrotalk/backend/repository/VocabularyRepositoryImpl.java:18-45`): Provides `findRandomVocabularies(String topic, String cefrLevel, int limit)`.

2. **Existing AI / LLM Infrastructure:**
   - `AiCoreClient.java` (`src/main/java/com/parrotalk/backend/service/AiCoreClient.java:22-105`): Generic Spring AI `ChatClient` caller with `@Retryable(maxAttempts = 3, backoff = @Backoff(delay = 2000, multiplier = 2.0))` supporting `Class<T>` and `ParameterizedTypeReference<T>`.
   - `ChatModelProvider.java` (`src/main/java/com/parrotalk/backend/config/ChatModelProvider.java:18-72`): Configures `OpenAiChatModel` based on `application.ai` in `application.yml` with multi-key and model rotation.
   - `application.yml` (`src/main/resources/application.yml:132-136`): Sets `base-url: https://api.groq.com/openai/v1` and `model: qwen/qwen3.8-27b`.
   - `AdminVocabularyAiService.java` (`src/main/java/com/parrotalk/backend/service/admin/AdminVocabularyAiService.java:26-82`): Production example of JSON prompt schema, `ObjectMapper` serialization, and validation.

3. **Current Practice Implementation Flaws:**
   - `VocabularyPracticeService.java` (`src/main/java/com/parrotalk/backend/service/VocabularyPracticeService.java:45-156`):
     * Generates questions using round-robin `int mode = i % 5` across 5 modes, yielding only 2 questions per mode for 10 requested items.
     * Fill-in-the-Blank (`mode == 2`) in lines 87-102 only executes `exampleEn.replaceAll("(?i)\\b" + word + "\\b", "______")`. If `exampleEn` does not contain the word, it falls back to hardcoded `"The correct answer is ______."`.
     * No grammar tips or grammar explanations are generated or stored.
     * No database persistence exists for generated practice sentences.
   - Frontend fallback in `FillBlankSession.tsx` (`parro-talk-frontend/features/vocabulary/components/practice/FillBlankSession.tsx:9-82, 113-122`): Because backend practice questions lacked required fields (`targetForm`, `grammarContextTip`, `completedSentence`), frontend reverted to 6 hardcoded items in `SAMPLE_CONTEXT_QUESTIONS`.
   - Same fallback in `LearnWordsSession.tsx` (`lines 9-205, 215-225`): Used hardcoded `SAMPLE_WORDS` because `VocabularyPracticeQuestionDto` lacked rich dictionary senses, phonetics, and examples.

4. **Public Endpoints Security Config:**
   - `application.yml:124` lists `application.security.public-endpoints` as:
     `/api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics/**, /api/vocabulary, /api/library/**, /api/admin/vocabulary-sys/**`.
   - `/api/vocabulary/practice/**` is currently missing from this list, which would cause `401 Unauthorized` for unauthenticated learners.

---

## 2. Logic Chain
1. From Observation 1, the backend already contains rich lexical data (`Vocabulary`, `VocabularySense`, `VocabularyPronunciation`, `SenseCollocation`, `SenseSynonym`) linked directly to IELTS `Topic`.
2. From Observation 3, the frontend already has sophisticated UI components designed (`LearnWordsCard`, `MultipleChoiceCard`, `TypeWordCard`, `FillBlankCard`), but was forced to use mock data because `VocabularyPracticeService` returned incomplete, round-robin stubs.
3. From Observation 1 and 3, there is currently no database table or entity to store topic-specific Fill-in-the-Blank practice sentences with grammar tips and explanations.
4. From Observation 2, the Spring AI client infrastructure (`AiCoreClient`, `ChatModelProvider`) is already tested, operational, and supports structured JSON outputs and automatic retries.
5. Therefore, to satisfy Requirement R1 (Hybrid AI):
   - A dedicated table `topic_practice_sentences` and entity `TopicPracticeSentence` must be introduced.
   - The service logic must query `topic_practice_sentences` first (DB hit).
   - If missing (DB miss), it invokes `AiCoreClient` on-the-fly, validates the sentence, grammar tip, and target form, persists it to `topic_practice_sentences`, and serves it to the user.
   - A batch pre-generation mechanism can pre-populate sentences for all words in a topic.
6. From Observation 1 and 3, to satisfy the 4 practice modes:
   - Dedicated DTOs and endpoints must be exposed:
     * `LearnWordDto` (`/api/vocabulary/practice/learn-words`): Contains full dictionary data for English ↔ Vietnamese flip (R2).
     * `MultipleChoiceQuestionDto` (`/api/vocabulary/practice/multiple-choice`): Contains question, 4 shuffled options with distractors from same topic, and correct answer/index.
     * `TypeWordQuestionDto` (`/api/vocabulary/practice/type-word`): Contains definition, first letter, char count, and prompt.
     * `FillBlankQuestionDto` (`/api/vocabulary/practice/fill-blank`): Contains sentence with blank, target form, grammar tip, and explanation.
   - The existing endpoint `GET /api/vocabulary/practice/questions` should accept a `mode` parameter for backward compatibility.
7. From Observation 4, `/api/vocabulary/practice/**` must be added to `application.security.public-endpoints` so topic practice is accessible without authentication.

---

## 3. Caveats
- No changes were made to source code during this turn (read-only exploration).
- The external AI model specified in `application.yml` is `qwen/qwen3.8-27b` via Groq (`GROQ_API_KEYS`). If the API key is not set in an environment, the fallback logic (extracting and formatting sentences from `VocabularySense.exampleEn`) must ensure graceful degradation without application crashes.
- Audio synthesis (TTS) for the completed sentences is handled by the browser `SpeechSynthesisUtterance` on the client side; backend provides audio URLs for individual vocabulary words (`VocabularyPronunciation.audioUrl`).

---

## 4. Conclusion
The backend architecture is well-suited to implement the Topic Details Practice Suite and Hybrid AI Fill-in-the-Blank feature. All required building blocks (entities, repositories, AI client) exist. The missing pieces are:
1. Database migration and entity `TopicPracticeSentence`.
2. AI service `TopicPracticeSentenceAiService` using `AiCoreClient`.
3. Hybrid cache-aside flow in `VocabularyPracticeService`.
4. Dedicated DTOs and endpoints in `VocabularyPracticeController`.
5. Public endpoint security permission for `/api/vocabulary/practice/**`.

Detailed specifications, schemas, DTOs, and prompt templates are fully documented in:
`d:\Projects\english-dictation\.agents\teamwork\explorer_survey_backend_1\analysis.md`.

---

## 5. Verification Method
1. **Database Schema Verification:**
   - Inspect Flyway scripts in `src/main/resources/db/migration` to ensure version sequencing (next: `V20261005_01__add_topic_practice_sentences.sql`).
2. **AI Integration Verification:**
   - Inspect `AiCoreClientTest.java` (`src/test/java/com/parrotalk/backend/service/AiCoreClientTest.java`) to confirm mock patterns for Spring AI `ChatClient`.
3. **Endpoint & Security Verification:**
   - Verify `application.yml` public endpoints include `/api/vocabulary/practice/**`.
   - Run Maven test suite:
     `mvn test -Dtest=AiCoreClientTest,VocabularyRepositoryTest`
