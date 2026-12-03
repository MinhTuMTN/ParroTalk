# Backend Codebase Investigation Report — Library UI & Backend API

## 1. Observation

### 1.1 Tech Stack & Environment
- **Framework & Language**: Spring Boot 4.0.5 parent with Java 17 (`parro-talk-backend/pom.xml:8, 30`).
- **Database & Persistence**: PostgreSQL with Hibernate JPA (`spring-boot-starter-data-jpa`, `postgresql:runtime`, `application.yml:15-34`). Dialect: `org.hibernate.dialect.PostgreSQLDialect`.
- **Database Migration**: Flyway (`flyway-core`, `flyway-database-postgresql`). Migration scripts located at `parro-talk-backend/src/main/resources/db/migration/`.
  - Recent migration `V20260823_01__add_library_sections_and_programs.sql` added `program VARCHAR(255)` and `source VARCHAR(255)` columns to `lessons` table and created the `library_sections` table with seed data for default sections (`IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`, `PROGRAM`, `CATEGORY`).
- **Security & Authentication**: Spring Security (`spring-boot-starter-security`, `@EnableMethodSecurity`), JWT (`io.jsonwebtoken:jjwt-api:0.11.5`), OAuth2 Client. Stateless session policy (`SecurityConfig.java:111-112`).
- **Mapping & Utilities**: MapStruct 1.5.5.Final, Lombok, Spring Data Redis cache, RabbitMQ (`spring-boot-starter-amqp`).
- **Testing**: JUnit 5, Mockito, H2 in-memory test database (`pom.xml:169-183`).

---

### 1.2 Entities & Domain Model
1. **`Lesson` (`parro-talk-backend/src/main/java/com/parrotalk/backend/entity/Lesson.java`)**:
   - Table: `lessons`, soft delete via `@SQLDelete(sql = "UPDATE lessons SET is_deleted = true WHERE id = ?")` and `@SQLRestriction("is_deleted = false")`.
   - Fields: `id` (UUID), `fileUrl`, `thumbnailUrl`, `fileHash`, `status` (`LessonStatus`: `PENDING`, `PROCESSING`, `DONE`, `FAILED`), `visibilityStatus` (`LessonVisibilityStatus`: `PUBLISHED`, `HIDDEN`), `duration`, `title`, `description`, `ownerId` (UUID), `mediaType`, `sourceType`, `totalSegments`.
   - Relationships:
     - `categories`: `@ManyToMany` (`lesson_category_lesson` join table, `FetchType.LAZY`, `@BatchSize(size = 15)`)
     - `tags`: `@ManyToMany` (`lesson_tag_lesson` join table, `FetchType.LAZY`, `@BatchSize(size = 15)`)
     - `segments`: `@OneToMany(mappedBy = "lesson", cascade = CascadeType.ALL, orphanRemoval = true)` (`TranscriptionSegment`)
     - `userLessonProgresses`: `@OneToMany(mappedBy = "lesson", fetch = FetchType.LAZY)` (`UserLessonProgress`)
   - **Observation on Missing Fields**: The SQL migration `V20260823_01__add_library_sections_and_programs.sql` added `program` and `source` columns to `lessons`, but `Lesson.java` does NOT yet declare `private String program;` and `private String source;`.

2. **`LibrarySection` (`parro-talk-backend/src/main/java/com/parrotalk/backend/entity/LibrarySection.java`)**:
   - Table: `library_sections`.
   - Fields: `id` (UUID), `title` (String), `type` (`SectionType`: `IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`, `CATEGORY`, `PROGRAM`), `category` (`@ManyToOne(fetch = FetchType.LAZY)` Category), `program` (String), `orderIndex` (Integer), `isActive` (Boolean), `maxItems` (Integer).
   - Extends `BaseEntity` (`createdAt`, `updatedAt`, `isDeleted`).

3. **`Category` (`parro-talk-backend/src/main/java/com/parrotalk/backend/entity/Category.java`)**:
   - Table: `lesson_categories`.
   - Fields: `id` (UUID), `name`, `nameVi`, `slug` (unique), `description`, `icon`, `color`, `imageUrl`, `parentCategoryId`, `path`, `sortOrder`, `status` (`CmsItemStatus`), `lessons` (`@ManyToMany(mappedBy = "categories")`).

