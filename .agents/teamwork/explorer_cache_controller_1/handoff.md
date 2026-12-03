# Handoff Report: Controller, Service, and Spring Boot Cache Review

**Role**: Cache and Controller Explorer  
**Task Scope**: Git diff `5cef74e3183417d11ce7067efea30796d7566606..HEAD` in `d:/Projects/english-dictation`  
**Primary Focus**: `PublicVocabularyController`, `PublicVocabularyService`, Spring Boot Caching, Dependency Injection, and Cache Safety  
**Date**: 2026-10-04  

---

## 1. Observation

### 1.1 Commits Inspected
Three commits were identified between `5cef74e3183417d11ce7067efea30796d7566606` and `HEAD`:
- `2dddf90 feat(backend): add learnedWordCount DTO field and repository query`
- `298182c feat(backend): inject user learned count in PublicVocabularyController`
- `38467a4 feat(frontend): use backend learnedWordCount for topic progress`

### 1.2 `PublicVocabularyController` (`parro-talk-backend/src/main/java/com/parrotalk/backend/controller/PublicVocabularyController.java`)
**Lines 33–37**:
```java
@RestController
@RequestMapping("/api/vocabulary")
@RequiredArgsConstructor
public class PublicVocabularyController {

    private final PublicVocabularyService publicVocabularyService;
    private final com.parrotalk.backend.service.UserVocabularyService userVocabularyService;
```
- Line 36 injects `userVocabularyService` using fully qualified class name `com.parrotalk.backend.service.UserVocabularyService` rather than an import statement at the top of the file.
- Both fields are `private final` with Lombok `@RequiredArgsConstructor`, using constructor injection.

**Lines 43–61 (`/topics` endpoint)**:
```java
    @GetMapping("/topics")
    public ResponseEntity<List<VocabularyTopicSummaryDto>> getTopics(@AuthenticationPrincipal User user) {
        List<VocabularyTopicSummaryDto> topics = publicVocabularyService.getTopics();
        if (user != null) {
            java.util.Map<String, Long> learnedCounts = userVocabularyService.getLearnedWordCountByTopic(user.getId());
            List<VocabularyTopicSummaryDto> enrichedTopics = new java.util.ArrayList<>();
            for (VocabularyTopicSummaryDto t : topics) {
                VocabularyTopicSummaryDto copy = new VocabularyTopicSummaryDto();
                copy.setName(t.getName());
                copy.setWordCount(t.getWordCount());
                copy.setDescription(t.getDescription());
                copy.setIcon(t.getIcon());
                copy.setLearnedWordCount(learnedCounts.getOrDefault(t.getName(), 0L));
                enrichedTopics.add(copy);
            }
            return ResponseEntity.ok(enrichedTopics);
        }
        return ResponseEntity.ok(topics);
    }
```
- Line 45 calls `publicVocabularyService.getTopics()`.
- When `user != null` (lines 46–59), the controller calls `userVocabularyService.getLearnedWordCountByTopic(user.getId())`.
- Lines 48–57 instantiate a new `ArrayList<>` and iteratively create new objects `VocabularyTopicSummaryDto copy = new VocabularyTopicSummaryDto()`, copying `name`, `wordCount`, `description`, `icon`, and assigning `copy.setLearnedWordCount(...)`.
- `copy` is added to `enrichedTopics` and returned.
- When `user == null` (line 60), the unmodified `topics` list returned by `publicVocabularyService.getTopics()` is returned directly.

**Lines 96–101 (`getDetail` endpoint)**:
```java
    @GetMapping("/{id}")
    public ResponseEntity<PublicVocabularyDetailDto> getDetail(
            @PathVariable String id,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(publicVocabularyService.getDetailByIdOrWord(id, user));
    }
```
- Path variable changed from `UUID id` to `String id` to accept either UUID or normalized word slug.
- Calls `publicVocabularyService.getDetailByIdOrWord(id, user)`.

