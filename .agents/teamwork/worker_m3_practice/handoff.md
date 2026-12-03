# Handoff Report — worker_m3_practice

**Task**: Topic Details Practice Modes Frontend Implementation (Multiple Choice & Type the Word), React 19 Lint & Cascading Render Fixes  
**Milestone**: M3  
**Date**: October 5, 2026  
**Status**: Completed  

---

## 1. Observation

### Initial Codebase Audit & Lint Baseline
An initial ESLint run across the target files produced the following violations:
```text
D:\Projects\english-dictation\parro-talk-frontend\features\vocabulary\components\practice\ListenTypeCard.tsx
   11:3  warning  'Sparkles' is defined but never used  @typescript-eslint/no-unused-vars
   75:7  error    Error: Calling setState synchronously within an effect can trigger cascading renders
   87:5  error    Error: Calling setState synchronously within an effect can trigger cascading renders
  169:9  warning  'isAnyHardCorrect' is assigned a value but never used  @typescript-eslint/no-unused-vars

D:\Projects\english-dictation\parro-talk-frontend\features\vocabulary\components\practice\MultipleChoiceSession.tsx
  5:10  warning  'ArrowLeft' is defined but never used  @typescript-eslint/no-unused-vars

D:\Projects\english-dictation\parro-talk-frontend\features\vocabulary\components\practice\TypeWordCard.tsx
  4:54  warning  'Sparkles' is defined but never used  @typescript-eslint/no-unused-vars

D:\Projects\english-dictation\parro-talk-frontend\features\vocabulary\hooks\useTopicModeProgress.ts
   79:9   error  Error: Calling setState synchronously within an effect can trigger cascading renders
  157:46  error  Unexpected any. Specify a different type  @typescript-eslint/no-explicit-any

✖ 8 problems (4 errors, 4 warnings)
```

### Existing Practice Gaps
1. **Multiple Choice**:
   - `MultipleChoiceCard.tsx` lacked keyboard event listeners (`1–4`, `A–D`, `Enter`).
   - Lacked ARIA radiogroup accessibility semantics (`role="radiogroup"`, `role="radio"`, `aria-checked`).
   - `MultipleChoiceSession.tsx` was not connected to `fetchMultipleChoice(topic)` from `vocabularyPracticeService.ts` and only used static fallback data.
   - Missing explicit 4-phase state machine (`UNANSWERED`, `ANSWERED`, `ADVANCING`, `COMPLETED`).
   - No streak or XP tracking.
2. **Type the Word**:
   - `TypeWordCard.tsx` lost input focus whenever the question index advanced.
   - Only had a single static hint; lacked the required 3-stage progressive hint disclosure:
     * Hint 0: Target word definition (+ Vietnamese meaning).
     * Hint 1: Character count and blank slots (e.g. `_ _ _ _ _ _ _ _`).
     * Hint 2: First letter revealed (e.g. `m _ _ _ _ _ _ _`).
     * Hint 3: Contextual sentence with masked word.
   - Input lacked tolerant normalization (e.g. trimming, case-insensitivity, space collapse, punctuation stripping).
   - Missing error correction flow (revealing spelling while allowing re-typing or proceeding).
   - `TypeWordSession.tsx` was not connected to `fetchTypeWord(topic)`.

---

## 2. Logic Chain

### 2.1 React 19 Cascading Render Remediation
- **Observation**: `useTopicModeProgress.ts` called `setProgressMap` synchronously inside `useEffect` on mount.
- **Remediation**: Replaced with lazy initialization in `useState(() => createInitialProgressMap(topicId, wordCount))`. Because lazy initializers run during initial component creation on the client, localStorage is read synchronously without needing an effect. When `topicId` or `wordCount` change, state is updated during the render phase via `setPrevParams`.
- **Observation**: `ListenTypeCard.tsx` called `setInputVal`, `setAudioPlayed`, and `setIsListenOnly` synchronously inside `useEffect` whenever props changed.
- **Remediation**: Implemented render-phase state adjustment using `prevKey` tracking:
  ```tsx
  const [prevKey, setPrevKey] = useState({ id: questionData.id, difficulty, attempt: currentAttemptIndex });
  if (prevKey.id !== questionData.id || prevKey.difficulty !== difficulty || prevKey.attempt !== currentAttemptIndex) {
    setPrevKey({ id: questionData.id, difficulty, attempt: currentAttemptIndex });
    setInputVal("");
    if (prevKey.id !== questionData.id || prevKey.difficulty !== difficulty) {
      setAudioPlayed(false);
      setIsListenOnly(false);
    }
  }
  ```
  This adheres strictly to React 19's "Adjusting state during render" pattern without triggering cascading effects or lint warnings.

