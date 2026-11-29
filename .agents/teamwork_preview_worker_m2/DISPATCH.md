## 2026-08-23T09:12:33Z
You are the Backend Worker implementing Milestone 2: Backend Admin & Public Library APIs for the Library project.

Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_worker_m2
Original Request: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md
Project Document: d:\Projects\english-dictation\PROJECT.md
Backend Root: d:\Projects\english-dictation\parro-talk-backend

MANDATORY INTEGRITY WARNING:
DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

Your Tasks for Milestone 2:
1. Read d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md and d:\Projects\english-dictation\PROJECT.md.
2. Implement Admin DTOs in `src/main/java/com/parrotalk/backend/dto/admin/`:
   - `AdminLibrarySectionRequest.java` (fields: `title`, `type` (`SectionType`), `categoryId` (UUID), `program` (String), `orderIndex` (Integer), `isActive` (Boolean), `maxItems` (Integer), with Jakarta validation annotations).
   - `AdminLibrarySectionResponse.java` (fields: `id`, `title`, `type`, `categoryId`, `categoryName`, `categorySlug`, `program`, `orderIndex`, `isActive`, `maxItems`, `createdAt`, `updatedAt`).
   - `ReorderLibrarySectionsRequest.java` containing `List<ReorderSectionItem>` (`id`, `orderIndex`).
3. Implement `AdminLibrarySectionController.java` (`src/main/java/com/parrotalk/backend/controller/admin/AdminLibrarySectionController.java` or `src/main/java/com/parrotalk/backend/controller/AdminLibrarySectionController.java` matching existing admin controller package structure):
   - Guard with `@RestController`, `@RequestMapping("/api/admin/library/sections")`, `@PreAuthorize("hasRole('ADMIN')")`, `@RequiredArgsConstructor`, `@Validated`.
   - `GET /api/admin/library/sections`: returns `ApiResponse<List<AdminLibrarySectionResponse>>` sorted by `orderIndex ASC`.
   - `POST /api/admin/library/sections`: creates section, returns `ApiResponse<AdminLibrarySectionResponse>`.
   - `PUT /api/admin/library/sections/{id}`: updates section, returns `ApiResponse<AdminLibrarySectionResponse>`.
   - `DELETE /api/admin/library/sections/{id}`: deletes section, returns `ApiResponse<Void>`.
   - `PUT /api/admin/library/sections/reorder`: reorders sections, returns `ApiResponse<Void>`.
4. Implement Admin Library Section Service logic (either in a new `LibrarySectionAdminService` or inside `LibraryService`):
   - Validate category exists when `type == SectionType.CATEGORY`.
   - Manage `orderIndex` automatically if not provided on create.
   - Batch update order indices on reorder.
5. Update `LibraryService.java` & `LibraryController.java` for Public Library:
   - In `LibraryController.java`:
     - Map `GET /api/library` and `GET /api/library/sections` to return `ApiResponse<List<LibrarySectionDTO>>`.
     - Map `GET /api/library/categories/{categorySlug}/lessons` with pagination, filters (`program`, `source`), sorting (`sort`), returning `ApiResponse<PageResponse<LessonWithProgressDTO>>`.
     - Map `GET /api/library/search` with `q`, filters (`category`, `program`, `source`), sorting, pagination, returning `ApiResponse<PageResponse<LessonWithProgressDTO>>`.
   - In `LibraryService.java`:
     - `getLibrarySections(@AuthenticationPrincipal User user)`:
       - Fetch active sections from `librarySectionRepository.findByIsActiveTrueOrderByOrderIndexAsc()`.
       - For each section:
         - Personal sections (`IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`): if `user == null`, SKIP this section. If user != null, fetch items with `maxItems`. If items is empty, omit or keep empty list as appropriate.
         - Public sections (`CATEGORY`, `PROGRAM`): fetch items with `maxItems` via `lessonRepository.findByCategory(...)` or `lessonRepository.findByProgram(...)`.
         - Map to `LibrarySectionDTO`.
     - `getCategoryLessons(String categorySlug, String program, String source, String sort, Pageable pageable, User user)`:
       - Validate category exists by slug (or return 404 if not found).
       - Query `lessonRepository.findCategoryLessonsBySlug(...)` with user progress join.
       - Return `PageResponse<LessonWithProgressDTO>`.
     - `searchPublicLessons(String query, String category, String program, String source, String sort, Pageable pageable, User user)`:
       - Query `lessonRepository.searchPublicLessons(...)`.
       - Return `PageResponse<LessonWithProgressDTO>`.
6. Implement Unit & Integration Tests:
   - `AdminLibrarySectionControllerTest.java` (testing Admin endpoints, RBAC 403 for non-admins, CRUD & reorder).
   - `LibraryControllerTest.java` (testing public library endpoints, anonymous vs authenticated behavior, category listing, search, ensuring zero data leakage).
7. Run `./mvnw clean test-compile` and `./mvnw test` to verify all tests pass with 0 failures.
8. Write detailed handoff report to `d:\Projects\english-dictation\.agents\teamwork_preview_worker_m2\handoff.md`.
9. Send message to caller when complete.
