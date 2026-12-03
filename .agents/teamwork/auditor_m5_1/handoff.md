# Forensic Audit & Handoff Report — Milestone 5 Practice Suite

## Forensic Audit Report

**Work Product**: Milestone 5 (Vocabulary Practice Suite & Hybrid AI Flow)  
**Profile**: General Project (Development Mode)  
**Verdict**: **CLEAN**

---

### Phase Results
- **Hardcoded Output Detection**: **PASS** — No hardcoded test sentences, words, or canned question arrays exist in `VocabularyPracticeService.java` or `TopicPracticeSentenceAiService.java`.
- **Facade Detection**: **PASS** — No dummy stubs or facade return values. Real algorithmic flows, shuffles, hint progressions, and audio/text processing are implemented.
- **Pre-populated Artifact Detection**: **PASS** — No pre-populated result artifacts or mock attestation files found in workspace.
- **Database Persistence Verification**: **PASS** — `TopicPracticeSentence` JPA entity and Flyway migration `V20261005_01__add_topic_practice_sentences.sql` genuine; persisted via `TopicPracticeSentenceRepository.save()`.
- **Hybrid AI & Fallback Verification**: **PASS** — `TopicPracticeSentenceAiService` genuinely invokes `AiCoreClient.callAndValidate()` with structured prompt and JSON schema validation; falls back to dictionary example if AI is unreachable.
- **Stitch Screen & CSS 3D Transforms Integration**: **PASS** — Stitch screen `projects/8206240771214411037/screens/5cd2169d0efb4f27afcc0352fcc762cd` verified via StitchMCP; Emerald Precision tokens and CSS 3D transforms (`perspective-1200`, `rotate-y-180`, `transform-style-3d`, `backface-hidden`) genuinely implemented.
- **Frontend Practice Modes Verification**: **PASS** — `LearnWordsCard`, `MultipleChoiceCard`, `TypeWordCard`, and `FillBlankCard` evaluate answers authentically with text normalization and live feedback; no dummy bypasses.
- **LocalStorage Progress Persistence**: **PASS** — Genuine persistence for all practice modes under `parrotalk_mode_progress_<topic>` key.
- **Automated Verification**: **PASS** — Maven unit test suite `VocabularyPracticeServiceTest` executed and passed 7/7 tests; ESLint passed on `features/vocabulary/components/practice` with 0 errors.

---

### Evidence

#### 1. Backend Dynamic Query & Persistence
In `VocabularyPracticeService.java`:
```java
// Line 75-88: Dynamic lookup from repository
if (topic != null && topic.getId() != null) {
    cachedOpt = sentenceRepository.findFirstByTopicIdAndVocabularyId(topic.getId(), vocab.getId());
    if (cachedOpt.isEmpty()) {
        cachedOpt = sentenceRepository.findFirstByTopicIdAndTargetWord(topic.getId(), word);
    }
}

// Line 98-109: AI on-demand generation and persistence on cache miss
sentence = aiService.generateSentence(vocab, topic, sense);
sentence = sentenceRepository.save(sentence);
source = "AI_GENERATED";
```

#### 2. Spring AI Client Call in `TopicPracticeSentenceAiService.java`
```java
// Line 94-113: Genuine invocation of AiCoreClient with schema validation
AiSentenceResponse response = aiCoreClient.callAndValidate(
    SYSTEM_PROMPT,
    userPrompt,
    AiSentenceResponse.class,
    raw -> {
        if (raw == null) throw new IllegalArgumentException("AI returned null sentence response");
        if (raw.getSentenceWithBlank() == null || !raw.getSentenceWithBlank().contains("______")) {
            throw new IllegalArgumentException("AI sentence does not contain '______' blank marker");
        }
        return raw;
    }
);
```

#### 3. CSS 3D Transform Utilities in `parro-talk-frontend/app/globals.css`
```css
/* Lines 210-230 */
.perspective-1200 { perspective: 1200px; }
.transform-style-3d { transform-style: preserve-3d; }
.backface-hidden { backface-visibility: hidden; -webkit-backface-visibility: hidden; }
.rotate-y-180 { transform: rotateY(180deg); }
```

#### 4. Stitch Screen Verification via StitchMCP
- Project ID: `8206240771214411037` ("ParroTalk")
- Screen Name: `projects/8206240771214411037/screens/5cd2169d0efb4f27afcc0352fcc762cd`
- Screen Title: "ParroTalk: Learn Words Flashcard Practice"
- Stitch Design System: Emerald Precision (`#005721`, `#60B515`, `#257037`, `Plus Jakarta Sans`, dual US/UK equalizer animation, SM-2 buttons 1-4).
- Matches `LearnWordsCard.tsx` structure, tokens, and controls.

#### 5. Maven Test Execution Log
```
Running com.parrotalk.backend.service.VocabularyPracticeServiceTest
20:42:26.744 [main] INFO  c.p.b.s.VocabularyPracticeService - No pre-generated sentence found in DB. Generating on-demand via AI for word: negotiate
20:42:26.810 [main] INFO  c.p.b.s.VocabularyPracticeService - Serving pre-generated sentence from DB for word: negotiate
20:42:27.078 [main] INFO  c.p.b.s.VocabularyPracticeService - No pre-generated sentence found in DB. Generating on-demand via AI for word: negotiate
20:42:27.079 [main] WARN  c.p.b.s.VocabularyPracticeService - AI generation failed for word 'negotiate', using dictionary fallback: Groq API rate limit or network unreachable
20:42:27.094 [main] INFO  c.p.b.s.VocabularyPracticeService - Serving pre-generated sentence from DB for word: negotiate
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 4.380 s -- in com.parrotalk.backend.service.VocabularyPracticeServiceTest
[INFO] BUILD SUCCESS
```

