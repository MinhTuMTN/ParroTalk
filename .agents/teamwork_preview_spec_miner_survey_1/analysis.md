# ParroTalk Library Page — Comprehensive Stitch Design Specification

> **Source Project ID**: `6746061009457785076`  
> **Target Screen ID**: `d6505b511b0b403fb2a5119b018d74dc` (*ParroTalk Library - Annotated Updates / Final Edition*)  
> **Additional Reference Screens**: `cd74f00c654e4c2db942eab8e77b512c` (*Unified Header Layout*), `807c8468404441daa7bbc035d8471cb6` (*Streak & Right Search*), `fb3fd5b6d7c146b69087908ad7b0ab9e` (*Classic Curator / Processing Queue*), `9028246f28ad4e1ba003499595688f89` (*Hidden Processing & Streak*), `f04fa51e8d1e4f20b07a0e2fcc8dde11` (*Mobile Specs*), `DESIGN.md` (*ParroTalk Sage & Mint Design System*)

---

## 1. Executive Summary & Design Direction

The ParroTalk Library redesign transitions the existing simple lesson list into a **rich, organic, multimodal EdTech content hub** utilizing a **Sage & Mint** educational aesthetic with **warm Coral/Peach** gamification accents.

### Key Visual & UX Pillars:
1. **Sage & Mint Palette**: Primary green tone `#006d3e` / `#3B9E66` representing growth and focus, paired with soft mint tinted containers (`#F0FDF4`, `#EAF3ED`, `#F8FAF9`).
2. **Warm Coral / Peach Streaks**: Accent `#FF7A59` / `#fd7958` with fire iconography for daily practice streaks and momentum tracking.
3. **Curated & Chunked Discovery**: Replaces a plain paginated list with categorized thematic shelves:
   - *Continue Learning (Tiếp tục học)*: Progress-tracked resume cards with play buttons and completion percentage bars.
   - *Your Uploaded Lessons (Bài học đã tải lên)*: Private/custom lessons with readiness badges ("Sẵn sàng").
   - *Processing Queue (Đang xử lý)*: Live audio/video transcription progress with animated shimmer bars.
   - *6 Minute English (BBC)*: Audio podcasts with episode badges.
   - *Work & Career (Công việc & Nghề nghiệp)*: Gradient-styled business lessons.
   - *Technology (Công nghệ)*: Tech-focused English lessons.
   - *Health & Lifestyle (Sức khỏe & Lối sống)*: Lifestyle-focused English lessons.
4. **Micro-Interactions & Tactile Feedback**:
   - Floating circular play buttons with scale transforms (`hover:scale-105 active:scale-95`).
   - Sticky top navigation with backdrop blur and user avatar dropdown menu (Streak banner, profile, logout).
   - Category filter pill chips with active highlighting.
   - Floating Processing Action Button (FAB) at bottom-right with continuous or hover rotational animation (`hourglass_top`).

---

## 2. Design Tokens & Color Palette

### 2.1. Color Tokens (Hex & Tailwind Mapping)

