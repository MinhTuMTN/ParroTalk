# Test & Security Survey and Recommendations Report

**Location**: `d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security\handoff.md`  
**Role**: Test and Security Explorer  
**Scope**: Test infrastructure, security architecture, data isolation, query optimization, and performance indexing for the Library UI & Backend API.

---

## 1. Observation

### 1.1 Build Tools & Execution Commands
* **Backend (`parro-talk-backend`)**:
  - **Tool & Version**: Apache Maven with Maven Wrapper (`./mvnw`), Java 17 (`pom.xml:30`), Spring Boot `4.0.5` (`pom.xml:8`).
  - **Dependencies**: Spring Boot Starter Data JPA, Web, Security, Validation, OAuth2 Client, Redis, WebSocket, AMQP, Spring AI OpenAI (`2.0.0-M6`), Flyway PostgreSQL, H2 Database (`test` scope, `pom.xml:180`).
  - **Build Command**: `./mvnw compile` or `./mvnw clean test-compile`
  - **Test Command**:
    ```bash
    # Run specific unit/integration tests:
    ./mvnw test "-Dtest=AdminLessonControllerTest,PasswordResetIntegrationTest"
    ```
  - **Test Configuration**: `src/test/resources/application-test.yml` configures an in-memory H2 database:
    ```yaml
    spring:
      datasource:
        url: jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE;MODE=PostgreSQL
        driver-class-name: org.h2.Driver
      jpa:
        database-platform: org.hibernate.dialect.H2Dialect
        hibernate:
          ddl-auto: create-drop
      autoconfigure:
        exclude: org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration
      flyway:
        enabled: false
    ```

* **Frontend (`parro-talk-frontend`)**:
  - **Tool & Framework**: Next.js `16.2.3`, React `19.2.4`, TypeScript `5`, Tailwind CSS `4` (`package.json:11-31`).
  - **Available Scripts**:
    ```bash
    npm run lint       # Runs ESLint 9 (0 errors, 34 warnings)
    npm run build      # Next.js production build
    npm run dev        # Next.js dev server
    ```
  - **Test Suite Status**: Currently, `package.json` contains no `test` script (`npm error Missing script: "test"`), and no Vitest/Jest/Playwright dependencies are installed.

---

### 1.2 Existing Backend Tests & Test Infrastructure
* **Test Breakdown (`src/test/java/com/parrotalk/backend`)**:
  1. **Unit Tests (Mockito)**: `AdminLessonControllerTest`, `AuthServiceTest`, `EmailVerificationServiceTest`, `ForgotPasswordRateLimiterTest`, `LessonCategoryClassificationServiceTest`, `LessonReportServiceValidationTest`, `LessonServiceTranslationStatusTest`, `ModerationServiceTest`, `PasswordResetServiceTest`, `ResendEmailServiceTest`, `Sm2AlgorithmTest`, `AdminCategoryServiceTest`, `AdminTagServiceTest`, `AdminVocabularyServiceTest`.
  2. **Integration Tests (Spring Boot + MockMvc + H2)**: `PasswordResetIntegrationTest`, `ParroTalkBackendApplicationTests`.
  3. **Ad-hoc Scripts in `src/test`**: `BatchClassifierTest.java` and `DbInspectTest.java`.
* **Discovered Issues in Test Setup**:
  1. **Live DB Connection Leak in Tests**: `BatchClassifierTest` and `DbInspectTest` lack `@ActiveProfiles("test")`. When executing `./mvnw test`, they connect to the remote database (`100.114.196.98:5432`) and `BatchClassifierTest` attempts to batch-call external Groq AI endpoints on real database rows.
  2. **PostgreSQL JSONB Casting in `VocabularyDataSeeder`**: `VocabularyDataSeeder.java` implements `CommandLineRunner` and runs on every application startup if `dictionary_entries` is empty. It executes SQL containing `?::jsonb` and `ON CONFLICT (normalized_word, language) DO NOTHING`, which H2 in PostgreSQL mode does not recognize, logging SQL syntax errors across test runs.
  3. **Mock Beans Needed for Spring Boot Tests**: Integration tests require mocking RabbitMQ (`ConnectionFactory`), Redis (`StringRedisTemplate`), and Resend (`ResendClient`):
     ```java
     @MockitoBean private ResendClient resendClient;
     @MockitoBean private ConnectionFactory connectionFactory;
     @MockitoBean private StringRedisTemplate redisTemplate;
     ```

