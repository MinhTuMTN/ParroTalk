## 2026-08-23T07:42:12Z
You are teamwork_preview_worker_m3, implementing Milestone 3 for the ParroTalk Library page redesign.
Your Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_worker_m3
Original Request Path: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md
Project Plan Path: d:\Projects\english-dictation\.agents\PROJECT.md
Spec Miner Report: d:\Projects\english-dictation\.agents\teamwork_preview_spec_miner_survey_1\analysis.md
Codebase Explorer Report: d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_1\analysis.md
Frontend Directory: d:\Projects\english-dictation\parro-talk-frontend

MANDATORY FIRST STEP: Read d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md and d:\Projects\english-dictation\.agents\PROJECT.md before starting your work.

MANDATORY INTEGRITY WARNING:
DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

Your Milestone 3 Scope & Responsibilities:
1. Create `components/library/ProcessingModal.tsx`:
   - Modal dialog / side drawer displaying background processing transcription/lesson jobs.
   - Show status ("Đang xử lý âm thanh", "Hoàn thành", "Lỗi"), progress bar, cancel / retry button, and clear completed button.
2. Re-implement `app/(main)/library/page.tsx`:
   - Replace the legacy monolithic implementation with a clean, modular, fully integrated page utilizing components in `components/library/`:
     - `LibraryHero` (Search bar with debounce, category quick chips, synced with URL searchParams `q`, `category`, `tab`)
     - `StreakBanner` (Fetched from streak service / user profile, dismissible or persistent)
     - `ContinueLearningSection` (In-progress lessons with progress bar, play button)
     - `UploadedLessonsSection` (User's uploaded lessons for authenticated PRO_USER or ADMIN users, with status badges)
     - Divider / Exploration banner: `"✨ Khám phá bài học công khai"`
     - Curated thematic shelves when browsing all ("6 Minute English", "Work & Career", "Technology", "Health & Lifestyle") OR a responsive grid view when filtering/searching
     - `ProcessingFab` in bottom-right + `ProcessingModal` triggered on click
     - `LibrarySkeleton` for loading states
     - `LibraryEmptyState` when filters yield 0 results with reset action
     - Error state handling with friendly retry CTA
     - Completed lesson reset confirmation modal flow (when user clicks on a 100% completed lesson, ask if they want to reset progress or continue practice, using `ConfirmationModal`)
     - Full URL query parameter synchronization using Next.js `useSearchParams`, `useRouter`, and `usePathname` wrapped inside `<Suspense>` boundary to ensure fast client navigation and SSR/SSG compatibility.
3. Update `components/library/index.ts` to export `ProcessingModal`.
4. Verification:
   - Run `npx tsc --noEmit` and `npm run build` from `parro-talk-frontend`. Ensure 0 TypeScript errors and 0 build errors.
5. Write your handoff report to `d:\Projects\english-dictation\.agents\teamwork_preview_worker_m3\handoff.md`.
6. Send a completion message to parent.
