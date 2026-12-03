# Testing & Quality Infrastructure Analysis Report
**Topic Details Practice Suite: Learn Words, Multiple Choice, Type the Word, and Hybrid AI Fill in the Blank**

**Author:** Explorer Survey Test Agent (`explorer_survey_test_1`)  
**Date:** October 5, 2026  
**Target Projects:** `parro-talk-backend`, `parro-talk-frontend`, `parro-talk-e2e`  
**Reference Prompt:** `ORIGINAL_REQUEST.md` (Follow-up — 2026-10-05T12:43:49Z)  
**Applicable Skills:** `a11y-debugging`, `code-review-skill`, `frontend-design`

---

## 1. Executive Summary & Quality Baseline Overview

This report provides a comprehensive survey and specification of the testing, quality, and verification infrastructure required to support the implementation and validation of four core vocabulary practice features:
1. **Learn Words (Flashcards)**: Interactive Stitch-designed component with reversible translation (English ↔ Vietnamese), audio pronunciation, SM-2 familiarization ratings, and full keyboard accessibility.
2. **Multiple Choice Quiz**: Contextual IELTS multiple-choice quiz with instantaneous feedback, distractors, explanation reveal, and smooth session completion.
3. **Type the Word (Active Recall)**: Clue-driven spelling practice with first-letter cues, character counts, case-insensitive whitespace-trimmed validation, and completion tracking.
4. **Fill in the Blank (Hybrid AI Flow)**: Context-rich sentences with grammatical explanations served instantly from the database when available, or dynamically generated via AI on-demand, persisted to the database, and served without session interruption.

### Current Quality Baseline
| Domain | Current State | Findings / Gaps | Action Required |
|---|---|---|---|
| **Backend Testing (`parro-talk-backend`)** | Spring Boot Test + JUnit 5 + Mockito + H2 | Unit tests for `VocabularyService` (1.8s) and `@SpringBootTest` for `VocabularyRepository` (23.8s) pass cleanly. No existing test suite for `VocabularyPracticeService` or `VocabularyTopicService`. | Add dedicated unit and MockMvc integration tests for hybrid AI sentence flow and practice question generation. |
| **Frontend Testing (`parro-talk-frontend`)** | Next.js 16.2.3 + React 19.2.4 + Tailwind CSS v4 | **Zero test dependencies** in `package.json` (no Vitest, Jest, or RTL). ESLint scan revealed 30 errors (notably React 19 `react-hooks/set-state-in-effect` and `@typescript-eslint/no-explicit-any`). | Setup Vitest + `@testing-library/react` + `jsdom`. Fix cascading render lint errors. Implement unit tests for cards and sessions. |
| **E2E Testing (`parro-talk-e2e`)** | Playwright 1.63.0 + TypeScript | Configured for `http://localhost:3000` with Chromium. Currently only covers auth flows (`auth.spec.ts`). | Add practice flow E2E specs and automated axe-core accessibility checks. |
| **Design System & Stitch** | `DESIGN.md` (Sage & Mint aesthetic) + Stitch MCP Project `6746061009457785076` | Design tokens (colors, typography `Plus Jakarta Sans`, touch targets >= 44px) established. Component `LearnWordsCard.tsx` currently displays static EN/VN rather than interactive flip. | Wire interactive 3D flip card with English ↔ Vietnamese direction toggle matching Stitch tokens. |

---

## 2. Backend Testing & Quality Infrastructure (`parro-talk-backend`)

### 2.1 Build Tool & Maven Environment
- **Build Tool:** Maven Wrapper (`mvnw.cmd` on Windows, `./mvnw` on Unix).
- **Java Target:** Java 17 (`<java.version>17</java.version>`).
- **Spring Boot Version:** Spring Boot 4.0.5 (`spring-boot-starter-parent:4.0.5`).
- **Spring AI:** `org.springframework.ai:spring-ai-bom:2.0.0-M6`, `spring-ai-openai`, `spring-ai-client-chat`.
- **Compiler Plugins:** `maven-compiler-plugin:3.8.1` configured with Lombok and MapStruct annotation processors (`lombok-mapstruct-binding:0.2.0`, `mapstruct:1.5.5.Final`).

