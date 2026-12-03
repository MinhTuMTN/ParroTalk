# Frontend Code Review: Topic Detail Page & Progress Integration

**Target Diff**: `9391578..HEAD`  
**Primary Files Evaluated**:
- `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`
- `parro-talk-frontend/features/vocabulary/services/api.ts`
- `parro-talk-frontend/features/vocabulary/components/topic-detail/*` (`TopicDetailHero.tsx`, `TopicProgressCard.tsx`, `RecommendedLearningCard.tsx`, `DifferentWaysToLearn.tsx`, `SmartReviewCard.tsx`, `TopicWordList.tsx`, `TopicSidebar.tsx`)
- `parro-talk-frontend/features/vocabulary/lib/topicMeta.ts`

---

## 1. Observation

### Observation 1: Type Erasure via `any` Masks Missing Enrichment and Triggers Runtime Crash
- **File**: `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`
  - Lines 23:
    ```tsx
    const [topicData, setTopicData] = useState<any>(null);
    ```
  - Lines 31–32:
    ```tsx
    api.getTopicSummary(topicId)
       .then(res => { if (active) setTopicData(res); })
    ```
  - Lines 109–114, 155:
    ```tsx
    <TopicDetailHero topic={topicData} />
    <TopicProgressCard topic={topicData} />
    <RecommendedLearningCard topic={topicData} nextWord={nextWordToLearn} />
    <DifferentWaysToLearn topic={topicData} />
    <SmartReviewCard topic={topicData} />
    ...
    <TopicSidebar topic={topicData} nextWord={nextWordToLearn} />
    ```
