## 2026-08-23T12:40:14Z
You are the Backend Worker implementing Milestone 2: Backend Admin & Public Library APIs for the Library project.

Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_worker_m2_backend
Original Request: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md
Project Document: d:\Projects\english-dictation\PROJECT.md
Backend Root: d:\Projects\english-dictation\parro-talk-backend

MANDATORY INTEGRITY WARNING:
DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

Your Tasks for Milestone 2:
1. Read d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md and d:\Projects\english-dictation\PROJECT.md.
2. Check existing files in `parro-talk-backend` and implement:
   a. Admin DTOs in `src/main/java/com/parrotalk/backend/dto/admin/`:
      - `AdminLibrarySectionRequest.java` (`title`, `type` (`SectionType`), `categoryId` (UUID), `program` (String), `orderIndex` (Integer), `isActive` (Boolean), `maxItems` (Integer)).
      - `AdminLibrarySectionResponse.java` (`id`, `title`, `type`, `categoryId`, `categoryName`, `categorySlug`, `program`, `orderIndex`, `isActive`, `maxItems`, `createdAt`, `updatedAt`).
      - `ReorderLibrarySectionsRequest.java` (`List<ReorderSectionItem>` where `ReorderSectionItem` has `id` (UUID), `orderIndex` (Integer)).
   b. Admin Controller & Service:
      - `AdminLibrarySectionController.java` in `src/main/java/com/parrotalk/backend/controller/admin/` with `@RestController`, `@RequestMapping("/api/admin/library/sections")`, `@PreAuthorize("hasRole('ADMIN')")`, `@RequiredArgsConstructor`, `@Validated`:
        - `GET /api/admin/library/sections`: returns `ApiResponse<List<AdminLibrarySectionResponse>>` sorted by `orderIndex ASC`.
        - `POST /api/admin/library/sections`: creates section, returns `ApiResponse<AdminLibrarySectionResponse>`.
        - `PUT /api/admin/library/sections/{id}`: updates section, returns `ApiResponse<AdminLibrarySectionResponse>`.
        - `DELETE /api/admin/library/sections/{id}`: deletes section, returns `ApiResponse<Void>`.
        - `PUT /api/admin/library/sections/reorder`: reorders sections, returns `ApiResponse<Void>`.
      - Implement business logic in `LibraryService.java` or `AdminLibrarySectionService.java`: validate category exists if type is `CATEGORY`, handle auto orderIndex if null, batch reorder with transactional updates.
   c. Public Library APIs in `LibraryController.java` and `LibraryService.java`:
      - `GET /api/library` and `GET /api/library/sections`:
        - Returns `ApiResponse<List<LibrarySectionDTO>>`.
        - For anonymous users: returns ONLY active `CATEGORY` and `PROGRAM` sections.
        - For authenticated users: returns active public sections AND personal sections (`IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`) if items exist.
        - Items in each section capped by section's `maxItems` (default 10 if null).
      - `GET /api/library/categories/{categorySlug}/lessons`:
        - Query parameters: `program` (String), `source` (String), `sort` (String, e.g. "latest", "popular", "duration"), `page` (int), `size` (int).
        - Returns `ApiResponse<PageResponse<LessonWithProgressDTO>>`.
        - Looks up category by slug (returns 404 if not found).
        - Uses `LessonRepository.findCategoryLessonsBySlug` with user progress join.
      - `GET /api/library/search`:
        - Query parameters: `q` (String), `category` (String), `program` (String), `source` (String), `sort` (String), `page` (int), `size` (int).
        - Returns `ApiResponse<PageResponse<LessonWithProgressDTO>>`.
        - Uses `LessonRepository.searchPublicLessons` matching `LOWER(title)` without transcript scans.
   d. Ensure null safety when `user` is null (unauthenticated).
   e. Implement Unit & Integration Tests:
      - `AdminLibrarySectionControllerTest.java` (verifying Admin CRUD, reorder, and 403 Forbidden for non-admins).
      - `LibraryControllerTest.java` (verifying `GET /api/library` for anonymous vs authenticated users, category listing by slug, search, and zero leakage of private lessons).
3. Run `./mvnw clean test-compile` and `./mvnw test` to ensure all tests compile and pass with 0 failures.
4. Write detailed handoff report to `d:\Projects\english-dictation\.agents\teamwork_preview_worker_m2_backend\handoff.md`.
5. Send message to caller when complete.