### 2.2 Test Dependencies & Frameworks
Directly verified in `parro-talk-backend/pom.xml`:
- `org.springframework.boot:spring-boot-starter-test` (scope: `test`):
  - **JUnit Jupiter 5** (API & Engine)
  - **Mockito** (core and JUnit 5 extension `@ExtendWith(MockitoExtension.class)`)
  - **AssertJ** (`org.assertj.core.api.Assertions.assertThat`)
  - **JSONassert** & **JsonPath**
  - **Spring Test** & **MockMvc**
- `org.springframework.security:spring-security-test` (scope: `test`):
  - Provides `SecurityMockMvcConfigurers.springSecurity()` and `@WithMockUser`
- `org.springframework.boot:spring-boot-test-autoconfigure` (scope: `test`):
  - `@WebMvcTest`, `@DataJpaTest`
- `com.h2database:h2` (scope: `test`):
  - In-memory relational database for testing without PostgreSQL daemon dependency.
- Note on Spring Framework Mocking: Uses `@MockitoBean` (Spring 6.2+ / Spring Boot 3.4+ standard replacing deprecated `@MockBean`).

### 2.3 Test Configuration & Profiles (`application-test.yml`)
Located at `parro-talk-backend/src/test/resources/application-test.yml`:
- **Datasource:** `jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE;MODE=PostgreSQL` (runs H2 in PostgreSQL compatibility mode).
- **Hibernate DDL:** `hibernate.ddl-auto: create-drop`, `hibernate.default_batch_fetch_size: 50`.
- **Flyway:** Disabled in test profile (`spring.flyway.enabled: false`).
- **Autoconfigure Exclusions:** `org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration` excluded to prevent RabbitMQ connection failures during offline test runs.
- **Cache & Redis:** `spring.data.redis.repositories.enabled: false`, `cache.type: none`.

### 2.4 Existing Test Suites & Gaps
Verified existing suites in `src/test/java/com/parrotalk/backend`:
- `service/VocabularyServiceTest.java`: Pure unit test with Mockito (`@ExtendWith(MockitoExtension.class)`). Tests `getVocabularyByWord` found and not-found branches. **Execution time: ~1.8 seconds.**
- `repository/VocabularyRepositoryTest.java`: `@SpringBootTest` with `@ActiveProfiles("test")`, `@Transactional`. Tests JPA repository queries. **Execution time: ~23.8 seconds.**
- `service/AiCoreClientTest.java`: Unit tests verifying `AiCoreClient.callAndValidate` success, ChatClient exception handling, and validator failure handling using deep stubs.
- **Identified Gap 1:** No test exists for `VocabularyPracticeService.java` (`src/main/java/com/parrotalk/backend/service/VocabularyPracticeService.java`).
- **Identified Gap 2:** No test exists for `VocabularyPracticeController.java` (`/api/vocabulary/practice/questions` and `/api/vocabulary/practice/submit`).
- **Identified Gap 3:** No test exists for `VocabularyTopicService.java` (`getTopicSummary` and `getTopicWords`).
- **Identified Gap 4:** No test exists verifying the hybrid AI data flow (DB lookup -> AI generation -> DB save -> serve).

### 2.5 Backend Test Execution Commands
```powershell
# 1. Run quick unit test (VocabularyServiceTest)
.\mvnw.cmd test -Dtest=VocabularyServiceTest

# 2. Run Spring Boot integration test with H2 (VocabularyRepositoryTest)
.\mvnw.cmd test -Dtest=VocabularyRepositoryTest

# 3. Run all unit and service tests excluding full integration suites
.\mvnw.cmd test -Dtest=*ServiceTest

# 4. Run the full test suite
.\mvnw.cmd test
```

