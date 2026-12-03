# Frontend Logic Review: Vocabulary Topic Progress (`topicMeta.ts` & UI Integration)

**Review Target**: Commit range `5cef74e3183417d11ce7067efea30796d7566606..HEAD`  
**Focus Files**:  
- `parro-talk-frontend/features/vocabulary/lib/topicMeta.ts`
- `parro-talk-frontend/features/vocabulary/types/index.ts`
- Related UI Components & Hooks (`ExploreTopicCard.tsx`, `ExploreTopicGrid.tsx`, `ContinueLearningStrip.tsx`, `TopicProgressCard.tsx`, `TopicSidebar.tsx`, `MyTopicsList.tsx`, `RecommendedTopics.tsx`, `ContinueLearningHero.tsx`, `useTopicsWithProgress.ts`, `useTopicFilters.ts`, `app/(main)/vocabulary/page.tsx`, `app/(main)/vocabulary/topics/[id]/page.tsx`)

---

## 1. Observation

### 1.1 Summary of Frontend Changes in Diff
Between `5cef74e3183417d11ce7067efea30796d7566606` and `HEAD`, commit `38467a464029e837dacb4b773e9ac08da201bcb0` introduced:
1. `parro-talk-frontend/features/vocabulary/types/index.ts`:
   - Added `learnedWordCount?: number;` to `VocabularyTopicDto` (line 7).
   - Added structured sense and practice question interfaces (`StructuredSenseDto`, `StructuredPhrasalVerbDto`, `StructuredIdiomDto`, expanded `PracticeQuestionDto`).
2. `parro-talk-frontend/features/vocabulary/lib/topicMeta.ts`:
   - Created full topic metadata and enrichment logic module (154 lines).
   - Exported `CATEGORIES`, `TINT_CLASSES`, `CEFR_LEVELS`, `CEFR_LABELS`, `topicHref`, `enrichTopic`, and supporting types `TopicCategory`, `Tint`, `TopicStatus`, `TopicWithProgress`.
   - Modified progress calculation to inspect `topic.learnedWordCount`.

### 1.2 Exact Verbatim Code & Observations

#### Observation 1: Missing `id` in Backend DTO vs Frontend `VocabularyTopicDto` Requirement
- **Frontend DTO** (`parro-talk-frontend/features/vocabulary/types/index.ts:1-8`):
  ```typescript
  export interface VocabularyTopicDto {
    id: string; // <-- Declared as required string
    name: string;
    icon: string;
    description?: string;
    wordCount: number;
    learnedWordCount?: number;
  }
  ```
- **Backend DTO** (`parro-talk-backend/src/main/java/com/parrotalk/backend/dto/VocabularyTopicSummaryDto.java:18-23`):
  ```java
  public class VocabularyTopicSummaryDto {
      private String name;
      private Long wordCount;
      private Long learnedWordCount;
      private String description;
      private String icon;
      // No id field exists!
  }
  ```
- **Backend Service** (`parro-talk-backend/src/main/java/com/parrotalk/backend/service/PublicVocabularyService.java:41-49`):
  ```java
  List<Object[]> rawTopics = topicRepository.findTopicsWithCounts();
  return rawTopics.stream()
          .map(row -> VocabularyTopicSummaryDto.builder()
                  .name((String) row[0])
                  .wordCount(((Number) row[1]).longValue())
                  .description("Danh mục từ vựng " + row[0] + " chuẩn IELTS")
                  .icon(getTopicIcon((String) row[0]))
                  .build())
  ```
