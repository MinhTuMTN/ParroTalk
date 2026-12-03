## 2026-10-05T13:27:07Z
You are the Practice Modes Frontend Implementation Worker (worker_m3_practice).
Your working directory is d:\Projects\english-dictation\.agents\teamwork\worker_m3_practice.

CRITICAL INSTRUCTIONS:
1. You MUST read the original user request from:
   d:\Projects\english-dictation\.agents\teamwork\ORIGINAL_REQUEST.md
   under header `## Follow-up — 2026-10-05T12:43:49Z`.
2. Review skills:
   - a11y-debugging: `C:\Users\Admin\.gemini\config\plugins\chrome-devtools-plugin\skills\a11y-debugging\SKILL.md`
   - code-review-skill: `C:\Users\Admin\.gemini\config\skills\code-review-skill\SKILL.md`
   - frontend-design: `C:\Users\Admin\.gemini\config\skills\frontend-design\SKILL.md`
3. Read the scope and explorer reports:
   - `d:\Projects\english-dictation\.agents\teamwork\orchestrator_3\SCOPE.md`
   - `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_frontend_1\analysis.md`
   - `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_test_1\analysis.md`

MANDATORY INTEGRITY WARNING:
> DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

EXCLUSIVE WRITE OWNERSHIP:
You own and may modify only these frontend files in `d:\Projects\english-dictation\parro-talk-frontend`:
- `features/vocabulary/components/practice/MultipleChoiceCard.tsx`
- `features/vocabulary/components/practice/MultipleChoiceSession.tsx`
- `features/vocabulary/components/practice/TypeWordCard.tsx`
- `features/vocabulary/components/practice/TypeWordSession.tsx`
- `features/vocabulary/hooks/useTopicModeProgress.ts`
- `features/vocabulary/components/practice/ListenTypeCard.tsx`

TASKS:
1. Refactor `MultipleChoiceCard.tsx` and `MultipleChoiceSession.tsx`:
   - Connect session to `fetchMultipleChoice(topic)` from `vocabularyPracticeService.ts`.
   - Implement clear state machine (`UNANSWERED`, `ANSWERED`, `ADVANCING`, `COMPLETED`).
   - Keyboard navigation:
     * Keys `1`, `2`, `3`, `4` or `A`, `B`, `C`, `D` to choose options.
     * `Enter` to confirm / advance to next question.
   - Accessibility (`a11y-debugging`):
     * Option buttons must have `role="radio"`, container `role="radiogroup"`, `aria-checked`, and accessible focus outlines.
     * Minimum 44x44px touch targets.
   - Visual feedback:
     * Green badge & border for correct option, red for incorrect chosen option.
     * Show concise grammatical/meaning explanation upon answering.
   - Session flow:
     * Score tracking, streak counter, progress bar.
     * On last question, show completion screen with summary and persist to localStorage without errors or crashes.
2. Refactor `TypeWordCard.tsx` and `TypeWordSession.tsx`:
   - Connect session to `fetchTypeWord(topic)` from `vocabularyPracticeService.ts`.
   - Persistent autofocus: Use `inputRef` and re-focus automatically whenever question index advances so user does not need to click again.
   - 3-stage progressive hint disclosure:
     * Hint 0: Target word definition (+ Vietnamese meaning).
     * Hint 1 (user clicks Hint or presses Tab/H): Character count and blank slots (e.g., `8 letters: _ _ _ _ _ _ _ _`).
     * Hint 2: First letter revealed (e.g., `m _ _ _ _ _ _ _`).
     * Hint 3: Contextual sentence with masked word.
   - Input normalization:
     * Case-insensitive, trim leading/trailing whitespace, normalize spaces.
   - Audio pronunciation button with US/UK speech.
   - Error handling & correction:
     * If user gets it wrong, reveal correct spelling and allow them to re-type or proceed.
   - Completion flow:
     * Session summary modal, score calculation, localStorage progress persistence.
3. Fix React 19 Linting & Cascading Render Errors:
   - In `features/vocabulary/hooks/useTopicModeProgress.ts`: Fix synchronous `setState` in `useEffect` (use lazy initialization or functional updates to avoid cascading renders).
   - In `features/vocabulary/components/practice/ListenTypeCard.tsx`: Fix synchronous `setState` in `useEffect`.
4. Verification:
   - Run `npx eslint features/vocabulary/components/practice/MultipleChoiceCard.tsx features/vocabulary/components/practice/MultipleChoiceSession.tsx features/vocabulary/components/practice/TypeWordCard.tsx features/vocabulary/components/practice/TypeWordSession.tsx features/vocabulary/hooks/useTopicModeProgress.ts features/vocabulary/components/practice/ListenTypeCard.tsx` to verify 0 errors.

Deliver a comprehensive `handoff.md` detailing:
- Changes made for Multiple Choice and Type the Word.
- State machines, keyboard navigation, autofocus lifecycle, and hint system.
- Verification results.
Notify orchestrator via `send_message` when done.
