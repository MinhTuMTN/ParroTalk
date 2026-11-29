# Frontend Styling, Design Tokens, UI Primitives & Component Architecture Survey

**Explorer Agent**: `teamwork_preview_explorer_survey_2`  
**Date**: 2026-08-23  
**Target Scope**: ParroTalk Frontend (`parro-talk-frontend`) & Library Page Redesign  
**Reference Design**: Stitch Project `6746061009457785076`, Screen Node `d6505b511b0b403fb2a5119b018d74dc`

---

## 1. Executive Summary

This investigation surveys the frontend design system, Tailwind CSS v4 setup, design tokens, UI component primitives, Stitch mockup specifications, and recommended component modularization for the **ParroTalk Library Page Redesign**.

Key findings:
- **Build & Framework**: Next.js 16.2.3 (App Router with Turbopack), React 19.2.4, TypeScript 5 (strict mode enabled with path alias `@/*`).
- **Styling Architecture**: Tailwind CSS v4 (`@tailwindcss/postcss: ^4`, `tailwindcss: ^4`) with `@import "tailwindcss";` and `@theme` directives in `app/globals.css`.
- **Design Tokens**: Standardized Sage & Mint Educational Aesthetic (`lib/constants/colors.ts`, `DESIGN.md`), with Sage Green (`#3B9E66`), Mint accents (`#A7F3D0` / `#D1FAE5`), warm Coral/Peach (`#FF7A59` / `#FFEDD5`), Amber CTA accents (`#F59E0B`), and Slate neutrals.
- **UI Primitives Available**: `Button`, `Badge`, `Input`, `ConfirmationModal`, `FloatingToast`, `Switch`, `Table`, `Textarea`, `Label`, `FormValidation`.
- **Stitch Design Requirements**:
  - Library Hero with high-contrast search bar and category pill tags.
  - Streak announcement widget (`12 Day Streak!`).
  - "Continue Learning" section with progress bars (e.g. 62%, 35%, 81%, 20%) and channel badges (BBC, 6 MIN, TED, VOA).
  - "Your Uploaded Lessons" section with ready status badges.
  - Section divider with exploration banner (`✨ Khám phá bài học công khai`).
  - Categorized topic sections with custom themed headers and gradient card headers:
    - *6 Minute English* (BBC series)
    - *Work & Career* (Công việc & Nghề nghiệp - Emerald gradients)
    - *Technology* (Công nghệ - Blue/Indigo gradients)
    - *Health & Lifestyle* (Sức khỏe & Lối sống - Coral/Peach gradients)
  - Persistent Floating Action Button (FAB) for background audio transcription/processing status (`Processing (2)` with rotating hourglass).
  - Dark footer (`#0F172A` / `#293040`).

---

## 2. Build Environment & Package Configuration

### Package Ecosystem (`package.json`)
```json
{
  "name": "parro-talk-frontend",
  "version": "0.1.0",
  "private": true,
  "scripts": {
    "dev": "next dev",
    "build": "next build",
    "start": "next start",
    "lint": "eslint"
  },
  "dependencies": {
    "axios": "^1.15.0",
    "canvas-confetti": "^1.9.4",
    "lucide-react": "^1.8.0",
    "next": "16.2.3",
    "react": "19.2.4",
    "react-dom": "19.2.4",
    "react-player": "^2.16.1",
    "use-debounce": "^10.1.1"
  },
  "devDependencies": {
    "@tailwindcss/postcss": "^4",
    "@types/canvas-confetti": "^1.9.0",
    "@types/node": "^20",
    "@types/react": "^19",
    "@types/react-dom": "^19",
    "eslint": "^9",
    "eslint-config-next": "16.2.3",
    "tailwindcss": "^4",
    "typescript": "^5"
  }
}
```

### 2.1. Build & Typecheck Verification Findings
Running `npm run build` executes Turbopack compilation and Next.js type check.
- **Turbopack Compilation**: Successful in 25.7s.
- **Typecheck Issue Discovered**:
  - `features/lesson/components/LessonSection.tsx:4:10`: `Module '"../services/lessonService"' has no exported member 'LibrarySection'`.
  - **Context**: `LessonSection.tsx` is an obsolete/dangling component not imported anywhere in the application.
  - **Recommendation for Implementer**: Replace or delete `LessonSection.tsx` and implement the new modular section components in `components/library/` (`SectionHeader.tsx`, `ContinueLearningSection.tsx`, `UploadedLessonsSection.tsx`, `TopicSection.tsx`, `ProgramCard.tsx`) with strict, self-contained types in `components/library/types.ts`.

