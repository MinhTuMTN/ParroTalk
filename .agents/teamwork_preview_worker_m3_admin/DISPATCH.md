## 2026-08-23T12:53:45Z
You are the Frontend Worker implementing Milestone 3: Frontend Admin UI ("Library → Sections") for the Library project.

Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_worker_m3_admin
Original Request: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md
Project Document: d:\Projects\english-dictation\PROJECT.md
Frontend Root: d:\Projects\english-dictation\parro-talk-frontend

MANDATORY INTEGRITY WARNING:
DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

Your Tasks for Milestone 3:
1. Read d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md and d:\Projects\english-dictation\PROJECT.md.
2. Implement `features/admin/services/librarySectionAdminService.ts`:
   - API methods communicating with `/api/admin/library/sections`:
     - `getLibrarySections()`: `GET /api/admin/library/sections`
     - `createLibrarySection(data: AdminLibrarySectionRequest)`: `POST /api/admin/library/sections`
     - `updateLibrarySection(id: string, data: AdminLibrarySectionRequest)`: `PUT /api/admin/library/sections/${id}`
     - `deleteLibrarySection(id: string)`: `DELETE /api/admin/library/sections/${id}`
     - `reorderLibrarySections(items: { id: string; orderIndex: number }[])`: `PUT /api/admin/library/sections/reorder`
   - Include TypeScript interfaces for `AdminLibrarySection`, `AdminLibrarySectionRequest`, `SectionType`.
3. Implement Admin UI page at `app/admin/library/sections/page.tsx` (and/or `app/admin/sections/page.tsx` with redirect if needed):
   - Wrap inside standard Admin layout / shell.
   - Display a responsive table/card list of all sections with:
     - Title, Type (Badge for CATEGORY, PROGRAM, IN_PROGRESS, USER_PROCESSING, USER_UPLOADED), Category Name/Program, Max Items, Order Index, Active toggle switch, Created date, Actions (Edit, Delete, Move Up, Move Down).
   - Reorder functionality (Move Up / Move Down buttons or drag and drop that calls `reorderLibrarySections`).
   - Create / Edit Section Modal:
     - Form fields: Title, Section Type (`CATEGORY`, `PROGRAM`, `IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`), Category dropdown (fetched from `/api/admin/categories` or category service) when Type is `CATEGORY`, Program text field when Type is `PROGRAM`, Max Items (number), Active toggle (boolean).
     - Form validation and error toasts.
   - Delete confirmation modal.
   - Follow the Sage & Mint design tokens, Lucide icons, and styling from `DESIGN.md`.
4. Update `components/common/Sidebar.tsx`:
   - Add "Library Sections" (or "Quản lý Sections") navigation item linking to `/admin/library/sections` with an appropriate Lucide icon (e.g. `Layers`, `LayoutGrid`, or `Bookmark`) under the admin navigation.
5. Verify:
   - Run `npx tsc --noEmit` to ensure zero TypeScript type errors.
   - Run `npm run lint` to ensure zero ESLint errors.
   - Run `npm run build` to verify Next.js build succeeds cleanly.
6. Write your results and command outputs in `d:\Projects\english-dictation\.agents\teamwork_preview_worker_m3_admin\handoff.md`.
7. Send a message to your caller (parent) when complete.