- **Direct Impact on Frontend Routing & React Keys**:
  - `topicMeta.ts:154`:
    ```typescript
    export const topicHref = (id: string) => `/vocabulary/topics/${id}`;
    ```
  - `ExploreTopicCard.tsx:27`: `<Link href={topicHref(topic.id)}`
  - `ContinueLearningStrip.tsx:35`: `<Link href={topicHref(topic.id)}`
  - `ContinueLearningHero.tsx:48`: `href={topic ? topicHref(topic.id) : "/vocabulary/topics"}`
  - `MyTopicsList.tsx:15`: `href={topicHref(topic.id)}`
  - `RecommendedTopics.tsx:31`: `<Link key={topic.id} href={topicHref(topic.id)}`
  - `ExploreTopicGrid.tsx:44`: `<ExploreTopicCard key={t.id} topic={t} index={i} />`
  - `ContinueLearningStrip.tsx:57`: `<ContinueTopicCard key={t.id} topic={t} />`
  - `MyTopicsList.tsx:67`: `<MyTopicRow key={t.id} topic={t} />`
  At runtime, `topic.id` is `undefined`. Every link renders as `/vocabulary/topics/undefined`, and every list item receives `key={undefined}`.

#### Observation 2: Strict `learned === undefined` vs Backend `null` Serialization
- **Frontend Logic** (`parro-talk-frontend/features/vocabulary/lib/topicMeta.ts:122-136`):
  ```typescript
  let learned = topic.learnedWordCount;
  let progress = 0;
  
  if (learned === undefined) {
    progress = MOCK_PROGRESS_BY_INDEX[index];
    if (progress === undefined) {
      const bucket = h % 6;
      progress = bucket === 0 ? 100 : bucket === 1 ? 20 + (h % 60) : 0;
    }
    learned = Math.round((progress / 100) * topic.wordCount);
  } else {
    progress = topic.wordCount > 0 ? Math.min(100, Math.round((learned / topic.wordCount) * 100)) : 0;
  }
  ```
- **Backend Controller** (`PublicVocabularyController.java:44-59`):
  ```java
  @GetMapping("/topics")
  public ResponseEntity<List<VocabularyTopicSummaryDto>> getTopics(@AuthenticationPrincipal User user) {
      List<VocabularyTopicSummaryDto> topics = publicVocabularyService.getTopics();
      if (user != null) {
          ...
      }
      return ResponseEntity.ok(topics); // When user is null, learnedWordCount is null
  }
  ```
  When an unauthenticated user calls `/vocabulary/topics`, Jackson serializes `learnedWordCount: null`.
  In JavaScript, `null === undefined` evaluates to `false`.
  Consequently, it falls into the `else` branch where `learned` remains `null`.
  In `TopicWithProgress`, `learned` is typed as `number`, but the runtime value is `null`.

#### Observation 3: Missing Clamping for Bounds & Edge Cases
- **Calculation in `topicMeta.ts:133`**:
  `progress = topic.wordCount > 0 ? Math.min(100, Math.round((learned / topic.wordCount) * 100)) : 0;`
  - If `learned < 0` (negative count from corrupted data), `Math.min(100, ...)` does not prevent negative percentage (`progress < 0`).
  - If `learned > topic.wordCount`, `remaining: topic.wordCount - learned` produces negative numbers (e.g., `-2 words remaining`).
  - If `learned === null` (Observation 2), `TopicProgressCard.tsx:64` renders `<span className="text-2xl font-extrabold text-ink-900">{learned}</span>`. Because React skips rendering `null`, the "Learned" stat box is rendered completely blank instead of displaying `0`.

#### Observation 4: Arbitrary / Hardcoded Logic in `topicMeta.ts`
- **Line 148**: `isCurrent: index === 0`
  Every topic list always sets `isCurrent: true` for the 0-th index topic regardless of whether the user has touched it.
  In `VocabularyDashboard` (`app/(main)/vocabulary/page.tsx:25`):
  `const currentTopic = topics.find((t) => t.isCurrent) ?? started[0];`
  This causes the Dashboard "Continue Learning" section to permanently display topic 0, ignoring the user's actual progress in topics 1..N.
- **Lines 115 & 126-130**: `MOCK_PROGRESS_BY_INDEX = [60, 79, 100]` and pseudo-random hash modulo.
  Mock progress is still injected when `learnedWordCount` is absent, producing misleading demo progress for real users.