---

## 3. Frontend Testing & Quality Infrastructure (`parro-talk-frontend`)

### 3.1 Current State & Dependency Gap
- **Framework:** Next.js 16.2.3 (App Router), React 19.2.4, React DOM 19.2.4.
- **Styling:** Tailwind CSS v4 (`@tailwindcss/postcss: ^4`, `tailwindcss: ^4`).
- **Icons & Utilities:** `lucide-react: ^1.8.0`, `axios: ^1.15.0`, `use-debounce: ^10.1.1`, `canvas-confetti: ^1.9.4`.
- **Critical Gap:** `package.json` contains NO testing libraries (`devDependencies` only has `@types/node`, `@types/react`, `@types/react-dom`, `eslint`, `eslint-config-next`, `tailwindcss`, `typescript`). No `npm test` script exists.

### 3.2 Linting & Static Quality Analysis (ESLint in React 19)
Running `npm run lint` in `parro-talk-frontend` identified **91 problems (30 errors, 61 warnings)**.
Key anti-patterns discovered that directly impact practice stability and performance:
1. **React 19 Cascading Render Violation (`react-hooks/set-state-in-effect`):**
   - In `ListenTypeCard.tsx` (lines 75, 87) and `useTopicModeProgress.ts` (line 79), `setState` is called synchronously inside `useEffect`. React 19 strictly flags this as an error because it causes cascading renders and performance degradation.
   - *Fix:* Derive state during render or use event handlers / state updater callbacks instead of synchronous effect triggers.
2. **Unused Imports & Dead Code (`@typescript-eslint/no-unused-vars`):**
   - `ArrowLeft` in `MultipleChoiceSession.tsx` (line 5).
   - `Sparkles` in `TypeWordCard.tsx` (line 4).
   - `category` in `TopicDetailBadge.tsx` (line 4).
3. **Type Safety (`@typescript-eslint/no-explicit-any`):**
   - Found across `api.ts` (lines 24, 42, 47) and `sampleData.ts`.
   - *Fix:* Replace `any` with strict TypeScript interfaces (`PageResponse<TopicWordDto>`, `VocabularyTopicSummaryDto`).

### 3.3 Recommended Unit / Component Testing Stack
To test React 19 components without Next.js bundling overhead, the optimal, modern stack is:
- **Test Runner:** `vitest` (fast native TypeScript/ESM execution, compatible with Vite/React 19).
- **Environment:** `jsdom` (simulates browser DOM, window, document).
- **Testing Libraries:** `@testing-library/react` (v16+ for React 19), `@testing-library/jest-dom`, `@testing-library/user-event`.
- **Setup File (`vitest.setup.ts`):** Mocks for `window.Audio`, `window.speechSynthesis`, and `IntersectionObserver`.

#### Setup Configuration Blueprint
**`package.json` additions:**
```json
"scripts": {
  "test": "vitest run",
  "test:watch": "vitest",
  "test:coverage": "vitest run --coverage"
},
"devDependencies": {
  "vitest": "^2.1.0",
  "@vitejs/plugin-react": "^4.3.0",
  "@testing-library/react": "^16.0.0",
  "@testing-library/jest-dom": "^6.5.0",
  "@testing-library/user-event": "^14.5.0",
  "jsdom": "^25.0.0"
}
```

**`vitest.config.ts` blueprint:**
```ts
import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';
import path from 'path';

export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./vitest.setup.ts'],
    alias: {
      '@': path.resolve(__dirname, './'),
    },
  },
});
```

### 3.4 E2E & Visual Testing Infrastructure (`parro-talk-e2e`)
- Located in `d:\Projects\english-dictation\parro-talk-e2e`.
- Uses Playwright `^1.63.0` with TypeScript.
- Current tests: `tests/auth.spec.ts`.
- Command to run E2E:
  ```powershell
  cd d:\Projects\english-dictation\parro-talk-e2e
  npx playwright test
  ```