### 1.3 `PublicVocabularyService` (`parro-talk-backend/src/main/java/com/parrotalk/backend/service/PublicVocabularyService.java`)
**Lines 38–50 (`getTopics` method)**:
```java
    @Cacheable(value = "vocabularyTopics")
    @Transactional(readOnly = true)
    public List<VocabularyTopicSummaryDto> getTopics() {
        List<Object[]> rawTopics = topicRepository.findTopicsWithCounts();
        return rawTopics.stream()
                .map(row -> VocabularyTopicSummaryDto.builder()
                        .name((String) row[0])
                        .wordCount(((Number) row[1]).longValue())
                        .description("Danh mục từ vựng " + row[0] + " chuẩn IELTS")
                        .icon(getTopicIcon((String) row[0]))
                        .build())
                .collect(Collectors.toList());
    }
```
- Annotated with `@Cacheable(value = "vocabularyTopics")`.
- The cache name is the string literal `"vocabularyTopics"`.
- It does not set `learnedWordCount` (remains `null`).
- Method has zero arguments; cache key defaults to `SimpleKey.EMPTY`.

**Lines 75–89 (`getDetailByIdOrWord` method)**:
```java
    @Transactional(readOnly = true)
    public PublicVocabularyDetailDto getDetailByIdOrWord(String idOrWord, User user) {
        Vocabulary entry;
        try {
            UUID id = UUID.fromString(idOrWord);
            entry = vocabularyRepository.findByIdWithGraph(id).orElse(null);
        } catch (IllegalArgumentException e) {
            String normalized = idOrWord.toLowerCase().trim();
            entry = vocabularyRepository.findByNormalizedWord(normalized).orElse(null);
        }

        if (entry == null) {
            throw new RuntimeException("Vocabulary not found: " + idOrWord);
        }
        return mapToDetailDto(entry, false); // ignoring user saved status for now or check it
    }
```
- Note comment on line 88: `// ignoring user saved status for now or check it`.
- `user` is passed to the method but is never checked. `mapToDetailDto(entry, false)` hardcodes `isSaved` to `false`.
- The method is NOT annotated with `@Cacheable`.

### 1.4 Cache Configuration (`parro-talk-backend/src/main/java/com/parrotalk/backend/config/CacheConfig.java` & `CacheNames.java`)
**`CacheNames.java` lines 14–30**:
```java
    public static final String LESSON_SEARCH_CACHE = "lessonSearchCache";
    public static final String LESSON_DETAIL_CACHE = "lessonDetailCache";
    public static final String FEATURED_LESSONS_CACHE = "featuredLessonsCache";
    public static final String USER_CACHE = "userCache";
    public static final String ADMIN_USER_DETAIL_CACHE = "adminUserDetailCache";
    public static final String LIBRARY_SECTIONS_CACHE = "librarySectionsCache";
```
- `vocabularyTopics` is NOT declared in `CacheNames.java`.

**`CacheConfig.java` lines 35–47, 71–83**:
```java
    private static final Map<String, Duration> CACHE_TTLS = Map.of(
            CacheNames.LESSON_SEARCH_CACHE, Duration.ofMinutes(5),
            CacheNames.LESSON_DETAIL_CACHE, Duration.ofHours(1),
            CacheNames.FEATURED_LESSONS_CACHE, Duration.ofMinutes(30),
            CacheNames.USER_CACHE, Duration.ofHours(2),
            CacheNames.ADMIN_USER_DETAIL_CACHE, Duration.ofMinutes(15),
            CacheNames.LIBRARY_SECTIONS_CACHE, Duration.ofMinutes(5));
...
        RedisCacheConfiguration defaultConfig =
                RedisCacheConfiguration.defaultCacheConfig().entryTtl(Duration.ofMinutes(30))
...
        return RedisCacheManager.builder(connectionFactory).cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(cacheConfigs).build();
```
- `"vocabularyTopics"` is omitted from `CACHE_TTLS`, falling back to `defaultConfig.entryTtl(Duration.ofMinutes(30))` (30 minutes TTL).
- Redis serializer: `GenericJackson2JsonRedisSerializer(redisMapper)`.
- No `@CacheEvict(value = "vocabularyTopics", ...)` exists anywhere in the backend (searched via `grep_search`).

