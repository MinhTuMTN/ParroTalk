# Frontend Codebase Survey & Architecture Investigation

**Date**: 2026-08-23  
**Working Directory**: `d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_frontend`  
**Target Module**: `parro-talk-frontend` (with alignment to `parro-talk-backend`)  

---

## 1. Observation

### 1.1 Frontend Tech Stack & Dependencies
From `parro-talk-frontend/package.json` (lines 11–32):
- **Framework**: Next.js `16.2.3` (App Router structure under `app/`).
- **React**: React `19.2.4` and React DOM `19.2.4`.
- **Styling**: Tailwind CSS v4 (`@tailwindcss/postcss: ^4`, `tailwindcss: ^4`).
- **Icons**: Lucide React (`lucide-react: ^1.8.0`).
- **HTTP Client**: Axios (`axios: ^1.15.0`).
- **Utilities**: `canvas-confetti: ^1.9.4`, `react-player: ^2.16.1`, `use-debounce: ^10.1.1`.
- **Design System Tokens**: Documented in `parro-talk-frontend/DESIGN.md` (Sage & Mint aesthetic, primary `#3B9E66`, background `#F8FAF9`, container `#F0FDF4`).

### 1.2 Current Library Page & Hardcoded / Mock Data
From `parro-talk-frontend/app/(main)/library/page.tsx`:
- **Static Category Chips** (lines 55–62):
  ```typescript
  const DEFAULT_CATEGORY_CHIPS: CategoryChipItem[] = [
    { id: "", label: "Tất cả" },
    { id: "6-minute-english", label: "6 Minute English" },
    { id: "work-career", label: "Work & Career" },
    { id: "technology", label: "Technology" },
    { id: "health-lifestyle", label: "Health & Lifestyle" },
    { id: "ted-talks", label: "TED Talks" },
  ];
  ```
- **Client-side Filtering & Fake Shelves from a single 12-item page** (lines 402–527):
  - In-progress shelf (`inProgressLessons`): `lessons.filter((l) => l.progress > 0 && l.progress < 100).slice(0, 4)`
  - BBC shelf (`bbcShelfItems`): `lessons.filter((l) => l.title.includes("6 min") || l.title.includes("bbc")).slice(0, 4)`
  - Work shelf (`workShelfItems`): `lessons.filter((l) => l.title.includes("work") || l.title.includes("career")).slice(0, 4)`
  - Tech shelf (`techShelfItems`): `lessons.filter((l) => l.title.includes("tech") || l.title.includes("ai")).slice(0, 4)`
  - Health shelf (`healthShelfItems`): `lessons.filter((l) => l.title.includes("health") || l.title.includes("life")).slice(0, 4)`
- **Hardcoded Catalog Shelf** (lines 844–862):
  - Section 8: "Tất cả bài học mới nhất" rendering `lessons.map(lesson => <LessonCard ... />)`.
- **Hardcoded Category Mocking in `LessonCard.tsx`** (`features/lesson/components/LessonCard.tsx`, lines 15–17):
  ```typescript
  const categories = ["BUSINESS", "DAILY LIFE", "TECH", "ACADEMIC"];
  const hash = lesson.id.charCodeAt(0) + lesson.id.charCodeAt(lesson.id.length - 1);
  const category = categories[hash % categories.length];
  ```

### 1.3 Existing Admin Layout & Navigation
- **Shell**: `parro-talk-frontend/app/admin/layout.tsx` wraps pages in `<AdminShell>` (`features/admin/components/AdminShell.tsx`), rendering `<Sidebar>` (`components/common/Sidebar.tsx`) and `<AdminHeader>` (`components/common/AdminHeader.tsx`).
- **Existing Admin Navigation Items** (`components/common/Sidebar.tsx`, lines 47–105):
  - Lessons (`/admin/lessons`)
  - Users (`/admin/users`)
  - Categories (`/admin/categories`)
  - Tags (`/admin/tags`)
  - Vocabulary (`/vocabulary`)
  - Admin Vocabulary (`/admin/vocabulary/list`)
  - CMS (`/admin/cms`)
  - Reports (disabled)
  - Settings (disabled)
- **Missing Admin UI**: There is currently no `/admin/library/sections` (or `/admin/sections`) page or sidebar link for managing `LibrarySection` entities.