---

### 1.3 Security Architecture & Data Isolation
* **Authentication Flow**:
  - Stateless JWT token parsed in `JwtAuthenticationFilter` from `Authorization: Bearer <token>` header (`JwtAuthenticationFilter.java:37-61`).
  - Valid token loads `UserDetails` via `UserDetailsServiceImpl` (cached in `USER_CACHE`) and sets `UsernamePasswordAuthenticationToken` in `SecurityContextHolder`.
  - In controllers, `@AuthenticationPrincipal User user` injects the authenticated `User` entity or `null` for unauthenticated requests.
* **Public vs Private Endpoints**:
  - Configured in `application.yml:115`:
    `application.security.public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics, /api/vocabulary`
  - In `SecurityConfig.java:108`, `trimmedPublicEndpoints` are permitted to all.
  - `/api/library` and `/api/library/**` are NOT currently in `public-endpoints`.
* **Lesson Visibility & Authorization Rules**:
  - `Lesson.visibilityStatus`: `PUBLISHED` (public), `HIDDEN` (private/user upload).
  - `Lesson.status`: `PENDING`, `PROCESSING`, `DONE`, `FAILED`.
  - In `LessonService.java`:
    - `findAccessibleLesson(lessonId, user)`:
      ```java
      return lessonRepository.findByIdAndVisibilityStatus(lessonId, LessonVisibilityStatus.PUBLISHED)
              .or(() -> lessonRepository.findByIdAndOwnerId(lessonId, user.getId()))
              .orElseThrow(() -> new ParroTalkException("Lesson not found", HttpStatusCode.valueOf(404)));
      ```
      **Vulnerability**: If `user` is `null` (unauthenticated user viewing a private lesson), `user.getId()` throws `NullPointerException` rather than returning a 401/404 response.
    - `searchLessons(request, user)`: Calls `lessonRepository.searchPublishedLessonsWithProgress(request.getQuery(), user.getId(), pageable)`. If `user == null`, `user.getId()` throws `NullPointerException`.
  - Admin endpoints (`/api/admin/**`) are guarded with `@PreAuthorize("hasRole('ADMIN')")` at class level (e.g. `AdminLessonController.java:42`).

---

### 1.4 Database Indexing, Search Optimization, and N+1 Prevention
* **Database Schema & Indexing**:
  - `lessons` table (`V20260426_01` & `Lesson.java:29-35`):
    - Indexed on `(visibility_status, created_at DESC)`
    - Indexed on `(status, created_at DESC)`
    - Indexed on `(owner_id)`
    - Functional index: `idx_lessons_lower_title` on `(LOWER(title))`
    - Program and source columns were added in `V20260823_01` (`ALTER TABLE lessons ADD COLUMN IF NOT EXISTS program VARCHAR(255), ADD COLUMN IF NOT EXISTS source VARCHAR(255)`), but **no index currently exists on `program` or `(program, visibility_status, created_at)`**.
  - `lesson_category_lesson` join table:
    - Unique index on `(lesson_id, category_id)` and index on `category_id`.
  - `library_sections` table:
    - Columns: `id, title, type, category_id, program, order_index, is_active, max_items`.
    - **No index currently exists on `(is_active, order_index ASC)`**.
* **Search Performance & Avoiding Transcript Scans**:
  - Search query in `LessonRepository.searchPublishedLessonsWithProgress` matches on `LOWER(l.title) LIKE LOWER(CONCAT('%', :query, '%'))`.
  - Full-text or title-only matching avoids joining `transcription_segments` (which contains ~5MB+ text per lesson set), preventing heavy table scans.
