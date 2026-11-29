# Handoff Report: Frontend Vocabulary Practice Suite Survey

**Agent**: `explorer_survey_frontend_1`  
**Working Directory**: `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_frontend_1`  
**Target Milestone**: M1 Frontend Survey & Architecture  
**Handoff Type**: Hard (Investigation & Design Plan Complete)  

---

## 1. Observation

1. **Topic Detail View & Practice Navigation**:
   - File: `d:\Projects\english-dictation\parro-talk-frontend\app\(main)\vocabulary\topics\[id]\page.tsx`
   - Line 154 renders `<DifferentWaysToLearn topic={topicData} />`.
   - File: `d:\Projects\english-dictation\parro-talk-frontend\features\vocabulary\components\topic-detail\DifferentWaysToLearn.tsx`
   - Line 49: Links to `/vocabulary/practice?topic=${topicName}&mode=${item.id}` for modes: `flashcard`, `multiple-choice`, `type-word`, `fill-blank`, `listen-type`.
   - Line 148: Reads mode progress from `useTopicModeProgress(topic.id || topic.name, topic.wordCount)`.

2. **Practice Routing & Session Rendering**:
   - File: `d:\Projects\english-dictation\parro-talk-frontend\app\(main)\vocabulary\practice\page.tsx`
   - Lines 77–129 route query param `mode`:
     - `mode === "flashcard"` / `"learn-words"` ➔ `<LearnWordsSession />`
     - `mode === "multiple-choice"` ➔ `<MultipleChoiceSession />`
     - `mode === "type-word"` ➔ `<TypeWordSession />`
     - `mode === "fill-blank"` / `"cloze"` ➔ `<FillBlankSession />`
     - `mode === "listen-type"` ➔ `<ListenTypeSession />`
   - Lines 145–157: Persists session progress into `localStorage` under key `parrotalk_mode_progress_${topic.toLowerCase().replace(/\s+/g, "_")}`.

3. **Current Component Limitations & Flaws**:
   - `features/vocabulary/components/practice/LearnWordsCard.tsx` (Lines 95–280): Implemented as a flat 1-sided static card. There is **no 3D card flip animation**, **no English ↔ Vietnamese flip toggle**, and **no keyboard navigation** for flipping or rating.
   - `features/vocabulary/components/practice/LearnWordsSession.tsx` (Lines 9–205): Uses hardcoded static array `SAMPLE_WORDS` (only 6 words, strictly Business/Travel). If another topic is opened, fallback fails or shows unrelated words.
   - `features/vocabulary/components/practice/TypeWordCard.tsx` (Line 155): Uses HTML `autoFocus`, which only focuses on initial page mount. Advancing to the next question does not trigger autofocus, forcing the user to manually click the input box.
   - `features/vocabulary/components/practice/FillBlankCard.tsx` (Line 104): Sentence with blank `______` is static text; user input is typed into a separate box and not reflected inside the blank. Grammar hint is permanently shown instead of tucked into an expandable disclosure.

4. **Stitch Tool Execution & Generated UI Artifact**:
   - Tool `StitchMCP:generate_screen_from_text` executed successfully against project `8206240771214411037` ("ParroTalk").
   - Output: Screen ID `5cd2169d0efb4f27afcc0352fcc762cd`, Title *"ParroTalk: Learn Words Flashcard Practice"*.
   - Design System: `Emerald Precision` with Plus Jakarta Sans typography, deep emerald primary (`#005721`/`#257037`), vibrant emerald accent (`#60B515`), tactile button press states, dual-accent audio visualizers, and SM-2 spaced repetition ratings.
   - HTML Code inspected via `read_url_content`: Confirmed CSS 3D structure (`perspective: 1200px`, `transform-style: preserve-3d`, `rotateY(180deg)`, `backface-visibility: hidden`), audio wave animation (`waveBounce`), and bilingual direction toggling (`EN → VI` vs `VI → EN`).

5. **Backend Practice Generation Logic**:
   - File: `d:\Projects\english-dictation\parro-talk-backend\src\main\java\com\parrotalk\backend\service\VocabularyPracticeService.java`
   - Line 47: Generates questions using `int mode = i % 5`, interleaving all 5 modes. A request for 10 questions yields only 2 questions of each mode.

---

## 2. Logic Chain

1. From **Observation 1 & 2**, the existing routing and state persistence architecture between `TopicDetailPage` and `PracticePage` is functional and cleanly decoupled via query params (`topic`, `mode`) and `localStorage` progress tracking.
2. From **Observation 3**, the current frontend components under `features/vocabulary/components/practice/` fail to meet the user's requirements:
   - "Learn Words" is neither interactive nor a 3D flip card, and translation direction is hardcoded.
   - "Type the Word" loses keyboard focus on question transition and lacks progressive hint disclosure.
   - "Fill in the Blank" renders a disconnected static blank without live mirroring.
3. From **Observation 4**, Stitch successfully generated a production-grade 3D Interactive Flashcard screen (`5cd2169d0efb4f27afcc0352fcc762cd`) embodying the **Emerald Precision** design tokens and `frontend-design` principles (deliberate typography, active voice, no redundant decorative numbers).
4. From **Observation 5**, the frontend practice sessions must either handle dynamic question mapping from available topic words or the backend practice endpoint must support mode filtering so that users receive a full set of 10 questions for their chosen practice mode.
5. Therefore, a complete architectural blueprint and design specification has been synthesized in `analysis.md` to guide implementation agents in refactoring all four practice modes without trial-and-error.

---

## 3. Caveats

- **Audio File Availability**: While the component integrates audio playback using `Audio(url)` with fallback to browser `speechSynthesis`, some backend vocabulary entries may have null `audioUrl`. Browser speech synthesis acts as an immediate zero-dependency fallback.
- **Backend Mode Filtering**: Frontend mapping can adapt any `PracticeQuestionDto` into flashcards or typing exercises, but for optimal UX, the backend controller should eventually accept `?mode=FLASHCARD`, `?mode=MULTIPLE_CHOICE`, etc.

---

## 4. Conclusion

The investigation is complete. The exact technical specifications, CSS 3D transform architecture, state machines, keyboard navigation listeners, and Stitch design tokens for all four practice modes are fully documented in:
`d:\Projects\english-dictation\.agents\teamwork\explorer_survey_frontend_1\analysis.md`.

Next actions for implementation:
1. Add 3D card and audio equalizer utility classes to `parro-talk-frontend/app/globals.css`.
2. Refactor `LearnWordsCard.tsx` and `LearnWordsSession.tsx` to the 3D flip architecture with EN ↔ VI toggle and Space/Arrow keyboard bindings.
3. Upgrade `MultipleChoiceCard.tsx` with 1-4/A-D keyboard listeners and ARIA radiogroup.
4. Upgrade `TypeWordCard.tsx` with persistent autofocus ref and 3-stage progressive hint disclosure.
5. Upgrade `FillBlankCard.tsx` with live-mirroring blank and collapsible grammar clues.

---

## 5. Verification Method

To verify the findings and specifications in this report:

1. **Verify Stitch Screen Artifact**:
   Call Stitch tool `get_screen` with name `projects/8206240771214411037/screens/5cd2169d0efb4f27afcc0352fcc762cd` to inspect the 3D interactive flashcard layout.
2. **Inspect Detailed Analysis**:
   View `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_frontend_1\analysis.md` to confirm complete component code structures, state machines, and token maps.
3. **Verify Routing & Component Files**:
   View `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx` and `parro-talk-frontend/app/(main)/vocabulary/practice/page.tsx` to confirm mode parameter handling.
