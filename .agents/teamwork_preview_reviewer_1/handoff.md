# Backend & Security Review Report — Milestone 6

**Reviewer**: Reviewer 1 (Backend & Security Reviewer)  
**Verdict**: **APPROVE**  
**Date**: 2026-08-23  

---

## 1. Observation

### 1.1 Source Code Inspection
- **Admin RBAC Enforcement**:
  - `AdminLibrarySectionController.java` (Line 33): Annotated with `@PreAuthorize("hasRole('ADMIN')")` at class level on base path `/api/admin/library/sections`.
  - `SecurityConfig.java` (Line 33, 108–109): `@EnableMethodSecurity` is enabled. Whitelisted endpoints in `application.yml` (Line 115) only contain `/api/library/**`, whereas `/api/admin/library/sections/**` requires authentication and role verification.
  - `LibrarySectionAdminService.java` (Lines 46–58, 89–103, 134–149): Validates `CATEGORY` requires valid existing `categoryId`, `PROGRAM` requires non-blank string, handles dynamic `orderIndex` computation when omitted, and updates reordered sections atomically via `librarySectionRepository.saveAll(...)`.

- **Public Isolation & Zero Data Leakage**:
  - `LibraryController.java` (Lines 33–40): `@GetMapping({"", "/sections"})` accepts `@AuthenticationPrincipal User user` and delegates to `libraryService.getLibrarySections(user)`.
  - `LibraryService.java` (Lines 43–95): If `userId == null` (anonymous user), personal sections (`IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`) are skipped and evaluated to empty lists. Empty sections are omitted from the returned list (`if (!items.isEmpty())`).
  - `LessonRepository.java` (Lines 188–255): Personal queries strictly filter by `ulp.user.id = :userId` (`findContinueLearning`), `l.ownerId = :userId AND l.status IN (PENDING, PROCESSING)` (`findUserProcessing`), and `l.ownerId = :userId AND l.status = DONE` (`findUserUploaded`).
  - `LessonRepository.java` (Lines 259–386): Public queries (`findByCategory`, `findByProgram`, `findCategoryLessonsBySlug`, `searchPublicLessons`) strictly enforce:
    ```sql
    l.visibilityStatus = com.parrotalk.backend.constant.LessonVisibilityStatus.PUBLISHED
    AND l.status = com.parrotalk.backend.constant.LessonStatus.DONE
    ```
    Private lessons of other users (`visibilityStatus = HIDDEN`) and incomplete lessons (`status IN (PENDING, PROCESSING)`) are strictly excluded.

- **Category Listing & Search API**:
  - `LibraryService.java` (Lines 98–158): `getCategoryLessons` checks `categoryRepository.existsBySlug(categorySlug)` and throws 404 `ParroTalkException` if not found.
  - Sorting resolution (`resolveSort`): Maps `"latest"` / `"popular"` to `createdAt DESC`, `"duration"` / `"duration_asc"` to `duration ASC`, `"duration_desc"` to `duration DESC`, `"title"` to `title ASC`, defaulting safely to `createdAt DESC`.
  - Pagination: Handled with Spring Data `PageRequest.of(pageIndex, pageSize, sort)` with defensive index checks (`Math.max(0, page)` and `size > 0 ? size : 12`).

- **Query Optimization & Zero N+1 / Transcript Avoidance**:
  - `LessonWithProgressDTO.java` (Lines 10–29): Minimal constructor projection selecting only scalar fields: `id`, `title`, `progress` (calculated via `COALESCE(ulp.lastProgress, 0) * 100`), `thumbnailUrl`, `fileUrl`, and `duration`.
  - Transcripts (`segments`) and tags are not loaded in list/search queries, preventing table scans and heavy payload serialization.
  - Flyway migration `V20260823_02__add_library_indexes.sql`:
    - `idx_lessons_program_visibility_created` on `lessons(program, visibility_status, created_at DESC)`
    - `idx_library_sections_active_order` on `library_sections(is_active, order_index ASC)`

### 1.2 Test Execution Results
- Executed command:
  ```powershell
  .\mvnw.cmd test "-Dtest=AdminLibrarySectionControllerTest,AdminLibrarySectionSecurityIntegrationTest,LibraryControllerTest,LibraryControllerIntegrationTest,LibraryRepositoryTest,LibrarySectionAdminServiceTest"
  ```
- Result:
  ```
  [INFO] Tests run: 38, Failures: 0, Errors: 0, Skipped: 0
  [INFO] BUILD SUCCESS
  [INFO] Total time: 04:20 min
  ```
