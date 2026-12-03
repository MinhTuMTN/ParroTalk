# Frontend Survey & Architecture Report: Vocabulary Practice Suite

**Feature**: Vocabulary Topic Details Practice Modes (Interactive Flashcards, Multiple Choice, Type the Word, Fill in the Blank)  
**Author**: Survey Explorer (`explorer_survey_frontend_1`)  
**Target App**: ParroTalk Frontend (`parro-talk-frontend`)  
**Design System**: Emerald Precision (Stitch Project `8206240771214411037`, Screen `5cd2169d0efb4f27afcc0352fcc762cd`)  
**Status**: Ready for Implementation  

---

## 1. Executive Summary & Design Principles

This survey outlines the technical requirements, component architecture, and design specifications for upgrading the vocabulary practice suite in ParroTalk. The core objective is to replace flat or placeholder mockups with four polished, production-grade practice modes directly accessible from the **Topic Details** view:

1. **Learn Words (Interactive Flashcards)**: A distinct 3D flip card experience with reversible translation direction (English ↔ Vietnamese), dual-accent audio visualizers, and SM-2 spaced repetition rating.
2. **Multiple Choice**: A 4-option context-driven quiz with active keyboard bindings (A–D / 1–4) and deterministic state progression.
3. **Type the Word**: Active recall from definitions alone, featuring progressive hint disclosure, persistent autofocus across questions, and tolerant string normalization.
4. **Fill in the Blank**: Sentence-level context practice with live-updating blank rendering, grammar clue disclosure, and bilingual explanations powered by the hybrid AI sentence pipeline.

### Applied Design Directives (`frontend-design` & `modern-web-guidance`)
- **Intentional Typography over Defaults**: Primary display elements use **Plus Jakarta Sans** with deliberate weights (`800` for headwords, `700` for questions, `600` for labels) and tightened tracking (`-0.02em`), paired with high-contrast slate ink shades (`#0F172A`, `#334155`) on fresh emerald-sage backgrounds.
- **Restraint and Purposeful Motion**: Eliminates decorative AI tropes (generic gradient blobs, gratuitous numbering `01/02/03` unless strictly sequential). Motion is restricted to physical feedback: a clean 3D card flip (`rotateY(180deg)`), tactile button depress states (`translateY(2px)`), and acoustic wavebars during speech.
- **Active Voice & User-Centric Copy**: Controls speak plainly: *"Flip Card"*, *"Check Answer"*, *"Next Question"*, *"Rate Recall"*, *"Listen US"*.
- **Accessibility Floor**: Minimum 48px touch targets, full keyboard operability (`Space`/`Enter` to flip; `ArrowLeft`/`ArrowRight` to navigate; `1–4` for ratings; auto-focus on input fields), ARIA live regions for feedback, and respects `prefers-reduced-motion`.

---

## 2. Current Codebase Audit & Gap Analysis

### 2.1 Route & Navigation Structure
- **Topic Details Entrypoint**: `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`
  - Loads topic metadata via `api.getTopicSummary(topicId)` and words via `api.getTopicWords(topicId, { page, size })`.
  - Embeds `<DifferentWaysToLearn topic={topicData} />` which presents 5 learning cards with status badges and deep links to `/vocabulary/practice`.
- **Practice Router**: `parro-talk-frontend/app/(main)/vocabulary/practice/page.tsx`
  - Parses search params: `?topic=<TopicName>&mode=<ModeKey>`.
  - Routes to mode sessions:
    - `mode === "flashcard"` or `"learn-words"` ➔ `<LearnWordsSession />`
    - `mode === "multiple-choice"` ➔ `<MultipleChoiceSession />`
    - `mode === "type-word"` ➔ `<TypeWordSession />`
    - `mode === "fill-blank"` or `"cloze"` ➔ `<FillBlankSession />`
    - `mode === "listen-type"` ➔ `<ListenTypeSession />`
  - Tracks and persists progress in `localStorage` key `parrotalk_mode_progress_<topic_name>`.

### 2.2 Existing Component Audit & Defect Catalog