| Token Name | Hex Code | Material / Tailwind Role | Usage in Library Page |
|---|---|---|---|
| `primary` | `#006d3e` / `#3B9E66` | Primary Brand & CTA | Active tabs, progress bar fill, primary buttons, card hover titles |
| `primary-container` | `#49ab72` / `#4EAA78` | Soft Primary Container | Card cover gradient, upload cards, active badge backgrounds |
| `primary-fixed` | `#95f7b7` / `#D1FAE5` | Fixed Mint Light | Accent tags, hover highlights, light button backgrounds |
| `primary-fixed-dim` | `#79da9c` / `#A7F3D0` | Soft Sage Border | Subtle borders, active pill borders, waveform bars |
| `on-primary` | `#ffffff` | Primary Contrast Text | Text on primary buttons, badges, and headers |
| `on-primary-container` | `#00391e` / `#064E3B` | High-contrast Dark Green | Heading text inside mint banners |
| `secondary` | `#a7391e` / `#FF7A59` | Secondary Accent / Coral | Streak flame icon, streak text, progress indicators |
| `secondary-container` | `#fd7958` / `#FFE8E0` | Coral Tint Container | Streak banner background, "6 MIN" badge, processing bars |
| `secondary-fixed` | `#ffdad2` / `#FFEDD5` | Coral Light Tint | Streak card container background |
| `on-secondary-fixed` | `#3c0700` / `#7C2D12` | Dark Coral Text | Streak card title text |
| `tertiary` | `#855300` / `#F59E0B` | Warm Amber Accent | Topic tags, star ratings, highlight dividers |
| `tertiary-container` | `#d58800` / `#FEF3C7` | Amber Tint Container | Topic badge container, fire streak dropdown glow |
| `tertiary-fixed-dim` | `#ffb95f` | Warm Gold / Sparkle | Divider sparkle text ("✨ Khám phá bài học công khai"), FAB icon |
| `background` | `#f9f9ff` / `#F8FAF9` | Base Page Background | Full page background |
| `surface` | `#f9f9ff` / `#F8FAF9` | Base Surface | Page background, cards background |
| `surface-container-lowest` | `#ffffff` | Pure White | Card surfaces, search input background, header background |
| `surface-container-low` | `#f1f3ff` / `#F2F7F4` | Very Light Tint | Processing section container, profile card inner banner |
| `surface-container` | `#e9edff` / `#EAF3ED` | Light Tint Container | Filter chip background, dropdown hover background |
| `surface-container-high` | `#e1e8fd` / `#DFECE3` | Elevated Surface | Avatar background, processing file icon background, FAB background |
| `surface-container-highest`| `#dce2f7` / `#D2E3D8` | Border / Inactive Track | Progress bar background track, streak inactive day circles |
| `on-surface` | `#141b2b` / `#111827` | Slate 900 High Contrast | Main headlines, section titles, card titles |
| `on-surface-variant` | `#3f4941` / `#4B5563` | Slate 600 Muted Text | Subtitles, duration labels, episode counts, inactive tabs |
| `outline` | `#6f7a71` / `#9CA3AF` | Neutral Gray Outline | Strong borders |
| `outline-variant` | `#bec9bf` / `#E5E7EB` | Soft Border Tint | Card border outlines (`border-outline-variant/30`), dividers |
| `error` | `#ba1a1a` / `#EF4444` | Red Alert / Status | "BBC" badge, notification dot, logout link |
| `error-container` | `#ffdad6` / `#FEE2E2` | Light Red Tint | "TED" badge container, logout hover background |
| `inverse-surface` | `#293040` / `#0F172A` | Slate 900 Dark Neutral | Footer background, dark card overlays |
| `inverse-on-surface` | `#edf0ff` / `#F9FAFB` | White / Off-white Text | Footer text, overlay timestamps |

---

## 3. Typography Hierarchy

- **Primary Font Family**: `Plus Jakarta Sans`, sans-serif (imported via Google Fonts `wght@400;500;600;700;800`)
- **Iconography**: `Material Symbols Outlined` (filled & outlined font-variation-settings) and `Lucide-React` (compatible SVG set).

| Role | Size | Weight | Line Height | Tracking | Example Text / Element |
|---|---|---|---|---|---|
| **Headline XL (Page Title)** | `32px - 36px` (`text-3xl` / `text-4xl`) | `700` / `800` (Bold/Extrabold) | `40px - 44px` | `-0.025em` | `Library` |
| **Headline LG (Section Title)** | `20px - 24px` (`text-xl` / `text-2xl`) | `700` (Bold) | `28px - 32px` | `-0.02em` | `Continue Learning`, `6 Minute English` |
| **Headline MD (Card Title)** | `14px - 16px` (`text-sm` / `text-base`) | `700` (Bold) | `20px - 22px` | `-0.01em` | `Biến đổi khí hậu và tương lai Trái Đất` |
| **Subheading / Description** | `14px - 16px` (`text-sm` / `text-base`) | `400` / `500` (Regular/Medium) | `22px - 24px` | `normal` | `Khám phá và luyện nghe tiếng Anh` |
| **Label SM (Badges/Tags)** | `10px - 12px` (`text-[10px]` / `text-xs`) | `700` / `800` (Bold/Extrabold) | `14px - 16px` | `0.02em` uppercase | `BBC`, `6 MIN`, `TED`, `VOA`, `UPLOAD`, `TOPIC` |
| **Body SM / Metadata** | `12px` (`text-xs`) | `400` / `500` (Regular/Medium) | `16px` | `normal` | `Ep. 032 · 6 min`, `Đã hoàn thành` |
| **Progress Percentage** | `12px` (`text-xs`) | `600` / `700` (Semibold/Bold) | `16px` | `normal` | `62%`, `35%`, `81%` |