### TypeScript Configuration (`tsconfig.json`)
- Target: `ES2017`, Module: `esnext`, Module Resolution: `bundler`.
- Strict mode: `true`.
- Path Aliasing: `"@/*": ["./*"]` for clean imports across `components/`, `features/`, `lib/`, `hooks/`.

---

## 3. Styling System, Fonts & Design Tokens

### 3.1. Fonts
- **Primary Font**: `Plus Jakarta Sans` via `next/font/google` in `app/layout.tsx`.
- Configured weights: `400`, `500`, `600`, `700`, `800`.
- Subsets: `latin`, `vietnamese`.
- Variable: `--font-plus-jakarta-sans`.
- Theme mapping in `app/globals.css`:
  ```css
  @theme {
    --font-sans: var(--font-plus-jakarta-sans), -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    --font-headline: var(--font-plus-jakarta-sans), sans-serif;
    --font-display: var(--font-plus-jakarta-sans), sans-serif;
    --font-body: var(--font-plus-jakarta-sans), sans-serif;
  }
  ```

### 3.2. Color Tokens & Palette (`lib/constants/colors.ts` & `DESIGN.md`)

| Category | Token Key | Hex Value | Tailwind Class Equivalent | Purpose / Usage |
|---|---|---|---|---|
| **Primary (Sage)** | `primary.50` | `#F0FDF4` | `bg-[#F0FDF4]` / `bg-emerald-50` | Hero background banner, light tints |
| | `primary.100` | `#DCFCE7` | `bg-emerald-100` | Badge backgrounds, subtle chips |
| | `primary.200` | `#BBF7D0` | `border-emerald-200` | Focus outlines, card borders |
| | `primary.400` | `#4EAA78` | `bg-[#4EAA78]` | Secondary green accents |
| | `primary.500` | `#3B9E66` | `bg-[#3B9E66]` / `text-[#3B9E66]` | Main brand color, active tabs, buttons |
| | `primary.600` | `#2D8553` | `hover:bg-[#2D8553]` | Button hover states |
| | `primary.700` | `#047857` | `text-[#047857]` | High-contrast text on mint |
| | `primary.900` | `#064E3B` | `text-[#064E3B]` | Dark brand green headers |
| **Secondary (Coral)**| `secondary.50`| `#FFF7ED` | `bg-orange-50` | Streak background tint |
| | `secondary.100`| `#FFEDD5` | `bg-[#FFEDD5]` | Streak card banner background |
| | `secondary.500`| `#FF7A59` | `bg-[#FF7A59]` / `text-[#FF7A59]` | Fire streak icon, warm highlights |
| | `secondary.700`| `#C2410C` | `text-[#C2410C]` | High contrast streak text |
| **Accent / CTA** | `accent.100` | `#FEF3C7` | `bg-amber-100` | Hot badge, rating backgrounds |
| | `accent.500` | `#F59E0B` | `bg-[#F59E0B]` | Amber CTA, stars, notifications |
| **Topic Themes** | BBC Series | `#EF4444` / `#BA1A1A` | `bg-red-600` / `bg-rose-500` | 6 Minute English / BBC badges |
| | Tech Theme | `#2563EB` to `#4338CA` | `bg-gradient-to-br from-blue-500 to-indigo-800` | Technology cards header |
| | Health Theme | `#FF7A59` to `#EA580C` | `bg-gradient-to-br from-orange-400 to-red-500` | Health & Lifestyle cards |
| | Career Theme | `#3B9E66` to `#047857` | `bg-gradient-to-br from-emerald-500 to-teal-700`| Work & Career cards |
| **Neutrals & Surfaces**| `background.page`| `#F8FAF9` | `bg-[#F8FAF9]` | App page background |
| | `background.surface`| `#FFFFFF`| `bg-white` | Card & modal surfaces |
| | `background.cardMuted`| `#F2F7F4`| `bg-[#F2F7F4]` | Soft muted container |
| | `text.primary` | `#111827` | `text-slate-900` | Primary headings & text |
| | `text.secondary` | `#4B5563` | `text-slate-600` | Subtitles & card captions |
| | `text.muted` | `#9CA3AF` | `text-slate-400` | Timestamps, inactive labels |
| | `footer.dark` | `#0F172A` | `bg-slate-900` / `bg-[#293040]` | Footer surface |