---

## 4. Acceptance Criteria Test Specifications & Verification Matrices

### 4.1 AC1: AI Data Flow (Hybrid Sentence Fetch / Generation / Persistence)

#### Architecture & Flow
```
User Requests Practice Sentence for Word & Topic
                        │
                        ▼
       ┌───────────────────────────────────┐
       │ Check Database (Sentence Table)   │
       └───────────────────────────────────┘
                        │
         ┌──────────────┴──────────────┐
         ▼                             ▼
    [Found in DB]               [Absent in DB]
         │                             │
         │ (Cache hit)                 ▼
         │              ┌─────────────────────────────┐
         │              │ Invoke AiCoreClient         │
         │              │ (Generate sentence + blank  │
         │              │  + grammar explanation)     │
         │              └─────────────────────────────┘
         │                             │
         │                             ▼
         │              ┌─────────────────────────────┐
         │              │ Save to DB (Persistence)    │
         │              └─────────────────────────────┘
         │                             │
         ▼                             ▼
  Serve Sentence to User        Serve Generated Sentence
```

#### Detailed Test Scenarios for AC1
| Test Case ID | Test Title | Setup / Inputs | Expected Invocations | Expected Assertions |
|---|---|---|---|---|
| **AC1-TC-01** | **DB Hit (Pre-generated Sentence Served Instantly)** | Topic: "Business", Word: "negotiate". DB contains existing sentence record. | `repository.findByWordAndTopic(...)` returns populated record. **`aiCoreClient.callAndValidate(...)` NEVER called.** | Response status 200. Sentence body matches DB record. Latency < 50ms. Log: `"Serving pre-generated sentence from DB for word: negotiate"`. |
| **AC1-TC-02** | **DB Miss & On-Demand Fallback (AI Generation + Persistence + Serve)** | Topic: "Business", Word: "synergy". DB returns empty Optional. | `repository.findByWordAndTopic(...)` returns `Optional.empty()`. `aiCoreClient.callAndValidate(...)` called once with prompt containing topic and word. `repository.save(...)` called with generated sentence. | Response status 200. Returned DTO contains AI-generated sentence, blanked target word, grammar context tip, and explanation. Record is saved in DB. Log: `"No pre-generated sentence found. Generating on-demand via AI for word: synergy"`. |
| **AC1-TC-03** | **AI Failure Resilience (Graceful Degradation)** | DB returns empty. `aiCoreClient.callAndValidate(...)` throws `RestClientException` or rate-limit error. | AI client retries 3 times (per `@Retryable`), then throws. | Fallback sentence template is served using word dictionary example (`exampleEn`). Session does NOT crash with 500 error. Log: `"AI generation failed for synergy. Falling back to dictionary example."`. |
| **AC1-TC-04** | **Sentence Grammatical Quality Validation** | AI returns generated sentence. Target word must fit grammatically with explanation. | Validator function in `callAndValidate` executes. | Sentence contains blank (`______`), target word matches blank, explanation explains part of speech and context. |