---

## 4. Full HTML/DOM Hierarchy & Page Layout Architecture

```
├── Header (Sticky Top Nav: max-w-full / px-4 md:px-8 py-3 bg-surface-container-lowest border-b)
│   ├── Logo & Brand (forum icon [#fd7958] + "ParroTalk" [Plus Jakarta Sans font-bold])
│   ├── Desktop Nav Links (Home, Library [active pill bg-primary-container/20], Practice, Tiến độ)
│   └── Right Actions
│       ├── Search Icon Button
│       ├── Notification Button (with red indicator dot [#EF4444])
│       └── User Avatar Pill ("MN") + Dropdown Menu (on hover/click: Name, Role, Streak Banner, Profile, Logout)
│
├── Main Container (flex-1 w-full mx-auto space-y-12 pb-24)
│   │
│   ├── 1. Hero & Search Banner (bg-[#F0FDF4] py-8 border-b border-primary-container/20)
│   │   └── Container (max-w-6xl mx-auto px-4 md:px-8 flex flex-col md:flex-row justify-between items-start md:items-center gap-6)
│   │       ├── Left Column: Title ("Library") + Subtitle ("Khám phá và luyện nghe tiếng Anh")
│   │       └── Right Column: Search Bar (pl-12 pr-4 py-3 rounded-full border-primary) + Quick Category Chips (Work & Career, Technology, TED Talks, 6 Minute English)
│   │
│   ├── 2. Streak Motivation Banner (max-w-6xl mx-auto px-4 md:px-8)
│   │   └── Card (bg-secondary-fixed / bg-secondary-container/10 rounded-xl/2xl p-4 flex items-center justify-between border border-secondary-container/20)
│   │       ├── Left Group: Fire Icon Avatar (w-10 h-10 bg-white rounded-full text-secondary) + Text ("12 Day Streak!" / "You're on fire! Keep practicing...")
│   │       └── Right Action: "View Progress" link button (or 7-day weekly activity circles: M T W T F S S)
│   │
│   ├── 3. Section: "Continue Learning" (Tiếp tục học)
│   │   └── Header: play_arrow icon + "Continue Learning" + "See All >" link
│   │   └── Grid: 4 columns (1 col mobile, 2 sm, 4 lg)
│   │       └── Card: Media Header (primary bg / thumbnail + central play button) + Tag row (BBC/TED/VOA badge + duration) + Title + Completion Progress Bar
│   │
│   ├── 4. Section: "Your Uploaded Lessons" (Bài học của bạn)
│   │   └── Header: menu_book icon + "Your Uploaded Lessons" + "See All >" link
│   │   └── Grid: 3 columns (1 col mobile, 3 cols md)
│   │       └── Card: Media Header (bg-primary-container + "Sẵn sàng" status badge top-right + central play button) + "Upload" tag + duration + Title
│   │
│   ├── 5. Section: "Đang xử lý" (Your Processing Lessons / Upload Queue)
│   │   └── Header: sync icon (animate-spin) + "Đang xử lý" + "We're generating transcripts and vocabulary for these uploads."
│   │   └── Grid: 2 columns (1 col mobile, 2 cols md)
│   │       └── Processing Card: File icon (audio_file / video_file) + File Name + Shimmer Progress Bar (e.g. 80%, 60%) + Status subtext ("Extracting vocabulary...", "Generating transcript...")
│   │
│   ├── 6. Section Divider: Centered sparkle line ("✨ Khám phá bài học công khai")
│   │
│   ├── 7. Section: "6 Minute English" (BBC Curated Series)
│   │   └── Header: headphones icon + "6 Minute English" + "See All >" link
│   │   └── Grid: 4 columns
│   │       └── Card: Cover Header (bg-primary + "6 MIN" badge + "BBC" watermark + Episode Title centered) + Footer ("Ep. 032 · 6 min")
│   │
│   ├── 8. Section: "Work & Career" (Công việc & Nghề nghiệp)
│   │   └── Header: work icon + "Work & Career (Công việc & Nghề nghiệp)" + "See All >" link
│   │   └── Grid: 4 columns (or 3-4 cards)
│   │       └── Card: Gradient Cover (from-primary-container to-primary + "TOPIC" badge + "ParroTalk" watermark + Title) + Footer ("Lesson 01 · 8 min")
│   │
│   ├── 9. Section: "Technology" (Công nghệ)
│   │   └── Header: computer icon + "Technology (Công nghệ)" + "See All >" link
│   │   └── Grid: 4 columns
│   │       └── Card: Gradient Cover (from-blue-500 to-indigo-800 + "TOPIC" badge + "ParroTalk" watermark + Title) + Footer ("Lesson 01 · 8 min")
│   │
│   └── 10. Section: "Health & Lifestyle" (Sức khỏe & Lối sống)
│       └── Header: favorite icon + "Health & Lifestyle (Sức khỏe & Lối sống)" + "See All >" link
│       └── Grid: 4 columns
│           └── Card: Gradient Cover (from-secondary-container to-secondary + "TOPIC" badge + "ParroTalk" watermark + Title) + Footer ("Lesson 01 · 8 min")
│
├── Persistent Floating Action Button (FAB) (fixed bottom-6 right-6 md:bottom-8 md:right-8 z-50)
│   └── Pill button: bg-surface-container-high + hourglass_top icon (rotating on hover) + "Processing (2)"
│
└── Footer (bg-inverse-surface [#293040 / #0F172A] text-inverse-on-surface py-8 px-4 md:px-8)
    └── Container (max-w-6xl mx-auto flex flex-col md:flex-row justify-between items-center gap-4)
        ├── Logo + Brand ("ParroTalk")
        ├── Subtitle ("Luyện nghe tiếng Anh thông minh")
        ├── Nav Links ("Thư viện", "Luyện tập", "Tiến độ", "Về chúng tôi")
        └── Copyright ("© 2025 ParroTalk")
```

