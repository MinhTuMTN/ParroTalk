# Backend Exploration & Architectural Survey for Topic Details Practice & Hybrid AI

## Executive Summary
This survey investigates the backend codebase (`parro-talk-backend`) to design and support the Topic Details Practice Suite:
1. **Learn Words (Flashcards)** with reverse translation (EN ↔ VI)
2. **Multiple Choice**
3. **Type the Word**
4. **Fill in the Blank (Hybrid AI)** with contextually relevant sentences, grammar tips, and pre-generated + on-demand fallback persistence.

The investigation identified existing domain models, repositories, and AI client infrastructure (`AiCoreClient` on Spring AI), pinpointed existing limitations in `VocabularyPracticeService`, and defined the exact database schema, service logic, DTOs, and controller endpoints needed to implement the requirements cleanly.

---

## 1. Existing Backend Domain & Architecture Analysis

### 1.1 Core Entities & Database Tables

| Entity | Table Name | Key Fields & Relationships | Notes / Current State |
|---|---|---|---|
| `Topic` | `vocabulary_topics` | `id` (UUID), `name` (unique, varchar(255)), audit fields (`BaseEntity`) | Represents the 15 IELTS vocabulary topics (e.g., "Business", "Travel & Adventures"). |
| `Vocabulary` | `vocabularies` | `id` (UUID), `word`, `normalized_word` (unique), `common_meaning_vn` (varchar(500)), `pronunciations` (OneToMany), `senses` (OneToMany), `idioms` (OneToMany), `phrasalVerbs` (OneToMany) | Normalized core lexical entry. Senses & pronunciations use `@BatchSize(size = 50)`. |
| `VocabularySense` | `vocabulary_senses` | `id` (UUID), `vocabulary_id` (FK), `topic_id` (FK ManyToOne), `part_of_speech`, `cefr_level`, `is_ai_cefr`, `definition_en`, `definition_vn`, `example_en`, `example_vn`, `synonyms` (OneToMany), `antonyms` (OneToMany), `collocations` (OneToMany) | Single sense belongs to one `Topic`. Contains definitions, examples, collocations, synonyms, antonyms. |
| `VocabularyPronunciation` | `vocabulary_pronunciations` | `id` (UUID), `vocabulary_id` (FK), `accent` ("US", "UK"), `ipa`, `audio_url` | Provides phonetics and pronunciation audio. |
| `UserVocabulary` | `user_vocabularies` | `id` (UUID), `user_id` (FK), `normalized_word`, `display_word`, `dictionary_entry_id`, `status` (`NEW`, `LEARNING`, `MASTERED`, `ARCHIVED`), `ease_factor`, `interval_days`, `repetitions`, `correct_count`, `wrong_count`, `next_review_at` | Tracks individual user review states for SM-2 Spaced Repetition. |
| `PracticeSession` | `practice_sessions` | `id` (UUID), `user_id` (FK), `started_at`, `completed_at`, `total_questions`, `correct_answers`, `status`, `xp_earned` | Session tracking for SM-2 review queue (`/api/v1/practice/*`). |
| `PracticeQuestion` | `practice_questions` | `id` (UUID), `session_id` (FK), `user_vocabulary_id` (FK), `question_type`, `options_json` | Persists generated questions for an active SM-2 review session. |
| `PracticeAnswer` | `practice_answers` | `id` (UUID), `session_id` (FK), `user_vocabulary_id` (FK), `question_type`, `is_correct`, `user_answer`, `rating`, `answered_at`, `time_spent_ms` | User answer submissions in SM-2 sessions. |

### 1.2 Two Distinct Practice Subsystems in Codebase
The backend currently contains two separate practice concepts:
1. **User Spaced Repetition (SM-2)**:
   - Handled by `PracticeController` (`/api/v1/practice/*`) and `PracticeService`.
   - Scoped strictly to authenticated users and items in `user_vocabularies`.