#### Backend Unit Test Specification (`VocabularyPracticeServiceTest.java`)
```java
@ExtendWith(MockitoExtension.class)
class VocabularyPracticeServiceTest {

    @Mock
    private VocabularyRepository vocabularyRepository;
    @Mock
    private PracticeSentenceRepository sentenceRepository;
    @Mock
    private AiCoreClient aiCoreClient;

    @InjectMocks
    private VocabularyPracticeService practiceService;

    @Test
    @DisplayName("AC1-TC-01: When sentence exists in DB, serve immediately without calling AI")
    void testGetFillInTheBlank_FromDb_Success() {
        // Arrange
        String word = "negotiate";
        String topic = "Business";
        PracticeSentence existing = PracticeSentence.builder()
                .word(word)
                .topic(topic)
                .sentenceWithBlank("The company agreed to ______ the contract.")
                .explanation("Infinitive verb following 'agreed to'.")
                .build();
        when(sentenceRepository.findFirstByWordAndTopic(word, topic))
                .thenReturn(Optional.of(existing));

        // Act
        PracticeQuestionDto result = practiceService.getFillBlankQuestion(word, topic);

        // Assert
        assertNotNull(result);
        assertEquals("The company agreed to ______ the contract.", result.getSentenceWithBlank());
        verify(sentenceRepository, times(1)).findFirstByWordAndTopic(word, topic);
        verifyNoInteractions(aiCoreClient); // Critical AC1 verification: AI must NOT be called
    }

    @Test
    @DisplayName("AC1-TC-02: When sentence missing in DB, generate via AI, persist to DB, and serve")
    void testGetFillInTheBlank_OnDemandFallback_Success() {
        // Arrange
        String word = "synergy";
        String topic = "Business";
        when(sentenceRepository.findFirstByWordAndTopic(word, topic))
                .thenReturn(Optional.empty());

        GeneratedSentenceDto aiDto = new GeneratedSentenceDto(
                "The merger will create significant ______ between both teams.",
                "synergy",
                "Noun required as object of 'create significant'."
        );
        when(aiCoreClient.callAndValidate(anyString(), anyString(), eq(GeneratedSentenceDto.class), any()))
                .thenReturn(aiDto);
        when(sentenceRepository.save(any(PracticeSentence.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // Act
        PracticeQuestionDto result = practiceService.getFillBlankQuestion(word, topic);

        // Assert
        assertNotNull(result);
        assertEquals(aiDto.sentenceWithBlank(), result.getSentenceWithBlank());
        verify(aiCoreClient, times(1)).callAndValidate(anyString(), anyString(), eq(GeneratedSentenceDto.class), any());
        verify(sentenceRepository, times(1)).save(argThat(s -> s.getWord().equals(word) && s.getTopic().equals(topic)));
    }
}
```

---

### 4.2 AC2: Design Quality & Flashcards (Stitch Design & Interactive Flip)

#### Requirements & Design Tokens
- **Design System:** ParroTalk Sage & Mint (`DESIGN.md`).
- **Stitch Project:** `projects/6746061009457785076` ("ParroTalk - English Learning Redesign").
- **Typography:** `Plus Jakarta Sans` across all display, body, and label components.
- **Color Tokens:**
  - Primary: `#3B9E66` (Sage Green), Container: `#4EAA78`
  - Mint Fixed: `#D1FAE5`, Mint Dim: `#A7F3D0`
  - Surface: `#F8FAF9` (warm page base), Card Surface: `#FFFFFF`
  - Text Primary: `#111827`, Text Secondary: `#4B5563`
- **Frontend-Design Rules:**
  - *No generic numbered markers unless sequenced* (do NOT show meaningless "Card 1", "Card 2" labels; show "Word 1 of 6" progress instead).
  - *Opinionated typography and active voice* ("Let it sink in", "How familiar does it feel?").
  - *Tactile flip interaction*: 3D CSS transform (`preserve-3d`, `rotateY(180deg)`), transition duration 400-500ms.

#### Interactive Flip Architecture
The flashcard must support two flipping dimensions:
1. **Card Face Flip (Front ↔ Back)**:
   - **Front Face:** Target word, phonetics (`/ˈɪʃ.uː/`), audio pronunciation button, part of speech badge.
   - **Back Face:** Definition, Vietnamese meaning, conversation example, collocations, rating buttons.
   - **Flip Triggers:** Click on card body, click on "Flip Card" button, or press `Space` / `Enter`.
2. **Translation Direction Mode Switcher (English ↔ Vietnamese)**:
   - **EN → VI Mode (Default):** Front shows English word; back shows Vietnamese translation and definitions.
   - **VI → EN Mode (Reverse):** Front shows Vietnamese meaning and clue; back reveals English target word, pronunciation, and spelling.