---

## 5. Card Anatomy Specifications

### 5.1. Continue Learning Card (Resume Lesson)
- **Container**: `bg-surface-container-lowest rounded-2xl border border-outline-variant/30 overflow-hidden shadow-sm hover:shadow-md transition-shadow flex flex-col group cursor-pointer`
- **Cover Header (`h-32`)**:
  - Background: `bg-primary` (or lesson thumbnail image).
  - Center Play Button: `w-12 h-12 rounded-full bg-white text-primary flex items-center justify-center hover:scale-105 transition-transform shadow-md`.
- **Card Body (`p-4 flex flex-col flex-1`)**:
  - Badge Row:
    - Source badge: `text-[10px] font-bold text-white bg-error px-1.5 py-0.5 rounded` (BBC) / `text-secondary-container bg-surface-container-highest` (6 MIN) / `text-error bg-error-container` (TED) / `text-primary bg-primary-container/30` (VOA).
    - Duration: `text-xs text-on-surface-variant flex items-center gap-1` with `schedule` clock icon + duration e.g. "6 min".
  - Title: `font-bold text-sm text-on-surface mb-4 leading-tight group-hover:text-primary transition-colors line-clamp-2`.
  - Progress Tracker:
    - Text: `flex justify-between text-xs text-on-surface-variant mb-1` -> Left: `"Đã hoàn thành"`, Right: `"62%"` (`text-primary font-medium`).
    - Bar: `w-full bg-surface-container-highest rounded-full h-1` (or `h-1.5`) -> Fill: `bg-primary h-full rounded-full w-[62%]`.

### 5.2. Uploaded Lesson Card (My Lessons)
- **Container**: `bg-surface-container-lowest rounded-2xl border border-outline-variant/30 overflow-hidden shadow-sm hover:shadow-md transition-shadow group cursor-pointer`
- **Cover Header (`h-32`)**:
  - Background: `bg-primary-container`
  - Top-Right Badge: `absolute top-2 right-2 bg-white/90 text-primary text-[10px] font-bold px-2 py-1 rounded-full shadow-sm` -> `"Sẵn sàng"`
  - Center Play Button: `w-12 h-12 rounded-full bg-white text-primary flex items-center justify-center hover:scale-105 transition-transform shadow-md`.
- **Card Body (`p-4`)**:
  - Badge Row: `text-[10px] font-bold text-primary bg-primary-container/30 px-1.5 py-0.5 rounded` -> `"Upload"` + duration `"6 min"`.
  - Title: `font-bold text-sm text-on-surface leading-tight group-hover:text-primary transition-colors line-clamp-2`.