### 3.3. Custom Utilities & Micro-Animations (`app/globals.css`)
- `.glass-card`: Frosted glass blur backdrop with subtle translucent border.
- `.soft-card`: White card with soft green ambient glow and smooth hover elevation.
- `.gradient-sage-card`: Gentle sage-tinted gradient card with subtle shadow.
- `.btn-press` & `.btn-press-3d`: Responsive tactile click/press micro-interactions (`transform: translateY(2px)`).
- `.waveform-bar`: Equalizer wave pulse animation for audio visualizers.
- `.animate-float`: 4s ease-in-out floating animation.
- `.animate-bounce-subtle`: 2s subtle bounce indicator.
- `.no-scrollbar` / `.hide-scrollbar`: Cross-browser hidden scrollbars for horizontal pill and category filters.

---

## 4. UI Primitives Inventory & Capabilities

| Primitive | File Path | Variants / Props | Notes & Compatibility |
|---|---|---|---|
| **Button** | `components/ui/Button.tsx` | `variant`: `primary`, `secondary`, `outline`, `ghost`, `danger`<br>`size`: `default`, `sm`, `lg`, `icon`<br>`leftIcon`: `ReactNode` | Fully styled with rounded-2xl and hover/active states. |
| **Badge** | `components/ui/Badge.tsx` | `tone`: `success`, `neutral`, `info`, `warning`<br>`children`: `ReactNode` | Rounded-full pill badge for status & categories. |
| **Input** | `components/ui/Input.tsx` | `withSearchIcon`: `boolean`<br>standard input HTML attributes | Rounded-2xl input with Lucide Search icon support and emerald ring focus. |
| **ConfirmationModal** | `components/ui/ConfirmationModal.tsx` | `isOpen`, `onClose`, `onConfirm`, `title`, `message`, `isLoading`, `confirmText`, `cancelText` | Accessible modal with escape key listener, backdrop blur, and loading spinner. |
| **FloatingToast** | `components/ui/FloatingToast.tsx` | `message`, `variant` (`info`, `success`, `warning`, `error`), `onClose` | Toast notification fixed at top right. |
| **Switch** | `components/ui/Switch.tsx` | `checked`, `onChange`, `disabled` | Accessible toggle switch with animated sliding pill. |
| **Table** | `components/ui/Table.tsx` | `Table`, `TableHeader`, `TableBody`, `TableRow`, `TableHead`, `TableCell` | Clean structured table components. |
| **Textarea** | `components/ui/Textarea.tsx` | Standard textarea HTML attributes | Styled textarea with emerald focus rings. |
| **Label** | `components/ui/Label.tsx` | Standard label HTML attributes | Accessible form label. |
| **FormValidation** | `components/ui/FormValidation.tsx` | `FormValidation`, `FormFieldError` | Accessible error banners and field-level error messages. |

---

## 5. Stitch Screen Specification Breakdown

From Stitch Project ID `6746061009457785076`, Screen Node ID `d6505b511b0b403fb2a5119b018d74dc`:

1. **Top Navigation Header**:
   - ParroTalk logo with chat/forum icon.
   - Nav items: Home (`/`), Library (`/library`, active pill state), Practice (`/practice`), Tiến độ (`/profile`).
   - Quick action icons: Search trigger, Notifications with unread badge dot (`bg-error`), User Avatar with streak dropdown menu (`14 Day Streak! Luyện tập thêm 10 phút để duy trì`).

2. **Library Hero & Search Banner**:
   - Background: Soft mint tint (`#F0FDF4` / `bg-emerald-50/70`).
   - Title: "Library" / "Khám phá và luyện nghe tiếng Anh".
   - Search bar: Pill input with Lucide `Search` icon, placeholder "Tìm bài học, chủ đề, chương trình...".
   - Quick Category Chips: Horizontal scrolling pill filters ("All", "Work & Career", "Technology", "TED Talks", "6 Minute English", "Daily Life", etc.).