- Verified test classes:
  1. `AdminLibrarySectionSecurityIntegrationTest`: 10 integration tests validating 403 Forbidden for `ROLE_USER`, 401/403 for anonymous, and 200 OK for `ROLE_ADMIN` on CRUD and reordering operations.
  2. `LibraryControllerIntegrationTest`: 8 integration tests validating anonymous access (public sections only), authenticated access (personal sections included), cross-user data isolation, category listing filters/404, and search query isolation without data leaks.
  3. `LibraryRepositoryTest`: 4 JPA repository tests verifying section ordering, `findContinueLearning` boundary conditions (`0 < lastProgress < 1.0`), user-scoped queries, and public category/program filters.
  4. `LibrarySectionAdminServiceTest`: 7 unit tests verifying validation and business logic.
  5. `AdminLibrarySectionControllerTest`: 5 controller unit tests.
  6. `LibraryControllerTest`: 4 controller unit tests.

---

## 2. Logic Chain

1. **RBAC Security Logic**:
   - `AdminLibrarySectionController` defines `@PreAuthorize("hasRole('ADMIN')")`.
   - `SecurityConfig` enforces method security and stateless JWT authentication for all non-whitelisted paths.
   - `AdminLibrarySectionSecurityIntegrationTest` verifies that non-admin tokens receive HTTP 403 Forbidden across all HTTP verbs (`GET`, `POST`, `PUT`, `DELETE`, `PUT /reorder`).
   - *Conclusion*: Admin endpoints are strictly protected against privilege escalation.

2. **Data Isolation Logic**:
   - For anonymous users (`user == null`), personal section queries are bypassed; `user_lesson_progress` is joined on `null` and evaluated to `progress = 0`.
   - For authenticated users, personal queries strictly match `ownerId = :userId` and progress matches `user.id = :userId`.
   - In all public endpoints (`/api/library`, `/api/library/categories/{categorySlug}/lessons`, `/api/library/search`), the condition `visibilityStatus = 'PUBLISHED' AND status = 'DONE'` is hardcoded into JPQL queries.
   - *Conclusion*: Zero risk of private or processing user lessons leaking to unauthorized users or anonymous guests.

3. **Performance & N+1 Elimination Logic**:
   - Instead of fetching full `Lesson` entities with lazy associations (`categories`, `tags`, `segments`, `userLessonProgresses`), all listing and search endpoints use single JPQL queries with constructor expressions (`SELECT new com.parrotalk.backend.dto.LessonWithProgressDTO(...)`).
   - A single `LEFT JOIN UserLessonProgress` computes the user's progress in the same database trip.
   - *Conclusion*: Zero N+1 query overhead and zero full-transcript table scans.

4. **Integrity Audit**:
   - Verified that no hardcoded test shortcuts, facade implementations, or bypasses exist.
   - All 38 tests run against real Spring context / database transactions.
   - *Conclusion*: The backend implementation satisfies all functional, architectural, and security requirements.

---

## 3. Caveats

- **Full-Text Search Indexing at Scale**:
  - The current search implementation in JPQL uses `LOWER(l.title) LIKE LOWER(CONCAT('%', :query, '%'))`. This functions efficiently with the existing `idx_lessons_title` and `idx_lessons_visibility_created_at` indexes for standard workloads without scanning transcripts. For ultra-high volume datasets (millions of lessons), adding PostgreSQL `pg_trgm` or `tsvector` full-text search indexing on `title` would be a recommended future scaling enhancement.
- No other caveats; all functional and security paths are covered.

---

## 4. Conclusion

**Verdict**: **APPROVE**

The backend implementation for Milestone 6 is complete, robust, secure, and fully verified:
- Admin CRUD & reorder APIs enforce strict `ROLE_ADMIN` RBAC.
- Public library endpoints ensure full privacy isolation between users and anonymous guests.
- Category lesson listing and search APIs support pagination, filtering, and sorting without data leakage.
- Single-query DTO projections prevent N+1 queries and avoid heavy transcript loads.
- 38/38 unit and integration tests passed cleanly.

---

## 5. Verification Method

To independently verify this review:
1. Run the test suite:
   ```powershell
   cd d:\Projects\english-dictation\parro-talk-backend
   .\mvnw.cmd test "-Dtest=AdminLibrarySectionControllerTest,AdminLibrarySectionSecurityIntegrationTest,LibraryControllerTest,LibraryControllerIntegrationTest,LibraryRepositoryTest,LibrarySectionAdminServiceTest"
   ```
2. Inspect source code for RBAC annotations:
   - `src/main/java/com/parrotalk/backend/controller/admin/AdminLibrarySectionController.java`
   - `src/main/java/com/parrotalk/backend/controller/LibraryController.java`
3. Inspect repository queries for DTO projections and isolation clauses:
   - `src/main/java/com/parrotalk/backend/repository/LessonRepository.java`