- **File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/dto/VocabularyTopicSummaryDto.java`
  - Lines 18–24:
    ```java
    private java.util.UUID id;
    private String name;
    private Long wordCount;
    private Long learnedWordCount;
    private String description;
    private String icon;
    ```
- **File**: `parro-talk-frontend/features/vocabulary/lib/topicMeta.ts`
  - Lines 85–95, 117–150:
    ```tsx
    export interface TopicWithProgress extends VocabularyTopicDto {
      category: TopicCategory;
      Icon: LucideIcon;
      tint: Tint;
      level: CefrLevel;
      progress: number; // 0 – 100
      learned: number;
      remaining: number;
      status: TopicStatus;
      isCurrent: boolean;
    }
    export function enrichTopic(topic: VocabularyTopicDto, index: number): TopicWithProgress { ... }
    ```
- **Child Components consuming `topicData`**:
  - `TopicDetailHero.tsx:8`: `interface Props { topic: TopicWithProgress; }`
  - `TopicDetailHero.tsx:35`: `{topic.category.toUpperCase()} · WORDS FOR YOUR WORLD`
  - `TopicProgressCard.tsx:13–16`:
    ```tsx
    const learned = topic.learned;
    const mastered = Math.min(learned, Math.round(learned * 0.67));
    const currentlyLearning = learned - mastered;
    const remaining = Math.max(0, total - learned);
    ```
  - `SmartReviewCard.tsx:12`:
    ```tsx
    const wordsNeedingPractice = Math.max(4, Math.round(topic.learned * 0.45));
    ```
  - `TopicSidebar.tsx:13–16`:
    ```tsx
    const learned = topic.learned;
    const mastered = Math.min(learned, Math.round(learned * 0.67));
    const learning = learned - mastered;
    const newCount = Math.max(0, total - learned);
    ```

### Observation 2: Cleanup Function Discarded by Retry Button and Out-of-Order Overwrite
- **File**: `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`
  - Lines 27–38:
    ```tsx
    const fetchTopic = useCallback(() => {
      let active = true;
      setTopicLoading(true);
      setTopicError(null);
      api.getTopicSummary(topicId)
         .then(res => { if (active) setTopicData(res); })
         .catch(err => { if (active) setTopicError(err?.response?.status === 404 ? 'not-found' : 'error'); })
         .finally(() => { if (active) setTopicLoading(false); });
      return () => { active = false; };
    }, [topicId]);

    useEffect(() => fetchTopic(), [fetchTopic]);
    ```
  - Line 88:
    ```tsx
    <button onClick={() => fetchTopic()} className="px-4 py-2 bg-brand-500 text-white rounded-lg hover:bg-brand-600 transition-colors">Retry</button>
    ```
  - Lines 46–57:
    ```tsx
    const fetchWords = useCallback(() => {
      let active = true;
      setWordsLoading(true);
      setWordsError(null);
      api.getTopicWords(topicId, { page, size })
         .then(res => { if (active) setWordsData(res); })
         .catch(err => { if (active) setWordsError(true); })
         .finally(() => { if (active) setWordsLoading(false); });
      return () => { active = false; };
    }, [topicId, page, size]);

    useEffect(() => fetchWords(), [fetchWords]);
    ```
  - Line 120:
    ```tsx
    <button onClick={() => fetchWords()} className="text-sm font-semibold underline">Retry</button>
    ```

### Observation 3: Missing `AbortController` in API Calls
- **File**: `parro-talk-frontend/features/vocabulary/services/api.ts`
  - Lines 42–49:
    ```ts
    export const getTopicSummary = async (id: string): Promise<any> => {
      const { data } = await axiosInstance.get(`/vocabulary/topics/${id}`);
      return data;
    };

    export const getTopicWords = async (id: string, params?: { page?: number; size?: number }): Promise<any> => {
      const { data } = await axiosInstance.get(`/vocabulary/topics/${id}/words`, { params });
      return data;
    };
    ```

### Observation 4: Missing Pagination Reset upon `topicId` Route Transition
- **File**: `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`
  - Lines 19–21:
    ```tsx
    const params = useParams();
    const rawId = Array.isArray(params.id) ? params.id[0] : params.id;
    const topicId = decodeURIComponent(rawId || "");
    ```
  - Line 40:
    ```tsx
    const [page, setPage] = useState(0);
    ```
  - Lines 46–55:
    `fetchWords` depends on `[topicId, page, size]`. No code resets `page` to `0` when `topicId` changes.
  - Lines 134–144:
    ```tsx
    <span className="text-sm text-ink-600 min-w-[5rem] text-center font-medium">
      {wordsData?.totalPages ? `Page ${page + 1} / ${wordsData.totalPages}` : '...'}
    </span>
    <button 
      onClick={() => setPage(p => p + 1)} 
      disabled={page >= (wordsData?.totalPages || 1) - 1 || wordsLoading} 
      className="px-3 py-1 rounded bg-ink-50 text-ink-700 disabled:opacity-40 hover:bg-ink-100 transition-colors text-sm font-medium border border-ink-200"
    >
      Next
    </button>
    ```

### Observation 5: Retaining Stale Words on Subsequent Request Errors
- **File**: `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`
  - Lines 48–53:
    ```tsx
    setWordsLoading(true);
    setWordsError(null);
    api.getTopicWords(topicId, { page, size })
       .then(res => { if (active) setWordsData(res); })
       .catch(err => { if (active) setWordsError(true); })
       .finally(() => { if (active) setWordsLoading(false); });
    ```
  `wordsData` is not cleared on error or when fetching a new topic.

### Observation 6: Unmanaged HTML5 `Audio` Playback in Word List
- **File**: `parro-talk-frontend/features/vocabulary/components/topic-detail/TopicWordList.tsx`
  - Lines 28–40:
    ```tsx
    setPlayingId(word.id);
    if (word.audioUsUrl || word.audioUkUrl) {
      const audio = new Audio(word.audioUsUrl || word.audioUkUrl);
      audio.onended = () => setPlayingId(null);
      audio.onerror = () => { fallbackSpeech(word.word); };
      audio.play().catch(() => fallbackSpeech(word.word));
    } else {
      fallbackSpeech(word.word);
    }
    ```

---

## 2. Logic Chain

### 2.1 Runtime Crash and NaN Display Breakdown (Derived from Observation 1)
1. Backend `VocabularyTopicService.getTopicSummary` returns `VocabularyTopicSummaryDto` consisting solely of raw topic fields (`id`, `name`, `wordCount`, `learnedWordCount`, `description`, `icon`).
2. `page.tsx:23` uses `useState<any>(null)`, disabling TypeScript type checking.
3. When the promise resolves (`page.tsx:32`), it stores raw `res` directly into `topicData` without calling `enrichTopic(res, 0)` from `topicMeta.ts`.
4. `page.tsx:109` passes `topicData` into `TopicDetailHero`.
5. In `TopicDetailHero.tsx:35`, `{topic.category.toUpperCase()}` attempts to call `.toUpperCase()` on `undefined`.
6. **Result**: JavaScript runtime throws `TypeError: Cannot read properties of undefined (reading 'toUpperCase')`, crashing the entire React tree.
7. Even if line 35 were guarded, `topic.learned` is undefined (backend field is `learnedWordCount`). In `TopicProgressCard`, `TopicSidebar`, and `SmartReviewCard`, evaluating `Math.round(undefined * 0.67)` produces `NaN`, leading to corrupted UI copy (`"NaN Learned"`, `"NaN Mastered"`, `"NaN words need more practice"`).

### 2.2 Race Condition & Discarded Cleanup on Retry (Derived from Observation 2)
1. In `page.tsx:27–38`, `fetchTopic` returns a closure `() => { active = false; }`.
2. When called inside `useEffect(() => fetchTopic(), [fetchTopic])`, React stores this cleanup function for component unmount or `topicId` change.
3. However, when the user clicks "Retry" (`page.tsx:88`), `onClick={() => fetchTopic()}` invokes `fetchTopic()`. The returned cleanup function is completely discarded by the `onClick` handler.
4. If the user clicks "Retry" multiple times or clicks "Retry" and quickly navigates back:
   - Each click spawns an independent request with `active = true`.
   - None of those retry closures are tracked or cancelled.
   - Slower earlier requests can resolve after faster newer requests, overwriting state.
   - If the component unmounts while the retry request is in flight, `setTopicData(res)` or `setTopicLoading(false)` executes against an unmounted component, generating React warnings and potential memory leaks.

### 2.3 Network Inefficiency from Missing AbortController (Derived from Observation 3)
1. While `active = false` prevents `setState` upon unmount, it does NOT abort the underlying network connection.
2. In `parro-talk-frontend/features/vocabulary/services/api.ts:42–49`, `axiosInstance.get` does not receive an `AbortSignal`.
3. When navigating rapidly between topics, multiple requests for topic summaries and 30-word pages continue downloading over the wire, wasting client bandwidth and keeping backend connection threads occupied.

### 2.4 Pagination Desynchronization on Topic Change (Derived from Observation 4)
1. `page` state is initialized to `0` and tracked independently of `topicId`.
2. If a user views page 3 (`page = 3`) on Topic A, and navigates to Topic B (which has only 1 page, 15 words):
   - `page` remains `3`.
   - `fetchWords` issues `api.getTopicWords(Topic B, { page: 3, size: 30 })`.
   - Backend returns `content: []`, `totalPages: 1`.
   - UI renders `Page 4 / 1` and `"No words found for this topic yet"`. The user cannot view Topic B's words without manually clicking "Prev" multiple times.

### 2.5 Stale Word List on Fetch Failure (Derived from Observation 5)
1. `fetchWords` sets `setWordsLoading(true)` and `setWordsError(null)`, but leaves `wordsData` untouched.
2. If the user was on page 1 and navigates to page 2, and page 2 fails:
   - `setWordsError(true)` fires.
   - The UI shows `"Failed to load words."` alongside page 1's words underneath.

### 2.6 Audio Concurrency and Leaks in TopicWordList (Derived from Observation 6)
1. Every audio play creates an independent `new Audio()` object.
2. If the user clicks audio buttons for multiple words in rapid succession, both audio elements play simultaneously.
3. When the first audio element finishes, its `audio.onended` handler triggers `setPlayingId(null)`, resetting the playing state icon even while the second word's audio is still playing.

---

## 3. Caveats
1. **Mock Fallback in `enrichTopic`**: When `learnedWordCount` is null (e.g. unauthenticated guest user), `enrichTopic` generates deterministic mock progress based on topic hash. This matches the behavior of the topics catalog page (`useTopicsWithProgress`), but backend support for guest session progress is absent.
2. **Backend UUID Requirement**: The backend controller parameter is `@PathVariable UUID id`. If a user enters a slug or name in the URL (e.g. `/vocabulary/topics/travel`), Spring Boot responds with HTTP 400 (`MethodArgumentTypeMismatchException`) rather than 404. In `page.tsx`, non-404 responses are categorized as generic errors rather than "Not Found".

---

## 4. Conclusion

### Severity Categorization of Issues

#### 🔴 `[blocking]`
1. **Type Bypassing and Missing `enrichTopic` Call**: `topicData` is set to raw `VocabularyTopicSummaryDto` without calling `enrichTopic(res, 0)`. Causes immediate runtime crash `TypeError: Cannot read properties of undefined (reading 'toUpperCase')` in `TopicDetailHero:35` and renders `NaN` throughout `TopicProgressCard`, `TopicSidebar`, and `SmartReviewCard`.

#### 🟡 `[important]`
2. **Race Conditions on Manual Retry**: `fetchTopic` and `fetchWords` return cleanup functions that are dropped by `onClick` handlers. Rapid retries can resolve out of order and update state on unmounted components.
3. **No Request Cancellation (`AbortController`)**: API requests in `api.ts` and `page.tsx` do not support or pass `AbortSignal`, wasting bandwidth on route changes.
4. **Stale Pagination on Route Changes**: `page` is not reset to `0` when `topicId` changes, causing out-of-bounds page requests (`Page 4 / 1`) and empty word lists on shorter topics.
5. **Stale Data Display on Error**: `wordsData` is not cleared when a subsequent page fetch fails.

#### 🟢 `[nit]`
6. **Hardcoded Prototype Text**: `"Itinerary"` and `"& planning your trip"` are hardcoded in `page.tsx:102`, `RecommendedLearningCard:73`, and `TopicSidebar:42`, even for non-travel topics.
7. **Audio Concurrency in `TopicWordList`**: Concurrent playback and overlapping state transitions due to missing `audioRef`.
8. **Double Slicing vs. Pagination**: `TopicWordList` internally limits display to 6 words (`showAll` toggle) despite the parent page providing 30-word pagination.

#### 🎉 `[praise]`
9. **Component Modularization**: Excellent breakdown of UI cards (`TopicDetailHero`, `TopicProgressCard`, `RecommendedLearningCard`, `DifferentWaysToLearn`, `SmartReviewCard`, `TopicSidebar`, `TopicWordList`).
10. **Granular Loading & Error Feedback**: Good separation of full-page loading skeleton, dedicated 404 view, and contextual inline error banner with retry.

---

### Concrete Actionable Fixes

#### Fix 1: Update API Signatures to Support `AbortSignal` and Typed Responses (`api.ts`)
```ts
// In parro-talk-frontend/features/vocabulary/services/api.ts
import type { VocabularyTopicDto, VocabularySummaryDto } from "../types";

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface TopicWordItemDto extends VocabularySummaryDto {
  status?: string | null;
}

