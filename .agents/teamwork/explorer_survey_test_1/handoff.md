# Handoff Report: Testing & Quality Infrastructure Survey

**Agent:** `explorer_survey_test_1` (Survey Explorer)  
**Date:** October 5, 2026  
**Working Directory:** `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_test_1`  
**Handoff Type:** Hard (Task Complete)  
**Target Recipient:** Orchestrator (`9b9234ba-de39-40fe-8a52-aab1c802f1a5`)  

---

## 1. Observation

1. **Original Request:**
   - Location: `d:\Projects\english-dictation\.agents\teamwork\ORIGINAL_REQUEST.md` lines 60–96 (`## Follow-up — 2026-10-05T12:43:49Z`).
   - Requires implementing and enhancing Topic Details practice features: Learn Words (Flashcards), Multiple Choice, Type the Word, and Fill in the Blank (Hybrid AI sentences).
   - Establishes 4 Acceptance Criteria:
     * AC1: AI Data Flow (DB fetch -> on-demand AI generation -> DB save -> serve).
     * AC2: Design Quality & Flashcards (Stitch integration, English ↔ Vietnamese flip, opinionated typography, active voice).
     * AC3: Practice Completeness (Multiple Choice and Type the Word run to completion without errors or crashes).
     * AC4: Accessibility & Code Quality (TDD, `a11y-debugging` keyboard navigation, tap targets $\ge 44\times 44\text{px}$, `code-review-skill` guidelines).

2. **Backend Test Setup (`parro-talk-backend`):**
   - File: `d:\Projects\english-dictation\parro-talk-backend\pom.xml`.
   - Build tool: Maven wrapper (`mvnw.cmd`). Java 17. Spring Boot 4.0.5 (`spring-boot-starter-parent:4.0.5`).
   - Test dependencies: `spring-boot-starter-test` (JUnit Jupiter 5, Mockito, AssertJ, Spring Test, MockMvc), `spring-security-test`, `spring-boot-test-autoconfigure`, `com.h2database:h2` (lines 169–188).
   - Test profile: `src/test/resources/application-test.yml` configures H2 in PostgreSQL mode (`jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE;MODE=PostgreSQL`), `flyway.enabled: false`, `cache.type: none`, and excludes `RabbitAutoConfiguration`.
   - Execution command & result:
     * Command: `.\mvnw.cmd test -Dtest=VocabularyServiceTest` -> **BUILD SUCCESS in 8.094s** (2 tests run, 0 failures, 0 errors).
     * Command: `.\mvnw.cmd test -Dtest=VocabularyRepositoryTest` -> **BUILD SUCCESS in 29.640s** (1 test run, 0 failures, 0 errors).
   - Test suites gap: Neither `VocabularyPracticeService.java` nor `VocabularyTopicService.java` has a test class in `src/test/java`.

3. **Frontend Test & Quality Setup (`parro-talk-frontend`):**
   - File: `d:\Projects\english-dictation\parro-talk-frontend\package.json`.
   - Core framework: Next.js 16.2.3, React 19.2.4, Tailwind CSS v4.
   - Test libraries: **None installed** (`package.json` contains no Vitest, Jest, or `@testing-library/react`).
   - Lint execution command & result:
     * Command: `npm run lint` -> Exited with code 1: **"91 problems (30 errors, 61 warnings)"**.
     * Verbatim React 19 error: `Calling setState synchronously within an effect can trigger cascading renders` (`react-hooks/set-state-in-effect` in `ListenTypeCard.tsx` lines 75, 87 and `useTopicModeProgress.ts` line 79).
     * Type safety error: `Unexpected any. Specify a different type` (`@typescript-eslint/no-explicit-any` in `api.ts` lines 24, 42, 47 and `sampleData.ts`).
   - E2E setup: `d:\Projects\english-dictation\parro-talk-e2e` has `@playwright/test: ^1.63.0` targeting `http://localhost:3000`.

4. **Design System & Stitch Integration:**
   - File: `d:\Projects\english-dictation\parro-talk-frontend\DESIGN.md` defines "ParroTalk Sage & Mint Design System" (Primary `#3B9E66`, Surface `#F8FAF9`, Typography `Plus Jakarta Sans`, touch targets min 44px).
   - Stitch MCP tool call `list_projects`: Returned project `projects/6746061009457785076` ("ParroTalk - English Learning Redesign") and project `projects/8206240771214411037` ("ParroTalk").
   - Existing component: `LearnWordsCard.tsx` currently displays English and Vietnamese meanings statically side-by-side; it does not yet have interactive card flip animation or a translation direction toggle.

---

## 2. Logic Chain

