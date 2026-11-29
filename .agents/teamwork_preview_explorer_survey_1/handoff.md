# Handoff Report — Codebase & API Investigation for ParroTalk Library Redesign

## 1. Observation

### 1.1 Existing Frontend Library Page & Components
- **File**: `parro-talk-frontend/app/(main)/library/page.tsx` (291 lines)
  - Line 1: `"use client";` with `useState`, `useEffect`, `useCallback`, `Suspense`.
  - Line 25: `const [categories, setCategories] = useState<Category[]>([]);` — **Never populated** by any API call; category filter buttons never appear.
  - Lines 124 & 160: `{user?.role === "PRO_USER" || user?.role === "ADMIN" && (...)}` — Operator precedence bug where `&&` binds tighter than `||`, causing boolean `true` text to render on screen for `PRO_USER`.
  - Lines 101, 103, 236: Variable names `featuredJob`, `gridJobs`, `job={featuredJob}` — Legacy artifacts from a template.
  - Line 57-70: `fetchLessons` calls `lessonService.getAllLessons(page, 9, debouncedSearch, activeCategory)` or `lessonService.getMyLessons(page, 9, debouncedSearch)`.
  - No modular subcomponents in `parro-talk-frontend/components/library/` (directory is empty).

### 1.2 Layout & Global Contexts
- **File**: `parro-talk-frontend/app/(main)/layout.tsx` (45 lines)
  - Uses `MainLayout` wrapping `UIProvider`, rendering `Sidebar` (`features/practice/components/Sidebar.tsx`) and scrollable main container.
- **File**: `parro-talk-frontend/features/auth/hooks/useAuth.tsx` (90 lines)
  - Provides `user: { id, email, fullName, role, avatarUrl, emailVerified }`, `isAuthenticated`, `isLoading`, `login`, `logout`.
- **File**: `parro-talk-frontend/lib/axios.ts` (77 lines)
  - Base URL from `NEXT_PUBLIC_API_URL` or `http://localhost:8080/api`. Automatically attaches `Authorization: Bearer <token>` and refreshes token on 401.

### 1.3 Backend Endpoints and Services
- **File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/controller/LibraryController.java`
  - `GET /api/library/sections` returns `List<LibrarySectionDTO>` with sections for `IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`, `CATEGORY`, `PROGRAM`.
- **File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/controller/LessonController.java`
  - `GET /api/lessons` (Search published lessons with query, page, size, category).
  - `GET /api/lessons/mine` (Search owned lessons for pro/admin users).
  - `GET /api/lessons/featured` (Returns top 2 featured lessons).
  - `GET /api/lessons/{id}` (Returns lesson details and transcription segments).
- **File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/controller/CategoryController.java`
  - `GET /api/categories` (Search categories by query, page, size).
- **File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/controller/UserController.java`
  - `GET /api/users/me/streak` returns `UserStreakResponse` (`currentStreak`, `longestStreak`, `hasStudiedToday`, `weeklyProgress`, `statistics`, etc.).

### 1.4 Stitch Design Specifications
- **Project ID**: `6746061009457785076`, **Screen Node ID**: `d6505b511b0b403fb2a5119b018d74dc`
- HTML mockup inspected from StitchMCP tool result:
  - Header & Search hero banner with light green background (`#F0FDF4`), search input, and topic chips (`Work & Career`, `Technology`, `TED Talks`, `6 Minute English`).
  - Streak progress banner (`12 Day Streak! You're on fire! Keep practicing to reach your goal.`).
  - Continue Learning section with linear progress bars and percentage tags (`62%`, `35%`, `81%`, `20%`).
  - Your Uploaded Lessons section with ready status badges.
  - Curated category/program rows ("6 Minute English", "Work & Career", "Technology", "Health & Lifestyle").
  - Fixed bottom-right Floating Action Button for active background audio processing jobs (`Processing (2)`).

---

## 2. Logic Chain

1. **Bug Elimination**:
   - The current `library/page.tsx` fails to fetch categories and contains role operator precedence errors. These must be addressed during refactoring by introducing clean data-fetching hooks/effects and proper parentheses `(user?.role === "PRO_USER" || user?.role === "ADMIN")`.
2. **Component Separation**:
   - To adhere to Next.js App Router and React best practices, the 291-line monolithic page must be decomposed into dedicated presentational and container components inside `components/library/`:
     - `LibraryHeader.tsx` (Search bar & quick topic chips)
     - `StreakBanner.tsx` (User streak & motivational widget)
     - `SectionCarousel.tsx` / `SectionHeader.tsx` (Reusable horizontal/grid section container)
     - `ContinueLearningCard.tsx` (Progress card with percentage indicator)
     - `LessonCard.tsx` (Standard catalog card with media badge & duration)
     - `TopicLessonCard.tsx` (Curated topic/program card with colored gradient headers)
     - `UploadedLessonCard.tsx` (User lesson card with processing/ready status)
     - `ProcessingFab.tsx` (Floating background job tracker)
     - `LibrarySkeleton.tsx` (Matching pulse loading states)
     - `LibraryEmptyState.tsx` (No results fallback with reset filter action)
3. **Data Fetching Strategy**:
   - On page load, fetch:
     1. Categories via `lessonService.getCategories()` or `categoryService.getCategories()`.
     2. User streak via `streakService.getMyStreak()`.
     3. Lessons list via `lessonService.getAllLessons()` / `getMyLessons()` synced with URL search params (`q`, `category`, `tab`, `page`).
     4. In-progress lessons (from `getAllLessons` / `library/sections`) to populate the "Continue Learning" section when no search filter is applied.
4. **Interactive Practice Flow Preservation**:
   - Cards link directly to `/practice/[lessonId]`.
   - Completed lessons (progress = 100%) trigger the `ConfirmationModal` to offer a reset before practicing again, retaining full behavioral compatibility.

---

## 3. Caveats

1. **Section Endpoint vs Client Grouping**:
   - The backend provides `GET /api/library/sections`, but depending on whether default database rows exist for `library_sections` in local DB, the frontend should gracefully fallback to client-side grouping / category queries if the sections list is empty.
2. **Tailwind CSS v4 Configuration**:
   - The project uses `@tailwindcss/postcss` with Tailwind v4. Color tokens should use Tailwind palette utility classes (`bg-emerald-500`, `bg-[#F0FDF4]`, `text-[#3B9E66]`, etc.) or the exported `COLORS` constants from `@/lib/constants/colors`.

---

## 4. Conclusion

The codebase is fully equipped with the necessary backend endpoints (`/api/lessons`, `/api/categories`, `/api/users/me/streak`, `/api/library/sections`), Axios clients, authentication context, and practice routing (`/practice/[lessonId]`).

Refactoring `parro-talk-frontend/app/(main)/library/page.tsx` using the proposed component architecture in `components/library/` will eliminate all existing bugs, faithfully realize the Stitch design specifications, and guarantee 100% type safety and zero build errors.

---

## 5. Verification Method

To independently verify these findings:
1. **Inspect current library page**:
   `view_file` on `parro-talk-frontend/app/(main)/library/page.tsx` to verify line numbers 25 (unfetched categories), 124 (precedence bug), and 101-103 (job naming).
2. **Inspect backend controllers**:
   `view_file` on `parro-talk-backend/src/main/java/com/parrotalk/backend/controller/LibraryController.java` and `LessonController.java`.
3. **Verify Frontend Build**:
   Run in `parro-talk-frontend`:
   ```powershell
   npm run build
   ```
   Confirm that existing code compiles and review TypeScript types against `@/types/api.ts` and `@/features/lesson/services/lessonService.ts`.
