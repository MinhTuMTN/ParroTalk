# Original User Request

## Initial Request — 2026-10-04T03:44:05Z

# Teamwork Project Prompt

Review the recent code changes (from commit `5cef74e3183417d11ce7067efea30796d7566606` to `HEAD`) implementing the Vocabulary Topic Progress feature. Use the `code-review-skill` to evaluate the code for correctness, performance, and architecture.

Working directory: d:/Projects/english-dictation
Integrity mode: development

## Requirements

### R1. Analyze the Diff
Extract and read the git diff from `5cef74e3183417d11ce7067efea30796d7566606` to `HEAD`. Focus specifically on the backend query in `UserVocabularyRepository`, the controller logic in `PublicVocabularyController`, and the frontend progress logic in `topicMeta.ts`.

### R2. Apply Review Standards
Use the `code-review-skill` to evaluate the code. Specifically, check for N+1 queries, correct Spring Boot cache handling, proper dependency injection, and React/TypeScript best practices in the frontend.

### R3. Generate Review Report
Produce a structured markdown review report detailing your findings using the severity labels (`[blocking]`, `[important]`, `[nit]`, `[praise]`). Save it to `docs/superpowers/reviews/vocabulary-topic-progress.md`.

## Acceptance Criteria

### Verification
- [ ] A markdown file `docs/superpowers/reviews/vocabulary-topic-progress.md` is created.
- [ ] The report explicitly mentions whether the `UserVocabularyRepository` query has performance issues.
- [ ] The report explicitly mentions whether the caching mechanism in `PublicVocabularyService` is safe from being corrupted by the new controller logic.


## Follow-up — 2026-10-04T06:50:13Z

# Teamwork Project Prompt

Review the recent code changes (from commit `9391578` to `HEAD`) implementing the Vocabulary Topic Progress feature. Use the `code-review-skill` to evaluate the code for correctness, performance, security, and architecture.

Working directory: d:/Projects/english-dictation
Integrity mode: development

## Requirements

### R1. Analyze the Diff
Extract and read the git diff from `9391578` to `HEAD`. Focus specifically on the backend services (`VocabularyTopicService.java`, `PublicVocabularyService.java`, `TopicRepository.java`), controllers, and the frontend progress logic in `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`.

### R2. Apply Review Standards
Use the `code-review-skill` to evaluate the code. Specifically, check for N+1 queries, correct Spring Boot cache handling, proper dependency injection, bounds checking, pagination logic, and React/TypeScript best practices in the frontend.

### R3. Generate Review Report
Produce a structured markdown review report detailing your findings using the severity labels (`[blocking]`, `[important]`, `[nit]`, `[praise]`). Save it to `docs/superpowers/reviews/topic-detail-implementation-review.md`.

## Acceptance Criteria

### Verification
- [ ] A markdown file `docs/superpowers/reviews/topic-detail-implementation-review.md` is created.
- [ ] The report explicitly evaluates the handling of pagination bounds in `VocabularyTopicService`.
- [ ] The report explicitly evaluates the React `useEffect` implementation in `page.tsx` for memory leaks or race conditions.
- [ ] The report provides actionable fixes for any `[blocking]` or `[important]` issues found.


## Follow-up — 2026-10-05T12:43:49Z

# Teamwork Project Prompt — Draft

> Status: Launched
> Goal: Craft prompt → get user approval → delegate to teamwork_preview
> Requested team: [none — teamwork routes from the description]

Implement and enhance practice features for Topic Details in the vocabulary application:
1. Learn Words (Flashcards with reverse translation & custom UI design).
2. Multiple Choice.
3. Type the Word.
4. Fill in the Blank (AI-generated sentences with grammatical context and explanations).

Working directory: d:\Projects\english-dictation
Integrity mode: development

## Requirements

### R1. Hybrid AI Sentences (Pre-generated + On-Demand Fallback)
The "Fill in the Blank" feature should ideally serve sentences instantly from the database using pre-generated batches. However, if a user attempts to learn a word that hasn't been generated yet, the system must generate it on-the-fly, serve it to the user for immediate practice, and save it to the database for future use. The sentences must be contextually relevant to the topic and include grammatical explanations.

### R2. Interactive Flashcards Design
Use Stitch to design and implement a visually distinct Flashcards component for "Learn Words". It must support reversing the translation direction (English ↔ Vietnamese) and follow frontend-design best practices (distinctive typography, minimal generic elements, clear animations).

### R3. Core Practice Flows
Implement the logic and UI for "Multiple Choice" and "Type the Word" modes to complete the practice suite.

## Acceptance Criteria

### Verification: Agent-as-Judge & Code Review
An independent evaluator agent must review the PR/changes using a strict rubric:
- [ ] **AI Data Flow:** The evaluator confirms through logs and code review that Fill-in-the-Blank implements a hybrid approach: fetches from DB if available, otherwise generates on-the-fly, serves it, and saves it.
- [ ] **Design Quality:** The evaluator confirms the Flashcards component uses Stitch, implements English ↔ Vietnamese flip, and adheres to the `frontend-design` principles (no generic numbered markers unless sequenced, opinionated typography, active voice).
- [ ] **Practice Suite Completeness:** The evaluator confirms the user can successfully complete a "Multiple Choice" and "Type the Word" session without crashes or console errors.
- [ ] **Accessibility & Code Quality:** The code passes TDD checks, `a11y-debugging` standards (keyboard navigation for flashcards, tap targets), and `code-review-skill` guidelines.