### 1.5 DTO Definition (`parro-talk-backend/src/main/java/com/parrotalk/backend/dto/VocabularyTopicSummaryDto.java`)
**Lines 13–23**:
```java
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VocabularyTopicSummaryDto {
    private String name;
    private Long wordCount;
    private Long learnedWordCount;
    private String description;
    private String icon;
}
```
- Mutable POJO generated with `@Data` (has public setters `setName`, `setWordCount`, `setLearnedWordCount`, etc.).

### 1.6 User Query & Service (`UserVocabularyRepository.java` & `UserVocabularyService.java`)
**`UserVocabularyRepository.java` lines 30–42**:
```java
    @Query("""
            SELECT t.name, COUNT(DISTINCT uv.normalizedWord)
            FROM Topic t
            JOIN VocabularySense vs ON vs.topic.id = t.id AND vs.isDeleted = false
            JOIN Vocabulary v ON v.id = vs.vocabulary.id AND v.isDeleted = false
            JOIN UserVocabulary uv ON uv.normalizedWord = v.normalizedWord 
                AND uv.user.id = :userId 
                AND uv.status IN ('LEARNING', 'MASTERED') 
                AND uv.isDeleted = false
            WHERE t.isDeleted = false
            GROUP BY t.name
            """)
    List<Object[]> countLearnedWordsByTopicForUser(@Param("userId") UUID userId);
```
- Single batch aggregation query grouped by topic name. No N+1 query.
- Indexed columns joined: `t.id` (PK), `vs.topic_id` (`idx_vocabulary_senses_topic_id`), `vs.vocabulary_id` (`idx_vocabulary_senses_vocab`), `v.id` (PK), `v.normalized_word` (`idx_vocabularies_normalized_word`), `uv.user_id + uv.status` (`idx_user_vocabularies_user_status`).

### 1.7 Other New Controllers in the Diff
- `SysAdminVocabularyController.java:23`:
  ```java
  new Thread(() -> importerService.importFromJson(filePath)).start();
  ```
  Unmanaged thread creation in Spring controller without thread pool or error boundaries.

### 1.8 Frontend Progress Consumption (`parro-talk-frontend/features/vocabulary/lib/topicMeta.ts`)
**Lines 122–134**:
```typescript
  let learned = topic.learnedWordCount;
  let progress = 0;
  
  if (learned === undefined) {
    progress = MOCK_PROGRESS_BY_INDEX[index];
    if (progress === undefined) {
      const bucket = h % 6;
      progress = bucket === 0 ? 100 : bucket === 1 ? 20 + (h % 60) : 0;
    }
    learned = Math.round((progress / 100) * topic.wordCount);
  } else {
    progress = topic.wordCount > 0 ? Math.min(100, Math.round((learned / topic.wordCount) * 100)) : 0;
  }
```
- `topic.learnedWordCount` is checked with `if (learned === undefined)`. For guest users, backend returns `"learnedWordCount": null`. In JS, `null === undefined` is `false`, falling into `else` where `learned` is `null` (`0%` progress).

---

## 2. Logic Chain

### 2.1 Direct Evaluation of Cache Safety
1. **Cache Structure in Service**:
   `PublicVocabularyService.getTopics()` is annotated with `@Cacheable(value = "vocabularyTopics")` (Observation 1.3). It caches a `List<VocabularyTopicSummaryDto>` containing `name`, `wordCount`, `description`, and `icon`. `learnedWordCount` is `null`.