### 1.4 Lesson Card, Carousel/Shelf Components & DTO Alignment
- **Available Shelf & Card Components**:
  - `components/library/CuratedShelfSection.tsx`: Complete shelf header with themed icon, title, subtitle, count badge, desktop scroll arrows (`ChevronLeft`, `ChevronRight`), and "Xem tất cả" (See all) link.
  - `components/library/TopicLessonCard.tsx`: Rich lesson card with dynamic gradient headers (`emerald`, `indigo`, `coral`, `amber`, `blue`, `purple`), topic badge, watermark, hover play indicator, duration, and forward navigation.
  - `components/library/ContinueLearningSection.tsx` & `ContinueLearningCard.tsx`: Shelf & cards with progress bar (0–100%) and source badge (BBC, 6 MIN, TED, VOA).
  - `components/library/UploadedLessonsSection.tsx` & `UploadedLessonCard.tsx`: Shelf & cards displaying processing statuses (`READY`, `PROCESSING`, `FAILED`), progress bar, retry, and delete confirmation.
  - `features/lesson/components/LessonCard.tsx`: Grid card with category badge, duration, progress bar, and reset modal.
- **DTO Alignments**:
  - Backend `LibrarySectionDTO` (`com.parrotalk.backend.dto.LibrarySectionDTO`):
    `{ id: UUID, title: String, type: SectionType, categoryId: String, program: String, items: List<LessonWithProgressDTO> }`
  - Backend `LessonWithProgressDTO` (`com.parrotalk.backend.dto.LessonWithProgressDTO`):
    `{ id: UUID, title: String, progress: int, thumbnail: String, url: String, duration: Integer }`
  - Frontend `LibrarySection` (`components/library/types.ts`, lines 88–93):
    `{ id: string, title: string, type: "IN_PROGRESS" | "USER_PROCESSING" | "USER_UPLOADED" | "CATEGORY" | "PROGRAM" | string, items: Lesson[] }`

### 1.5 Search & Category Listing Routing & Behavior
- **Search**: `LibraryHero.tsx` provides an input with debounce. In `app/(main)/library/page.tsx` (lines 116–152), searching or category clicking updates URL search params `?q=...` or `?category=...` and replaces the multi-shelf layout in-place with a flat 3-column `LessonCard` grid.
- **Missing Dedicated Pages**:
  - No dedicated Category Lesson Listing page (e.g. `app/(main)/library/categories/[categorySlug]/page.tsx` or `/library/category/[categorySlug]/page.tsx`).
  - No dedicated Search Results page (e.g. `app/(main)/library/search/page.tsx`).
  - Shelf "Xem tất cả" currently calls `setActiveCategory("...")` rather than navigating to a dedicated category page.

### 1.6 API Client & Authentication Handling
- **Instance**: `lib/axios.ts` exports `axiosInstance` configured with baseURL `process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api"`.
- **Token Interceptor** (`lib/axios.ts`, lines 14–25): Reads `localStorage.getItem("token")` and attaches `Authorization: Bearer <token>`.
- **Refresh Interceptor** (`lib/axios.ts`, lines 28–74): On 401 response, calls `${API_URL}/auth/refresh` with `refreshToken` from `localStorage`, updates token, and retries the original request.
- **User / Auth Context** (`features/auth/hooks/useAuth.tsx`): Exposes `user`, `isAuthenticated`, `isLoading`, `login`, `logout`. `user.role` is `"ADMIN" | "PRO_USER" | "USER"`.

---

## 2. Logic Chain

1. **R1 (Admin Configuration)**:
   - Observation 1.3 shows that the Admin layout uses `<Sidebar>` and `<AdminShell>`, with pages in `app/admin/`.
   - Backend has `LibrarySection` entity and `SectionType` enum (`CATEGORY`, `PROGRAM`, `IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`, `orderIndex`, `isActive`, `maxItems`).
   - *Inference*: To fulfill R1, we must create `app/admin/library/sections/page.tsx` (or `app/admin/sections/page.tsx`), add a "Library Sections" navigation entry to `Sidebar.tsx`, and provide admin CRUD & reordering UI calling admin library section APIs.

2. **R2 (Public Library API & Integration)**:
   - Observation 1.2 shows that `app/(main)/library/page.tsx` currently fetches a single page of lessons and slices them into hardcoded category shelves ("6 Minute English", "Work & Career", etc.) using substring regexes and hardcoded "Latest Lessons" grid.
   - Observation 1.4 shows backend `GET /api/library/sections` (or `GET /api/library`) returning `List<LibrarySectionDTO>`.
   - *Inference*: To fulfill R2, `app/(main)/library/page.tsx` should fetch dynamic sections from `GET /api/library`. It should map each section by `type`:
     - `IN_PROGRESS` -> `<ContinueLearningSection>` (hiding when items is empty)
     - `USER_UPLOADED` -> `<UploadedLessonsSection>` (hiding when items is empty)
     - `USER_PROCESSING` -> updates processing queue / modal
     - `CATEGORY` / `PROGRAM` -> `<CuratedShelfSection>` with "Xem tất cả" linking to dedicated category/program routes.
     - Remove the hardcoded client-side regex shelves and the static "Tất cả bài học mới nhất" section.

