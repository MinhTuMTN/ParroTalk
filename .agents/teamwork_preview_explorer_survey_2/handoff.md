# Handoff Report — Frontend Design System, UI Primitives & Component Architecture

**Agent**: `teamwork_preview_explorer_survey_2`  
**Date**: 2026-08-23  
**Working Directory**: `d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_2`  
**Target Project**: `parro-talk-frontend`  
**Milestone**: Phase 1 Exploration & Architecture Planning

---

## 1. Observation

1. **Framework & Dependencies (`parro-talk-frontend/package.json:1-33`)**:
   - `next`: `16.2.3` (App Router, Turbopack)
   - `react`: `19.2.4`, `react-dom`: `19.2.4`
   - `tailwindcss`: `^4`, `@tailwindcss/postcss`: `^4`
   - `lucide-react`: `^1.8.0`
   - `axios`: `^1.15.0`, `use-debounce`: `^10.1.1`, `canvas-confetti`: `^1.9.4`, `react-player`: `^2.16.1`
   - Build scripts: `"dev": "next dev"`, `"build": "next build"`, `"start": "next start"`, `"lint": "eslint"`.
   - Build Verification result: Turbopack compiled successfully in 25.7s. Next.js type check failed due to a legacy dangling component: `features/lesson/components/LessonSection.tsx:4:10: Type error: Module '"../services/lessonService"' has no exported member 'LibrarySection'`. `LessonSection.tsx` is not imported anywhere else in the application.

2. **Tailwind & Theme Setup (`parro-talk-frontend/app/globals.css:1-137`)**:
   - Uses `@import "tailwindcss";` and `@theme` block defining `--font-sans`, `--font-headline`, `--font-display`, `--font-body` using `var(--font-plus-jakarta-sans)`.
   - Base body style: `background-color: #f8faf9; color: #111827;`.
   - Custom utility classes: `.glass-card` (lines 25-31), `.soft-card` (lines 33-43), `.gradient-sage-card` (lines 45-49), `.btn-press` / `.btn-press-3d` (lines 52-72), `.waveform-bar` (lines 75-87), `.animate-float` (lines 90-104), `.animate-bounce-subtle` (lines 106-117), `.no-scrollbar` / `.hide-scrollbar` (lines 120-129).

3. **Font Setup (`parro-talk-frontend/app/layout.tsx:9-14`)**:
   - `Plus_Jakarta_Sans` imported from `next/font/google` with weights `["400", "500", "600", "700", "800"]`, subsets `["latin", "vietnamese"]`, and CSS variable `--font-plus-jakarta-sans`.

4. **Design Tokens (`parro-talk-frontend/lib/constants/colors.ts:8-83` & `DESIGN.md`)**:
   - Primary Sage & Mint: `primary.500: "#3b9e66"`, `primary.50: "#f0fdf4"`, `primary.100: "#dcfce7"`, `primary.200: "#bbf7d0"`, `primary.400: "#4eaa78"`, `primary.700: "#047857"`.
   - Secondary Coral: `secondary.500: "#ff7a59"`, `secondary.100: "#ffedd5"`, `secondary.700: "#c2410c"`.
   - Amber Accent: `accent.500: "#f59e0b"`, `accent.100: "#fef3c7"`.
   - Backgrounds: `background.page: "#f8faf9"`, `background.surface: "#ffffff"`.

5. **Existing UI Primitives (`parro-talk-frontend/components/ui/`)**:
   - `Button.tsx`: Supports variants `primary`, `secondary`, `outline`, `ghost`, `danger`, size modifiers, `leftIcon`.
   - `Badge.tsx`: Supports tones `success`, `neutral`, `info`, `warning`.
   - `Input.tsx`: Supports `withSearchIcon` using Lucide `Search`.
   - `ConfirmationModal.tsx`: Accessible confirmation dialog with loading spinner.
   - `FloatingToast.tsx`: Toast notifications (`info`, `success`, `warning`, `error`).
   - `Switch.tsx`: Toggle switch component.
   - `Table.tsx`, `Textarea.tsx`, `Label.tsx`, `FormValidation.tsx`.