#### Detailed Test Scenarios for AC2
| Test Case ID | Test Title | User Action | Expected DOM State & Style |
|---|---|---|---|
| **AC2-TC-01** | **Initial Card Render (EN → VI)** | Component mounts with word "issue". | Front face visible. Displays word "issue", phonetic "/ˈɪʃ.uː/", audio button. Back face hidden (`backface-visibility: hidden`). |
| **AC2-TC-02** | **Interactive Flip Trigger** | User clicks card or presses `Space`. | Card animates flip (`transform: rotateY(180deg)`). Back face becomes visible, displaying Vietnamese meaning "vấn đề cần được giải quyết", definition, and conversation example. |
| **AC2-TC-03** | **Direction Switcher (Reverse Translation VI → EN)** | User toggles direction switch to "VI → EN". | Front face now displays Vietnamese meaning as prompt ("vấn đề cần được giải quyết") and part of speech. Flipping reveals the English word "issue" and audio button. |
| **AC2-TC-04** | **Audio Playback without Failure** | User clicks "US" or "UK" audio button. | Triggers `Audio.play()` (or fallback to `speechSynthesis`). No unhandled promise rejection or crash. Button exhibits active state indicator. |
| **AC2-TC-05** | **Self-Evaluation Rating Selection** | User clicks "Good" or "Easy". | Active rating pill displays check icon and active border (`ring-2 ring-brand-200`). Callback `onRate(rating)` triggered. Progress bar updates segmented state. |
| **AC2-TC-06** | **Design Compliance Verification** | Inspect computed CSS & DOM elements. | Font family is `Plus Jakarta Sans`. Tap targets for audio and rating buttons >= 44x44px. Color palette uses Sage & Mint tokens. No generic numbered markers. |

---

### 4.3 AC3: Practice Completeness (Multiple Choice & Type the Word)

#### Multiple Choice Session Specifications
1. **Session Lifecycle:**
   - Starts with `currentIndex = 0`, `score = 0`, question array loaded.
   - Each question displays: Word prompt, contextual sentence with highlighted target word, 4 randomized options (1 correct, 3 distractors).
2. **User Interaction & State Feedback:**
   - Clicking an option locks the selection for that question.
   - Immediate feedback:
     - Correct option highlighted in emerald (`bg-brand-50 border-brand-500 text-brand-800`).
     - Incorrect selected option highlighted in rose (`bg-rose-50 border-rose-400 text-rose-800`).
     - Explanation note automatically uncollapsed.
   - "Next" button activates.
3. **Session Completion:**
   - Answering question $N$ of $N$ changes button label to "Finish".
   - Clicking "Finish" renders completion summary card with score percentage, review recap, and persistence to `localStorage` (`parrotalk_mode_progress_<topic>`).
   - Zero console errors during entire flow.

#### Type the Word Session Specifications
1. **Session Lifecycle:**
   - Displays: Definition, part of speech, first letter cue (e.g. `[ i ] _ _ _ _`), character count (`5 letters`), optional example sentence.
   - Input text field with autofocus.
2. **User Interaction & Validation:**
   - User types input. Pressing `Enter` or clicking "Check" triggers validation.
   - Validation rules:
     - Case-insensitive (`toLowerCase()`).
     - Trims whitespace (`trim()`).
     - Handles accented characters or punctuation gracefully.
   - Correct input shows emerald checkmark.
   - Incorrect input shows shake feedback, reveals correct answer, and enables retry or next.
3. **Completion & Progression:**
   - Progress bar fills smoothly.
   - Session completion summary shows accuracy and words practiced.