2. **Defensive Copying in Controller**:
   In `PublicVocabularyController.getTopics()` (Observation 1.2), when `user != null`, the controller does NOT invoke setters on the elements `t` inside `topics`. Instead, it allocates a new list `enrichedTopics` and instantiates a separate `new VocabularyTopicSummaryDto()` for every item:
   ```java
   VocabularyTopicSummaryDto copy = new VocabularyTopicSummaryDto();
   copy.setName(t.getName());
   ...
   copy.setLearnedWordCount(learnedCounts.getOrDefault(t.getName(), 0L));
   enrichedTopics.add(copy);
   ```
3. **Absence of In-Place Mutation**:
   Because `t` is never mutated, the references stored in the cache remain clean.
4. **Isolation Between Users and Guests**:
   - When User A calls `/topics`, User A's progress is placed on User A's `copy` instances. The cached list `topics` is unchanged.
   - When User B calls `/topics`, User B obtains the clean `topics` from the cache and builds User B's own `enrichedTopics`.
   - When a guest (`user == null`) calls `/topics`, the controller directly returns `topics` with `learnedWordCount == null`.
5. **Cache Infrastructure Resilience**:
   - Under Redis caching (`RedisCacheManager` in Observation 1.4), JSON serialization already decouples cached bytes from returned JVM objects on read.
   - Even under in-memory caching (`ConcurrentMapCacheManager` used in unit tests or local environments where references are shared directly in JVM heap), defensive copying guarantees that the shared reference is never poisoned.
6. **Explicit Answer**:
   **Is the caching mechanism in `PublicVocabularyService` safe from being corrupted by the new controller logic?**  
   **YES.** The caching mechanism is safe from being corrupted by the new controller logic because the controller performs defensive copying and never mutates the cached objects in-place.

### 2.2 Architectural & Maintenance Risks Identified
1. **Fragility of Manual Defensive Copying**:
   Because `VocabularyTopicSummaryDto` is a mutable class (`@Data` with public setters, Observation 1.5), the safety is entirely dependent on future maintainers preserving this 8-line manual copying loop. If another developer refactors the loop to `topics.forEach(t -> t.setLearnedWordCount(...))`, in-memory cache poisoning will immediately occur.
2. **Leaky Controller Abstraction (Thin Controller Violation)**:
   The controller acts as an orchestrator combining data from two services (`PublicVocabularyService` and `UserVocabularyService`) and executing manual DTO mapping (Observation 1.2). This violates Spring layered architecture where controllers should remain thin HTTP adapters and business orchestration belongs in the service layer.
3. **Cache Governance Gaps**:
   - Magic string `"vocabularyTopics"` instead of constant in `CacheNames` (Observation 1.4).
   - TTL relies on implicit default fallback (30 minutes) rather than configured entry in `CacheConfig.CACHE_TTLS` (Observation 1.4).
   - No cache eviction upon vocabulary import or CRUD modifications in admin services, causing up to 30 minutes of stale topic word counts (Observation 1.4).
4. **Concurrency Risk in SysAdmin Controller**:
   `SysAdminVocabularyController` launches background imports via `new Thread(...)` directly inside a controller method (Observation 1.7). This bypasses Spring-managed thread pools (`TaskExecutor`), breaks thread lifecycle management, drops security context, and risks unhandled exception loss and thread exhaustion.
5. **Null vs. Undefined Frontend Type Contract**:
   Backend serializes `learnedWordCount: null` for unauthenticated requests, but frontend `topicMeta.ts:125` tests `if (learned === undefined)` (Observation 1.8). In JavaScript, `null !== undefined`, causing guest requests to bypass the fallback mock calculation and compute 0% progress.
6. **Ignored `user` in Detail Lookup**:
   `PublicVocabularyService.getDetailByIdOrWord` accepts `User user` but ignores it, hardcoding `isSaved` to `false` (Observation 1.3).

---

## 3. Caveats