4. **`User` (`parro-talk-backend/src/main/java/com/parrotalk/backend/entity/User.java`)**:
   - Table: `users`.
   - Fields: `id` (UUID), `email`, `role` (`Role`: `USER`, `PRO_USER`, `ADMIN`), `fullName`, `avatarUrl`, `displayUsername`, `emailVerified`, etc.
   - Authority: `getAuthorities()` returns `ROLE_USER`, `ROLE_PRO_USER`, `ROLE_ADMIN`.

5. **`UserLessonProgress` (`parro-talk-backend/src/main/java/com/parrotalk/backend/entity/UserLessonProgress.java`)**:
   - Table: `user_lesson_progress`.
   - Embedded ID: `UserLessonProgressId(userId, lessonId)`.
   - Fields: `user` (ManyToOne), `lesson` (ManyToOne), `currentSegmentId`, `lastProgress` (double, 0.0 - 1.0), `totalSegmentsCompleted`, `draftSegments`.

---

### 1.3 Existing Library & Section Code State
1. **`LibraryController.java` (`parro-talk-backend/src/main/java/com/parrotalk/backend/controller/LibraryController.java`)**:
   - Currently defines `@GetMapping("/sections")` returning `List<LibrarySectionDTO>`.
   - Missing public endpoints requested in R2 and R3:
     - `GET /api/library` (the root library endpoint returning sections)
     - `GET /api/library/categories/{categorySlug}/lessons` (category lesson listing with pagination, filters, sorting)
     - `GET /api/library/search` (search lessons with pagination, filters, sorting)
2. **`LibraryService.java` (`parro-talk-backend/src/main/java/com/parrotalk/backend/service/LibraryService.java`)**:
   - Contains placeholder calls to `lessonRepository`:
     - Line 39: `lessonRepository.findContinueLearning(userId, pageable)`
     - Line 44: `lessonRepository.findUserProcessing(userId, pageable)`
     - Line 49: `lessonRepository.findUserUploaded(userId, pageable)`
     - Line 54: `lessonRepository.findByCategory(section.getCategory().getId(), userId, pageable)`
     - Line 59: `lessonRepository.findByProgram(section.getProgram(), userId, pageable)`
   - **Crucial Observation**: These 5 methods are NOT yet defined or implemented in `LessonRepository.java` (`parro-talk-backend/src/main/java/com/parrotalk/backend/repository/LessonRepository.java`).
3. **Admin Section Management**:
   - There is currently NO Admin controller for library sections (e.g. `AdminLibrarySectionController` or `/api/admin/library/sections`).
   - Admin CRUD and reordering endpoints (`GET`, `POST`, `PUT`, `DELETE`, `reorder`) need to be created.

---

### 1.4 Security & Authorization Conventions
- **Admin Endpoints**:
  - Class-level annotations: `@RestController`, `@RequestMapping("/api/admin/...")`, `@RequiredArgsConstructor`, `@Validated`, `@PreAuthorize("hasRole('ADMIN')")`.
  - Example references: `AdminLessonController.java:38-43`, `AdminUserController.java:40-45`.
- **Public vs Protected Endpoints**:
  - `SecurityConfig.java:93-116` uses `publicEndpoints` defined in `application.yml:115`.
  - `JwtAuthenticationFilter.java:37-68` intercepts requests with `Authorization: Bearer <jwt>`, validates tokens, and populates `SecurityContextHolder`. If unauthenticated or token is absent, request passes through and `@AuthenticationPrincipal User user` resolves to `null`.
  - **Security Rule**: `/api/library/**` must be permitted publicly in security configuration, and controller methods must handle optional authentication (`user != null ? user.getId() : null`) for personal sections and user-specific progress.
  - **Data Leak Prevention**: Public queries (`CATEGORY`, `PROGRAM`, `search`, `categories/{slug}/lessons`) must strictly filter for `l.visibilityStatus = 'PUBLISHED'` AND `l.status = 'DONE'`. Private user lessons (`visibilityStatus = 'HIDDEN'` or `ownerId != null`) must NEVER be exposed to other users.

---