#### Detailed Test Scenarios for AC3
| Test Case ID | Test Title | Input / Interaction | Expected Result & Verification |
|---|---|---|---|
| **AC3-TC-01** | **Multiple Choice Full Session Completion** | Complete 6 questions answering 5 correct, 1 incorrect. | Score displayed: 5/6 (83%). Summary screen displays completion badge. `localStorage` updated with `status: "completed"`. Console has 0 errors or warnings. |
| **AC3-TC-02** | **Multiple Choice Option Randomization** | Load questions twice for same topic. | Correct option is distributed across keys A, B, C, D (not always in position A). |
| **AC3-TC-03** | **Type the Word Case & Space Normalization** | Target word "negotiate". User enters "  Negotiate  ". | Evaluated as correct (`isCorrect === true`). No mismatch due to casing or whitespace. |
| **AC3-TC-04** | **Type the Word Character Cue & Hint** | Target word "destination" (11 letters). | Displays first letter "D" and "11 letters". Input accepts keystrokes up to length. |
| **AC3-TC-05** | **Empty State & Navigation Resilience** | Questions array passed as empty `[]`. | Renders friendly empty state ("No questions available for this topic") with "Back to Topic" button. No crash, no infinite loading spinner. |
| **AC3-TC-06** | **Session Reset & Replay ("Review Again")** | User clicks "Review Again" on completion screen. | Resets `currentIndex = 0`, clears selected answers, restarts session smoothly without page reload. |

---

### 4.4 AC4: Accessibility & Code Quality Standards

#### Accessibility Verification Matrix (`a11y-debugging` Guidelines)
| A11y Dimension | Requirement | Implementation Target | Verification Method |
|---|---|---|---|
| **Keyboard Navigation** | Full keyboard operability for Flashcards without mouse. | `Space` / `Enter` to flip card; `ArrowLeft` / `ArrowRight` for Previous / Next; `1`, `2`, `3`, `4` to rate (Again, Hard, Good, Easy). | Press keys via test runner / Chrome DevTools `press_key` tool and assert state changes. |
| **Focus Management** | No keyboard traps; visible focus indicators on all interactive elements. | All buttons have `focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:outline-none`. When advancing questions, focus smoothly transitions to next card or primary button. | Tab through entire session; verify focused element matches expected interactive control. |
| **ARIA Roles & Labels** | Accessible names for icon-only buttons and semantic landmarks. | Audio buttons have `aria-label="Play US pronunciation"`, `aria-label="Play UK pronunciation"`. Flip button has `aria-label="Flip flashcard"`. Flashcard has `role="region"` and `aria-roledescription="Flashcard"`. Segmented progress has `role="progressbar"`. | Inspect accessibility tree (`take_snapshot`); ensure no elements have empty accessible name `""`. |
| **Tap Targets** | Minimum touch target size $\ge 44 \times 44\text{px}$ per WCAG 2.5.5 / web.dev. | All buttons (audio, flip, rating pills, navigation controls) have minimum height $\ge 44\text{px}$ (`min-h-[44px] min-w-[44px]`). Spacing between adjacent buttons $\ge 8\text{px}$. | Measure tap target bounding client rect: `rect.width >= 44 && rect.height >= 44`. |
| **Color Contrast** | Minimum 4.5:1 contrast ratio for normal text, 3:1 for large text. | Body text `#111827` on `#FFFFFF` (contrast 15.3:1). Brand text `#065F46` on `#D1FAE5` (contrast 7.8:1). Coral alert text `#991B1B` on `#FEE2E2` (contrast 6.2:1). | Lighthouse audit check & `list_console_messages` with `types: ["issue"]` to verify zero low-contrast violations. |

#### Code Review Rubric & Severity Tagging (`code-review-skill`)
Reviewers and automated evaluators must apply standard severity labels:
- 🔴 **`[blocking]`**: Functional bugs, broken hybrid AI flow, uncaught exceptions, infinite re-renders, inaccessible keyboard traps, unhandled null pointers.
- 🟡 **`[important]`**: Missing error handling, React 19 `set-state-in-effect` violations, tap targets $< 44\text{px}$, hardcoded styles ignoring `DESIGN.md`, missing database transaction annotations.
- 🟢 **`[nit]`**: Variable renaming, minor spacing adjustments, dead comment cleanups.
- 💡 **`[suggestion]`**: Architectural optimizations, prefetching strategies.
- 🎉 **`[praise]`**: Clean adherence to design tokens, elegant state transitions, robust test coverage.