2. **Topic & Public Vocabulary Practice**:
   - Handled by `VocabularyPracticeController` (`/api/vocabulary/practice/*`) and `VocabularyPracticeService`.
   - Driven by core `vocabularies` and `vocabulary_topics`.
   - Intended for topic exploration and practice sessions on the topic detail page (`/vocabulary/topics/[id]`).

### 1.3 Limitations of Current `VocabularyPracticeService`
In `com.parrotalk.backend.service.VocabularyPracticeService`:
- It round-robins across modes (`int mode = i % 5`), returning only ~2 questions per mode when `count = 10`.
- In `mode == 2` (Fill in the Blank), it only attempts a simple regex replacement `exampleEn.replaceAll("(?i)\\b" + word + "\\b", "______")`. If the word is missing from `exampleEn`, it falls back to a hardcoded string: `"The correct answer is ______."`.
- There is **no persistence** for topic practice sentences.
- There is **no grammar explanation or context tip** generation.
- Because of this, the frontend (`FillBlankSession.tsx`, `LearnWordsSession.tsx`, `MultipleChoiceSession.tsx`) fell back to hardcoded `SAMPLE_*` arrays with only 6 static words.

---

## 2. Existing AI / LLM Infrastructure Analysis

### 2.1 Spring AI Integration
The backend already has a complete, working Spring AI setup:
- **`AiCoreClient`** (`com.parrotalk.backend.service.AiCoreClient`):
  * Built on top of Spring AI `ChatClient`.
  * Provides generic methods:
    - `<T, R> R callAndValidate(String systemPrompt, String userPrompt, Class<T> responseType, Function<T, R> validator)`
    - `<T, R> R callAndValidate(String systemPrompt, String userPrompt, ParameterizedTypeReference<T> responseType, Function<T, R> validator)`
  * Includes automatic exponential backoff retry via `@Retryable(maxAttempts = 3, backoff = @Backoff(delay = 2000, multiplier = 2.0))`.
- **`ChatModelProvider`** (`com.parrotalk.backend.config.ChatModelProvider`):
  * Configures `OpenAiChatModel` instances using credentials from `application.yml` (`application.ai`).
  * Features multi-key and multi-model rotation/failover.
  * Current provider in `application.yml`: Groq OpenAI-compatible endpoint (`https://api.groq.com/openai/v1`, model `qwen/qwen3.8-27b`).
- **`AdminVocabularyAiService`** (`com.parrotalk.backend.service.admin.AdminVocabularyAiService`):
  * Existing reference implementation demonstrating JSON prompt construction with `ObjectMapper`, system prompt constraints, schema enforcement, and post-call validation.

---

## 3. Requirement R1: Hybrid AI Sentences (Pre-generated + On-Demand Fallback)

### 3.1 Requirements Breakdown
- Primary source: Database (`topic_practice_sentences`).
- Fallback source: On-demand AI generation via `AiCoreClient`.
- Immediate persistence: On-demand generated sentences are saved to DB for all subsequent requests.
- Content requirements:
  * Sentences must be contextually relevant to the specific topic (e.g. "Business", "Environment").
  * Must specify the exact `targetForm` (e.g., "negotiating", "issues", "deadline") and `baseWord` ("negotiate", "issue", "deadline").
  * Must include `grammarContextTip` (e.g., "Infinitive verb needed after 'agreed to'").
  * Must include `explanation` (grammatical context and semantic usage).
  * Must provide `acceptableVariants` (e.g., `["issues", "issue"]`).

### 3.2 Database Schema: `topic_practice_sentences`

A new Flyway migration `V20261005_01__add_topic_practice_sentences.sql` is required:

```sql
CREATE TABLE IF NOT EXISTS topic_practice_sentences (
    id                         UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    vocabulary_id              UUID            NOT NULL,
    topic_id                   UUID,
    base_word                  VARCHAR(255)    NOT NULL,
    target_form                VARCHAR(255)    NOT NULL,
    sentence_with_blank        TEXT            NOT NULL,
    completed_sentence         TEXT            NOT NULL,
    grammar_context_tip        TEXT,
    explanation                TEXT,
    acceptable_variants_json   TEXT,
    part_of_speech             VARCHAR(100),
    cefr_level                 VARCHAR(10),
    is_ai_generated            BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at                 TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                 TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted                 BOOLEAN         NOT NULL DEFAULT FALSE,

    CONSTRAINT fk_tps_vocabulary FOREIGN KEY (vocabulary_id) REFERENCES vocabularies(id) ON DELETE CASCADE,
    CONSTRAINT fk_tps_topic FOREIGN KEY (topic_id) REFERENCES vocabulary_topics(id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_tps_vocab_topic ON topic_practice_sentences(vocabulary_id, topic_id);
CREATE INDEX IF NOT EXISTS idx_tps_topic ON topic_practice_sentences(topic_id);
CREATE INDEX IF NOT EXISTS idx_tps_base_word ON topic_practice_sentences(base_word);
```

### 3.3 JPA Entity: `TopicPracticeSentence.java`
Path: `src/main/java/com/parrotalk/backend/entity/TopicPracticeSentence.java`
```java
@Entity
@Table(name = "topic_practice_sentences", indexes = {
    @Index(name = "idx_tps_vocab_topic", columnList = "vocabulary_id, topic_id"),
    @Index(name = "idx_tps_topic", columnList = "topic_id"),
    @Index(name = "idx_tps_base_word", columnList = "base_word")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE topic_practice_sentences SET is_deleted = true WHERE id = ?")
@SQLRestriction("is_deleted = false")
public class TopicPracticeSentence extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vocabulary_id", nullable = false)
    private Vocabulary vocabulary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "topic_id")
    private Topic topic;

    @Column(name = "base_word", nullable = false)
    private String baseWord;

    @Column(name = "target_form", nullable = false)
    private String targetForm;

    @Column(name = "sentence_with_blank", nullable = false, columnDefinition = "TEXT")
    private String sentenceWithBlank;

    @Column(name = "completed_sentence", nullable = false, columnDefinition = "TEXT")
    private String completedSentence;

    @Column(name = "grammar_context_tip", columnDefinition = "TEXT")
    private String grammarContextTip;

    @Column(name = "explanation", columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "acceptable_variants_json", columnDefinition = "TEXT")
    private String acceptableVariantsJson;

    @Column(name = "part_of_speech", length = 100)
    private String partOfSpeech;

    @Column(name = "cefr_level", length = 10)
    private String cefrLevel;

    @Column(name = "is_ai_generated", nullable = false)
    @Builder.Default
    private Boolean isAiGenerated = true;
}
```

### 3.4 Repository: `TopicPracticeSentenceRepository.java`
Path: `src/main/java/com/parrotalk/backend/repository/TopicPracticeSentenceRepository.java`
```java
@Repository
public interface TopicPracticeSentenceRepository extends JpaRepository<TopicPracticeSentence, UUID> {
    List<TopicPracticeSentence> findByTopicId(UUID topicId);
    Optional<TopicPracticeSentence> findFirstByVocabularyIdAndTopicId(UUID vocabularyId, UUID topicId);
    List<TopicPracticeSentence> findByVocabularyIdInAndTopicId(Collection<UUID> vocabularyIds, UUID topicId);
    
    @Query(value = "SELECT * FROM topic_practice_sentences WHERE topic_id = :topicId AND is_deleted = false ORDER BY RANDOM() LIMIT :limit", nativeQuery = true)
    List<TopicPracticeSentence> findRandomByTopicId(@Param("topicId") UUID topicId, @Param("limit") int limit);
}
```

### 3.5 Hybrid AI Service Flow & Implementation Logic