- **Line 143**: `level: CEFR_LEVELS[1 + (h % 4)]`
  CEFR level is deterministically generated from string hash modulo `1 + (h % 4)` (mapping to indices 1, 2, 3, 4 = A2, B1, B2, C1), meaning A1 and C2 are mathematically unreachable.

#### Observation 5: Missing Null/Undefined Guards in String Helpers
- **Lines 97-109 & 118-120**:
  ```typescript
  function inferCategory(name: string): CategoryMeta {
    const n = name.toLowerCase();
    ...
  }
  const h = hash(topic.id || topic.name);
  const category = inferCategory(topic.name);
  const override = ICON_OVERRIDES.find((o) => topic.name.toLowerCase().includes(o.match));
  ```
  If `topic.name` is undefined or null, `topic.name.toLowerCase()` throws an unhandled `TypeError: Cannot read properties of undefined (reading 'toLowerCase')` which breaks component rendering.

---

## 2. Logic Chain

1. **Premise 1 (DTO Mismatch)**:
   Backend `VocabularyTopicSummaryDto` does not provide an `id` attribute. The backend query `SELECT t.name, COUNT(vs) FROM Topic t...` only returns the topic name and word count.
2. **Inference 1**:
   Frontend TypeScript interface `VocabularyTopicDto` declares `id: string` as non-optional. Because Axios response types are unvalidated type assertions (`axiosInstance.get<VocabularyTopicDto[]>`), the compiler does not flag `topic.id` as potentially undefined.
3. **Inference 2 (Broken Navigation & Keys)**:
   At runtime, `topic.id` is `undefined`. Callers invoke `topicHref(topic.id)` which generates string `/vocabulary/topics/undefined`.
   When a user clicks any topic card across `ExploreTopicGrid`, `MyTopicsList`, or `ContinueLearningHero`, the browser navigates to `/vocabulary/topics/undefined`.
   In `app/(main)/vocabulary/topics/[id]/page.tsx:105-115`, `currentTopic` tries to find a topic matching `"undefined"`, fails, and falls back to `topics[0]`. Thus, clicking ANY topic invariably loads the first topic!
   Concurrently, `key={topic.id}` in all lists assigns `undefined` as the React key, triggering React console warnings and degrading reconciliation performance.
4. **Premise 2 (Null Handling in `enrichTopic`)**:
   When an unauthenticated user views topics, backend controller returns `learnedWordCount: null`.
5. **Inference 3**:
   `topicMeta.ts:124` tests `if (learned === undefined)`. Since `null === undefined` is false in JS, the condition fails. The `else` branch executes: `learned` remains `null`, `TopicWithProgress.learned` holds `null`, and `TopicProgressCard` displays a blank space instead of `0`.
6. **Premise 3 (Unbounded Math)**:
   Neither `progress` nor `remaining` are bounded against edge conditions (`learned < 0` or `learned > wordCount`).
7. **Inference 4**:
   `remaining: topic.wordCount - learned` produces negative numbers if `learned > wordCount`. `progress` can evaluate to negative numbers if `learned < 0`.

---

## 3. Caveats

- **Caveat 1**: The Next.js production build (`next build`) failed during testing due to existing type issues in untracked files (`app/admin/vocabularies/[id]/EditSenseModal.tsx` and `app/admin/vocabularies/[id]/page.tsx`). `topicMeta.ts` itself has 0 compile errors under TypeScript, which makes its runtime type assumptions (`id: string`) more deceptive.
- **Caveat 2**: Backend `PublicVocabularyController.java` is written by a peer backend service. Whether the backend should add `id` to `VocabularyTopicSummaryDto` or frontend should use `topic.name` (slugified) as the route parameter is an architectural decision. However, frontend must immediately support `topic.id || topic.name` to avoid crashing or breaking navigation.
- **Caveat 3**: Mock progress (`MOCK_PROGRESS_BY_INDEX`) appears to have been intended as a temporary placeholder while backend support was being built. Now that backend supports `learnedWordCount`, mock progress should be replaced with real user status (or 0 for guest users).

