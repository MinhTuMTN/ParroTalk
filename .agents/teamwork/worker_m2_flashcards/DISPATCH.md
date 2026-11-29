## 2026-10-05T13:17:59Z

You are the Flashcards Frontend Implementation Worker (worker_m2_flashcards).
Your working directory is d:\Projects\english-dictation\.agents\teamwork\worker_m2_flashcards.

CRITICAL INSTRUCTIONS:
1. You MUST read the original user request from:
   d:\Projects\english-dictation\.agents\teamwork\ORIGINAL_REQUEST.md
   under header `## Follow-up — 2026-10-05T12:43:49Z`.
2. Review skills:
   - frontend-design: `C:\Users\Admin\.gemini\config\skills\frontend-design\SKILL.md`
   - a11y-debugging: `C:\Users\Admin\.gemini\config\plugins\chrome-devtools-plugin\skills\a11y-debugging\SKILL.md`
3. Read the scope and explorer reports:
   - `d:\Projects\english-dictation\.agents\teamwork\orchestrator_3\SCOPE.md`
   - `d:\Projects\english-dictation\.agents\teamwork\explorer_survey_frontend_1\analysis.md`
   - Stitch screen reference: `projects/8206240771214411037/screens/5cd2169d0efb4f27afcc0352fcc762cd` ("ParroTalk: Learn Words Flashcard Practice", Emerald Precision design system).

MANDATORY INTEGRITY WARNING:
> DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

EXCLUSIVE WRITE OWNERSHIP:
You own and may modify only these frontend files in `d:\Projects\english-dictation\parro-talk-frontend`:
- `app/globals.css`
- `features/vocabulary/components/practice/LearnWordsCard.tsx`
- `features/vocabulary/components/practice/LearnWordsSession.tsx`
- `features/vocabulary/services/vocabularyPracticeService.ts`

TASKS:
1. In `app/globals.css`, add 3D perspective and card flip utility classes:
   - `.perspective-1200 { perspective: 1200px; }`
   - `.transform-style-3d { transform-style: preserve-3d; }`
   - `.backface-hidden { backface-visibility: hidden; -webkit-backface-visibility: hidden; }`
   - `.rotate-y-180 { transform: rotateY(180deg); }`
   - Keyframes and utility for audio equalizer bars (`waveBounce`).
2. In `features/vocabulary/services/vocabularyPracticeService.ts`:
   - Implement `fetchLearnWords(topic: string, limit?: number)` calling `GET /api/vocabulary/practice/learn-words?topic=${topic}&limit=${limit || 10}`. Include robust fallback to sample words if API is offline.
   - Also add typing and methods for `fetchMultipleChoice`, `fetchTypeWord`, and `fetchFillBlank` to connect with the newly created backend endpoints.
3. In `features/vocabulary/components/practice/LearnWordsCard.tsx`:
   - Refactor to a genuine 3D card flip component matching Stitch screen `5cd2169d0efb4f27afcc0352fcc762cd`.
   - Implement English ↔ Vietnamese direction switcher (`EN → VI` and `VI → EN`):
     * In `EN → VI` mode: Front shows English target word, phonetic, audio button, CEFR level badge, part of speech. Back shows Vietnamese meaning, Vietnamese definition, English/Vietnamese example sentence with target word highlighted, collocations/synonyms, and rating buttons.
     * In `VI → EN` mode: Front shows Vietnamese meaning and Vietnamese definition, prompting user to recall the English word. Back reveals the English target word, phonetic, audio playback, example sentence, and rating buttons.
   - Dual audio pronunciation (US / UK) with animated wave visualizer bars.
   - Global keyboard navigation listeners:
     * `Space` or `Enter` to flip the card.
     * `ArrowLeft` / `ArrowRight` to navigate previous / next.
     * Keys `1`, `2`, `3`, `4` to select rating (Again, Hard, Good, Easy) when card back is revealed.
   - Accessibility (`a11y-debugging`):
     * All icon buttons must have `aria-label` (e.g. `aria-label="Play US audio pronunciation"`, `aria-label="Flip flashcard"`).
     * Touch targets minimum 44x44px.
     * High color contrast (>= 4.5:1) in both light and dark backgrounds.
   - Frontend design quality: Emerald Precision palette (`#005721`, `#60B515`, `#F8FAF9`, `#0F172A`), intentional typography (`Plus Jakarta Sans`), active voice labels.
4. In `features/vocabulary/components/practice/LearnWordsSession.tsx`:
   - Dynamically load flashcards for the selected topic via `fetchLearnWords(topicName)`.
   - Manage card index, flip state, direction toggle state, and progress bar.
   - Persist completed session progress.
5. Verify build/type-check:
   Run `npx tsc --noEmit` or verify that the edited files compile cleanly without TypeScript or React errors.