```
   [Client: GET /api/vocabulary/practice/fill-blank?topic=Business&count=10]
                                 │
                                 ▼
   [Resolve Topic & Select Candidate Vocabularies in Topic (count = 10)]
                                 │
                                 ▼
   [Query DB: TopicPracticeSentenceRepository.findByVocabularyIdInAndTopicId]
                                 │
                  ┌──────────────┴──────────────┐
                  ▼                             ▼
           [Cached/Found in DB]          [Missing from DB]
                  │                             │
                  │                             ▼
                  │                 [Call AI via AiCoreClient]
                  │                 Prompt: Topic context + Word + POS
                  │                 Output: Sentence with '______', TargetForm,
                  │                         GrammarTip, Explanation
                  │                             │
                  │                             ▼
                  │                 [Persist to topic_practice_sentences]
                  │                             │
                  └──────────────┬──────────────┘
                                 │
                                 ▼
                  [Assemble List<FillBlankQuestionDto>]
                                 │
                                 ▼
                    [Return 200 OK to Client]
```

#### Detailed Prompt Template for `AiCoreClient`:
```text
SYSTEM PROMPT:
You are an expert English linguist and IELTS examiner creating fill-in-the-blank practice sentences.
For the given vocabulary word and topic, construct a natural, context-rich English sentence related to the topic.
Requirements:
1. The sentence must clearly demonstrate the target word in context.
2. The target word in the sentence may be the base form or a grammatically inflected form (e.g. past tense, plural noun, gerund).
3. The blank in sentenceWithBlank must be formatted as exactly "______" (6 underscores).
4. Provide the exact targetForm needed in the blank, baseWord, and acceptableVariants (array of strings).
5. completedSentence is the full sentence with targetForm filled in.
6. grammarContextTip: A short 1-sentence tip on grammar structure (e.g. "Requires plural noun after 'several financial'", "Infinitive verb needed after 'agreed to'").
7. explanation: A 1-2 sentence explanation clarifying the grammatical reason and topic meaning.
8. Output ONLY a valid JSON object matching the schema, with no markdown code fences or comments.

JSON Schema:
{
  "baseWord": "...",
  "targetForm": "...",
  "acceptableVariants": ["...", "..."],
  "sentenceWithBlank": "...",
  "completedSentence": "...",
  "grammarContextTip": "...",
  "explanation": "...",
  "partOfSpeech": "..."
}
```

#### Fallback Safety Net:
If `AiCoreClient` throws an exception (e.g. rate limit, network timeout), the service falls back to generating a sentence from `VocabularySense.exampleEn`:
- Replace word in `exampleEn` with `"______"`.
- Provide default grammar context tip `"Choose the word and correct form that best fits this sentence context."`.
- Explanation `"Understanding '${word}' in the context of ${topic}."`.
- Return to client immediately so the user experience is resilient.

#### Batch Pre-generation:
An admin or CLI capability `pregenerateTopicSentences(UUID topicId, int batchSize)`:
- Scans `vocabulary_senses` where `topic_id = :topicId`.
- Identifies vocabularies without a row in `topic_practice_sentences`.
- Batches them into AI requests (e.g. 5-10 words per call) to populate the database ahead of time.

---

## 4. Specification of the 4 Practice API Endpoints

