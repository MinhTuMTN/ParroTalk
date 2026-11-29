# ParroTalk Library Page & API Architecture Analysis

## 1. Executive Summary

This report provides an in-depth survey of the ParroTalk frontend codebase (`parro-talk-frontend`), existing backend API capabilities (`parro-talk-backend`), and the target Stitch UI design (Project `6746061009457785076`, Screen `d6505b511b0b403fb2a5119b018d74dc`).

The existing Library page (`app/(main)/library/page.tsx`) is a rudimentary client-side listing page with several critical functional bugs (e.g. categories are never fetched, boolean precedence bugs causing text rendering artifacts) and legacy variable naming (`featuredJob`, `gridJobs`).

The redesign requires transforming this monolithic page into a rich, modular, responsive educational hub using the **Sage & Mint Aesthetic** (`#3B9E66`, `#F0FDF4`, `#FF7A59`, `#F8FAF9`, Plus Jakarta Sans), featuring:
1. **Interactive Search & Topic Pill Header** (`#F0FDF4` tint with quick filter chips).
2. **Continue Learning Streak Banner** (User streak count & motivational indicator).
3. **Continue Learning Carousel / Grid** (Resume in-progress lessons with percentage progress bars).
4. **User Uploaded Lessons Section** (Private user lessons with status indicators).
5. **Curated Program / Category Sections** ("6 Minute English", "Work & Career", "Technology", "Health & Lifestyle").
6. **Persistent Background Processing FAB** (Real-time tracking of AI transcription/audio processing).
7. **Rich Skeleton Loading, Error, and Empty States**.

---

## 2. Codebase Structure & Current Architecture

### 2.1 Technology Stack
- **Framework**: Next.js 16.2.3 (App Router)
- **UI Library**: React 19.2.4
- **Styling**: Tailwind CSS v4 (`@tailwindcss/postcss: ^4`, `tailwindcss: ^4`)
- **Icons**: Lucide React 1.8.0
- **HTTP Client**: Axios 1.15.0 with Bearer token interceptor and 401 refresh mechanism (`@/lib/axios`)
- **Utilities**: `use-debounce` 10.1.1, `canvas-confetti` 1.9.4, `react-player` 2.16.1

### 2.2 Directory Organization
```
parro-talk-frontend/
├── app/
│   ├── (auth)/                 # Login, Register, Forgot Password, Verify Email
│   ├── (main)/                 # Main authenticated user layout
│   │   ├── layout.tsx          # MainLayout with responsive Sidebar & UIProvider
│   │   ├── library/page.tsx    # CURRENT Library page (To be redesigned)
│   │   ├── practice/[lessonId] # Interactive dictation practice player
│   │   ├── profile/page.tsx    # User streak & study statistics
│   │   ├── upload/page.tsx     # Audio & YouTube lesson upload
│   │   └── vocabulary/         # Vocabulary flashcards & quizzes
│   └── admin/                  # Admin CMS & lesson management
├── components/
│   ├── common/                 # Header, Sidebar, UserMenu
│   ├── library/                # [TARGET DIRECTORY] Modular library components
│   └── ui/                     # Badge, Button, Input, Modal, Toast
├── features/
│   ├── auth/                   # useAuth hook, AuthContext, token storage
│   ├── lesson/                 # lessonService, LessonCard, FeaturedLesson, types
│   ├── streak/                 # streakService, UserStreakResponse types
│   └── upload/                 # useSSE hook, ProcessingCard, Dropzone
├── lib/
│   ├── axios.ts                # Axios instance & token interceptors
│   ├── constants/colors.ts     # Sage & Mint color palette tokens
│   └── urlUtils.ts             # YouTube & media classification
└── types/
    └── api.ts                  # ApiResponse, PageResponse
```

---

## 3. Detailed Inspection of Current `app/(main)/library/page.tsx`

### 3.1 Existing Features & Flow
1. **Authentication Guard**: Checks `isAuthenticated` and `isAuthLoading` from `useAuth()`. Redirects to `/login` if unauthenticated.
2. **Tab Switching**:
   - `library` (Public / Published curated lessons)
   - `my-lessons` (User-uploaded private lessons; only accessible if `user.role === 'PRO_USER' || user.role === 'ADMIN'`).