#### React 19 Specific Code Quality Checklist
- [ ] No synchronous `setState` in `useEffect` (resolves ESLint `react-hooks/set-state-in-effect`).
- [ ] No unnecessary `useEffect` where derived state (`useMemo` or plain variables) suffices.
- [ ] All async API calls in effects must include cleanup cancellation tokens (`let active = true; return () => { active = false; }`).
- [ ] No implicit `any` in TypeScript DTOs.
- [ ] Clean separation between presentation (`Card` components) and session management (`Session` components).

---

## 5. Consolidated Verification Command Reference

### Backend (`parro-talk-backend`)
```powershell
# In d:\Projects\english-dictation\parro-talk-backend:

# 1. Verify Java build and compile
.\mvnw.cmd clean compile

# 2. Run fast unit test suites
.\mvnw.cmd test -Dtest=VocabularyServiceTest,AiCoreClientTest

# 3. Run full integration test suite with H2 in PostgreSQL mode
.\mvnw.cmd test -Dtest=VocabularyRepositoryTest,AdminCoreVocabularyControllerTest

# 4. Run newly created practice suites once implemented
.\mvnw.cmd test -Dtest=VocabularyPracticeServiceTest,VocabularyTopicServiceTest
```

### Frontend (`parro-talk-frontend`)
```powershell
# In d:\Projects\english-dictation\parro-talk-frontend:

# 1. Run ESLint code quality scan
npm run lint

# 2. Run TypeScript build verification
npm run build

# 3. Run Vitest component tests (once installed)
npm test
```

### E2E & Accessibility (`parro-talk-e2e`)
```powershell
# In d:\Projects\english-dictation\parro-talk-e2e:

# 1. Run Playwright E2E tests
npx playwright test

# 2. Run Playwright in UI/Headed mode for visual inspection
npx playwright test --ui
```

---

## 6. Test Gap Analysis & Implementation Roadmap

```
                    IMPLEMENTATION & TESTING ROADMAP
┌────────────────────────────────────────────────────────────────────────┐
│ Phase 1: Test Infrastructure Setup & Lint Resolution                   │
│ • Install Vitest, @testing-library/react, jsdom in parro-talk-frontend │
│ • Add "test" script to package.json                                    │
│ • Fix React 19 cascading render lint errors in ListenTypeCard/hooks    │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 2: AC1 Hybrid AI Sentence Test & Implementation (Backend)        │
│ • Implement PracticeSentence entity & repository (or schema migration) │
│ • Write VocabularyPracticeServiceTest (TDD Red -> Green)               │
│ • Implement DB fetch -> on-demand AI fallback -> DB save -> serve      │
│ • Add logging statements verifying cache-hit vs AI generation          │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 3: AC2 Interactive Flashcards Design & Tests (Frontend)          │
│ • Implement 3D flip card & EN ↔ VI direction switcher                  │
│ • Verify Stitch design tokens (Sage & Mint, Plus Jakarta Sans)         │
│ • Write LearnWordsCard.test.tsx verifying flip, audio, and rating      │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 4: AC3 Practice Completeness Tests (Frontend)                    │
│ • Write MultipleChoiceSession.test.tsx and TypeWordSession.test.tsx    │
│ • Verify question advancement, scoring, completion summary, storage    │
│ • Ensure zero console errors or unmounted state updates                │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 5: AC4 Accessibility & Code Review Audit                         │
│ • Verify keyboard shortcuts (Space/Enter to flip, 1-4 to rate)         │
│ • Verify ARIA labels on icon buttons & tap targets >= 44x44px          │
│ • Run code-review-skill rubric and document findings                   │
└────────────────────────────────────────────────────────────────────────┘
```