### 4.1 Mode 1: Flashcards / Learn Words
- **Endpoint**: `GET /api/vocabulary/practice/learn-words`
- **Query Params**: `topic` (String, required), `cefrLevel` (String, optional), `count` (int, default 10)
- **Response Type**: `List<LearnWordDto>`
- **Fields in `LearnWordDto`**:
  * `id`: UUID (Vocabulary ID)
  * `word`: String (e.g. "issue")
  * `partOfSpeech`: String (e.g. "noun")
  * `cefrLevel`: String (e.g. "B1")
  * `topic`: String (e.g. "Business")
  * `phoneticUs`: String (e.g. "/ˈɪʃ.uː/")
  * `phoneticUk`: String (e.g. "/ˈɪʃ.uː/")
  * `audioUsUrl`: String
  * `audioUkUrl`: String
  * `primaryEnglishDefinition`: String
  * `primaryVietnameseMeaning`: String
  * `conversationExample`: `ExamplePairDto` (`english`: String, `vietnamese`: String)
  * `collocations`: `List<String>`
  * `otherMeanings`: `List<OtherSenseDto>` (`partOfSpeech`, `cefrLevel`, `englishDefinition`, `vietnameseMeaning`, `exampleSentence`, `exampleTranslation`)
  * `synonyms`: `List<String>`
  * `antonyms`: `List<String>`
  * `additionalExamples`: `List<ExamplePairDto>`
  * `phrasalVerbs`: `List<String>`
  * `idioms`: `List<IdiomDto>` (`idiom`: String, `meaning`: String)

> **Design Alignment with R2**:
> Having both `word`, `primaryEnglishDefinition`, and `primaryVietnameseMeaning` in the root DTO enables the frontend Flashcards component to dynamically flip the card between **English-front (En → Vi)** and **Vietnamese-front (Vi → En)** for reverse translation practice.

### 4.2 Mode 2: Multiple Choice
- **Endpoint**: `GET /api/vocabulary/practice/multiple-choice`
- **Query Params**: `topic` (String, required), `cefrLevel` (String, optional), `count` (int, default 10)
- **Response Type**: `List<MultipleChoiceQuestionDto>`
- **Fields in `MultipleChoiceQuestionDto`**:
  * `id`: UUID
  * `word`: String (target word, e.g. "issue")
  * `topic`: String
  * `question`: String (e.g. "Nghĩa nào sau đây phù hợp nhất với từ 'issue'?" or "What is the meaning of 'issue' in this context?")
  * `sentence`: String (example context sentence)
  * `options`: `List<MultipleChoiceOptionDto>`:
    - `key`: String ("A", "B", "C", "D")
    - `text`: String
    - `isCorrect`: boolean
  * `correctAnswer`: String
  * `correctIndex`: Integer (0 to 3)
  * `explanation`: String
  * `audioUrl`: String

> **Distractor Generation Algorithm**:
> Distractors are selected from other vocabulary words in the same topic or CEFR level, ensuring topic-relevance and avoiding trivial or confusing distractors. The 4 options are shuffled so the correct answer is randomized across positions A, B, C, D.

### 4.3 Mode 3: Type the Word
- **Endpoint**: `GET /api/vocabulary/practice/type-word`
- **Query Params**: `topic` (String, required), `cefrLevel` (String, optional), `count` (int, default 10)
- **Response Type**: `List<TypeWordQuestionDto>`
- **Fields in `TypeWordQuestionDto`**:
  * `id`: UUID
  * `targetWord`: String (e.g. "negotiate")
  * `topic`: String
  * `partOfSpeech`: String (e.g. "verb")
  * `definition`: String (English definition + Vietnamese meaning)
  * `synonymOrClue`: String (e.g. "bargain, confer")
  * `charCount`: Integer (length of target word)
  * `firstLetter`: String (first character)
  * `exampleSentence`: String (context sentence where word is used)
  * `prompt`: String ("Type the word that matches the definition")
  * `audioUrl`: String

### 4.4 Mode 4: Fill in the Blank (Hybrid AI)
- **Endpoint**: `GET /api/vocabulary/practice/fill-blank`
- **Query Params**: `topic` (String, required), `cefrLevel` (String, optional), `count` (int, default 10)
- **Response Type**: `List<FillBlankQuestionDto>`
- **Fields in `FillBlankQuestionDto`**:
  * `id`: UUID
  * `baseWord`: String (e.g. "issue")
  * `targetForm`: String (e.g. "issues")
  * `acceptableVariants`: `List<String>` (e.g. `["issues", "issue"]`)
  * `topic`: String
  * `partOfSpeech`: String (e.g. "noun (plural)")
  * `sentenceWithBlank`: String (e.g. "The company has several financial ______ this year.")
  * `completedSentence`: String (e.g. "The company has several financial issues this year.")
  * `grammarContextTip`: String (e.g. "Requires plural noun after 'several financial'")
  * `explanation`: String (e.g. "Here, 'issues' refers to problems. Following 'several', the plural noun is required.")
  * `audioUrl`: String (optional)