3. **Search & Debounce**:
   - `searchQuery` state synced with `debouncedSearch` (500ms delay).
4. **URL Synchronization**:
   - Query parameters `q`, `category`, `tab`, and `page` are synchronized bidirectionally with `useSearchParams()` and `router.replace(..., { scroll: false })`.
5. **Pagination**:
   - Zero-indexed page counter (`page`, `totalPages`).
6. **Confirmation Modal for Completed Lessons**:
   - `LessonCard` / `FeaturedLesson` check if `lesson.progress === 100`. If so, prompts user with `ConfirmationModal` to reset progress before navigating to `/practice/${lesson.id}`.

### 3.2 Code Smells, Bugs & Legacy Issues Identified
| Issue / Bug | Location in `library/page.tsx` | Impact & Root Cause |
|---|---|---|
| **Categories Never Fetched** | Lines 25, 87-91, 199-222 | `categories` state is initialized to `[]` and never populated via API. The category filter bar is completely empty. |
| **Operator Precedence Bug** | Lines 124 & 160 | `{user?.role === "PRO_USER" \|\| user?.role === "ADMIN" && (...)}` — In JS, `&&` takes precedence over `\|\|`. For `PRO_USER`, this evaluates to `true` and renders `true` directly into the DOM! |
| **Legacy Variable Naming** | Lines 101, 103, 236, 239 | `featuredJob`, `gridJobs`, `job={featuredJob}` — Leftover naming from an earlier job-board template. |
| **Monolithic File** | Entire 291 lines | Header, Search, Navigation, Filters, Featured Banner, Grid, and Pagination are all tightly coupled in one file. |
| **Missing Stitch Features** | Entire Page | Lacks Continue Learning carousel, Streak Banner, Curated Programs ("6 Minute English", "Work & Career", etc.), Processing FAB, and Sage & Mint visual styling. |

---

## 4. Backend APIs & Data Models Survey

### 4.1 Endpoints Available in Backend & Services

#### 1. Library Sections API
- **Endpoint**: `GET /api/library/sections`
- **Controller**: `LibraryController.java`
- **Service**: `LibraryService.java`
- **Response**: `List<LibrarySectionDTO>`
```typescript
export interface LibrarySectionDTO {
  id: string;
  title: string;
  type: "IN_PROGRESS" | "USER_PROCESSING" | "USER_UPLOADED" | "CATEGORY" | "PROGRAM";
  categoryId?: string | null;
  program?: string | null;
  items: LessonWithProgressDTO[];
}
```

#### 2. Lessons Search & Listing API
- **Endpoint**: `GET /api/lessons` (Published lessons)
- **Endpoint**: `GET /api/lessons/mine` (User uploaded hidden lessons)
- **Parameters**: `page` (0-indexed), `size` (default 10/12), `query` or `search` (string), `categoryId` (UUID)
- **Service**: `lessonService.getAllLessons(page, size, query, categoryId)`, `lessonService.getMyLessons(page, size, query)`
- **Response**: `PageResponse<LessonWithProgressDTO>`
```typescript
export interface LessonWithProgressDTO {
  id: string;
  title: string;
  progress: number; // 0 - 100
  thumbnail?: string;
  url?: string;
  fileUrl?: string;
  duration?: number; // In seconds
  mediaType?: "AUDIO" | "VIDEO";
  categories?: { id: string; name: string }[];
}
```

#### 3. Featured Lessons API
- **Endpoint**: `GET /api/lessons/featured?limit=2`
- **Service**: `lessonService.getFeaturedLessons(limit)`
- **Response**: `FeaturedLesson[]`

#### 4. Categories API
- **Endpoint**: `GET /api/categories?page=0&size=50`
- **Service**: `lessonService.getCategories(query, page, size)` or `categoryService.getCategories()`
- **Response**: `PageResponse<Category>` where `Category = { id: string; name: string }`