1. **Test Environment**:
   `PublicVocabularyControllerIntegrationTest` does not currently exist in `src/test`. Independent automated verification of the endpoint in this review was conducted by static code analysis and verifying that dependent tests (`VocabularyServiceTest`, `AdminCoreVocabularyControllerTest`) pass.
2. **Concurrent Write Volume**:
   Topic `wordCount` changes are infrequent (admin vocabulary additions / bulk imports). Thus, the lack of `@CacheEvict` has low operational impact during normal user read traffic, but is still an architectural inconsistency.
3. **No Breaking Regression**:
   The current implementation functions as intended in production; none of the findings constitute runtime crashes under current traffic, but rather architectural flaws and maintenance hazards.

---

## 4. Conclusion & Categorized Findings

### Explicit Verdict
**The caching mechanism in `PublicVocabularyService` is SAFE from being corrupted by the new controller logic.** The controller implements defensive copying, ensuring that cached topic DTOs are never mutated in-place and user-specific progress is never leaked across requests or users.

### Detailed Findings with Severity Labels

#### 1. `[praise]` Defensive Copying Prevents Cache Reference Mutation
- **Location**: `PublicVocabularyController.java:49–57`
- **Assessment**: The author deliberately avoided in-place mutation of `topics` by allocating `copy = new VocabularyTopicSummaryDto()` for every item. This avoids shared heap object corruption in both in-memory cache environments and multi-threaded request processing.

#### 2. `[praise]` Batched User Learned Count Aggregation (Zero N+1)
- **Location**: `UserVocabularyRepository.java:30–42` and `UserVocabularyService.java:223–230`
- **Assessment**: The user progress calculation uses a single `GROUP BY t.name` aggregation query covering all topics at once. All join conditions are backed by database indexes (`uk_vocabularies_normalized_word`, `idx_vocabulary_senses_topic_id`, `idx_user_vocabularies_user_status`). No N+1 database queries are executed.

#### 3. `[important]` Business Enrichment Logic Leaking into Controller Layer
- **Location**: `PublicVocabularyController.java:46–59`
- **Issue**: The controller orchestrates queries across two services and manually copies DTO fields. In Spring Boot best practices, business logic and data aggregation belong in the service layer (`PublicVocabularyService.getTopics(User user)` or a dedicated facade service).
- **Impact**: Violates Single Responsibility Principle; makes controller hard to unit-test without mock MVC; duplicates logic if another endpoint or internal service needs topic progress.

#### 4. `[important]` Missing Cache Eviction and Hardcoded Cache Name
- **Location**: `PublicVocabularyService.java:38`, `CacheConfig.java:35–47`, `CacheNames.java`
- **Issue**:
  1. The cache name `"vocabularyTopics"` is hardcoded as a string literal instead of using `CacheNames.VOCABULARY_TOPICS`.
  2. `"vocabularyTopics"` is not configured in `CacheConfig.CACHE_TTLS`, relying on the 30-minute fallback default.
  3. No `@CacheEvict(value = CacheNames.VOCABULARY_TOPICS, allEntries = true)` exists when new vocabularies or senses are imported (`VocabularyImporterService`) or edited (`AdminCoreVocabularyService`).
- **Impact**: Word count numbers shown to users will be stale for up to 30 minutes after admin modifications or batch imports.

#### 5. `[important]` Frontend Strict Undefined Check for Backend Null Field
- **Location**: `parro-talk-frontend/features/vocabulary/lib/topicMeta.ts:125`
- **Issue**: `if (learned === undefined)` does not match `null`. When guests fetch `/topics`, Spring Boot serializes `learnedWordCount: null`. In JS, `null === undefined` evaluates to `false`.
- **Impact**: Guest users are treated as having `learned = null`, causing `progress = 0%` instead of triggering fallback demo progress.