1. **From Observation 1 & 2 to Backend Strategy:**
   - Because `ORIGINAL_REQUEST.md` mandates a hybrid data flow for Fill-in-the-Blank sentences (check DB -> generate via AI on-demand -> save to DB -> serve), and `VocabularyPracticeService.java` currently uses simple regex blanking on `exampleEn` without a dedicated database lookup/cache table, a repository and service method are needed.
   - Because `AiCoreClient.java` is already implemented and proven in unit tests (`AiCoreClientTest.java`), the hybrid AI generation can use `AiCoreClient.callAndValidate(...)`.
   - Because Maven with H2 in PostgreSQL mode works seamlessly and executes unit tests in ~1.8 seconds, TDD tests for AC1 can be authored in `VocabularyPracticeServiceTest.java` (mocking the repository and `AiCoreClient`) and verified via `mvnw.cmd test -Dtest=VocabularyPracticeServiceTest`.

2. **From Observation 3 to Frontend Strategy:**
   - Because `parro-talk-frontend` currently has no test framework installed, unit and component tests cannot execute until a test runner is configured.
   - Vitest paired with `@testing-library/react` and `jsdom` is the recommended standard for Next.js 16 and React 19 due to native ESM support and fast execution without full Webpack/Turbopack bundling overhead.
   - Because React 19 enforces strict rules against synchronous `setState` in `useEffect` (`react-hooks/set-state-in-effect`), those errors must be addressed to prevent cascading re-renders during practice sessions.

3. **From Observation 4 to AC2 Strategy:**
   - To satisfy AC2 ("Flashcards component uses Stitch, implements English ↔ Vietnamese flip, and adheres to frontend-design principles"), `LearnWordsCard.tsx` must be enhanced with a 3D flip card effect (`transform: rotateY(180deg)`), a translation direction switcher (EN → VI and VI → EN), audio playback without uncaught promise rejections, and keyboard accessibility (`Space`/`Enter` to flip).

4. **From Observation 1 & 3 to AC3 & AC4 Strategy:**
   - For AC3, `MultipleChoiceSession` and `TypeWordSession` must handle option selection, case-insensitive whitespace-trimmed input validation, score calculation, session completion summary, and local persistence without crashes or console errors.
   - For AC4, the practice components must satisfy `a11y-debugging` guidelines: full keyboard navigation, accessible names on icon-only buttons (`aria-label`), visible focus states, touch targets $\ge 44\times 44\text{px}$, and color contrast ratios $\ge 4.5:1$.

---

## 3. Caveats

1. **Database Schema for Sentences:** An entity and repository for persisted practice sentences (`PracticeSentence` or schema table `practice_sentences`) will need to be added or adapted from existing entities (`PracticeQuestion` or `VocabularySense`) during backend implementation.
2. **OpenAI API Key Dependency:** Live AI generation on-demand requires a valid AI model key in production; in test environments, unit tests MUST mock `AiCoreClient` to guarantee fast, deterministic offline execution.
3. **Frontend Test Runner Installation:** Installing Vitest in `parro-talk-frontend` requires running `npm install -D vitest @testing-library/react ...`. As an explorer agent operating under read-only constraints, dependencies were not modified.

---

## 4. Conclusion

The testing and quality infrastructure survey is complete and documented in detail in `analysis.md`.
- **Backend Quality Infrastructure:** Production-ready Maven + JUnit 5 + Mockito + H2 environment is functional. Fast execution (~1.8s for unit tests, ~24s for Spring Boot integration tests). Ready for TDD implementation of AC1.
- **Frontend Quality Infrastructure:** Modern Next.js 16 / React 19 setup with existing practice component templates. Requires installing Vitest + RTL and resolving 30 ESLint errors to ensure clean, crash-free execution.
- **Acceptance Criteria Verification:** Detailed test specifications, test matrices, mock blueprints, and verification scenarios have been authored for all four criteria (AC1 Hybrid AI Flow, AC2 Stitch Flashcards & Flip, AC3 Practice Completeness, AC4 Accessibility & Code Quality).

---

## 5. Verification Method

To independently verify the findings in this report, execute the following commands:

1. **Verify Backend Tests:**
   ```powershell
   cd d:\Projects\english-dictation\parro-talk-backend
   .\mvnw.cmd test -Dtest=VocabularyServiceTest
   # Expected output: BUILD SUCCESS, 2 tests run, 0 failures, 0 errors
   ```

2. **Verify Backend Integration Tests:**
   ```powershell
   cd d:\Projects\english-dictation\parro-talk-backend
   .\mvnw.cmd test -Dtest=VocabularyRepositoryTest
   # Expected output: BUILD SUCCESS, 1 test run, 0 failures, 0 errors
   ```

3. **Verify Frontend Quality & Lint State:**
   ```powershell
   cd d:\Projects\english-dictation\parro-talk-frontend
   npm run lint
   # Expected output: 91 problems (30 errors, 61 warnings) including react-hooks/set-state-in-effect
   ```

4. **Inspect Analysis Report:**
   View `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_test_1\analysis.md` for complete test specifications, mock code snippets, test matrices, and execution commands for AC1–AC4.

5. **Invalidation Conditions:**
   - If `VocabularyServiceTest` fails to compile or execute under Java 17.
   - If `pom.xml` test dependencies are altered or H2 datasource configuration is modified.
   - If ESLint rules in `parro-talk-frontend` are disabled rather than resolving cascading render violations.