3. **R3 (Category Listing & Search Results Pages)**:
   - Observation 1.5 shows no dedicated routes for category listings or search results, relying instead on in-place state swapping.
   - *Inference*: To fulfill R3:
     - Implement `app/(main)/library/categories/[categorySlug]/page.tsx` calling `GET /api/library/categories/{categorySlug}/lessons` with infinite scrolling / pagination, filter bar, and sort selector.
     - Implement `app/(main)/library/search/page.tsx` calling `GET /api/library/search?q=...` with infinite scrolling, filter bar, and sort selector.
     - Update `LibraryHero.tsx` search submission to route to `/library/search?q=...`.
     - Update `CuratedShelfSection.tsx` "Xem tất cả" to link to `/library/categories/{categorySlug}`.

4. **R4 (Security & Performance)**:
   - Observation 1.4 confirms `LessonWithProgressDTO` contains only necessary card fields (`id, title, progress, thumbnail, url, duration`) without transcripts.
   - Observation 1.6 confirms `lib/axios.ts` handles auth tokens and refreshes automatically.
   - *Inference*: Rendering dynamic sections with minimal DTOs prevents full transcript payload overhead and ensures private lessons are never leaked to public sections.

---

## 3. Caveats

- **API Path Naming**: Backend currently exposes `GET /api/library/sections` in `LibraryController.java`. The requirement specifies `GET /api/library` or `GET /api/library/sections`. The frontend service layer should align with the backend's finalized route path.
- **Backend Admin Controller**: Admin endpoints (`GET/POST/PUT/DELETE/reorder` on `/api/admin/library/sections`) need to be created/verified on the backend alongside the frontend admin UI.
- **Category Slug vs UUID**: Category listing endpoint specifies `/api/library/categories/{categorySlug}/lessons`. Backend category entity has `slug` and `id`. Frontend routes should support slug resolution.

---

## 4. Conclusion

The frontend codebase is well-structured in Next.js 16 (App Router) + React 19 + Tailwind CSS v4. The visual design system (Sage & Mint) and component library (`CuratedShelfSection`, `TopicLessonCard`, `ContinueLearningSection`, `UploadedLessonsSection`, `LessonCard`, `AdminShell`, `Sidebar`) are already built and polished.

### Action Plan for Implementation:
1. **Admin Section Management (R1)**:
   - Create `features/admin/services/librarySectionAdminService.ts`.
   - Create `app/admin/library/sections/page.tsx` with section list table, status toggles, reorder buttons, and Create/Edit modal.
   - Add sidebar link in `components/common/Sidebar.tsx`.
2. **Dynamic Library Integration (R2)**:
   - Add `getLibrarySections()` in `features/lesson/services/lessonService.ts` calling `GET /api/library`.
   - Refactor `app/(main)/library/page.tsx` to dynamically render returned sections using existing shelf components (`ContinueLearningSection`, `UploadedLessonsSection`, `CuratedShelfSection`) and remove all hardcoded mock filters and static "Latest Lessons".
3. **Category Listing & Search Pages (R3)**:
   - Create `app/(main)/library/categories/[categorySlug]/page.tsx` with infinite scroll/pagination.
   - Create `app/(main)/library/search/page.tsx` with infinite scroll/pagination and search preservation.
   - Update `LibraryHero.tsx` search submit handler and shelf "Xem tất cả" URLs.

---

## 5. Verification Method

To independently verify this investigation:
1. **Check package stack**:
   ```bash
   view_file parro-talk-frontend/package.json
   ```
2. **Check Library Page mock data and client filtering**:
   ```bash
   grep_search SearchPath: "parro-talk-frontend/app/(main)/library/page.tsx", Query: "DEFAULT_CATEGORY_CHIPS"
   grep_search SearchPath: "parro-talk-frontend/app/(main)/library/page.tsx", Query: "bbcShelfItems"
   ```
3. **Check Admin Sidebar navigation**:
   ```bash
   view_file parro-talk-frontend/components/common/Sidebar.tsx
   ```
4. **Check Card and Shelf components**:
   ```bash
   view_file parro-talk-frontend/components/library/CuratedShelfSection.tsx
   view_file parro-talk-frontend/components/library/TopicLessonCard.tsx
   ```
5. **Check Axios & Auth handling**:
   ```bash
   view_file parro-talk-frontend/lib/axios.ts
   view_file parro-talk-frontend/features/auth/hooks/useAuth.tsx
   ```