#### 5. User Streak & Profile API
- **Endpoint**: `GET /api/users/me/streak`
- **Service**: `streakService.getMyStreak()`
- **Response**: `UserStreakResponse`
```typescript
export interface UserStreakResponse {
  currentStreak: number;
  longestStreak: number;
  longestStreakAchievedAt: string | null;
  hasStudiedToday: boolean;
  weeklyGoalDays: number;
  weeklyCompletedDays: number;
  weeklyProgress: { day: string; date: string; studied: boolean }[];
  calendarYear: number;
  statistics: {
    totalStudyDays: number;
    totalStudyMinutes: number;
    lessonsCompleted: number;
    averageDailyStudyMinutes: number;
    currentStreak: number;
    longestStreak: number;
  };
}
```

#### 6. Real-time Lesson Processing SSE
- **Endpoint**: `GET /api/lessons/sse/{lessonId}`
- **Hook**: `useSSE(lessonId)`
- **Emits**: `{ status: "PROCESSING" | "DONE" | "FAILED", progress: number, step: string }`

#### 7. Lesson Progress Reset
- **Endpoint**: `GET /api/lessons/{lessonId}/progress/reset`
- **Service**: `lessonService.resetProgress(lessonId)`

---

## 5. Stitch Design Token & UI Specification Mapping

### 5.1 Color Palette & Theme Tokens
From `DESIGN.md` and `COLORS` in `lib/constants/colors.ts`:
- **Page Background**: `#F8FAF9` (`bg-[#F8FAF9]` or `bg-surface-container-lowest`)
- **Header Banner**: `#F0FDF4` (Soft Mint Tint)
- **Primary Brand / CTA**: `#3B9E66` / `#006D3E` (Sage Green)
- **Primary Tint**: `#D1FAE5` / `#DCFCE7` / `#A7F3D0` (Mint Accents)
- **Secondary Streak / Warm Badge**: `#FF7A59` / `#FFEDD5` (Warm Coral / Peach)
- **Accent Highlight**: `#F59E0B` / `#FEF3C7` (Amber / Fire)
- **Typography**: `Plus Jakarta Sans` (weights 500, 600, 700, 800)
- **Card Geometry**: `rounded-2xl` (1rem), `rounded-3xl` (1.5rem / 2rem), `border border-gray-100` with subtle hover lift `hover:shadow-xl hover:border-green-100 transition-all duration-300`.

### 5.2 Key Sections in the Stitch Library Design
1. **Library Header & Search Banner**:
   - Background: `#F0FDF4` with rounded bottom or full width banner.
   - Title: "Library" / "Thư viện bài học"
   - Subtitle: "Khám phá và luyện nghe tiếng Anh" / "Curated audio & video lessons"
   - Large rounded-full search bar with emerald focus ring.
   - Quick Topic filter pills: "Work & Career", "Technology", "TED Talks", "6 Minute English", etc.
2. **Streak Progress Banner**:
   - Soft coral/peach container (`bg-[#FFEDD5]/60 border border-[#FF7A59]/20`).
   - Fire badge with animated pulse, streak days count (`12 Day Streak!`), motivational subtitle, and "View Progress" link to `/profile`.
3. **Continue Learning Section**:
   - Shows lessons where `progress > 0 && progress < 100`.
   - Cards display category badge (e.g. "BBC", "TED", "VOA", "6 MIN"), duration, title, linear progress bar with percentage (`62% Đã hoàn thành`), and floating play action.
4. **Your Uploaded Lessons Section** (for PRO / ADMIN users):
   - Shows user-uploaded private lessons from `/api/lessons/mine`.
   - Status badge ("Sẵn sàng" / "Processing"), duration, title, and direct link to practice.
5. **Curated Collections / Category Sections**:
   - Section 1: "6 Minute English" (Headphones icon, Episode chips `Ep. 032 · 6 min`).
   - Section 2: "Work & Career (Công việc & Nghề nghiệp)" (Briefcase/Work icon, `Lesson 01 · 8 min`).
   - Section 3: "Technology (Công nghệ)" (Laptop/Computer icon, `Lesson 01 · 8 min`).
   - Section 4: "Health & Lifestyle (Sức khỏe & Lối sống)" (Heart icon, `Lesson 01 · 8 min`).