| Component | File Path | Current State & Gaps | Required Remediation |
|---|---|---|---|
| **LearnWordsCard** | `features/vocabulary/components/practice/LearnWordsCard.tsx` | **Defect**: Rendered as a flat, static 1-sided card. No 3D flip animation. No English ↔ Vietnamese direction toggle. Rating buttons lack keyboard bindings. Relies on hardcoded accordion. | Replace with 3D Flip Flashcard architecture matching Stitch design screen `5cd2169d0efb4f27afcc0352fcc762cd`. |
| **LearnWordsSession** | `features/vocabulary/components/practice/LearnWordsSession.tsx` | **Defect**: Hardcoded to `SAMPLE_WORDS` (only 6 words, mostly Business/Travel). If another topic is opened, fallback fails or shows unrelated words. No keyboard listeners for Space/Arrows. | Accept questions/words directly from API; fallback dynamically to topic words; wire global keyboard event listener. |
| **MultipleChoiceCard** | `features/vocabulary/components/practice/MultipleChoiceCard.tsx` | Options A–D render well, but lack keyboard shortcuts (`1-4`, `A-D`), ARIA `role="radiogroup"`, and require explicit mouse clicks. | Add keyboard bindings; add radiogroup ARIA semantics; support Enter key to advance once answered. |
| **MultipleChoiceSession** | `features/vocabulary/components/practice/MultipleChoiceSession.tsx` | Hardcoded fallback `SAMPLE_MC_QUESTIONS`. When backend returns only 2 questions, session is truncated. | Ensure API serves full count for the requested mode; handle responsive question transitions cleanly. |
| **TypeWordCard** | `features/vocabulary/components/practice/TypeWordCard.tsx` | Single static hint. Input autofocuses only on initial mount, but **loses focus** on advancing to question 2, 3, etc. | Implement React `inputRef` focus lifecycle triggered on `questionData.id` change. Add 3-stage progressive hint disclosure. |
| **FillBlankCard** | `features/vocabulary/components/practice/FillBlankCard.tsx` | Blank `______` is static text. User types in a separate box below. Grammar clue is permanently exposed. | Render interactive live-mirroring blank; wrap grammar clue in accordion disclosure; present bilingual completed explanation. |
| **Backend API** | `parro-talk-backend/.../VocabularyPracticeService.java` | Endpoint `/api/vocabulary/practice/questions` cycles modes `int mode = i % 5`, returning only 2 questions of each mode when requesting 10. | Support optional `mode` query param on backend or frontend filter/request adaptation to ensure all questions match the requested mode. |

---

## 3. Stitch Design Specification: Interactive Flashcards ("Learn Words")