* **N+1 Query Prevention**:
  - In list APIs (`GET /api/library`, `GET /api/library/categories/{slug}/lessons`, `GET /api/library/search`), using JPA constructor projection (`SELECT new com.parrotalk.backend.dto.LessonWithProgressDTO(...)`) fetches only card fields (`id, title, progress, thumbnailUrl, fileUrl, duration`) in a single query with `LEFT JOIN user_lesson_progress`.
  - Avoids lazy-loading `segments`, `categories`, `tags`, or `userLessonProgresses`.

---

## 2. Logic Chain

1. **Test Infrastructure Analysis**:
   - Observations show `./mvnw test` fails if executed without filtering because `BatchClassifierTest` connects to a remote DB.
   - Spring Boot tests running with `@ActiveProfiles("test")` leverage H2 smoothly in <2 seconds.
   - Therefore, developers/workers must annotate scratch tests (`BatchClassifierTest`, `DbInspectTest`) with `@Disabled` or proper test profiles, and guard `VocabularyDataSeeder` with `@Profile("!test")`.

2. **Security & Authorization Analysis**:
   - Requirement R2 & R4 state that public library sections and search must strictly exclude private/processing lessons, while allowing authenticated users to see their personal sections (`Continue Learning`, `Processing`, `Uploaded`).
   - Observations show `SecurityConfig` permits only paths listed in `application.security.public-endpoints`. If `/api/library/**` is not public, unauthenticated users receive 401/403.
   - If `/api/library/**` is public, `JwtAuthenticationFilter` will still extract and set the user if a valid `Bearer` token is passed, enabling `user != null` checks.
   - When `user == null`, the backend must gracefully return only active public sections (`CATEGORY`, `PROGRAM`) with 0 NPE exceptions.
   - All public section queries must include `visibilityStatus = PUBLISHED` and `status = DONE`.

3. **Query & Indexing Optimization Analysis**:
   - Category lesson listing queries filter by `category_id` and `visibilityStatus = PUBLISHED`.
   - Program listing queries filter by `program = :program` and `visibilityStatus = PUBLISHED`.
   - Adding composite index `idx_lessons_program_visibility` on `lessons(program, visibility_status, created_at DESC)` and `idx_library_sections_active_order` on `library_sections(is_active, order_index ASC)` ensures index-only scans for library shelves.
   - Using DTO projection (`LessonWithProgressDTO`) completely eliminates N+1 query overhead and prevents accidental leaking of full lesson transcripts.

---

## 3. Caveats

1. **Frontend Test Framework**: There are currently no unit test libraries (e.g. Vitest / React Testing Library) configured in `parro-talk-frontend`. Frontend verification relies on `npm run lint`, `npx tsc --noEmit`, and `npm run build`.
2. **PostgreSQL Dialect vs H2 in Test Profile**: The production DB uses PostgreSQL with Flyway enabled. The test profile uses H2 with Hibernate DDL (`create-drop`) and Flyway disabled (`application-test.yml:18`). Any custom native PostgreSQL SQL (such as JSONB functions or `ON CONFLICT`) must not be executed inside H2 tests.
3. **Pre-existing Incomplete `LibraryService.java`**: `LibraryService.java` currently references methods (`findContinueLearning`, `findUserProcessing`, `findUserUploaded`, `findByCategory`, `findByProgram`) that need to be defined with optimized JPQL in `LessonRepository.java`.

---

## 4. Conclusion & Concrete Recommendations

### 4.1 Security Recommendations
1. **Update `application.security.public-endpoints`**:
   Add `/api/library/**` to allow unauthenticated public access:
   ```yaml
   application:
     security:
       public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics, /api/vocabulary, /api/library/**
   ```
2. **Fix Null-Safety for Public Endpoints in `LessonService`**:
   - In `findAccessibleLesson(UUID lessonId, User user)`: check `if (user != null)` before calling `lessonRepository.findByIdAndOwnerId(lessonId, user.getId())`.
   - In `searchLessons(LessonSearchRequest request, User user)`: pass `user != null ? user.getId() : null` to `lessonRepository.searchPublishedLessonsWithProgress`.