---

## 4. Conclusion & Itemized Findings

| ID | File & Line | Severity | Category | Description |
|---|---|---|---|---|
| **F-01** | `topicMeta.ts:154`, `types/index.ts:2` | 🔴 **[blocking]** | Runtime Bug / Type Lie | `VocabularyTopicDto.id` does not exist on backend response. `topicHref(topic.id)` navigates to `/vocabulary/topics/undefined`, and all topic cards route to topic 0. |
| **F-02** | `ExploreTopicGrid:44`, `MyTopicsList:67`, `ContinueLearningStrip:57`, `RecommendedTopics:31` | 🔴 **[blocking]** | React Anti-pattern | `key={topic.id}` assigns `key={undefined}` to all rendered cards, breaking React reconciliation and logging duplicate key warnings. |
| **F-03** | `topicMeta.ts:124-134` | 🟡 **[important]** | Edge Case / Type Safety | `learned === undefined` fails to handle `null`. For unauthenticated users, `learned` remains `null`, violating `TopicWithProgress.learned: number` and leaving UI stat boxes blank. |
| **F-04** | `topicMeta.ts:133, 146` | 🟡 **[important]** | Edge Case / Math Bounds | Lack of two-sided clamping: `progress` can be `< 0` if `learned < 0`; `remaining` can be `< 0` if `learned > wordCount`. |
| **F-05** | `topicMeta.ts:148`, `vocabulary/page.tsx:25` | 🟡 **[important]** | UI Logic / Maintainability | `isCurrent: index === 0` hardcodes topic 0 as "Current". Active user learning on other topics is ignored on the Dashboard. |
| **F-06** | `topicMeta.ts:97-109, 120` | 🟢 **[nit]** | Defensive Coding | `topic.name.toLowerCase()` has no null/undefined safety; calling it on malformed data crashes the render cycle. |
| **F-07** | `TopicProgressCard:14-16`, `TopicSidebar:13-16` | 🟢 **[nit]** | Code Duplication | Granular stats calculation (`mastered`, `learning`, `remaining`) is duplicated across multiple components instead of centralized in `topicMeta.ts`. |
| **F-08** | `topicMeta.ts:29-39` | 🎉 **[praise]** | Tailwind / Architecture | Complete literal mapping in `TINT_CLASSES` prevents Tailwind JIT purging issues while keeping clean semantic tints. |
| **F-09** | `useTopicFilters.ts:24` | 🎉 **[praise]** | React 18/19 Performance | Excellent use of `useDeferredValue` for search queries to preserve fluid typing performance during topic filtering. |

---

## 5. Concrete Remediation Proposals

### 5.1 Fix `types/index.ts` & `topicMeta.ts` (Remediation for F-01, F-03, F-04, F-06)

#### Proposed change in `parro-talk-frontend/features/vocabulary/types/index.ts`:
```typescript
export interface VocabularyTopicDto {
  id?: string; // Optional because backend does not provide id
  name: string;
  icon: string;
  description?: string;
  wordCount: number;
  learnedWordCount?: number | null; // Handle explicit null from backend
}
```