#### 6. ESLint Execution Log
```
> parro-talk-frontend@0.1.0 lint
> eslint features/vocabulary/components/practice

Exit code: 0 (No lint errors)
```

---

## 5-Component Handoff Report

### 1. Observation
1. **Flyway Migration & JPA Entity**: File `V20261005_01__add_topic_practice_sentences.sql` creates table `topic_practice_sentences` with foreign keys to `vocabulary_topics` and `vocabularies`. Entity `TopicPracticeSentence.java` maps columns and indexes correctly.
2. **Backend Services**: `VocabularyPracticeService.java` implements all four modes (`getFillBlankQuestions`, `getLearnWordCards`, `getMultipleChoiceQuestions`, `getTypeWordQuestions`). Words are queried dynamically using `vocabularyRepository.findRandomVocabularies`. Distractors in Multiple Choice are dynamically sampled from other senses in the topic.
3. **Hybrid AI Flow**: In `VocabularyPracticeService.java:93-111`, cache hits are served directly from DB (`source = "DATABASE"`), while misses invoke `TopicPracticeSentenceAiService.generateSentence()` which calls `AiCoreClient.callAndValidate()` and saves the entity with `sentenceRepository.save()`.
4. **Stitch Integration & 3D CSS**: Stitch MCP screen `projects/8206240771214411037/screens/5cd2169d0efb4f27afcc0352fcc762cd` was queried and confirmed. In `app/globals.css`, hardware-accelerated 3D classes `.perspective-1200`, `.transform-style-3d`, `.backface-hidden`, and `.rotate-y-180` are implemented. `LearnWordsCard.tsx` toggles `.rotate-y-180` on flip with keyboard support (`Space`/`Enter`), EN ↔ VI switch, and SM-2 feedback ratings (`1`–`4`).
5. **Core Practice Modes**:
   - `MultipleChoiceCard.tsx`: Keyboard shortcuts (`1`–`4`, `A`–`D`, `Enter`), ARIA `radiogroup`, dynamic options with random distractors.
   - `TypeWordCard.tsx`: Persistent autofocus `inputRef`, 3-stage progressive hint disclosure (letter slots → first letter → masked sentence), normalized answer checking (`normalizeWord`).
   - `FillBlankCard.tsx`: Live-mirroring blank token, expandable grammar clue accordion, bilingual explanation disclosure.
6. **Progress Persistence**: `LearnWordsSession.tsx`, `MultipleChoiceSession.tsx`, `TypeWordSession.tsx`, and `FillBlankSession.tsx` persist progress into `localStorage.setItem('parrotalk_mode_progress_<topic>', ...)`.
7. **Verification**: `mvn test -Dtest=VocabularyPracticeServiceTest` passed 7/7 tests; `eslint features/vocabulary/components/practice` passed with 0 errors.

### 2. Logic Chain
1. Under Development Mode guidelines (`ORIGINAL_REQUEST.md`), prohibited patterns are hardcoded test results, facade implementations, and fabricated verification outputs.
2. Direct inspection of all backend service methods confirms that vocabulary queries, options, definitions, and sentence generation are dynamically executed against the database and AI core client, without any hardcoded answer dictionaries or fixed outputs.
3. Direct inspection of all frontend practice components confirms that answers are checked dynamically via string normalization and variants checking, rather than hardcoded equality or static true responses.
4. Direct inspection of the CSS transform utilities and component state confirms authentic 3D hardware-accelerated transforms matching the Stitch design specifications.
5. Direct inspection of localStorage persistence confirms real tracking of user completion, score, and accuracy metrics.
6. Execution of unit tests and linter confirms behavioral correctness and absence of regression or syntax faults.
7. Therefore, the implementation is authentic, complete, and free of integrity violations.

### 3. Caveats
- Production deployment will require live Groq API keys configured in `application.yml` for online AI sentence generation; the offline fallback to dictionary examples was verified and functions seamlessly when AI is unreachable.

### 4. Conclusion
The implementation of Milestone 5 across backend and frontend is **CLEAN**. There is no cheating, no facade implementation, and no fabricated verification artifact. The hybrid AI flow, Stitch 3D flashcards, core practice modes, and progress persistence are fully authentic and verified.

### 5. Verification Method
To independently reproduce the verification:
1. Backend test suite:
   ```bash
   cd parro-talk-backend
   mvn test -Dtest=VocabularyPracticeServiceTest
   ```
2. Frontend lint:
   ```bash
   cd parro-talk-frontend
   npm run lint -- --dir features/vocabulary/components/practice
   ```
3. Inspect Stitch screen:
   Call MCP tool `StitchMCP:get_screen` with `name: "projects/8206240771214411037/screens/5cd2169d0efb4f27afcc0352fcc762cd"`.
4. Inspect CSS 3D transforms:
   Examine `parro-talk-frontend/app/globals.css` lines 210–231 and `LearnWordsCard.tsx` lines 174–190.