### 5.3. Thematic Topic / Episode Card (Curated Shelves)
- **Container**: `bg-surface-container-lowest rounded-xl overflow-hidden border border-outline-variant/30 shadow-sm hover:shadow-md transition-all group cursor-pointer flex flex-col h-full`
- **Cover Header (`h-32`)**:
  - Gradients:
    - BBC: `bg-primary`
    - Work & Career: `bg-gradient-to-br from-primary-container to-primary`
    - Technology: `bg-gradient-to-br from-blue-500 to-indigo-800`
    - Health & Lifestyle: `bg-gradient-to-br from-secondary-container to-secondary`
  - Top-Left Badge: `absolute top-2 left-2 text-[10px] font-bold bg-tertiary-fixed-dim text-on-tertiary-fixed px-1.5 py-0.5 rounded` -> `"TOPIC"` / `"6 MIN"`
  - Top-Right Watermark: `absolute top-2 right-2 text-xs font-bold text-white opacity-50/70` -> `"BBC"` / `"ParroTalk"`
  - Center Title: `font-bold text-white text-center leading-tight px-4 mt-2 line-clamp-2`
- **Card Footer (`p-3 bg-surface-container-lowest flex items-center justify-between mt-auto`)**:
  - Subtext: `text-xs text-on-surface-variant` -> e.g. `"Lesson 01 · 8 min"` or `"Ep. 032 · 6 min"`.

### 5.4. Processing Queue Card (Live Transcription Status)
- **Container**: `bg-surface-container-lowest p-4 rounded-2xl border border-outline-variant/30 flex items-center gap-4 shadow-sm`
- **Left File Icon**: `w-12 h-12 rounded-xl bg-surface-container-high flex items-center justify-center text-on-surface-variant shrink-0` with `audio_file` or `video_file` icon.
- **Center Details**:
  - File Name: `font-semibold text-on-surface text-sm truncate mb-1` (e.g. `Q3_Earnings_Call_Recording.mp3`)
  - Shimmer Progress Bar:
    - Track: `flex-1 bg-surface-container-highest rounded-full h-1.5 overflow-hidden`
    - Fill: `bg-secondary-container h-1.5 rounded-full w-[80%] relative overflow-hidden`
    - Shimmer animation: `absolute inset-0 bg-white/30 w-full animate-[shimmer_2s_infinite] -translate-x-full`
  - Percentage: `text-xs font-medium text-on-surface-variant w-8` (e.g. `80%`, `60%`)
  - Status Subtitle: `text-[10px] text-on-surface-variant mt-1` (e.g. `Extracting vocabulary...`, `Generating transcript...`)

---

## 6. Features Discovered

