# BRIEFING — 2026-08-23T16:04:00+07:00

## Mission
Investigate test suites, build tools, security mechanisms, authorization/data isolation, and query optimization for the Library UI & Backend API project.

## 🔒 My Identity
- Archetype: explorer
- Roles: Test and Security Explorer
- Working directory: d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security
- Original parent: 4d629bd8-eb21-4483-b2d6-438b610db030
- Milestone: survey_test_security

## 🔒 Key Constraints
- Read-only investigation — do NOT implement
- Analyze build tools, backend/frontend tests, security rules, query optimizations
- Produce structured 5-component handoff report

## Current Parent
- Conversation ID: 4d629bd8-eb21-4483-b2d6-438b610db030
- Updated: 2026-08-23T15:58:45+07:00

## Investigation State
- **Explored paths**:
  - `parro-talk-backend/pom.xml`, `application.yml`, `application-test.yml`
  - `parro-talk-backend/src/test/java/...` (AdminLessonControllerTest, PasswordResetIntegrationTest, BatchClassifierTest, DbInspectTest)
  - `parro-talk-backend/src/main/java/com/parrotalk/backend/config/SecurityConfig.java`, `JwtAuthenticationFilter.java`, `UserDetailsServiceImpl.java`, `VocabularyDataSeeder.java`
  - `parro-talk-backend/src/main/java/com/parrotalk/backend/entity/Lesson.java`, `LibrarySection.java`, `Category.java`, `TranscriptionSegment.java`
  - `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/LessonRepository.java`, `LibrarySectionRepository.java`, `CategoryRepository.java`
  - `parro-talk-backend/src/main/java/com/parrotalk/backend/controller/LessonController.java`, `LibraryController.java`, `AdminLessonController.java`
  - `parro-talk-backend/src/main/java/com/parrotalk/backend/service/LessonService.java`, `LibraryService.java`
  - `parro-talk-backend/src/main/resources/db/migration/` (V20260426_01, V20260802_06, V20260823_01)
  - `parro-talk-frontend/package.json`, `app/(main)/library/page.tsx`, `components/library/types.ts`, `features/lesson/services/lessonService.ts`
- **Key findings**:
  1. Backend build uses Maven (`./mvnw test`), Java 17, Spring Boot 4.0.5 with in-memory H2 PostgreSQL-compatible test DB (`@ActiveProfiles("test")`).
  2. Frontend uses Next.js 16.2.3, React 19, TypeScript 5, Tailwind 4. There is currently no frontend unit/integration test runner configured in `package.json` (`npm run lint` and `npm run build` work).
  3. `BatchClassifierTest` and `DbInspectTest` are misconfigured script files in `src/test/java` connecting to the live DB without `@ActiveProfiles("test")`.
  4. `VocabularyDataSeeder` executes raw PostgreSQL JSONB casting during startup, causing log errors on H2 during test runs.
  5. Security & Authorization: JWT authentication filter populates `SecurityContextHolder`. Public endpoints configured via `application.security.public-endpoints`. Need to add `/api/library` and public library endpoints to permitAll while allowing `@AuthenticationPrincipal User` for optional personal sections.
  6. Potential NPE in `LessonService.findAccessibleLesson` and `searchLessons` when `user` is null for public requests.
  7. Query Optimization: Search must query `LOWER(l.title)` (backed by `idx_lessons_lower_title`) without joining `transcription_segments`. Direct DTO constructor projection (`LessonWithProgressDTO`) prevents loading transcripts and avoids N+1 problems.
  8. Missing database indexes: Composite index on `lessons(program, visibility_status, created_at DESC)` and `library_sections(is_active, order_index ASC)`.

## Key Decisions Made
- Summarizing all test commands, security recommendations, indexing proposals, and verification guides into `handoff.md`.

## Artifact Index
- d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security\DISPATCH.md
- d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security\progress.md
- d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security\BRIEFING.md
- d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security\handoff.md