export const getTopicSummary = async (
  id: string,
  config?: { signal?: AbortSignal }
): Promise<VocabularyTopicDto> => {
  const { data } = await axiosInstance.get(`/vocabulary/topics/${id}`, config);
  return data;
};

export const getTopicWords = async (
  id: string,
  params?: { page?: number; size?: number },
  config?: { signal?: AbortSignal }
): Promise<PageResponse<TopicWordItemDto>> => {
  const { data } = await axiosInstance.get(`/vocabulary/topics/${id}/words`, {
    ...config,
    params,
  });
  return data;
};
```

#### Fix 2: Refactor State, Enrichment, AbortController, and Pagination Reset (`page.tsx`)
```tsx
"use client";

import React, { useEffect, useState, useMemo, useCallback } from "react";
import { useParams } from "next/navigation";
import {
  TopicDetailHero,
  TopicProgressCard,
  RecommendedLearningCard,
  DifferentWaysToLearn,
  SmartReviewCard,
  TopicWordList,
  TopicSidebar,
  type WordItemWithStatus,
} from "@/features/vocabulary/components/topic-detail";
import { FooterNote } from "@/features/vocabulary/components/shared";
import { enrichTopic, type TopicWithProgress } from "@/features/vocabulary/lib/topicMeta";
import * as api from "@/features/vocabulary/services/api";