3. **Streak Banner Widget**:
   - Container: Rounded-2xl card with soft peach/coral background (`bg-[#FFEDD5]` or `bg-secondary-fixed`).
   - Left side: Circular white badge with fire icon (`local_fire_department` / Lucide `Flame`), bold title (`12 Day Streak!`), subtitle (`You're on fire! Keep practicing to reach your goal.`).
   - Right side: "View Progress" / "Xem tiến độ" action button linking to `/profile`.

4. **Continue Learning Section ("Tiếp tục học")**:
   - Section header: Play icon + "Continue Learning" + "See All" link with chevron.
   - 4-column responsive card grid.
   - Card anatomy:
     - Header thumbnail with centered Play button (white circle with hover scale).
     - Channel badge: `BBC` (red), `6 MIN` (gray), `TED` (rose), `VOA` (green).
     - Duration timestamp: `6 min`.
     - Title: Bold 2-line title with hover color transition.
     - Progress bar: "Đã hoàn thành" + percentage (`62%`, `35%`, `81%`, `20%`) + smooth emerald fill bar.

5. **Your Uploaded Lessons Section ("Bài học bạn đã tải lên")**:
   - Section header: Book icon (`menu_book` / Lucide `BookOpen`) + "Your Uploaded Lessons" + "See All" link.
   - 3-column responsive card grid.
   - Card anatomy:
     - Header with "Sẵn sàng" (Ready) pill badge + centered play button.
     - "Upload" channel badge + duration (`6 min`).
     - Lesson title (e.g. "Meeting Strategies in English Business Context", "Academic Writing", etc.).

6. **Exploration Section Divider**:
   - Clean horizontal divider with sparkling badge: `✨ Khám phá bài học công khai`.

7. **Categorized Topic & Program Sections**:
   - **6 Minute English (BBC)**:
     - Section header: Headphones icon (`headphones` / Lucide `Headphones`) + "6 Minute English" + "See All".
     - Cards: Top emerald banner with `6 MIN` badge, `BBC` logo, white bold title, episode badge (`Ep. 032 · 6 min`).
   - **Work & Career (Công việc & Nghề nghiệp)**:
     - Header: Briefcase icon (`work` / Lucide `Briefcase`) + "Work & Career (Công việc & Nghề nghiệp)".
     - Cards: Emerald gradient header banner (`from-emerald-600 to-teal-800`), `TOPIC` badge, `ParroTalk` tag, white bold title, lesson indicator (`Lesson 01 · 8 min`).
   - **Technology (Công nghệ)**:
     - Header: Computer icon (`computer` / Lucide `Laptop`) + "Technology (Công nghệ)".
     - Cards: Blue/Indigo gradient header banner (`from-blue-500 to-indigo-800`), `TOPIC` badge, white title, lesson indicator (`Lesson 01 · 8 min`).
   - **Health & Lifestyle (Sức khỏe & Lối sống)**:
     - Header: Heart icon (`favorite` / Lucide `Heart`) + "Health & Lifestyle (Sức khỏe & Lối sống)".
     - Cards: Coral/Peach gradient header banner (`from-orange-500 to-rose-600`), `TOPIC` badge, white title, lesson indicator (`Lesson 01 · 8 min`).