| # | Category | Feature | Description | Inputs | Outputs | Error Behavior | Discovered Via |
|---|---|---|---|---|---|---|---|
| 1 | Navigation | Sticky Header Nav | Sticky top bar with brand logo, nav links (Home, Library [active pill], Practice, Tiến độ), Search button, Notification bell with red dot, and User Avatar with dropdown | Route path, user session | Rendered top app bar with active indicator and responsive links | Graceful fallback to default user avatar if profile image is missing | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 2 | Navigation | Profile & Streak Dropdown | Hover/click menu on user avatar displaying user name ("Minh Nguyen"), role ("Học viên"), streak card ("14 Day Streak! Luyện tập thêm 10 phút để duy trì"), and actions (Hồ sơ, Đăng xuất) | User profile data | Animated dropdown menu | Closes on click outside or escape | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 3 | Hero & Search | Hero Search Banner | Green-tinted banner (`#F0FDF4`) with headline "Library", subtitle "Khám phá và luyện nghe tiếng Anh", and rounded search input with category quick-chips | Search keyword string, selected chip | Filtered lesson lists, debounced query trigger | Shows empty state if 0 results match | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 4 | Hero & Search | Quick Category Filter Chips | Horizontal scrollable chip buttons ("Work & Career", "Technology", "TED Talks", "6 Minute English") for instant category selection | Click event on chip | Sets active category filter & updates lesson query | Resets to "All" on unselect | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 5 | Gamification | Streak Motivation Banner | Warm coral banner (`bg-secondary-fixed` / `bg-secondary-container/10`) with flame icon, streak count ("12 Day Streak!"), encouragement text ("You're on fire! Keep practicing to reach your goal."), and "View Progress" action (or 7-day activity circles) | `currentStreak`, `activeDays` from profile | Rendered streak banner | Hidden or displayed as 0 days if user has no streak | Screen `d6505b511b0b403fb2a5119b018d74dc` & `cd74f00c654e4c2db942eab8e77b512c` |
| 6 | Content Shelves | "Continue Learning" Section | Shelf of recently studied lessons with resume play button, source tag (BBC, 6 MIN, TED, VOA), duration, and progress bar with exact completion % | In-progress lesson items | 4-column responsive card grid | Shows empty state or fallback recommendation if no lessons are in progress | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 7 | Content Shelves | "Your Uploaded Lessons" Section | Shelf displaying user-created/uploaded lessons with "Sẵn sàng" (Ready) status pill, "Upload" tag, duration, and title | User uploaded lesson items (`getMyLessons`) | 3-column responsive card grid | Hidden or prompts "Upload your first lesson" if user is standard role or has no uploads | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 8 | Content Shelves | "Đang xử lý" (Processing Queue) | Live section displaying lessons currently undergoing audio transcription and vocabulary generation with animated shimmer progress bars | Processing lesson items (`status: PROCESSING/PENDING`) | 2-column card list with real-time % | Shows error badge if transcription fails | Screen `fb3fd5b6d7c146b69087908ad7b0ab9e` |
| 9 | Content Shelves | Curated Series: "6 Minute English" | Curated BBC podcast lessons shelf with "6 MIN" badge, BBC watermark, episode number, and duration | Category/Series filtered lessons | 4-column card grid | Displays generic placeholder if episode image/metadata missing | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 10 | Content Shelves | Curated Category: "Work & Career" | Business and career English lessons shelf with green gradient covers, "TOPIC" badge, ParroTalk watermark, and lesson index | Category lessons (`Work & Career`) | 4-column card grid | Falls back to all lessons if category empty | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 11 | Content Shelves | Curated Category: "Technology" | Tech-focused English lessons shelf with blue-to-indigo gradient covers, "TOPIC" badge, ParroTalk watermark, and lesson index | Category lessons (`Technology`) | 4-column card grid | Falls back to all lessons if category empty | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 12 | Content Shelves | Curated Category: "Health & Lifestyle" | Lifestyle and health English lessons shelf with coral-to-peach gradient covers, "TOPIC" badge, ParroTalk watermark, and lesson index | Category lessons (`Health & Lifestyle`) | 4-column card grid | Falls back to all lessons if category empty | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 13 | Global Component | Persistent Processing FAB | Floating pill button at bottom-right showing `hourglass_top` icon + `Processing (2)` count with hover rotation | Number of active processing jobs | Fixed bottom-right action button | Hidden if `processingCount === 0` | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 14 | Navigation | Responsive Mobile Bottom Nav | Docked/floating pill bar at screen bottom on mobile with Home, Library (active), Practice, Profile icons | Viewport width `< 768px` | Rendered floating pill bar with active indicator | Hidden on desktop viewports (`md:hidden`) | Screen `f04fa51e8d1e4f20b07a0e2fcc8dde11` |
| 15 | UI States | Shimmer Skeleton Loading | Skeleton placeholders mirroring the hero banner, continue learning cards, and shelf grids while data is loading | `loading === true` | Pulsing gray/mint skeleton cards | Replaces full layout until API response arrives | Screen `d6505b511b0b403fb2a5119b018d74dc` |
| 16 | UI States | Empty State Feedback | Friendly illustration / icon container with message "No lessons found. Try tweaking your filters or searching for something else." and a Reset Filters button | Search/filter returning 0 items | Centered card container with search icon and clear action | Clear button resets search and category filter | Codebase `page.tsx:244` |
| 17 | Interactivity | Completed Lesson Reset Modal | Modal asking "Study Again? You have already completed this lesson. Would you like to start from the beginning? Your current progress will be reset." when clicking a 100% completed lesson | Click on completed lesson card | Modal with "Start Over" and "Cancel" buttons | Preserves existing progress on cancel | Codebase `LessonCard.tsx:105` |

---

## 7. Edge Cases & Handling