3. **Strict Data Isolation in Library Sections**:
   - Public sections (`CATEGORY`, `PROGRAM`): Must enforce `l.visibilityStatus = 'PUBLISHED' AND l.status = 'DONE'`.
   - Private personal sections (`IN_PROGRESS`, `USER_PROCESSING`, `USER_UPLOADED`): Return empty list immediately if `userId == null` (or exclude the section from the response). Never allow user A's private lessons to appear for user B.
4. **Admin Protection**:
   - Guard `/api/admin/library/sections/**` with `@PreAuthorize("hasRole('ADMIN')")`.

### 4.2 Query & Indexing Recommendations
1. **Add Indexes via Flyway Migration (`V20260823_02__add_library_indexes.sql`)**:
   ```sql
   CREATE INDEX IF NOT EXISTS idx_lessons_program_visibility_created
       ON lessons (program, visibility_status, created_at DESC)
       WHERE is_deleted = false;

   CREATE INDEX IF NOT EXISTS idx_library_sections_active_order
       ON library_sections (is_active, order_index ASC);
   ```
2. **Optimized JPQL Queries in `LessonRepository`**:
   - Use `LessonWithProgressDTO` constructor expression for all section and search queries.
   - Left join `UserLessonProgress` on `ulp.user.id = :userId` to calculate user progress in a single query without N+1.
   - Search by title only: `WHERE l.visibilityStatus = 'PUBLISHED' AND (:query IS NULL OR LOWER(l.title) LIKE LOWER(CONCAT('%', :query, '%')))` to utilize `idx_lessons_lower_title` and avoid transcript scans.

### 4.3 Testing Suite Recommendations
1. **Annotate Scripts**: Add `@Disabled("Utility script for manual execution")` to `BatchClassifierTest.java` and `DbInspectTest.java`.
2. **Annotate Seeder**: Add `@Profile("!test")` to `VocabularyDataSeeder.java`.
3. **Implement Dedicated Test Classes**:
   - `AdminLibrarySectionControllerTest`: MockMvc tests verifying admin CRUD and reordering, with 403 Forbidden for non-admins.
   - `LibraryControllerIntegrationTest`: Integration tests verifying `GET /api/library` returns public sections for anonymous users and personal sections for authenticated users, confirming private lessons are never leaked.
   - `LibrarySearchIntegrationTest`: Integration tests verifying pagination, sorting, category filtering, and exclusion of private/draft lessons.

---

## 5. Verification Method

### 5.1 Backend Verification Commands
1. **Compile Backend**:
   ```powershell
   cd d:\Projects\english-dictation\parro-talk-backend
   ./mvnw clean test-compile
   ```
2. **Run Unit and Integration Tests**:
   ```powershell
   ./mvnw test "-Dtest=AdminLessonControllerTest,PasswordResetIntegrationTest"
   ```
   *(Expected result: `BUILD SUCCESS`, 0 test failures, 0 errors).*
3. **Run Full Test Suite (after `@Disabled` on scratch scripts)**:
   ```powershell
   ./mvnw test
   ```

### 5.2 Frontend Verification Commands
1. **Lint Check**:
   ```powershell
   cd d:\Projects\english-dictation\parro-talk-frontend
   npm run lint
   ```
   *(Expected result: 0 errors).*
2. **Type Check**:
   ```powershell
   npx tsc --noEmit
   ```
3. **Build Check**:
   ```powershell
   npm run build
   ```

### 5.3 Security & Isolation Verification Criteria
- [ ] Anonymous request to `GET /api/library` returns 200 with only active `CATEGORY` and `PROGRAM` sections. No `IN_PROGRESS` or `USER_UPLOADED` sections returned.
- [ ] Authenticated request from User A returns User A's uploaded/in-progress lessons; User B cannot see User A's private lessons.
- [ ] Public search `GET /api/library/search?q=...` returns only `visibility_status = 'PUBLISHED'` lessons.
- [ ] Non-admin user hitting `GET/POST /api/admin/library/sections` receives `403 Forbidden`.
- [ ] Query logs show single SQL queries with DTO projections, with 0 repeated N+1 queries for categories/tags/segments.