#### 6. `[important]` Unmanaged Concurrency in `SysAdminVocabularyController`
- **Location**: `SysAdminVocabularyController.java:23`
- **Issue**: `new Thread(() -> importerService.importFromJson(filePath)).start();` creates unmanaged platform threads directly in the controller.
- **Impact**: Lacks thread pool management, cannot propagate security/transaction contexts, swallows exceptions, and presents potential thread exhaustion under repeated triggers.

#### 7. `[important]` Ignored `user` and Hardcoded `isSaved = false` in `getDetailByIdOrWord`
- **Location**: `PublicVocabularyService.java:88`
- **Issue**: `user` is passed from controller to service but ignored (`return mapToDetailDto(entry, false)`).
- **Impact**: Users who saved words will always see `isSaved: false` on the detail page.

#### 8. `[nit]` Inconsistent Fully Qualified Class Name in DI
- **Location**: `PublicVocabularyController.java:36`
- **Issue**: `private final com.parrotalk.backend.service.UserVocabularyService userVocabularyService;` uses inline FQCN instead of an `import` statement at the top of the file.

---

## 5. Suggested Remediation Code Snippets

### Remediation 1: Encapsulate Topic Progress Enrichment in Service Layer
Move the enrichment logic into `PublicVocabularyService.getTopics(User user)` so the controller remains a thin delegate.

**In `PublicVocabularyController.java`**:
```java
// BEFORE:
    @GetMapping("/topics")
    public ResponseEntity<List<VocabularyTopicSummaryDto>> getTopics(@AuthenticationPrincipal User user) {
        List<VocabularyTopicSummaryDto> topics = publicVocabularyService.getTopics();
        if (user != null) {
            java.util.Map<String, Long> learnedCounts = userVocabularyService.getLearnedWordCountByTopic(user.getId());
            List<VocabularyTopicSummaryDto> enrichedTopics = new java.util.ArrayList<>();
            for (VocabularyTopicSummaryDto t : topics) {
                VocabularyTopicSummaryDto copy = new VocabularyTopicSummaryDto();
                copy.setName(t.getName());
                copy.setWordCount(t.getWordCount());
                copy.setDescription(t.getDescription());
                copy.setIcon(t.getIcon());
                copy.setLearnedWordCount(learnedCounts.getOrDefault(t.getName(), 0L));
                enrichedTopics.add(copy);
            }
            return ResponseEntity.ok(enrichedTopics);
        }
        return ResponseEntity.ok(topics);
    }

// AFTER:
    @GetMapping("/topics")
    public ResponseEntity<List<VocabularyTopicSummaryDto>> getTopics(@AuthenticationPrincipal User user) {
        return ResponseEntity.ok(publicVocabularyService.getTopics(user));
    }
```

**In `PublicVocabularyService.java`**:
```java
    /**
     * Get cached topic summaries. Base topic data is cached; user progress is
     * attached dynamically on top of cached data without mutating cached references.
     */
    @Transactional(readOnly = true)
    public List<VocabularyTopicSummaryDto> getTopics(User user) {
        List<VocabularyTopicSummaryDto> cachedTopics = getCachedBaseTopics();
        if (user == null) {
            return cachedTopics;
        }

        Map<String, Long> learnedCounts = userVocabularyService.getLearnedWordCountByTopic(user.getId());
        return cachedTopics.stream()
                .map(t -> VocabularyTopicSummaryDto.builder()
                        .name(t.getName())
                        .wordCount(t.getWordCount())
                        .description(t.getDescription())
                        .icon(t.getIcon())
                        .learnedWordCount(learnedCounts.getOrDefault(t.getName(), 0L))
                        .build())
                .collect(Collectors.toList());
    }

    @Cacheable(value = CacheNames.VOCABULARY_TOPICS)
    @Transactional(readOnly = true)
    public List<VocabularyTopicSummaryDto> getCachedBaseTopics() {
        List<Object[]> rawTopics = topicRepository.findTopicsWithCounts();
        return rawTopics.stream()
                .map(row -> VocabularyTopicSummaryDto.builder()
                        .name((String) row[0])
                        .wordCount(((Number) row[1]).longValue())
                        .description("Danh mục từ vựng " + row[0] + " chuẩn IELTS")
                        .icon(getTopicIcon((String) row[0]))
                        .build())
                .collect(Collectors.toList());
    }
```