### 3.1 Stitch Project & Screen Metadata
- **Stitch Project ID**: `8206240771214411037` ("ParroTalk")
- **Generated Screen ID**: `5cd2169d0efb4f27afcc0352fcc762cd`
- **Screen Title**: `ParroTalk: Learn Words Flashcard Practice`
- **Design System Name**: `Emerald Precision` (`assets/fed2761c3bc2483f953b2f28138552ab`)
- **Screenshot URL**: [Stitch Generated UI Preview](https://lh3.googleusercontent.com/aida/AEtjO1WaFWimE5tr6_eHji8sX06OpPVyeMs7kJqzhla6LEYsmFydsgBUnBfj_U341ulCSXCcd63B3mWwXhgUGbuf996feGGjVWtAlAq4-kKtoiF6edyhVfS_z_Y8idnRA8Oq0KqZ8Eu9DV74xShtf1Q14QdDM1k39xYk8CAkUCYBRppSDbVRAvLO81be3Jy-0We9GLsxl611-44bjdFNKSsjBFmGzIC7kSiSasSCsOESghhOtQ2ZQPLhH8cwag)

### 3.2 Design Token System (Emerald Precision)

```
Palette Tokens:
  --color-primary:             #005721 / #257037 (Deep Emerald)
  --color-vibrant-emerald:     #60B515 (Success Accent & Progress Fill)
  --color-secondary:           #F3921F (Vibrant Warm Orange for Highlights)
  --color-surface-bg:          #F8FAFC (Slate-50 Clean Page Background)
  --color-surface-card:        #FFFFFF (Crisp White Card Surface)
  --color-outline:             #E2E8F0 (Slate-200 Soft Delimiter)
  --color-text-dark:           #0F172A (Slate-900 High Contrast Text)
  --color-text-muted:          #334155 (Slate-700 Secondary Label Text)
  --color-ink-subtle:          #64748B (Slate-500 Assistive Text)

Typography Tokens (Plus Jakarta Sans):
  Display / Headword:          40px, font-extrabold (800), line-height: 48px, tracking: -0.02em
  Subhead / Meaning:           24px, font-bold (700), line-height: 32px
  Context Example:             16px, font-medium (500), line-height: 24px
  Badges / Meta:               12px, font-bold (700), uppercase tracking: 0.05em
```

### 3.3 3D Flip Card Architecture & CSS
To guarantee 60fps hardware-accelerated 3D flipping across modern browsers (Safari, Chrome, Firefox) without z-index artifacts, use standard CSS 3D transform properties:

```css
/* Container establishing perspective depth */
.flashcard-perspective {
  perspective: 1200px;
}

/* Card wrapper handling rotation transition */
.flashcard-inner {
  position: relative;
  width: 100%;
  min-height: 460px;
  transform-style: preserve-3d;
  transition: transform 0.5s cubic-bezier(0.4, 0, 0.2, 1);
  will-change: transform;
}

.flashcard-inner.is-flipped {
  transform: rotateY(180deg);
}

/* Card faces: front and back */
.flashcard-face {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  backface-visibility: hidden;
  -webkit-backface-visibility: hidden;
  border-radius: 1.5rem; /* rounded-3xl */
}

.flashcard-face-back {
  transform: rotateY(180deg);
}
```

### 3.4 English ↔ Vietnamese Translation Direction Toggle
The card must support bi-directional learning via a toggle pill in the top session controls:
- **Direction 1: `EN → VI` (Standard)**:
  - **Front**: Target English word, phonetic transcription (`/ˈkɒmprəmaɪz/`), part of speech tag (`noun / verb`), CEFR badge (`B2`), US/UK audio pronunciations, and prompt: `Press [Space] to see Vietnamese meaning ↺`.
  - **Back**: Vietnamese primary meaning (*"Sự thoả hiệp, sự nhượng bộ"*), English contextual conversation example with Vietnamese translation, collocations chips (*reach a compromise, make a compromise*), and prompt: `Press [Space] to flip back`.
- **Direction 2: `VI → EN` (Reverse Active Recall)**:
  - **Front**: Vietnamese meaning prominently displayed as headword, grammatical clues, topic context, and prompt: `Recall English word • Press [Space] to reveal ↺`.
  - **Back**: Target English word, phonetics, audio playback (US/UK), contextual example, collocations.

### 3.5 Audio Integration & Equalizer Visualizer
- **Dual Pronunciation**: Separate buttons for `US` and `UK` accents.
- **Equalizer Animation**: Mini 4-bar equalizer that animates during playback:
  ```css
  @keyframes waveBounce {
    0%, 100% { height: 4px; }
    50% { height: 16px; }
  }
  .wave-bar-1 { animation: waveBounce 0.8s ease-in-out infinite 0.1s; }
  .wave-bar-2 { animation: waveBounce 0.8s ease-in-out infinite 0.3s; }
  .wave-bar-3 { animation: waveBounce 0.8s ease-in-out infinite 0.2s; }
  .wave-bar-4 { animation: waveBounce 0.8s ease-in-out infinite 0.4s; }
  ```
- **Fallback**: Native `Audio(url)` with graceful degradation to Web Speech API `SpeechSynthesisUtterance` (`en-US` / `en-GB`).
- **Auto-Play Option**: Toggle switch in ribbon allowing automatic audio playback when advancing to a new card.

### 3.6 Keyboard Navigation Specifications
A global `keydown` event listener attached to `window` (active when focus is not in an `<input>` or `<textarea>`):
- **`Space` or `Enter`**: Toggles card flip (`isFlipped = !isFlipped`), preventing page scroll (`e.preventDefault()`).
- **`ArrowRight`**: Advances to Next word card (or Finish if on last word).
- **`ArrowLeft`**: Returns to Previous word card (if `currentIndex > 0`).
- **`1`, `2`, `3`, `4`**: Triggers Spaced Repetition rating:
  - `1`: **Again** (`< 1 min`)
  - `2`: **Hard** (`10 mins`)
  - `3`: **Good** (`1 day`)
  - `4`: **Easy** (`4 days`)

---

## 4. "Multiple Choice" Practice UI & State Machine

### 4.1 State Machine Diagram

```
                 ┌────────────────────────┐
                 │       UNANSWERED       │◄─────────────────────────┐
                 │ (Options clickable,    │                          │
                 │  Key 1-4/A-D active)   │                          │
                 └───────────┬────────────┘                          │
                             │ User selects option                   │
                             ▼                                       │
                 ┌────────────────────────┐                          │
                 │        ANSWERED        │                          │
                 │ • Highlight Correct    │                          │
                 │ • Highlight Selected   │                          │
                 │ • Lock options         │                          │
                 │ • Reveal Explanation   │                          │
                 │ • Enter key enables    │                          │
                 └───────────┬────────────┘                          │
                             │ User clicks "Next" or presses Enter   │
                             ▼                                       │
                         [Check]                                     │
                        /       \                                    │
    idx + 1 < total    /         \    idx + 1 == total               │
                      ▼           ▼                                  │
              (Advance idx)    ┌────────────────────────┐            │
                    │          │       COMPLETED        │            │
                    └─────────►│ • Summary Score Card   │            │
                               │ • XP Earned & Recap    │            │
                               │ • Back to Topic Detail │            │
                               └────────────────────────┘            │
                                       │ (Try Again)                 │
                                       └─────────────────────────────┘
```

### 4.2 UI Component Hierarchy
1. **Header Ribbon**: Breadcrumbs, Progress counter (`Question 3 of 10`), Segmented progress bar.
2. **Question Card**:
   - Topic tag (`💼 Business`) and Question prompt: *"What is the meaning of [Word] in this context?"*
   - Context sentence card: Highlighted target word in conversation.
   - Sentence Audio button: Plays context sentence audio.
3. **4-Option Grid**:
   - Key indicators: `A`, `B`, `C`, `D` with keyboard hint tags.
   - Dynamic states:
     - *Default*: Border Slate-200, hover border Brand-300, cursor pointer.
     - *Correct Option (when answered)*: Border Emerald-500, background Emerald-50, ring Emerald-200, checkmark icon.
     - *Incorrect Option (if selected)*: Border Rose-400, background Rose-50, ring Rose-200, X icon.
     - *Other unselected options*: Opacity 50%, disabled.
4. **Action & Explanation Drawer**:
   - Appears once answered with explanation text and active "Next Question" button.

---

## 5. "Type the Word" Practice UI & Recall Mechanism

### 5.1 Architecture & Lifecycles
- **Target Prompt**: Meaning and grammatical context given; user must produce the exact word from memory.
- **Persistent Input Autofocus**:
  ```tsx
  const inputRef = React.useRef<HTMLInputElement>(null);

  React.useEffect(() => {
    // Re-focus whenever question index changes
    const timer = setTimeout(() => {
      inputRef.current?.focus();
    }, 50);
    return () => clearTimeout(timer);
  }, [currentQuestion.id]);
  ```
- **Progressive Hint Disclosure System**:
  - **Hint Level 0 (Default)**: Definition and part of speech only.
  - **Hint Level 1 (Length clue)**: Reveals number of letters with letter placeholders (e.g. `_ _ _ _ _ _ _` for 7 letters).
  - **Hint Level 2 (Initial letter)**: Reveals first character (e.g. `c _ _ _ _ _ _`).
  - **Hint Level 3 (Context synonym)**: Reveals synonym or direct clue.
- **Normalization & Tolerant Checking**:
  - Compares `input.trim().toLowerCase()` with `targetWord.trim().toLowerCase()`.
  - Removes accidental trailing punctuation (`.`, `,`, `!`).
- **Feedback Card**:
  - If correct: Emerald celebration badge + phonetic audio.
  - If incorrect: Rose alert displaying user input vs expected word with character comparison, plus definitions and example sentences.

---

## 6. "Fill in the Blank" Practice UI & Sentence Context

### 6.1 Interactive Blank Rendering
Instead of a static `______` string, the sentence renders with an interactive blank token:
- While typing in the answer field, the blank mirrors the input live in real time.
- Dashed border with subtle ocean/emerald highlight (`border-2 border-dashed border-ocean-400 bg-ocean-50`).
- When verified: transitions to solid emerald for correct, or solid rose with strike-through for incorrect.

### 6.2 Grammar Clue Disclosure
- Collapsible *"Need a grammar clue?"* accordion:
  - Contextual note: *"Requires plural noun after 'several financial'"* or *"Infinitive verb needed following 'agreed to'"*.
  - Hidden by default to encourage unassisted recall, expanding on user demand.

### 6.3 Explanation Display & Hybrid AI Flow
- Post-answer view reveals:
  1. Full reconstructed sentence with target word bolded and underlined.
  2. Grammatical rule explanation.
  3. Bilingual sentence translation.
- **Hybrid Data Pipeline Integration**:
  - The frontend expects `sentenceWithBlank`, `correctAnswer`, `grammarContextTip`, and `explanation` in the `PracticeQuestionDto`.
  - If pre-generated in DB, served instantly.
  - If not, backend triggers on-the-fly generation via `AiCoreClient`, saves to DB, and returns question.

---

## 7. Routing & State Flow Integration

```
[Topic Detail: /vocabulary/topics/[id]]
   │
   ├─► Click "Learn Words" ─────► /vocabulary/practice?topic=Business&mode=flashcard
   ├─► Click "Multiple Choice" ──► /vocabulary/practice?topic=Business&mode=multiple-choice
   ├─► Click "Type the Word" ────► /vocabulary/practice?topic=Business&mode=type-word
   └─► Click "Fill in the Blank" ─► /vocabulary/practice?topic=Business&mode=fill-blank
             │
             ▼
   [Practice Page: app/(main)/vocabulary/practice/page.tsx]
             │
             ├─► Fetches questions via useVocabularyPractice(topic)
             ├─► Tracks progress per question
             ├─► On question complete: writes to localStorage:
             │     Key: `parrotalk_mode_progress_${topic}`
             │     Value: { [mode]: { completed, total, status: "completed" } }
             │
             ▼
   [Session Completion Card]
             │
             └─► "Back to Topic Detail" ──► Returns to /vocabulary/topics/[id]
                                           (Badges & Progress bars instantly update!)
```

---

## 8. Implementation Recommendations & Task Breakdown

### Phase 1: Interactive Flashcards Upgrade
1. In `app/globals.css`:
   - Add `.perspective-1000`, `.transform-style-3d`, `.backface-hidden`, and `.rotate-y-180` utilities.
   - Add equalizer `@keyframes waveBounce` and classes `.wave-bar-1` through `.wave-bar-4`.
2. Refactor `LearnWordsCard.tsx`:
   - Implement 3D flip card with front and back faces.
   - Support `direction: "EN_VI" | "VI_EN"`.
   - Incorporate US/UK audio triggers with visualizer waves.
   - Add keyboard navigation helpers (`[Space]` Flip, `[1-4]` Rate).
3. Refactor `LearnWordsSession.tsx`:
   - Map questions dynamically from `PracticeQuestionDto` (or topic words if questions empty).
   - Implement `keydown` window event listener (`Space`, `ArrowLeft`, `ArrowRight`, `1-4`).

### Phase 2: Multiple Choice & Type the Word Polish
1. Enhance `MultipleChoiceCard.tsx` & `MultipleChoiceSession.tsx`:
   - Add keyboard selection for options (`1-4`, `A-D`).
   - Add `Enter` key progression.
   - Set ARIA `role="radiogroup"` and proper tap target minimums.
2. Enhance `TypeWordCard.tsx` & `TypeWordSession.tsx`:
   - Add `inputRef` focus lifecycle across question index changes.
   - Implement 3-stage progressive hint reveal button.
   - Add string normalization for tolerant checking.

### Phase 3: Fill in the Blank & Data Flow Integration
1. Enhance `FillBlankCard.tsx` & `FillBlankSession.tsx`:
   - Mirror typed input live into the sentence blank.
   - Wrap grammar clue in collapsible accordion.
   - Render completed bilingual explanation upon check.
2. Align `useVocabularyPractice`:
   - Pass mode parameter or request sufficient questions per mode to prevent truncation.
   - Persist mode progress to `localStorage` on completion so topic detail badges update seamlessly.