6. **Stitch Screen Extract (`6746061009457785076` / `d6505b511b0b403fb2a5119b018d74dc`)**:
   - Screen Title: "ParroTalk Library - Annotated Updates".
   - Key visual modules:
     - Top Navigation with search trigger, notifications, and User Avatar with streak dropdown.
     - Library Hero Section (`bg-[#F0FDF4]`) with heading, pill search input, and category chips (Work & Career, Technology, TED Talks, 6 Minute English).
     - Streak Card (`12 Day Streak! You're on fire! Keep practicing to reach your goal.`) in soft coral/peach (`#FFEDD5`).
     - "Continue Learning" section with 4 cards displaying completion percentages (62%, 35%, 81%, 20%), channel badges (BBC, 6 MIN, TED, VOA), and duration.
     - "Your Uploaded Lessons" section with ready status badges (`Sẵn sàng`) and upload tag.
     - Section divider with exploration banner: `✨ Khám phá bài học công khai`.
     - Categorized topic sections: *6 Minute English* (BBC), *Work & Career* (emerald gradient), *Technology* (blue/indigo gradient), *Health & Lifestyle* (coral/peach gradient).
     - Floating Action Button (FAB) for background processing (`Processing (2)` with rotating hourglass).
     - Dark slate footer (`#0F172A`).

---

## 2. Logic Chain

1. **Styling Consistency**: The application is built on Tailwind CSS v4 with unified design tokens in `lib/constants/colors.ts` and `app/globals.css`. The Stitch design tokens align directly with this Sage & Mint aesthetic (`#3B9E66` primary, `#FF7A59` / `#FFEDD5` streak, `#F0FDF4` hero).
2. **Component Reuse vs. Extension**: While `components/ui/` provides core primitives (`Button`, `Badge`, `Input`, `ConfirmationModal`), the current `components/library/` directory is empty. The existing `app/(main)/library/page.tsx` was a monolithic 291-line component mixing data fetching, URL sync, category pills, featured banner, and lesson cards.
3. **Modularization Strategy**: Breaking down the Library page into focused, single-responsibility components under `components/library/` will:
   - Encapsulate distinct sections (`ContinueLearningSection`, `UploadedLessonsSection`, `TopicSection`, `LibraryHero`, `StreakBanner`, `ProcessingFAB`).
   - Create a reusable `ProgramCard` capable of rendering progress cards, upload cards, and topic cards with gradients.
   - Provide a dedicated `LibrarySkeleton` that mirrors the multi-section layout to prevent cumulative layout shift (CLS).
   - Maintain full backwards compatibility with existing backend APIs (`lessonService.getAllLessons`, `lessonService.getMyLessons`, `lessonService.getUserProfile`, `lessonService.getCategories`).

---

## 3. Caveats

- **Icons**: Stitch mockup references Google Material Symbols (e.g. `forum`, `local_fire_department`, `headphones`, `work`, `computer`, `favorite`, `hourglass_top`). Since the project standard is `lucide-react`, we should map these icons to their corresponding Lucide equivalents (`MessageSquare`, `Flame`, `Headphones`, `Briefcase`, `Laptop`, `Heart`, `Hourglass`, etc.) for consistency and tree-shaking efficiency.
- **Backend Data Mapping**: Topic sections (Work & Career, Tech, Health) in Stitch can be dynamically populated from backend categories or filtered from `lessonService.getAllLessons()` by category ID.

---

## 4. Conclusion

The frontend design system and build infrastructure are ready for the Library page redesign. We recommend structuring the library components in `components/library/` with:
- `types.ts` for clean data models.
- `LibraryHeader.tsx` & `LibraryHero.tsx` for header and search/filter interactions.
- `StreakBanner.tsx` for streak display.
- `SectionHeader.tsx` & `ProgramCard.tsx` for modular section rendering.
- `ContinueLearningSection.tsx`, `UploadedLessonsSection.tsx`, and `TopicSection.tsx` for the main content rows.
- `ProcessingFAB.tsx` for active background transcription jobs.
- `LibrarySkeleton.tsx` and `EmptyState.tsx` for robust loading and empty states.
- Clean up / remove legacy unused `features/lesson/components/LessonSection.tsx` to ensure `npm run build` passes with 0 type errors.

---

## 5. Verification Method

1. **Design System & Token Verification**:
   - Inspect `d:\Projects\english-dictation\parro-talk-frontend\app\globals.css` and `lib/constants/colors.ts`.
   - Verify that all color classes, custom utilities (`.no-scrollbar`, `.glass-card`, `.btn-press`), and font variables are properly defined.
2. **Component Primitives Verification**:
   - Inspect `d:\Projects\english-dictation\parro-talk-frontend\components\ui\`.
3. **Build & Type-Check Verification**:
   - Delete/fix obsolete `features/lesson/components/LessonSection.tsx` and run `npm run build` from `parro-talk-frontend`.
   - Ensure 0 TypeScript errors and successful production build generation.