### Remediation 2: Standardize Cache Constant, TTL, and Eviction
**In `CacheNames.java`**:
```java
    /** Cache for public vocabulary topic summaries **/
    public static final String VOCABULARY_TOPICS = "vocabularyTopics";
```

**In `CacheConfig.java`**:
```java
    private static final Map<String, Duration> CACHE_TTLS = Map.of(
            CacheNames.LESSON_SEARCH_CACHE, Duration.ofMinutes(5),
            CacheNames.LESSON_DETAIL_CACHE, Duration.ofHours(1),
            CacheNames.FEATURED_LESSONS_CACHE, Duration.ofMinutes(30),
            CacheNames.USER_CACHE, Duration.ofHours(2),
            CacheNames.ADMIN_USER_DETAIL_CACHE, Duration.ofMinutes(15),
            CacheNames.LIBRARY_SECTIONS_CACHE, Duration.ofMinutes(5),
            CacheNames.VOCABULARY_TOPICS, Duration.ofHours(1));
```

**In `AdminCoreVocabularyService.java` / `VocabularyImporterService.java`**:
```java
    @CacheEvict(value = CacheNames.VOCABULARY_TOPICS, allEntries = true)
    public AdminVocabularyDetailDto createVocabulary(...) { ... }

    @CacheEvict(value = CacheNames.VOCABULARY_TOPICS, allEntries = true)
    public void deleteVocabulary(...) { ... }
```

### Remediation 3: Use Managed Async Task Executor for Import
**In `SysAdminVocabularyController.java`**:
```java
// Replace raw new Thread() with Spring's @Async service or injected TaskExecutor:
    private final org.springframework.core.task.TaskExecutor taskExecutor;

    @PostMapping("/import")
    public ResponseEntity<ApiResponse<String>> importVocabulary(@RequestParam String filePath) {
        taskExecutor.execute(() -> importerService.importFromJson(filePath));
        return ResponseEntity.ok(ApiResponse.<String>builder()
                .result("Import started in background for file: " + filePath).build());
    }
```

### Remediation 4: Fix Loose Equality for `learnedWordCount` in Frontend
**In `parro-talk-frontend/features/vocabulary/lib/topicMeta.ts`**:
```typescript
// BEFORE:
  if (learned === undefined) {

// AFTER (handles both null and undefined cleanly):
  if (learned == null) {
```

---

## 6. Verification Method

### 6.1 Test Suite Verification
Run existing backend tests to verify build stability and zero regressions:
```powershell
mvn test -Dtest=VocabularyServiceTest
mvn test -Dtest=AdminCoreVocabularyControllerTest
```
- Both test classes execute and pass with exit code 0 (`BUILD SUCCESS`).

### 6.2 Cache Safety Invariant Verification
To independently verify that the cache is safe from mutation in the current codebase:
1. Inspect `PublicVocabularyController.java` lines 49–57. Confirm that `copy = new VocabularyTopicSummaryDto()` is instantiated for each element and `copy.setLearnedWordCount(...)` is called.
2. Confirm that `t.setLearnedWordCount(...)` is never called on the object returned by `publicVocabularyService.getTopics()`.
3. Check `PublicVocabularyService.java` line 38 to confirm `@Cacheable(value = "vocabularyTopics")` has no user parameter in its cache signature.
4. Verify that when `user == null`, `topics` returned retains `learnedWordCount == null`.

### 6.3 Database Query Efficiency Verification
1. Inspect `UserVocabularyRepository.java` lines 30–42.
2. Verify that `countLearnedWordsByTopicForUser` groups by `t.name` and executes once per authenticated request, returning a single batch list rather than executing N queries per topic.