export default function TopicDetailPage() {
  const params = useParams();
  const rawId = Array.isArray(params.id) ? params.id[0] : params.id;
  const topicId = decodeURIComponent(rawId || "");

  const [topicData, setTopicData] = useState<TopicWithProgress | null>(null);
  const [topicLoading, setTopicLoading] = useState(true);
  const [topicError, setTopicError] = useState<'not-found' | 'error' | null>(null);
  const [retryTopicTrigger, setRetryTopicTrigger] = useState(0);

  const [page, setPage] = useState(0);
  const size = 30;
  const [wordsData, setWordsData] = useState<api.PageResponse<api.TopicWordItemDto> | null>(null);
  const [wordsLoading, setWordsLoading] = useState(true);
  const [wordsError, setWordsError] = useState(false);
  const [retryWordsTrigger, setRetryWordsTrigger] = useState(0);

  // Reset page to 0 and clear words data whenever topicId changes
  useEffect(() => {
    setPage(0);
    setWordsData(null);
  }, [topicId]);

  // Fetch Topic Summary with AbortController
  useEffect(() => {
    if (!topicId) return;

    const controller = new AbortController();
    setTopicLoading(true);
    setTopicError(null);

    api.getTopicSummary(topicId, { signal: controller.signal })
      .then(res => {
        setTopicData(enrichTopic(res, 0));
      })
      .catch(err => {
        if (err.name === 'CanceledError' || err.name === 'AbortError') return;
        setTopicError(err?.response?.status === 404 ? 'not-found' : 'error');
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setTopicLoading(false);
        }
      });

    return () => {
      controller.abort();
    };
  }, [topicId, retryTopicTrigger]);

  // Fetch Topic Words with AbortController
  useEffect(() => {
    if (!topicId) return;

    const controller = new AbortController();
    setWordsLoading(true);
    setWordsError(false);

    api.getTopicWords(topicId, { page, size }, { signal: controller.signal })
      .then(res => {
        setWordsData(res);
      })
      .catch(err => {
        if (err.name === 'CanceledError' || err.name === 'AbortError') return;
        setWordsError(true);
        setWordsData(null);
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setWordsLoading(false);
        }
      });

    return () => {
      controller.abort();
    };
  }, [topicId, page, size, retryWordsTrigger]);

  const handleRetryTopic = useCallback(() => {
    setRetryTopicTrigger(c => c + 1);
  }, []);

  const handleRetryWords = useCallback(() => {
    setRetryWordsTrigger(c => c + 1);
  }, []);

  if (topicLoading) {
    return (
      <div className="min-h-screen bg-ink-50 p-8 flex items-center justify-center">
        <div className="text-center space-y-3" role="status" aria-label="Loading topic details">
          <div className="w-10 h-10 border-3 border-brand-500 border-t-transparent rounded-full animate-spin mx-auto" />
          <p className="text-sm font-semibold text-ink-500">Loading topic details…</p>
        </div>
      </div>
    );
  }

  if (topicError === 'not-found') {
    return (
      <div className="min-h-screen bg-ink-50 p-8 flex items-center justify-center">
        <div className="text-center space-y-4 max-w-md">
          <h1 className="text-3xl font-bold text-ink-900">Topic Not Found</h1>
          <p className="text-ink-600">The topic you are looking for does not exist or has been removed.</p>
          <button type="button" onClick={() => window.history.back()} className="px-4 py-2 bg-brand-500 text-white rounded-lg hover:bg-brand-600 transition-colors">Go Back</button>
        </div>
      </div>
    );
  }

  if (topicError || !topicData) {
    return (
      <div className="min-h-screen bg-ink-50 p-8 flex items-center justify-center">
        <div className="text-center space-y-4 max-w-md">
          <h1 className="text-3xl font-bold text-red-600">Error Loading Topic</h1>
          <p className="text-ink-600">We encountered an error while loading the topic details.</p>
          <button type="button" onClick={handleRetryTopic} className="px-4 py-2 bg-brand-500 text-white rounded-lg hover:bg-brand-600 transition-colors">Retry</button>
        </div>
      </div>
    );
  }

  const apiWords: WordItemWithStatus[] = (wordsData?.content || []).map((w: any) => ({
    ...w,
    status: w.status ? w.status.toLowerCase() : null
  }));

  const nextWordToLearn =
    apiWords.find((w) => w.status === "learning")?.word ||
    apiWords.find((w) => w.status === "new")?.word ||
    apiWords[0]?.word || topicData.name;

  const totalPages = wordsData?.totalPages ?? 0;

  return (
    <div className="relative min-h-full bg-ink-50 text-ink-800">
      <div className="pointer-events-none absolute inset-x-0 top-0 h-80 bg-gradient-to-b from-brand-50 to-transparent" />

      <div className="relative mx-auto max-w-[1100px] space-y-8 px-4 py-8 sm:px-8 sm:py-10">
        <TopicDetailHero topic={topicData} />
        <TopicProgressCard topic={topicData} />
        <RecommendedLearningCard topic={topicData} nextWord={nextWordToLearn} />
        <DifferentWaysToLearn topic={topicData} />
        <SmartReviewCard topic={topicData} />

        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start pt-2">
          <div className="lg:col-span-2">
            {wordsError && (
               <div className="mb-4 p-4 bg-red-50 text-red-600 rounded-lg flex justify-between items-center shadow-sm" role="alert">
                 <span>Failed to load words.</span>
                 <button type="button" onClick={handleRetryWords} className="text-sm font-semibold underline">Retry</button>
               </div>
            )}
            <div className="flex justify-between items-center mb-4 bg-white p-3 rounded-xl shadow-sm border border-ink-100">
              <div className="font-semibold text-ink-900 flex items-center">
                Words <span className="text-ink-500 font-normal ml-2">({topicData.wordCount})</span>
              </div>
              <div className="flex items-center gap-3">
                <button 
                  type="button"
                  onClick={() => setPage(p => Math.max(0, p - 1))} 
                  disabled={page === 0 || wordsLoading} 
                  className="px-3 py-1 rounded bg-ink-50 text-ink-700 disabled:opacity-40 hover:bg-ink-100 transition-colors text-sm font-medium border border-ink-200"
                >
                  Prev
                </button>
                <span className="text-sm text-ink-600 min-w-[5rem] text-center font-medium">
                  {totalPages > 0 ? `Page ${page + 1} / ${totalPages}` : wordsLoading ? '...' : 'Page 0 / 0'}
                </span>
                <button 
                  type="button"
                  onClick={() => setPage(p => p + 1)} 
                  disabled={page >= totalPages - 1 || wordsLoading || totalPages === 0} 
                  className="px-3 py-1 rounded bg-ink-50 text-ink-700 disabled:opacity-40 hover:bg-ink-100 transition-colors text-sm font-medium border border-ink-200"
                >
                  Next
                </button>
              </div>
            </div>
            <TopicWordList
              words={apiWords}
              totalWords={topicData.wordCount}
              loading={wordsLoading}
            />
          </div>

          <div className="lg:col-span-1">
            <TopicSidebar topic={topicData} nextWord={nextWordToLearn} />
          </div>
        </div>

        <FooterNote />
      </div>
    </div>
  );
}
```

---

## 5. Verification Method

### How to Independently Verify Findings

1. **Verify `TypeError: Cannot read properties of undefined (reading 'toUpperCase')`**:
   - Inspect `TopicDetailHero.tsx:35`: note `{topic.category.toUpperCase()}`.
   - Inspect `VocabularyTopicSummaryDto.java:18-24`: note that `category` is absent from the backend DTO.
   - In `page.tsx:32`, observe `setTopicData(res)` without `enrichTopic(res, 0)`.
   - Condition to trigger: Mount `TopicDetailPage` with valid backend response. `topic.category` is undefined, causing immediate runtime crash.

2. **Verify `NaN` Statistical Calculations**:
   - Inspect `TopicProgressCard.tsx:13-16`: note `const learned = topic.learned;`.
   - Inspect `VocabularyTopicSummaryDto.java:21`: backend provides `learnedWordCount`, NOT `learned`.
   - Inspect `SmartReviewCard.tsx:12`: `Math.round(topic.learned * 0.45)`.
   - With `learned` undefined, all numeric expressions evaluate to `NaN`.

3. **Verify Discarded Cleanup on Retry**:
   - Inspect `page.tsx:27-36` and `page.tsx:88`:
     `fetchTopic()` returns `() => { active = false; }`, but line 88 calls `onClick={() => fetchTopic()}` without attaching the cleanup.
   - Simulate slow network (Throttling in DevTools Network tab), click Retry, then trigger component unmount. Observe React unmounted component state update warning.

4. **Verify Out-of-Bounds Pagination State on Topic Change**:
   - Mount page with topic A (`totalPages = 5`). Advance to page 3.
   - Change URL/topicId to topic B (`totalPages = 1`).
   - Observe request payload sent with `page=3` and UI rendering `Page 4 / 1` with an empty word list.