### 1.5 DTO, Repository, & N+1 Prevention Patterns
- **DTOs**:
  - `LessonWithProgressDTO` (`parro-talk-backend/src/main/java/com/parrotalk/backend/dto/LessonWithProgressDTO.java`) has constructor:
    `LessonWithProgressDTO(UUID id, String title, double progress, String thumbnail, String url, Integer duration)`. Note: Progress is computed as `Math.round(progress)` (0-100 percentage).
  - `LibrarySectionDTO` (`parro-talk-backend/src/main/java/com/parrotalk/backend/dto/LibrarySectionDTO.java`): `id`, `title`, `type`, `categoryId`, `program`, `items` (`List<LessonWithProgressDTO>`).
  - Response wrapper: `ApiResponse<T>` with `code`, `message`, `result`, or `PageResponse<T>` with `content`, `page`, `size`, `totalElements`, `totalPages`.
- **N+1 Avoidance Strategy**:
  - Direct JPQL projection: Using `SELECT new com.parrotalk.backend.dto.LessonWithProgressDTO(...) FROM Lesson l LEFT JOIN UserLessonProgress ulp ON ulp.lesson.id = l.id AND ulp.user.id = :userId` completely eliminates N+1 queries by executing a single SQL query with no child collection initialization.
  - For category listing / search where full card metadata is needed, use DTO projections or `@EntityGraph(attributePaths = {"categories"})` with `@BatchSize` on collections.
  - Fast indexed lookups: `idx_lessons_visibility_created_at`, `idx_lessons_lower_title`, `idx_lesson_categories_slug`, `idx_user_lesson_progress_user_lesson`.

---

## 2. Logic Chain

1. **Premise 1 (R1 - Admin Section Management)**: The user requires Admin CRUD & reorder APIs for `LibrarySection` (`GET`, `POST`, `PUT`, `DELETE`, reorder at `/api/admin/library/sections`).
   - *Observation*: `LibrarySection` entity and table exist, but `AdminLibrarySectionController`, service methods for CRUD, and request DTOs (`CreateLibrarySectionRequest`, `UpdateLibrarySectionRequest`, `ReorderLibrarySectionRequest`) are missing.
   - *Inference*: Implement `AdminLibrarySectionController` with `@PreAuthorize("hasRole('ADMIN')")`, backed by `LibrarySectionService` (or `LibraryService`) with CRUD and batch reorder operations.

2. **Premise 2 (R2 - Public Library API)**: The user requires `GET /api/library` to return active public sections (`CATEGORY`, `PROGRAM`) and private personal sections (`IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`) for authenticated users.
   - *Observation*: `LibraryService.java` has the switch-case structure for these 5 types but relies on 5 missing repository methods on `LessonRepository`.
   - *Inference*: Add the 5 JPQL queries with DTO projections directly in `LessonRepository.java`. Ensure `/api/library` handles both authenticated and anonymous users, filtering out empty personal sections when unauthenticated or empty. Map both `GET /api/library` and `GET /api/library/sections` in `LibraryController.java`.

3. **Premise 3 (R3 - Category Listing & Search)**: The user requires `GET /api/library/categories/{categorySlug}/lessons` and `GET /api/library/search` with pagination, filtering, and sorting.
   - *Observation*: `CategoryRepository.findBySlug(slug)` exists. `LessonRepository` has `searchPublishedLessonsWithProgress`, but lacks slug-based category queries with flexible filtering (e.g. by `program`, `source`) and dedicated search parameters.
   - *Inference*: Implement endpoints in `LibraryController` (and service methods in `LibraryService` / `LessonService`), querying published lessons by category slug and search text with `PageResponse<LessonWithProgressDTO>`, joining user progress safely when `userId` is present.

4. **Premise 4 (R4 - Security & Optimization)**: Public endpoints must strictly exclude private/processing user lessons and avoid N+1 queries.
   - *Observation*: `LessonWithProgressDTO` projections fetch only scalar fields (`id`, `title`, progress, `thumbnailUrl`, `fileUrl`, `duration`) with a single `LEFT JOIN` on `UserLessonProgress`. `Lesson.java` missing `program` and `source` field mappings must be fixed to allow filtering by `program` and `source`.
   - *Inference*: Map `program` and `source` in `Lesson.java`. Use JPQL projections for all library and card listings to guarantee 0 N+1 issues and zero transcript leakage.

