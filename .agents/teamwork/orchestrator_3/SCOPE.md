# Scope: Vocabulary Topic Details Practice Suite & Hybrid AI

## Architecture
- **Backend (`parro-talk-backend`)**:
  - Spring Boot 4.0.5, Java 17, Spring Data JPA, Hibernate, Spring Security (Stateless JWT), Flyway migrations.
  - Database: PostgreSQL (production) / H2 in PostgreSQL mode (test).
  - AI Service: Spring AI `ChatClient` (`AiCoreClient`) with Groq `qwen/qwen3.8-27b` fallback.
  - Hybrid AI Architecture:
    1. Check `topic_practice_sentences` table for topic + vocabulary word.
    2. If present (DB hit) -> return immediately.
    3. If absent (DB miss) -> invoke `AiCoreClient` on-demand with strict JSON prompt, validate response, persist to `topic_practice_sentences`, and return.
    4. Fallback: if AI service is offline, extract and format sentence from `VocabularySense.exampleEn`.
- **Frontend (`parro-talk-frontend`)**:
  - Next.js 16.2.3, React 19.2.4, TypeScript 5, Tailwind CSS v4.
  - Stitch Design System: "Emerald Precision" (`Plus Jakarta Sans`, `#005721`/`#257037`, `#60B515`).
  - Interactive Flashcards: 3D hardware-accelerated card flip (`perspective: 1200px`, `rotateY(180deg)`), English ↔ Vietnamese direction switcher, global keyboard controls (`Space`/`Enter`, arrows, `1–4`).
  - Core Practice Modes: Multiple Choice (keyboard `1–4`/`A–D`, ARIA `radiogroup`), Type the Word (persistent autofocus `inputRef`, 3-stage hint disclosure, text normalization).
  - Fill in the Blank: Live-mirroring blank token, expandable grammar clue accordion, bilingual explanation disclosure.
  - State & Progress: Route parameters (`/vocabulary/practice?topic=...&mode=...`) and localStorage progress persistence.

---

## Feature Inventory
| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| 1 | Database Migration for Practice Sentences | Flyway migration `V20261005_01__add_topic_practice_sentences.sql` | M1 | Backend Survey |
| 2 | Topic Practice Sentence Entity & Repository | `TopicPracticeSentence.java` and `TopicPracticeSentenceRepository.java` | M1 | Backend Survey |
| 3 | Hybrid AI Sentence Generation Service | `TopicPracticeSentenceAiService.java` with DB fetch -> on-demand fallback -> DB persist | M1 | ORIGINAL_REQUEST R1 |
| 4 | Vocabulary Practice Service & Mode Endpoints | Update `VocabularyPracticeService` and `VocabularyPracticeController` for Flashcards, Multiple Choice, Type Word, and Fill Blank | M1 | ORIGINAL_REQUEST R1/R3 |
| 5 | Security Whitelisting for Practice APIs | Add `/api/vocabulary/practice/**` to `application.security.public-endpoints` | M1 | Backend Survey |
| 6 | Stitch 3D Flashcards Component & Tokens | 3D CSS utilities in `globals.css`, refactor `LearnWordsCard.tsx` with flip animation, Stitch styling, and a11y | M2 | ORIGINAL_REQUEST R2 |
| 7 | English ↔ Vietnamese Flip Toggle & Controls | Bidirectional translation switch, audio player with animated equalizer, keyboard navigation (`Space`, arrows, `1–4`) | M2 | ORIGINAL_REQUEST R2 |
| 8 | Multiple Choice Practice Mode UI & Logic | Refactor `MultipleChoiceCard.tsx` and session: option randomization, keyboard shortcuts, ARIA radiogroup, crash-free execution | M3 | ORIGINAL_REQUEST R3 |
| 9 | Type the Word Practice Mode UI & Logic | Refactor `TypeWordCard.tsx` and session: persistent autofocus `inputRef`, 3-stage progressive hints, input normalization | M3 | ORIGINAL_REQUEST R3 |
| 10 | Fix React 19 Cascading Render Lint Errors | Eliminate `react-hooks/set-state-in-effect` and type errors in practice components | M3 | Test Survey |
| 11 | Fill in the Blank Practice Mode UI & Flow | Refactor `FillBlankCard.tsx` and session: live-mirroring blank, grammar hint disclosure, bilingual explanation, backend API integration | M4 | ORIGINAL_REQUEST R1 |
| 12 | Backend Unit & Integration Tests (TDD) | TDD test suite in `VocabularyPracticeServiceTest.java` verifying hybrid AI flow | M5 | Test Survey |
| 13 | Practice Suite Verification & a11y Audit | Verify crash-free sessions for all modes, 44px tap targets, keyboard navigation, and code quality | M5 | ORIGINAL_REQUEST Verification |
| 14 | Forensic Integrity Audit | `teamwork_preview_auditor` verification for authentic implementation without hardcoding or facades | M5 | ORIGINAL_REQUEST Verification |

---

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| M1 | Backend Hybrid AI & Practice APIs | DB migration, entity, repo, hybrid AI service, practice endpoints, security config, unit tests | none | DONE |
| M2 | Stitch Design & Interactive Flashcards | 3D CSS in `globals.css`, `LearnWordsCard.tsx`, `LearnWordsSession.tsx` with EN ↔ VI toggle, keyboard nav | M1 | DONE |
| M3 | Core Practice Modes (Multiple Choice & Type Word) | `MultipleChoiceCard.tsx`, `TypeWordCard.tsx`, session flows, persistent focus, hint system, React 19 lint fixes | M1 | DONE |
| M4 | Fill in the Blank Hybrid Practice Mode | `FillBlankCard.tsx`, `FillBlankSession.tsx`, live blank token, grammar hint accordion, explanation display | M1, M2 | DONE |
| M5 | E2E Verification, Code Review & Forensic Audit | Backend tests, frontend validation, a11y audit, code review with `code-review-skill`, Forensic Audit | M1, M2, M3, M4 | PLANNED |

