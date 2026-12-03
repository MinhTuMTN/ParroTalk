# Project: ParroTalk Library Page Redesign

## Architecture
- **Framework**: Next.js 16.2.3 (App Router), React 19.2.4, TypeScript 5+
- **Styling**: Tailwind CSS v4, Plus Jakarta Sans, Sage & Mint theme tokens (`#3B9E66`, `#FF7A59`, `#F59E0B`, `#F8FAF9`, `#F0FDF4`)
- **Iconography**: Lucide React (`Search`, `Flame`, `Play`, `Headphones`, `Briefcase`, `Laptop`, `Heart`, `Sparkles`, `Hourglass`, `Clock`, `ArrowRight`, `Upload`, etc.)
- **Micro-interactions**: `.btn-press`, `.soft-card`, `.glass-card`, `.no-scrollbar`, hover card elevations and gradient transitions
- **State & Data Flow**:
  - URL Query Parameter Sync (`q`, `category`, `tab`, `page`)
  - Integration with `lessonService.getAllLessons`, `lessonService.getMyLessons`, `lessonService.getCategories`, `streakService.getMyStreak`, `authContext`
  - Client-side graceful fallbacks for in-progress and curated shelves

## Feature Inventory
| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| 1 | Design Tokens & Types | TypeScript interfaces (`LibraryLesson`, `LibrarySection`, `ContinueLearningItem`, `CategoryChip`, `StreakData`) & clean styling | M1 | survey (DONE) |
| 2 | Skeletons & Empty States | Multi-shelf skeleton loaders mirroring exact layout and empty state with clear filter CTA | M1 | survey (DONE) |
| 3 | Streak Motivation Widget | Coral/peach banner with fire icon, streak count, motivational text, and progress link | M1 | survey / Stitch `d6505b51` (DONE) |
| 4 | Processing FAB & Queue | Floating action button with spinning hourglass and modal/drawer showing active transcription queue | M1 & M3 | survey / Stitch `fb3fd5b6` (DONE) |
| 5 | Library Hero & Search Bar | Soft green `#F0FDF4` hero, responsive pill search bar, and interactive quick topic filter chips | M2 | survey / Stitch `d6505b51` (DONE) |
| 6 | Continue Learning Shelf | 4-column responsive grid of progress cards with channel badges (BBC, 6 MIN, TED, VOA), play overlay, duration, and progress bar with % | M2 | survey / Stitch `d6505b51` (DONE) |
| 7 | Your Uploaded Lessons Shelf | User uploaded lesson cards with "Sẵn sàng" / "Processing" status badges, duration, and action buttons | M2 | survey / Stitch `d6505b51` (DONE) |
| 8 | Curated Topic Shelves | 6 Minute English, Work & Career (emerald gradient), Technology (blue gradient), Health & Lifestyle (coral gradient) cards | M2 | survey / Stitch `d6505b51` (DONE) |
| 9 | Main Library Page Orchestration | Complete page integration with URL param sync, dynamic categories, tab switching, and completed lesson reset modal | M3 | survey / Stitch `d6505b51` (DONE) |
| 10 | Quality, Review & Build Verification | 2 Reviewers, 2 Challengers, Forensic Auditor, and 100% clean `npm run build` | M4 | specification (DONE - ALL PASS) |

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| 1 | Types, Primitives & Shared State | `components/library/types.ts`, `LibrarySkeleton.tsx`, `LibraryEmptyState.tsx`, `StreakBanner.tsx`, `ProcessingFab.tsx`, legacy fix | none | DONE |
| 2 | Library Cards & Section Components | `LibraryHero.tsx`, `ContinueLearningCard.tsx`, `ContinueLearningSection.tsx`, `UploadedLessonCard.tsx`, `UploadedLessonsSection.tsx`, `TopicLessonCard.tsx`, `CuratedShelfSection.tsx`, `index.ts` | M1 | DONE |
| 3 | Page Integration & Interactive Workflows | `app/(main)/library/page.tsx`, `ProcessingModal.tsx`, URL sync, category filtering, search, practice modal flow | M1, M2 | DONE |
| 4 | Verification, Challenge & Forensic Audit | 2 Reviewers, 2 Challengers, 1 Forensic Auditor, `npm run build` validation | M1, M2, M3 | DONE |

## Code Layout
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\types.ts` (M1)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\LibrarySkeleton.tsx` (M1)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\LibraryEmptyState.tsx` (M1)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\StreakBanner.tsx` (M1)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\ProcessingFab.tsx` (M1)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\LibraryHero.tsx` (M2)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\ContinueLearningCard.tsx` (M2)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\ContinueLearningSection.tsx` (M2)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\UploadedLessonCard.tsx` (M2)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\UploadedLessonsSection.tsx` (M2)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\TopicLessonCard.tsx` (M2)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\CuratedShelfSection.tsx` (M2)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\ProcessingModal.tsx` (M3)
- `d:\Projects\english-dictation\parro-talk-frontend\components\library\index.ts` (M2, M3)
- `d:\Projects\english-dictation\parro-talk-frontend\app/(main)/library/page.tsx` (M3)