---

## 3. Caveats

1. **Optional Category in LibrarySection**: In `LibrarySection`, `category` is a `ManyToOne` relationship to `Category`. When `type = CATEGORY`, `categoryId` must be validated. When `type = PROGRAM`, `program` string is used.
2. **Personal Section Progress Calculation**: For `IN_PROGRESS` (Continue Learning), lessons should be filtered by `ulp.lastProgress > 0 AND ulp.lastProgress < 1.0` (or ordered by `ulp.updatedAt DESC`). For `USER_PROCESSING`, lessons have `status IN (PENDING, PROCESSING)` with `ownerId = :userId`. For `USER_UPLOADED`, lessons have `ownerId = :userId` and `status = DONE`.
3. **Public Endpoint Whitelisting**: `/api/library/**` must be included in `application.security.public-endpoints` in `application.yml` so that unauthenticated users can access public library sections, category lesson lists, and search without receiving 401 Unauthorized, while still allowing the JWT filter to extract the user if a valid token is sent.

---

## 4. Conclusion & Proposed Architecture

### 4.1 Required Changes Breakdown

| Component | Target File | Description of Changes |
|-----------|-------------|------------------------|
| **Entity** | `parro-talk-backend/.../entity/Lesson.java` | Add `@Column private String program;` and `@Column private String source;` |
| **Repository** | `parro-talk-backend/.../repository/LessonRepository.java` | Implement JPQL queries: `findContinueLearning`, `findUserProcessing`, `findUserUploaded`, `findByCategory`, `findByProgram`, `findCategoryLessonsBySlug`, `searchPublicLessons` |
| **Repository** | `parro-talk-backend/.../repository/LibrarySectionRepository.java` | Add methods: `findAllByOrderByOrderIndexAsc()`, `findByIsActiveTrueOrderByOrderIndexAsc()` |
| **DTOs** | `parro-talk-backend/.../dto/admin/` | Add `AdminLibrarySectionRequest.java`, `ReorderLibrarySectionsRequest.java`, `LibrarySectionResponse.java` |
| **Service** | `parro-talk-backend/.../service/LibraryService.java` | Implement public library section aggregator, category lesson list by slug, library search, and admin section CRUD/reorder methods |
| **Controller** | `parro-talk-backend/.../controller/LibraryController.java` | Add `GET /api/library`, `GET /api/library/categories/{categorySlug}/lessons`, `GET /api/library/search` |
| **Controller** | `parro-talk-backend/.../controller/admin/AdminLibrarySectionController.java` (or in `controller/AdminLibrarySectionController.java`) | Add `GET /api/admin/library/sections`, `POST`, `PUT /{id}`, `DELETE /{id}`, `PUT /reorder` with `@PreAuthorize("hasRole('ADMIN')")` |
| **Config** | `parro-talk-backend/.../resources/application.yml` | Ensure `public-endpoints` includes `/api/library/**` |

---

## 5. Verification Method

1. **Compilation & Unit Tests**:
   - Run `mvn clean test-compile` in `parro-talk-backend` to verify all new methods and entities compile cleanly.
   - Run `mvn test` to execute existing test suite (e.g. `AdminLessonControllerTest`, `CategoryServiceTest`, etc.).
2. **Integration & Controller Tests**:
   - Write unit/integration tests for `AdminLibrarySectionController` verifying:
     - Admin access succeeds (200 OK), non-admin or anonymous receives 403/401.
     - Section reordering updates `orderIndex` correctly.
   - Write tests for `LibraryController` verifying:
     - `GET /api/library` as anonymous user returns only active public sections (`CATEGORY`, `PROGRAM`), omitting personal sections.
     - `GET /api/library` as authenticated user includes personal sections (`IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`).
     - `GET /api/library/categories/{slug}/lessons` and `GET /api/library/search` strictly exclude private/hidden lessons.
3. **Performance & N+1 Verification**:
   - Inspect generated SQL logs (`show-sql: true` in `application.yml`) to verify that fetching `/api/library` executes exactly 1 query per active section with 0 N+1 sub-queries.