| # | Feature | Input / Condition | Observed & Recommended Behavior |
|---|---|---|---|
| 1 | Search Bar | Special characters or emojis (e.g. `!@#$%^&*()`, `🎉`) | Input is safely sanitized; debounced URL sync uses `encodeURIComponent`; if no match, displays Empty State cleanly. |
| 2 | Long Titles | Very long lesson title (e.g. `Academic Writing: Từ Paragraph đến Essay trong môi trường quốc tế chuyên sâu`) | Clamped with `line-clamp-2` and `leading-tight` to maintain consistent card height across the grid. |
| 3 | Missing Thumbnail | Lesson has no thumbnail URL | Falls back to styled gradient cover with category badge, ParroTalk watermark, and centralized play button. |
| 4 | Processing Queue | User has 0 processing lessons | Persistent FAB is automatically hidden; "Đang xử lý" section is omitted from the page. |
| 5 | Unauthorized / Guest | User session expired or unauthenticated | Redirects to `/login` or shows public lessons only; hides private "Your Uploaded Lessons" and "Đang xử lý" shelves. |
| 6 | Standard User vs Pro | User role is `USER` (not `PRO_USER` / `ADMIN`) | "Your Uploaded Lessons" tab/shelf displays an "Upgrade to Pro to upload private lessons" CTA card. |
| 7 | Zero Streak | User hasn't practiced yet (`currentStreak === 0`) | Banner shows welcoming message: "Start your streak today! Complete 1 lesson to earn your first flame." |
| 8 | Mobile Viewport (<640px) | Narrow phone screen (320px - 390px) | Card grids collapse to single column; category chips and continue learning shelves support smooth touch horizontal swipe (`overflow-x-auto hide-scroll snap-x`). |

---

## 8. Exact Copy Text, Placeholders & Iconography Dictionary

### 8.1. Header & Navigation
- **Brand Title**: `ParroTalk`
- **Nav Items**: `Home`, `Library`, `Practice`, `Tiến độ` (or `Progress`)
- **User Role**: `Học viên` / `Pro User` / `Admin`
- **Streak Dropdown**: `14 Day Streak!`, `Luyện tập thêm 10 phút để duy trì`
- **Dropdown Links**: `Hồ sơ`, `Đăng xuất`

### 8.2. Hero & Search Banner
- **Page Title**: `Library`
- **Page Subtitle**: `Khám phá và luyện nghe tiếng Anh`
- **Search Placeholder**: `Tìm bài học, chủ đề, chương trình...`
- **Category Chips**: `Work & Career`, `Technology`, `TED Talks`, `6 Minute English`

### 8.3. Streak Motivation Banner
- **Headline**: `12 Day Streak!` (or `12 Days Streak!`)
- **Subtitle**: `You're on fire! Keep practicing to reach your goal.`
- **Action**: `View Progress`

### 8.4. Section Headlines & Icons
- **Continue Learning**: Icon: `play_arrow`, Text: `Continue Learning` (or `Tiếp tục học`), Link: `See All` + `chevron_right`
- **Your Uploaded Lessons**: Icon: `menu_book`, Text: `Your Uploaded Lessons` (or `Bài học đã tải lên`), Link: `See All` + `chevron_right`
- **Processing Queue**: Icon: `sync` (spinning), Text: `Đang xử lý`, Subtitle: `We're generating transcripts and vocabulary for these uploads.`
- **Public Exploration Divider**: `✨ Khám phá bài học công khai`
- **6 Minute English**: Icon: `headphones`, Text: `6 Minute English`, Link: `See All` + `chevron_right`
- **Work & Career**: Icon: `work`, Text: `Work & Career (Công việc & Nghề nghiệp)`, Link: `See All` + `chevron_right`
- **Technology**: Icon: `computer`, Text: `Technology (Công nghệ)`, Link: `See All` + `chevron_right`
- **Health & Lifestyle**: Icon: `favorite`, Text: `Health & Lifestyle (Sức khỏe & Lối sống)`, Link: `See All` + `chevron_right`
- **FAB**: Icon: `hourglass_top`, Text: `Processing (2)`
- **Footer**: `ParroTalk`, `Luyện nghe tiếng Anh thông minh`, Links: `Thư viện`, `Luyện tập`, `Tiến độ`, `Về chúng tôi`, Copyright: `© 2025 ParroTalk`
