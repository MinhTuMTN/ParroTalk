## 2026-08-23T09:04:35Z
You are the Backend Worker implementing Milestone 1: Backend Domain, Migrations & Repositories for the Library project.

Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_worker_m1
Original Request: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md
Project Document: d:\Projects\english-dictation\PROJECT.md
Backend Root: d:\Projects\english-dictation\parro-talk-backend

MANDATORY INTEGRITY WARNING:
DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

Your Tasks for Milestone 1:
1. Read d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md and d:\Projects\english-dictation\PROJECT.md.
2. Fix test harness / DB isolation in test profile:
   - In `src/test/java/com/parrotalk/backend/BatchClassifierTest.java` and `src/test/java/com/parrotalk/backend/DbInspectTest.java`: add `@Disabled("Utility script for manual execution")` from org.junit.jupiter.api.Disabled.
   - In `src/main/java/com/parrotalk/backend/seeder/VocabularyDataSeeder.java`: add `@Profile("!test")` from org.springframework.context.annotation.Profile so it does not run in H2 test mode.
3. Update `Lesson.java` (`src/main/java/com/parrotalk/backend/entity/Lesson.java`):
   - Add `@Column(name = "program") private String program;`
   - Add `@Column(name = "source") private String source;`
   - Ensure getter/setter (or Lombok `@Getter`/`@Setter`/`@Data`) covers these fields.
4. Create Flyway migration `src/main/resources/db/migration/V20260823_02__add_library_indexes.sql`:
   ```sql
   CREATE INDEX IF NOT EXISTS idx_lessons_program_visibility_created
       ON lessons (program, visibility_status, created_at DESC)
       WHERE is_deleted = false;

   CREATE INDEX IF NOT EXISTS idx_library_sections_active_order
       ON library_sections (is_active, order_index ASC);
   ```
5. Implement repository methods in `LessonRepository.java` (`src/main/java/com/parrotalk/backend/repository/LessonRepository.java`):
   - Implement constructor JPQL DTO queries returning `LessonWithProgressDTO`:
     - `findContinueLearning(UUID userId, Pageable pageable)`: lessons where `ulp.user.id = :userId` and `ulp.lastProgress > 0 AND ulp.lastProgress < 1.0` ordered by `ulp.updatedAt DESC`.
     - `findUserProcessing(UUID userId, Pageable pageable)`: lessons where `l.ownerId = :userId` and `l.status IN (com.parrotalk.backend.entity.LessonStatus.PENDING, com.parrotalk.backend.entity.LessonStatus.PROCESSING)` ordered by `l.createdAt DESC`.
     - `findUserUploaded(UUID userId, Pageable pageable)`: lessons where `l.ownerId = :userId` and `l.status = com.parrotalk.backend.entity.LessonStatus.DONE` ordered by `l.createdAt DESC`.
     - `findByCategory(UUID categoryId, UUID userId, Pageable pageable)`: lessons join `l.categories c` where `c.id = :categoryId` and `l.visibilityStatus = com.parrotalk.backend.entity.LessonVisibilityStatus.PUBLISHED` and `l.status = com.parrotalk.backend.entity.LessonStatus.DONE` with left join `UserLessonProgress ulp ON ulp.lesson.id = l.id AND ulp.user.id = :userId`.
     - `findByProgram(String program, UUID userId, Pageable pageable)`: lessons where `l.program = :program` and `l.visibilityStatus = com.parrotalk.backend.entity.LessonVisibilityStatus.PUBLISHED` and `l.status = com.parrotalk.backend.entity.LessonStatus.DONE` with left join `UserLessonProgress ulp ON ulp.lesson.id = l.id AND ulp.user.id = :userId`.
     - `findCategoryLessonsBySlug(String categorySlug, String program, String source, UUID userId, Pageable pageable)`: lessons by category slug, optional program/source filters, published & done.
     - `searchPublicLessons(String query, String category, String program, String source, UUID userId, Pageable pageable)`: title matching `LOWER(l.title) LIKE LOWER(CONCAT('%', :query, '%'))`, published & done, with left join `UserLessonProgress`.
6. Implement `LibrarySectionRepository.java`:
   - `List<LibrarySection> findAllByOrderByOrderIndexAsc();`
   - `List<LibrarySection> findByIsActiveTrueOrderByOrderIndexAsc();`
7. Update `src/main/resources/application.yml`:
   - Add `/api/library/**` to `application.security.public-endpoints`.
8. Fix NPE checks in `src/main/java/com/parrotalk/backend/service/LessonService.java`:
   - In `findAccessibleLesson`: check `user != null` before calling `lessonRepository.findByIdAndOwnerId(lessonId, user.getId())`.
   - In `searchLessons`: pass `user != null ? user.getId() : null`.
9. Verify by running `./mvnw clean test-compile` and running existing unit tests with `./mvnw test "-Dtest=AdminLessonControllerTest,PasswordResetIntegrationTest,AdminCategoryServiceTest"`.
10. Write your results and command outputs in `d:\Projects\english-dictation\.agents\teamwork_preview_worker_m1\handoff.md`.
11. Send a message to your caller (parent) when complete.