8. **Persistent Processing FAB (Floating Action Button)**:
   - Fixed at bottom-right (`fixed bottom-6 right-6 z-50`).
   - Pill button with soft surface styling, subtle shadow, and border.
   - Left icon: Lucide `Hourglass` (or spinning loader).
   - Text: `Processing (2)` (dynamically showing user's active processing lessons).
   - Micro-interaction: Hover rotation of hourglass icon and gentle scale.

9. **Footer**:
   - Dark modern footer (`bg-[#0F172A]` / `bg-[#293040]`).
   - Logo, slogan, quick navigation links (Thư viện, Luyện tập, Tiến độ, Về chúng tôi), copyright.

---

## 6. Recommended Modular Component Architecture

To guarantee high maintainability, strict TypeScript type safety, testability, and zero code duplication, we propose organizing the Library redesign under `components/library/`:

```
components/library/
├── types.ts                     # TypeScript data interfaces for library sections & cards
├── LibraryHeader.tsx            # Sticky top nav with search trigger, notifications & UserMenu
├── LibraryHero.tsx              # Green banner with search bar & category filter chips
├── StreakBanner.tsx             # Daily practice streak announcement banner
├── SectionHeader.tsx            # Reusable header with icon, title, subtitle & "See All" action
├── ProgramCard.tsx              # Multi-variant card (Progress, Upload, Topic, BBC)
├── ContinueLearningSection.tsx  # In-progress lesson section with completion bars
├── UploadedLessonsSection.tsx   # User uploaded / private lessons section
├── TopicSection.tsx             # Reusable topic / program section with gradient cards
├── ProcessingFAB.tsx            # Fixed bottom-right background processing indicator
├── LibrarySkeleton.tsx          # Comprehensive skeleton loader preventing CLS
├── EmptyState.tsx               # Empty search / filter results state with reset button
└── index.ts                     # Barrel export for clean imports
```

### Component Breakdown & Interfaces

#### 1. `components/library/types.ts`
```typescript
export interface LibraryLesson {
  id: string;
  title: string;
  duration?: number;
  progress?: number;
  status?: "PENDING" | "PROCESSING" | "DONE" | "FAILED";
  thumbnail?: string;
  channel?: string;        // e.g. "BBC", "TED", "VOA", "ParroTalk", "Upload"
  category?: string;       // e.g. "Work & Career", "Technology", "Health"
  episode?: string;        // e.g. "Ep. 032", "Lesson 01"
  themeGradient?: string;  // Custom gradient for topic cards
  url?: string;
  createdAt?: string;
}

export interface SectionConfig {
  id: string;
  title: string;
  subtitleVi?: string;
  iconName: string;
  seeAllHref?: string;
  themeGradient?: string;
  badgeLabel?: string;
}
```

#### 2. `ProgramCard.tsx` (Unified Card Component)
- **Props**:
  - `lesson: LibraryLesson`
  - `variant: "progress" | "upload" | "topic" | "standard"`
  - `onResetProgress?: (lessonId: string) => void`
- **Features**:
  - Supports image thumbnail or themed CSS gradient banner (`from-blue-500 to-indigo-800`, `from-emerald-500 to-teal-700`, `from-orange-500 to-rose-600`).
  - Supports badge chips (channel, category, ready status).
  - Smooth hover scale effect on play button and image.
  - Formatted duration (`06:00` or `6 min`).
  - Integration with `ConfirmationModal` when resetting completed lessons.

#### 3. `LibraryHero.tsx`
- **Props**:
  - `searchQuery: string`
  - `onSearchChange: (q: string) => void`
  - `categories: Category[]`
  - `activeCategory: string`
  - `onSelectCategory: (id: string) => void`
- **Features**:
  - Responsive layout (stacks on mobile, side-by-side on desktop).
  - Search input with clear button.
  - Horizontal scrolling category tags with `.no-scrollbar`.

#### 4. `ProcessingFAB.tsx`
- **Props**:
  - `count: number`
  - `onClick?: () => void`
- **Features**:
  - Only visible when `count > 0`.
  - Fixed position at bottom right (`z-50`).
  - Micro-animated spinning/rotating hourglass on hover.

#### 5. `LibrarySkeleton.tsx`
- **Features**:
  - Skeleton structure mirroring hero, streak banner, continue learning grid (4 cards), and topic grids (4 cards).
  - Shimmer wave animation matching Tailwind standards.

---

## 7. Next Steps & Implementation Roadmap

1. **Phase 2 - Architecture & Interfaces**:
   - Create `components/library/types.ts`.
   - Setup barrel export `components/library/index.ts`.
2. **Phase 3 - Component Implementation**:
   - Implement primitive building blocks (`SectionHeader`, `ProgramCard`, `StreakBanner`, `ProcessingFAB`, `EmptyState`, `LibrarySkeleton`).
   - Implement section modules (`ContinueLearningSection`, `UploadedLessonsSection`, `TopicSection`, `LibraryHero`, `LibraryHeader`).
3. **Phase 4 - Page Integration & State Management**:
   - Assemble `app/(main)/library/page.tsx` integrating real backend services (`lessonService.getAllLessons`, `lessonService.getMyLessons`, `lessonService.getUserProfile`, `lessonService.getCategories`).
   - Handle loading, empty, and active filtering states.
4. **Phase 5 - Quality & Verification**:
   - Run `npm run build` to verify 0 TypeScript/lint/build errors.
   - Verify responsive behavior across mobile (<768px), tablet (768px-1024px), and desktop (1024px+).