#### Proposed change in `parro-talk-frontend/features/vocabulary/lib/topicMeta.ts`:
```typescript
/** Generates clean, URL-safe slug or identifier for a topic */
export function getTopicSlug(topic: { id?: string; name: string } | string): string {
  if (typeof topic === "string") return encodeURIComponent(topic);
  return topic.id || encodeURIComponent(topic.name);
}

export const topicHref = (topicOrId: { id?: string; name: string } | string) => {
  const slug = typeof topicOrId === "string" ? encodeURIComponent(topicOrId) : getTopicSlug(topicOrId);
  return `/vocabulary/topics/${slug}`;
};

export function enrichTopic(
  topic: VocabularyTopicDto,
  index: number = 0,
  activeTopicName?: string
): TopicWithProgress {
  const safeName = topic.name || "Untitled Topic";
  const h = hash(topic.id || safeName);
  const category = inferCategory(safeName);
  const override = ICON_OVERRIDES.find((o) => safeName.toLowerCase().includes(o.match));

  const totalWords = Math.max(0, topic.wordCount || 0);

  // Normalize learned count: if null or undefined, treat as 0 (or mock if intentionally desired)
  let learned: number;
  let progress: number;

  if (topic.learnedWordCount == null) {
    // Unauthenticated or no tracking data yet
    learned = 0;
    progress = 0;
  } else {
    learned = Math.max(0, Math.min(totalWords, topic.learnedWordCount));
    progress = totalWords > 0 ? Math.min(100, Math.max(0, Math.round((learned / totalWords) * 100))) : 0;
  }

  const remaining = Math.max(0, totalWords - learned);
  const status: TopicStatus =
    progress >= 100 ? "completed" : progress > 0 ? "in-progress" : "not-started";

  const isCurrent = activeTopicName
    ? safeName.toLowerCase() === activeTopicName.toLowerCase()
    : status === "in-progress" || index === 0;

  return {
    ...topic,
    id: topic.id || safeName, // Ensure id is always populated for React keys
    name: safeName,
    category: category.label,
    Icon: override?.icon ?? category.icon,
    tint: override?.tint ?? category.tint,
    level: CEFR_LEVELS[1 + (h % 4)],
    progress,
    learned,
    remaining,
    status,
    isCurrent,
  };
}
```

### 5.2 Fix Consumers of `key` & `topicHref` (Remediation for F-01 & F-02)

1. **`ExploreTopicGrid.tsx`**:
   ```tsx
   // Line 44:
   <ExploreTopicCard key={t.id || t.name} topic={t} index={i} />
   ```
2. **`ExploreTopicCard.tsx`**:
   ```tsx
   // Line 27:
   <Link href={topicHref(topic)} ...>
   ```
3. **`ContinueLearningStrip.tsx`**:
   ```tsx
   // Line 35 & Line 57:
   href={topicHref(topic)}
   <ContinueTopicCard key={t.id || t.name} topic={t} />
   ```
4. **`MyTopicsList.tsx`**:
   ```tsx
   // Line 15 & Line 67:
   href={topicHref(topic)}
   <MyTopicRow key={t.id || t.name} topic={t} />
   ```
5. **`RecommendedTopics.tsx`**:
   ```tsx
   // Line 31:
   <Link key={topic.id || topic.name} href={topicHref(topic)} ...>
   ```

---

## 6. Verification Method

### 6.1 Type Check & Unit Verification
1. Run `npx tsc --noEmit` after applying optional typing to `types/index.ts`.
2. Verify `topicHref` accepts both strings and topic objects without producing `undefined` in URLs.

### 6.2 Manual / Runtime Verification
1. Open Vocabulary Dashboard (`/vocabulary`) and check DevTools Network / React tab:
   - Confirm each `<ExploreTopicCard>` and `<MyTopicRow>` possesses a distinct non-empty key (e.g. `"Travel"`, `"Business"`).
   - Click any card: Verify browser navigates to `/vocabulary/topics/Travel` rather than `/vocabulary/topics/undefined`.
   - Verify `/vocabulary/topics/[id]` page resolves and displays the exact clicked topic, not the fallback `topics[0]`.
2. Test unauthenticated state:
   - Clear session/token and fetch `/vocabulary/topics`.
   - Ensure `learned` displays `0` and progress bar shows `0%` without empty `<span/>` elements or console runtime crashes.

### 6.3 Invalidation Conditions
- If the backend adds a UUID `id` to `VocabularyTopicSummaryDto` and guarantees it is never null, `topic.id` may remain required in `VocabularyTopicDto`. However, fallback `topic.id || topic.name` remains safer against partial schema migrations.
