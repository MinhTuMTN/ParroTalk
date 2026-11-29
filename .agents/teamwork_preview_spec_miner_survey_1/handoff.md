# Handoff Report — Stitch Design Specification for ParroTalk Library Redesign

**Sender**: `teamwork_preview_spec_miner_survey_1`  
**Recipient**: `parent` (`bdbd9007-1e24-4c38-af26-46f8707f2221`)  
**Specification Report Path**: `d:\Projects\english-dictation\.agents\teamwork_preview_spec_miner_survey_1\analysis.md`  

---

## 1. Observation

1. **Authoritative Specification Probed**:
   - Stitch Project ID: `6746061009457785076` (*ParroTalk - English Learning Redesign*)
   - Target Screen ID: `d6505b511b0b403fb2a5119b018d74dc` (*ParroTalk Library - Annotated Updates / Final Edition*, isFavourite: true, size: 2560x4808).
   - Additional Referenced Screens & Files:
     - `projects/6746061009457785076/screens/12938211414978092502` (*DESIGN.md - Sage & Mint Design System*).
     - `projects/6746061009457785076/screens/cd74f00c654e4c2db942eab8e77b512c` (*Unified Header Layout*).
     - `projects/6746061009457785076/screens/807c8468404441daa7bbc035d8471cb6` (*Streak & Right Search*).
     - `projects/6746061009457785076/screens/fb3fd5b6d7c146b69087908ad7b0ab9e` (*Classic Curator / Live Processing Queue*).
     - `projects/6746061009457785076/screens/f04fa51e8d1e4f20b07a0e2fcc8dde11` (*Mobile Home & Navigation*).
   - Existing Codebase: `d:\Projects\english-dictation\parro-talk-frontend\app\(main)\library\page.tsx`, `features/lesson/services/lessonService.ts`, and `features/lesson/components/LessonCard.tsx`.

2. **Core Observable Elements in Target Screen `d6505b511b0b403fb2a5119b018d74dc`**:
   - **Header**: Sticky navigation with logo, nav links (`Home`, `Library` [active pill], `Practice`, `Tiến độ`), Search icon, Notification bell with red badge, User avatar ("MN") with dropdown menu (Minh Nguyen, Học viên, 14 Day Streak banner, Hồ sơ, Đăng xuất).
   - **Hero & Search**: Soft green background `#F0FDF4`, title "Library", subtitle "Khám phá và luyện nghe tiếng Anh", pill search input with placeholder `"Tìm bài học, chủ đề, chương trình..."`, quick category chips (`Work & Career`, `Technology`, `TED Talks`, `6 Minute English`).
   - **Streak Motivation Banner**: Coral/Peach container (`bg-secondary-fixed` / `bg-secondary-container/10`), fire icon in white circle, `"12 Day Streak!"`, `"You're on fire! Keep practicing to reach your goal."`, `"View Progress"` button.
   - **Continue Learning Shelf**: 4-column responsive grid with play button overlays, source tags (`BBC` [red], `6 MIN` [secondary], `TED` [error-container], `VOA` [primary-container]), duration tag (`schedule` 6 min), lesson titles, completion progress bar with percentage (`62%`, `35%`, `81%`, `20%`).
   - **Your Uploaded Lessons Shelf**: 3-column responsive grid with `"Sẵn sàng"` status pill, `"Upload"` tag, duration, and title.
   - **Divider**: Sparkle centered line: `"✨ Khám phá bài học công khai"`.
   - **Curated Thematic Shelves**:
     - *6 Minute English*: BBC podcast cards with `"6 MIN"` badge, episode index, and duration.
     - *Work & Career (Công việc & Nghề nghiệp)*: Emerald-to-green gradient cards with `"TOPIC"` badge, ParroTalk watermark, title, and `"Lesson 01 · 8 min"`.
     - *Technology (Công nghệ)*: Blue-to-indigo gradient cards with `"TOPIC"` badge, title, and `"Lesson 01 · 8 min"`.
     - *Health & Lifestyle (Sức khỏe & Lối sống)*: Coral-to-peach gradient cards with `"TOPIC"` badge, title, and `"Lesson 01 · 8 min"`.
   - **Persistent Processing FAB**: Fixed bottom-right pill button with `hourglass_top` icon + `"Processing (2)"`.
   - **Footer**: Inverse dark surface (`#293040` / `#0F172A`) with logo, links, and copyright `"© 2025 ParroTalk"`.

---

## 2. Logic Chain

1. **Step 1 (Source Extraction)**: By querying StitchMCP with `get_project` and `get_screen` for Screen `d6505b511b0b403fb2a5119b018d74dc` and downloading its raw HTML/CSS, we obtained the definitive layout structure and CSS class hierarchy.
2. **Step 2 (Design System Mapping)**: Cross-referencing `DESIGN.md` and the Tailwind theme config revealed the exact semantic tokens: Primary Green (`#006d3e` / `#3B9E66`), Secondary Coral (`#FF7A59` / `#fd7958`), Tertiary Amber (`#F59E0B`), and Slate Neutrals (`#111827`, `#4B5563`, `#F8FAF9`).
3. **Step 3 (Component Breakdown)**: The screen decomposes cleanly into modular components:
   - `Header` / `UserMenuDropdown`
   - `HeroSearchBanner` with `CategoryFilterChips`
   - `StreakMotivationBanner`
   - `ContinueLearningSection` with `ContinueLearningCard`
   - `UploadedLessonsSection` with `UploadedLessonCard`
   - `ProcessingQueueSection` (from screen `fb3fd5b6d7c146b69087908ad7b0ab9e`)
   - `CuratedShelfSection` (used for 6 Minute English, Work & Career, Tech, Lifestyle)
   - `ProcessingFAB`
   - `Footer`
   - UI State wrappers (`SkeletonLoader`, `EmptyState`, `ConfirmationModal`).
4. **Step 4 (Data Contract Compatibility)**: The current backend service (`lessonService.ts`) already exposes endpoints for `getAllLessons`, `getMyLessons`, `getCategories`, `getFeaturedLessons`, `getUserProfile` (with streaks), and `getLessonProgress`, making direct data-binding seamless without modifying backend APIs.

---

## 3. Caveats

- **No Caveats on Visual Spec**: The Stitch HTML/CSS provides 100% complete visual markup, dimensions, color hexes, typography weights, and copy text.
- **Dynamic Data vs Static Curated Categories**: The Stitch mockup displays 4 specific curated sections (`6 Minute English`, `Work & Career`, `Technology`, `Health & Lifestyle`). In implementation, these should either map to category IDs returned by `lessonService.getCategories()` or render the curated shelves when category matches exist.
- **FAB Click Action**: The Stitch FAB shows "Processing (2)". When clicked, it should smoothly scroll to or open a modal/drawer for the "Đang xử lý" processing queue.

---

## 4. Conclusion

The Stitch design specification has been completely mined, analyzed, and documented in detail at `d:\Projects\english-dictation\.agents\teamwork_preview_spec_miner_survey_1\analysis.md`. The design is fully ready for component architecture planning and UI/UX implementation.

---

## 5. Verification Method

To independently verify the extracted specifications:
1. View the detailed specification report:
   ```powershell
   Get-Content -Path "d:\Projects\english-dictation\.agents\teamwork_preview_spec_miner_survey_1\analysis.md"
   ```
2. Verify against StitchMCP raw screen data:
   - Screen ID: `d6505b511b0b403fb2a5119b018d74dc` in Project `6746061009457785076`.
   - Compare color codes, typography classes, and DOM structure against `analysis.md`.