6. **Main Catalog Grid with Pagination**:
   - When a category filter or search query is active, displays the paginated list of matching lessons with rich card previews.
7. **Floating Processing FAB**:
   - Fixed bottom-right badge (`Processing (2)`) indicating background transcription jobs, linking to `/upload` or showing status tooltip.
8. **UI State Polish**:
   - Loading Skeletons matching exact card geometry.
   - Empty States with search query reset button and category clear action.

---

## 6. Proposed Component Architecture (`components/library/`)

To ensure clean code separation, strict TypeScript types, and optimal performance, the redesigned Library page should be broken into modular components under `components/library/`:

```
components/library/
├── LibraryHeader.tsx          # Banner with Search input & Quick Topic Pills
├── LibraryTabNav.tsx          # Tab switcher ("Lesson Library" vs "My Lessons")
├── StreakBanner.tsx           # Motivational Streak & Daily Goal Widget
├── SectionHeader.tsx          # Reusable section title with icon & "See All" link
├── SectionCarousel.tsx        # Horizontal scrolling / grid carousel for collections
├── ContinueLearningCard.tsx   # In-progress lesson card with progress bar
├── LessonCard.tsx             # Standard catalog lesson card with duration & badge
├── TopicLessonCard.tsx        # Curated collection card with colored topic banner
├── UploadedLessonCard.tsx     # User-created lesson card with status badge
├── CategoryPillBar.tsx        # Horizontal category filter chips
├── ProcessingFab.tsx          # Floating button showing active background processing
├── LibrarySkeleton.tsx        # Loading skeleton matching card grids and banners
└── LibraryEmptyState.tsx      # Clean empty state with search reset action
```

---

## 7. Required TypeScript Interfaces & Types

```typescript
// types/library.ts or features/lesson/types/library.ts

export type LibraryTab = "library" | "my-lessons";

export interface LibraryCategory {
  id: string;
  name: string;
  slug?: string;
  icon?: string;
}

export interface LibraryLessonItem {
  id: string;
  title: string;
  progress: number; // 0 - 100
  thumbnail?: string;
  url?: string;
  fileUrl?: string;
  duration?: number; // In seconds
  mediaType?: "AUDIO" | "VIDEO" | "Audio" | "Video";
  category?: string;
  categories?: { id: string; name: string }[];
  tags?: { id: string; name: string }[];
  status?: "PENDING" | "PROCESSING" | "DONE" | "FAILED";
  episodeNumber?: string;
}

export interface LibrarySectionData {
  id: string;
  title: string;
  subtitle?: string;
  iconName?: string;
  type: "IN_PROGRESS" | "USER_PROCESSING" | "USER_UPLOADED" | "CATEGORY" | "PROGRAM";
  categoryId?: string;
  program?: string;
  items: LibraryLessonItem[];
}

export interface StreakInfo {
  currentStreak: number;
  longestStreak: number;
  hasStudiedToday: boolean;
  weeklyGoalDays?: number;
  weeklyCompletedDays?: number;
}
```

---

## 8. Summary of Recommendations for Implementation Phase

1. **Fix API fetching & state initialization**:
   - Fetch real categories from `/api/categories` on mount.
   - Fetch user streak from `/api/users/me/streak` to power the Streak Banner.
   - Fetch sectioned data from `/api/library/sections` or compose from `/api/lessons` queries.
2. **Fix Role check syntax**:
   - Use `(user?.role === "PRO_USER" || user?.role === "ADMIN")` to prevent boolean text artifacts.
3. **Implement Sage & Mint Aesthetic**:
   - Apply `#F0FDF4`, `#3B9E66`, `#FF7A59`, `#F8FAF9`, rounded-2xl/3xl geometry, and smooth transition states.
4. **Preserve Navigation & Dictation Reset Flow**:
   - Maintain route `/practice/[lessonId]` navigation.
   - Maintain `ConfirmationModal` for 100% completed lessons to reset progress.
5. **Ensure Type Safety & Zero Build Errors**:
   - Ensure strict TypeScript typing across all new library components and verification with `npm run build`.