### 2.2 Multiple Choice Architecture
- **State Machine**: Modeled explicitly via `McState = "UNANSWERED" | "ANSWERED" | "ADVANCING" | "COMPLETED"`.
  - `UNANSWERED`: Option buttons are clickable and keyboard active (`1–4`, `A–D`).
  - `ANSWERED`: Buttons lock (`disabled`), selected option is checked. Correct option displays emerald border/badge with checkmark; incorrect selection displays rose border/badge with X. An explanation drawer expands revealing grammatical/contextual meaning. Enter key becomes active.
  - `ADVANCING`: Smooth transition advancing question index.
  - `COMPLETED`: Displays summary card with total score, percentage, best streak, and earned XP. Persists progress to `localStorage` under `parrotalk_mode_progress_${topic}` (`map["multiple-choice"] = { completed, total, status: "completed" }`).
- **Accessibility & Touch Targets**:
  - Options container has `role="radiogroup"` and `aria-label`.
  - Buttons have `role="radio"`, `aria-checked`, `aria-disabled`, accessible focus outlines (`focus-visible:ring-2 focus-visible:ring-brand-500`), and a height of `min-h-[52px]` (exceeding the 44px/48px standard).
- **Service Integration**: Connected `MultipleChoiceSession.tsx` to `fetchMultipleChoice(topic, 10)` with fallback to `FALLBACK_MULTIPLE_CHOICE`.

### 2.3 Type the Word Architecture
- **Persistent Autofocus**: Created `inputRef = useRef<HTMLInputElement>(null)`. An effect listens to `[questionData.id, isChecked, isRetrying]` and re-focuses the input via `inputRef.current?.focus()` after a 50ms tick, eliminating the need for user clicks between questions.
- **3-Stage Progressive Hint Disclosure**:
  - `Hint 0`: Definition, part of speech, Vietnamese meaning.
  - `Hint 1`: Letter count + visual blank slots box array (`_ _ _ _ _ _ _ _`). Triggered via Hint button or pressing `Tab` while typing.
  - `Hint 2`: First letter revealed in slot boxes (`m _ _ _ _ _ _ _`).
  - `Hint 3`: Context sentence with target word masked (`exampleWithMask` or regex masked sentence).
- **Input Normalization**:
  - Created `normalizeWord(str: string): string` which lowercases, trims, collapses multiple spaces (`\s+` -> ` `), and strips accidental trailing punctuation (`[.,!?;:'"()]+$`).
- **Dual Pronunciation**:
  - Added dedicated `Listen US` and `Listen UK` audio buttons with speech synthesis and `audioUrl` support.
- **Error Correction & Completion Flow**:
  - When incorrect, shows target word spelling with strikethrough comparison.
  - User can click "Try again" to re-type or proceed to next question.
  - Summary screen details accuracy, max streak, and total hints used, with `localStorage` persistence under `parrotalk_mode_progress_${topic}`.

---

## 3. Caveats

- **Admin Module Compilation**: Full project `tsc --noEmit` flags pre-existing TypeScript errors in `app/admin/vocabularies/[id]/EditSenseModal.tsx` and `page.tsx`. These files are outside worker write ownership and unrelated to the vocabulary practice suite.
- **Web Speech API**: In headless browser test environments without audio hardware, `window.speechSynthesis` may degrade gracefully, which is handled via error handlers.

---

## 4. Conclusion

All tasks for Milestone 3 (Practice Modes Frontend Implementation) are fully implemented and verified:
1. `MultipleChoiceCard.tsx` and `MultipleChoiceSession.tsx` refactored with 4-phase state machine, API integration, keyboard navigation (`1–4`, `A–D`, `Enter`), a11y radiogroup, and explanation disclosure.
2. `TypeWordCard.tsx` and `TypeWordSession.tsx` refactored with persistent autofocus `inputRef`, 3-stage progressive hints, tolerant normalization, dual US/UK speech, and error correction.
3. React 19 lint errors eliminated in `useTopicModeProgress.ts` and `ListenTypeCard.tsx`.
4. ESLint reports **0 errors and 0 warnings** across all 6 owned files.

---

## 5. Verification Method

### 5.1 Static Verification Commands
Run from `parro-talk-frontend`:
```powershell
npx eslint features/vocabulary/components/practice/MultipleChoiceCard.tsx features/vocabulary/components/practice/MultipleChoiceSession.tsx features/vocabulary/components/practice/TypeWordCard.tsx features/vocabulary/components/practice/TypeWordSession.tsx features/vocabulary/hooks/useTopicModeProgress.ts features/vocabulary/components/practice/ListenTypeCard.tsx
```
**Expected Output**: Exit code `0` with 0 problems.

### 5.2 Functional Inspection Points
- Multiple Choice:
  - Navigate to `/vocabulary/practice?topic=Business&mode=multiple-choice`.
  - Press `1`, `2`, `3`, or `4` to pick an option. Verify correct option is highlighted green, explanation appears, and pressing `Enter` advances.
  - Complete all questions and verify summary card and `localStorage.getItem("parrotalk_mode_progress_business")`.
- Type the Word:
  - Navigate to `/vocabulary/practice?topic=Business&mode=type-word`.
  - Verify input is focused immediately on load and after advancing to question 2.
  - Press `Tab` to reveal Hint 1 (slots), Hint 2 (first letter), and Hint 3 (context sentence).
  - Submit an incorrect answer to verify spelling reveal and "Try again" action.
