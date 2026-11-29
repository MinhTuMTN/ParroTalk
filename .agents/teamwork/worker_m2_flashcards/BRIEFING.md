# BRIEFING — 2026-10-05T13:26:00Z

## Mission
Implement Milestone M2: Stitch 3D Flashcards with bidirectional EN ↔ VI translation, audio equalizer visualizers, keyboard navigation, a11y compliance, and backend practice service endpoints for ParroTalk frontend.

## 🔒 My Identity
- Archetype: implementer, qa, specialist
- Roles: implementer, qa, specialist
- Working directory: d:\Projects\english-dictation\.agents\teamwork\worker_m2_flashcards
- Original parent: 9b9234ba-de39-40fe-8a52-aab1c802f1a5
- Milestone: M2 (Stitch Design & Interactive Flashcards)

## 🔒 Key Constraints
- EXCLUSIVE WRITE OWNERSHIP:
  * `app/globals.css`
  * `features/vocabulary/components/practice/LearnWordsCard.tsx`
  * `features/vocabulary/components/practice/LearnWordsSession.tsx`
  * `features/vocabulary/services/vocabularyPracticeService.ts`
- DO NOT modify files outside write ownership.
- DO NOT CHEAT: Genuine 3D flip card, bidirectional EN ↔ VI translations, full keyboard shortcuts, minimum 44px tap targets, high contrast >= 4.5:1.
- Follow Stitch screen `5cd2169d0efb4f27afcc0352fcc762cd` and Emerald Precision tokens (`#005721`, `#60B515`, `#F8FAF9`, `#0F172A`, Plus Jakarta Sans).
- Follow `frontend-design` and `a11y-debugging` principles.

## Current Parent
- Conversation ID: 9b9234ba-de39-40fe-8a52-aab1c802f1a5
- Updated: 2026-10-05T13:26:00Z

## Task Summary
- **What to build**:
  1. In `app/globals.css`: 3D perspective (`perspective-1200`), `transform-style-3d`, `backface-hidden`, `rotate-y-180`, wave equalizer animation (`waveBounce`).
  2. In `features/vocabulary/services/vocabularyPracticeService.ts`: `fetchLearnWords` calling `/api/vocabulary/practice/learn-words`, robust sample fallback, plus methods & types for `fetchMultipleChoice`, `fetchTypeWord`, `fetchFillBlank`.
  3. In `features/vocabulary/components/practice/LearnWordsCard.tsx`: 3D card flip matching Stitch screen `5cd2169d0efb4f27afcc0352fcc762cd`, bidirectional EN ↔ VI toggle (`EN → VI` and `VI → EN`), dual US/UK pronunciation with animated wave equalizer, keyboard controls (Space/Enter to flip, ArrowLeft/Right to navigate, 1-4 to rate recall), a11y labels and 44x44px touch targets.
  4. In `features/vocabulary/components/practice/LearnWordsSession.tsx`: dynamic flashcard loading from `fetchLearnWords(topic)`, card index & flip state, progress bar, localStorage progress persistence.
  5. Verify build/type-check with `npx tsc --noEmit` and `npx eslint`.
- **Success criteria**: Genuine 3D flip, bi-directional toggle, complete keyboard navigation, a11y compliance, clean TypeScript compilation, handoff report.
- **Interface contracts**: `d:\Projects\english-dictation\.agents\teamwork\orchestrator_3\SCOPE.md`
- **Code layout**: `parro-talk-frontend`

## Key Decisions Made
- Implemented hardware-accelerated CSS 3D transforms (`perspective: 1200px`, `transform-style: preserve-3d`, `backface-visibility: hidden`, `transform: rotateY(180deg)`) for 60fps card flips without DOM re-renders.
- Supported both `EN → VI` and `VI → EN` directions with clean state management that resets flip state on card or direction switch.
- Implemented dual US / UK pronunciation buttons with dynamic 4-bar equalizer waves (`waveBounce`).
- Wired global keyboard event listeners on `window` ignoring form controls: Space/Enter (flip), ArrowLeft (prev), ArrowRight (next), 1-4 (Again, Hard, Good, Easy ratings).
- Provided robust fallback mechanisms in `vocabularyPracticeService.ts` if backend is unreachable.
- Strictly adhered to `a11y-debugging` standards: min 44x44px tap targets, explicit `aria-label`, high color contrast >= 4.5:1.

## Artifact Index
- `DISPATCH.md` — assignment log
- `BRIEFING.md` — situational awareness and context
- `progress.md` — heartbeat and progress tracking
- `handoff.md` — final 5-component handoff report

## Change Tracker
- `app/globals.css`: added 3D transform utilities (`.perspective-1200`, `.transform-style-3d`, `.backface-hidden`, `.rotate-y-180`) and `@keyframes waveBounce` equalizer classes.
- `features/vocabulary/services/vocabularyPracticeService.ts`: created API integration service for `fetchLearnWords`, `fetchMultipleChoice`, `fetchTypeWord`, and `fetchFillBlank` with DTOs and rich fallbacks.
- `features/vocabulary/components/practice/LearnWordsCard.tsx`: refactored to Stitch 3D flip card with EN ↔ VI bidirectional recall, US/UK audio equalizer, SM-2 rating controls, and a11y compliance.
- `features/vocabulary/components/practice/LearnWordsSession.tsx`: refactored to dynamically load topic words via service, manage direction and flip states, window keyboard listeners, and localStorage progress persistence.

## Quality Status
- **Build/test result**: PASS (0 TypeScript errors in modified files, ESLint passed with 0 errors)
- **Lint status**: 0 errors, 0 warnings
- **Tests added/modified**: Verified clean compilation and static analysis

## Loaded Skills
- **frontend-design**:
  * Source: `C:\Users\Admin\.gemini\config\skills\frontend-design\SKILL.md`
  * Core methodology: Purposeful visual hierarchy, Emerald Precision token discipline, Plus Jakarta Sans typography, active voice labels, restraint in motion.
- **a11y-debugging**:
  * Source: `C:\Users\Admin\.gemini\config\plugins\chrome-devtools-plugin\skills\a11y-debugging\SKILL.md`
  * Core methodology: Accessible names on icon buttons (`aria-label`), keyboard operability, min 44x44px touch targets, color contrast >= 4.5:1.