### 4.5 Backward-Compatible Unified Endpoint
- **Endpoint**: `GET /api/vocabulary/practice/questions`
- **Query Params**:
  * `topic`: String (optional)
  * `mode`: String (optional: `flashcard`, `learn-words`, `multiple-choice`, `type-word`, `fill-blank`, `cloze`, `listen-type`)
  * `cefrLevel`: String (optional)
  * `count`: int (default 10)
- **Behavior**:
  * If `mode` is specified: delegates directly to the corresponding mode generator and returns the enriched DTOs.
  * If `mode` is omitted: generates a mixed set, but uses the enriched DTO fields (preserving legacy compatibility without breaking older callers).

---

## 5. Security & Configuration Recommendations

### 5.1 Public Endpoints Configuration
In `application.yml` (`application.security.public-endpoints`):
Currently:
```yaml
public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics/**, /api/vocabulary, /api/library/**, /api/admin/vocabulary-sys/**
```
**Required change**:
Add `/api/vocabulary/practice/**` to `public-endpoints`:
```yaml
public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics/**, /api/vocabulary, /api/vocabulary/practice/**, /api/library/**, /api/admin/vocabulary-sys/**
```
This guarantees unauthenticated learners browsing topics can access practice questions without triggering `401 Unauthorized`.

---

## 6. Implementation File Plan for Downstream Agents

| Action | File Path | Scope |
|---|---|---|
| Create | `src/main/resources/db/migration/V20261005_01__add_topic_practice_sentences.sql` | Flyway schema for `topic_practice_sentences` table and indexes. |
| Create | `src/main/java/com/parrotalk/backend/entity/TopicPracticeSentence.java` | JPA entity mapped to `topic_practice_sentences`. |
| Create | `src/main/java/com/parrotalk/backend/repository/TopicPracticeSentenceRepository.java` | Spring Data repository for sentence retrieval. |
| Create | `src/main/java/com/parrotalk/backend/dto/practice/topic/LearnWordDto.java` | Rich Flashcards / Learn Words DTO. |
| Create | `src/main/java/com/parrotalk/backend/dto/practice/topic/MultipleChoiceQuestionDto.java` | Multiple Choice practice DTO. |
| Create | `src/main/java/com/parrotalk/backend/dto/practice/topic/TypeWordQuestionDto.java` | Type the Word practice DTO. |
| Create | `src/main/java/com/parrotalk/backend/dto/practice/topic/FillBlankQuestionDto.java` | Fill in the Blank Hybrid AI DTO. |
| Update | `src/main/java/com/parrotalk/backend/dto/VocabularyPracticeQuestionDto.java` | Add fields for backward-compatible mapping. |
| Create | `src/main/java/com/parrotalk/backend/service/TopicPracticeSentenceAiService.java` | AI service for generating contextual topic practice sentences with grammar tips. |
| Enhance| `src/main/java/com/parrotalk/backend/service/VocabularyPracticeService.java` | Implement Hybrid AI caching + fallback, and mode-specific generators. |
| Enhance| `src/main/java/com/parrotalk/backend/controller/VocabularyPracticeController.java` | Expose mode-specific endpoints and support `mode` query param on `/questions`. |
| Update | `src/main/resources/application.yml` | Ensure `/api/vocabulary/practice/**` is in `public-endpoints`. |
| Create | `src/test/java/com/parrotalk/backend/service/VocabularyPracticeServiceTest.java` | Unit tests for DB hit, AI miss, fallback, and distractor generation. |