---

## Interface Contracts

### 1. Fill in the Blank API (`GET /api/vocabulary/practice/fill-blank`)
- **Query params**: `topic` (String, required), `limit` (Integer, default 10)
- **Response**: `ApiResponse<List<FillBlankQuestionDto>>`
- **`FillBlankQuestionDto`**:
  ```json
  {
    "id": "uuid",
    "word": "mitigate",
    "targetForm": "mitigate",
    "sentenceWithBlank": "Governments must implement policies to ______ the impact of climate change.",
    "completedSentence": "Governments must implement policies to mitigate the impact of climate change.",
    "sentenceVn": "Chính phủ phải thực hiện các chính sách để giảm thiểu tác động của biến đổi khí hậu.",
    "grammarContextTip": "Follows infinitive marker 'to' -> requires base form verb",
    "explanation": "'mitigate' is a transitive verb meaning to make something less severe.",
    "source": "DATABASE" | "AI_GENERATED"
  }
  ```

### 2. Learn Words / Flashcards API (`GET /api/vocabulary/practice/learn-words`)
- **Query params**: `topic` (String, required), `limit` (Integer, default 10)
- **Response**: `ApiResponse<List<LearnWordDto>>`
- **`LearnWordDto`**:
  ```json
  {
    "id": "uuid",
    "word": "mitigate",
    "phonetic": "/ˈmɪt.ɪ.ɡeɪt/",
    "audioUrlUs": "https://...",
    "audioUrlUk": "https://...",
    "partOfSpeech": "verb",
    "cefrLevel": "C1",
    "definitionEn": "to make something less severe or harmful",
    "definitionVn": "làm giảm bớt, làm dịu bớt",
    "exampleEn": "Drainage schemes have helped to mitigate this problem.",
    "exampleVn": "Các kế hoạch thoát nước đã giúp giảm bớt vấn đề này.",
    "synonyms": ["alleviate", "lessen", "reduce"],
    "antonyms": ["aggravate", "worsen"],
    "collocations": ["mitigate the effects", "mitigate risk"]
  }
  ```

### 3. Multiple Choice API (`GET /api/vocabulary/practice/multiple-choice`)
- **Query params**: `topic` (String, required), `limit` (Integer, default 10)
- **Response**: `ApiResponse<List<MultipleChoiceQuestionDto>>`
- **`MultipleChoiceQuestionDto`**:
  ```json
  {
    "id": "uuid",
    "question": "What is the meaning of 'mitigate'?",
    "targetWord": "mitigate",
    "options": ["to make something less severe", "to worsen a condition", "to ignore completely", "to build rapidly"],
    "correctAnswer": "to make something less severe",
    "correctIndex": 0,
    "phonetic": "/ˈmɪt.ɪ.ɡeɪt/",
    "partOfSpeech": "verb"
  }
  ```

### 4. Type the Word API (`GET /api/vocabulary/practice/type-word`)
- **Query params**: `topic` (String, required), `limit` (Integer, default 10)
- **Response**: `ApiResponse<List<TypeWordQuestionDto>>`
- **`TypeWordQuestionDto`**:
  ```json
  {
    "id": "uuid",
    "targetWord": "mitigate",
    "promptDefinition": "to make something less severe or harmful (làm giảm bớt)",
    "firstLetter": "m",
    "characterCount": 8,
    "partOfSpeech": "verb",
    "phonetic": "/ˈmɪt.ɪ.ɡeɪt/",
    "audioUrl": "https://...",
    "exampleWithMask": "Drainage schemes have helped to ________ this problem."
  }
  ```

---

## Code Layout & Write Ownership

### Backend (`parro-talk-backend`)
- Flyway Migration: `src/main/resources/db/migration/V20261005_01__add_topic_practice_sentences.sql`
- Entity: `src/main/java/com/parrotalk/backend/entity/TopicPracticeSentence.java`
- Repository: `src/main/java/com/parrotalk/backend/repository/TopicPracticeSentenceRepository.java`
- AI Service: `src/main/java/com/parrotalk/backend/service/TopicPracticeSentenceAiService.java`
- Practice Service & DTOs: `src/main/java/com/parrotalk/backend/service/VocabularyPracticeService.java`, `src/main/java/com/parrotalk/backend/dto/practice/`
- Controller: `src/main/java/com/parrotalk/backend/controller/VocabularyPracticeController.java`
- Config: `src/main/resources/application.yml` (security public endpoints)
- Tests: `src/test/java/com/parrotalk/backend/service/VocabularyPracticeServiceTest.java`

### Frontend (`parro-talk-frontend`)
- Global Styles: `app/globals.css` (3D perspective and equalizer animation tokens)
- Flashcards: `features/vocabulary/components/practice/LearnWordsCard.tsx`, `LearnWordsSession.tsx`
- Multiple Choice: `features/vocabulary/components/practice/MultipleChoiceCard.tsx`, `MultipleChoiceSession.tsx`
- Type the Word: `features/vocabulary/components/practice/TypeWordCard.tsx`, `TypeWordSession.tsx`
- Fill in the Blank: `features/vocabulary/components/practice/FillBlankCard.tsx`, `FillBlankSession.tsx`
- Services & API: `features/vocabulary/services/vocabularyPracticeService.ts`
