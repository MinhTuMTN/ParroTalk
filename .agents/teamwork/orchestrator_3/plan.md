# Execution Plan — Topic Details Practice Features

## 1. Overview & Objective
Implement and enhance practice features for Topic Details in the vocabulary application (`parro-talk-backend` and `parro-talk-frontend`):
1. **Learn Words**: Flashcards with reverse translation (English <-> Vietnamese) and custom UI designed via Stitch following `frontend-design` standards.
2. **Multiple Choice**: Full interactive practice mode with option selection, instant feedback, scoring, and progress tracking.
3. **Type the Word**: Full interactive spelling/typing practice mode with input normalization, hint system, and feedback.
4. **Fill in the Blank**: Hybrid AI sentence generation with grammatical context and explanations (check DB -> if missing, generate on-the-fly via AI service, return to user, persist to DB).
5. **Quality & Verification**: TDD verification, a11y-debugging standards (keyboard nav, tap targets), code review standards via `code-review-skill`, and Forensic Integrity Audit.

---

## 2. Phased Execution

### Phase 0: Survey & Discovery (Parallel Explorers)
- **Explorer 1 (Backend Architecture & AI Data Flow)**:
  - Inspect existing vocabulary, topic, and sentence entities in Spring Boot (`parro-talk-backend`).
  - Check existing AI generation services (e.g. Gemini/OpenAI/Ollama or mock/proxy integrations), prompt templates, and DB persistence models.
  - Determine required repository methods, services, DTOs, and REST controller endpoints for practice modes and hybrid fill-in-the-blank.
- **Explorer 2 (Frontend Topic Details & Practice UI)**:
  - Inspect `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/` and existing practice UI components.
  - Inspect existing design system, Tailwind configuration, component structure, Stitch integration capabilities.
  - Define UI specifications for Flashcards (flip animation, English <-> Vietnamese toggle, keyboard controls), Multiple Choice, Type the Word, and Fill in the Blank.
- **Explorer 3 (Testing, Accessibility & Quality Infrastructure)**:
  - Survey existing backend tests (JUnit 5, MockMvc) and frontend tests (Jest, React Testing Library, Cypress/Playwright if any).
  - Map out test strategy for TDD, a11y compliance (ARIA attributes, keyboard navigation, focus management, tap targets), and edge cases.

### Phase 1: Architecture Specification & Contracts
- Synthesize explorer findings into concrete interface contracts between backend and frontend.
- Structure milestones with clear write ownership to avoid file collisions.

### Phase 2: Milestone Implementation & Verification
- **Milestone 1: Backend Hybrid AI & Practice APIs**
  - Implement/extend database schema for topic practice sentences / fill-in-the-blank with explanations.
  - Implement hybrid data flow service: Query DB -> On cache/DB miss, trigger AI generator -> Save to DB -> Return DTO.
  - Implement endpoints for vocabulary topic practice sets (flashcards, multiple choice options, type-word targets, fill-in-the-blank items).
  - Unit/integration tests verifying hybrid fallback flow.
- **Milestone 2: Stitch Design & Flashcards Component**
  - Use Stitch MCP to generate/design the Flashcard component following `frontend-design` principles.
  - Implement English <-> Vietnamese flip toggle, clean 3D flip or smooth card transition, typography, and keyboard navigation (space/arrows).
- **Milestone 3: Multiple Choice & Type the Word Modes**
  - Implement Multiple Choice mode UI & logic (options shuffling, distraction generator, score tracking).
  - Implement Type the Word mode UI & logic (text input, pronunciation button, accuracy evaluation, streak tracking).
- **Milestone 4: Fill in the Blank Mode**
  - Implement Fill in the Blank mode UI & logic.
  - Display sentence with missing word blank, grammatical hint, explanation disclosure upon answer.
  - Connect to backend hybrid AI endpoint.
- **Milestone 5: Comprehensive Verification, Code Review & Forensic Audit**
  - Run all frontend and backend tests.
  - Adversarial challengers test edge cases (empty states, missing translations, network failures).
  - Code review with `code-review-skill` and accessibility checks with `a11y-debugging`.
  - Forensic integrity audit with `teamwork_preview_auditor`.

---

## 3. Milestones & Status
| Milestone | Description | Dependencies | Status |
|---|---|---|---|
| Phase 0 | 3x Survey Explorers | None | IN_PROGRESS |
| M1 | Backend Hybrid AI & Practice APIs | Phase 0 | PLANNED |
| M2 | Stitch Design & Flashcards Component | Phase 0 | PLANNED |
| M3 | Multiple Choice & Type the Word Modes | M1 | PLANNED |
| M4 | Fill in the Blank Hybrid Practice Mode | M1, M2 | PLANNED |
| M5 | Comprehensive Testing, Code Review & Forensic Audit | M1, M2, M3, M4 | PLANNED |
