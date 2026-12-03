# Investigation Report: Backend Code Review (`9391578..HEAD`)

**Target Directory**: `d:/Projects/english-dictation`  
**Git Scope**: `9391578..HEAD` (Commits `778c541` and `5f85502`)  
**Target Subsystem**: Backend Services, Repositories, Controllers, and Configuration  
**Author**: `teamwork_preview_explorer`  
**Review Standard**: `code-review-skill` (Java 17/21, Spring Boot 3, JPA/Hibernate, Caching, Security, Performance)

---

## 1. Observation

### 1.1 Files Modified in the Git Diff (`9391578..HEAD`)
The backend git diff touches the following key files:
- `parro-talk-backend/src/main/java/com/parrotalk/backend/service/VocabularyTopicService.java` (New file, 150 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/service/PublicVocabularyService.java` (Modified, +51, -6 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/TopicRepository.java` (Modified, +11, -2 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/UserVocabularyRepository.java` (Modified, +24 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/VocabularyRepository.java` (Modified, +39, -24 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/VocabularyRepositoryCustom.java` (New file, 8 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/VocabularyRepositoryImpl.java` (New file, 46 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/controller/PublicVocabularyController.java` (Modified, +17 lines)
- `parro-talk-backend/src/main/java/com/parrotalk/backend/dto/TopicWordDto.java` (New file, 29 lines)
- `parro-talk-backend/src/main/resources/application.yml` (New file, 154 lines)
- `parro-talk-backend/src/main/resources/application.yml.example` (Modified, +1, -1 line)
- Associated frontend consumer: `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx` (New file, 163 lines) and `parro-talk-frontend/features/vocabulary/services/api.ts` (Modified, +17, -2 lines)

---

### 1.2 Verbatim Code Observations by Focus Area

#### Observation O-01: Pagination Bounds in `VocabularyTopicService.java`
Lines 40, 67–100 of `VocabularyTopicService.java`:
```java
public static final int MAX_PAGE_SIZE = 50;
...
@Transactional(readOnly = true)
public PageResponse<TopicWordDto> getTopicWords(UUID topicId, int page, int size, User user) {
    if (page < 0) {
        throw new ParroTalkException("page must be >= 0", ErrorCode.VALIDATION_ERROR.name(), HttpStatus.BAD_REQUEST);
    }
    if (size < 1 || size > MAX_PAGE_SIZE) {
        throw new ParroTalkException("size must be between 1 and " + MAX_PAGE_SIZE,
                ErrorCode.VALIDATION_ERROR.name(), HttpStatus.BAD_REQUEST);
    }
    requireTopic(topicId);

    Page<UUID> idPage = vocabularyRepository.findIdsByTopicId(topicId, PageRequest.of(page, size));
    List<UUID> ids = idPage.getContent();
    if (ids.isEmpty()) {
        return new PageResponse<>(Collections.emptyList(), idPage.getNumber(), idPage.getSize(),
                idPage.getTotalElements(), idPage.getTotalPages());
    }

    Map<UUID, Vocabulary> byId = new HashMap<>();
    for (Vocabulary v : vocabularyRepository.findAllByIdWithSenses(ids)) {
        byId.put(v.getId(), v);
    }

    Map<String, String> statuses = loadStatuses(user, byId.values());

    // Preserve the ordering returned by the paged id query.
    List<TopicWordDto> content = ids.stream()
            .map(byId::get)
            .filter(java.util.Objects::nonNull)
            .map(v -> toDto(v, topicId, statuses.get(v.getNormalizedWord())))
            .toList();

    return new PageResponse<>(content, idPage.getNumber(), idPage.getSize(),
            idPage.getTotalElements(), idPage.getTotalPages());
}
```
Controller defaults (`PublicVocabularyController.java:130–136`):
```java
@GetMapping("/topics/{id}/words")
public ResponseEntity<PageResponse<com.parrotalk.backend.dto.TopicWordDto>> getTopicWords(
        @PathVariable UUID id,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "30") int size,
        @AuthenticationPrincipal User user) {
    return ResponseEntity.ok(vocabularyTopicService.getTopicWords(id, page, size, user));
}
```

#### Observation O-02: Spring Boot Caching in `PublicVocabularyService.java` & Controller Enrichment
In `PublicVocabularyService.java:48–61`:
```java
@Cacheable(value = "vocabularyTopics")
@Transactional(readOnly = true)
public List<VocabularyTopicSummaryDto> getTopics() {
    List<Object[]> rawTopics = topicRepository.findTopicsWithCounts();
    return rawTopics.stream()
            .map(row -> VocabularyTopicSummaryDto.builder()
                    .id((java.util.UUID) row[0])
                    .name((String) row[1])
                    .wordCount(((Number) row[2]).longValue())
                    .description("Danh mục từ vựng " + row[1] + " chuẩn IELTS")
                    .icon(getTopicIcon((String) row[1]))
                    .build())
            .collect(Collectors.toList());
}
```
In `PublicVocabularyController.java:44–63`:
```java
@GetMapping("/topics")
public ResponseEntity<List<VocabularyTopicSummaryDto>> getTopics(@AuthenticationPrincipal User user) {
    List<VocabularyTopicSummaryDto> topics = publicVocabularyService.getTopics();
    if (user != null) {
        java.util.Map<String, Long> learnedCounts = userVocabularyService.getLearnedWordCountByTopic(user.getId());
        List<VocabularyTopicSummaryDto> enrichedTopics = new java.util.ArrayList<>();
        for (VocabularyTopicSummaryDto t : topics) {
            VocabularyTopicSummaryDto copy = new VocabularyTopicSummaryDto();
            copy.setId(t.getId());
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
In `CacheConfig.java:35–48` & `CacheNames.java`:
- Cache name `"vocabularyTopics"` is absent from `CacheNames.java`.
- Cache name `"vocabularyTopics"` is omitted from `CacheConfig.CACHE_TTLS` map, falling back to the default Redis entry TTL of 30 minutes (`Duration.ofMinutes(30)` in `CacheConfig.java:72`).
- Zero `@CacheEvict(value = "vocabularyTopics", allEntries = true)` exists in mutation services (`AdminCoreVocabularyService`, `VocabularyImporterService`).
- In `VocabularyTopicService.java:48–64`, `getTopicSummary(UUID topicId, User user)` deliberately does not use `@Cacheable` and instantiates a fresh DTO directly.

#### Observation O-03: Query Performance, JPA Fetch Plans, and N+1 Query Risks
In `TopicRepository.java:17–34`:
```java
@Query("""
        SELECT t.id, t.name, COUNT(DISTINCT v.id)
        FROM Topic t
        LEFT JOIN VocabularySense vs ON vs.topic.id = t.id AND vs.isDeleted = false
        LEFT JOIN Vocabulary v ON v.id = vs.vocabulary.id AND v.isDeleted = false
        WHERE t.isDeleted = false
        GROUP BY t.id, t.name
        ORDER BY t.name
        """)
List<Object[]> findTopicsWithCounts();

@Query("""
        SELECT COUNT(DISTINCT v.id)
        FROM VocabularySense vs
        JOIN Vocabulary v ON v.id = vs.vocabulary.id AND v.isDeleted = false
        WHERE vs.topic.id = :topicId AND vs.isDeleted = false
        """)
long countDistinctVocabulariesByTopicId(@org.springframework.data.repository.query.Param("topicId") UUID topicId);
```
In `VocabularyRepository.java:31–49`:
```java
@Query(value = """
        SELECT v.id FROM Vocabulary v
        WHERE EXISTS (SELECT 1 FROM VocabularySense s WHERE s.vocabulary = v AND s.topic.id = :topicId)
        ORDER BY v.normalizedWord ASC, v.id ASC
        """,
        countQuery = """
        SELECT COUNT(v) FROM Vocabulary v
        WHERE EXISTS (SELECT 1 FROM VocabularySense s WHERE s.vocabulary = v AND s.topic.id = :topicId)
        """)
org.springframework.data.domain.Page<UUID> findIdsByTopicId(
        @Param("topicId") UUID topicId,
        org.springframework.data.domain.Pageable pageable);

@EntityGraph(attributePaths = {"senses"})
@Query("SELECT v FROM Vocabulary v WHERE v.id IN :ids")
List<Vocabulary> findAllByIdWithSenses(@Param("ids") java.util.Collection<UUID> ids);
```
In `UserVocabularyRepository.java:44–66`:
```java
@Query("""
        SELECT uv.normalizedWord, uv.status
        FROM UserVocabulary uv
        WHERE uv.user.id = :userId AND uv.normalizedWord IN :words AND uv.isDeleted = false
        """)
List<Object[]> findStatusesByUserIdAndNormalizedWordIn(
        @org.springframework.data.repository.query.Param("userId") UUID userId,
        @org.springframework.data.repository.query.Param("words") java.util.Collection<String> words);

@Query("""
        SELECT COUNT(DISTINCT uv.normalizedWord)
        FROM VocabularySense vs
        JOIN Vocabulary v ON v.id = vs.vocabulary.id AND v.isDeleted = false
        JOIN UserVocabulary uv ON uv.normalizedWord = v.normalizedWord
            AND uv.user.id = :userId
            AND uv.status IN ('LEARNING', 'MASTERED')
            AND uv.isDeleted = false
        WHERE vs.topic.id = :topicId AND vs.isDeleted = false
        """)
long countLearnedWordsForTopic(
        @org.springframework.data.repository.query.Param("userId") UUID userId,
        @org.springframework.data.repository.query.Param("topicId") UUID topicId);
```
In `Vocabulary.java:60–68`:
`@OneToMany(mappedBy = "vocabulary", ...) @org.hibernate.annotations.BatchSize(size = 50)` on `pronunciations` and `senses`.
In `application.yml:38`:
`hibernate.default_batch_fetch_size: 50`.

#### Observation O-04: Security and Configuration Exposure in `application.yml`
In `application.yml:126`:
```yaml
application:
  security:
    public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics/**, /api/vocabulary, /api/library/**, /api/admin/vocabulary-sys/**
```
In `application.yml.example:92`:
```yaml
    public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics/**, /api/vocabulary, /api/library/**
```
Notice `/api/admin/vocabulary-sys/**` is included in `application.yml` public endpoints!
In `SysAdminVocabularyController.java:13–26`:
```java
@RestController
@RequestMapping("/api/admin/vocabulary-sys")
@RequiredArgsConstructor
public class SysAdminVocabularyController {

    private final VocabularyImporterService importerService;

    @PostMapping("/import")
    public ResponseEntity<ApiResponse<String>> importVocabulary(@RequestParam String filePath) {
        new Thread(() -> importerService.importFromJson(filePath)).start();
        return ResponseEntity.ok(ApiResponse.<String>builder().result("Import started in background for file: " + filePath).build());
    }
}
```

---

## 2. Logic Chain

### 2.1 Logic Chain for Pagination Bounds Handling
1. **Explicit Pre-condition Clamping**:
   - `VocabularyTopicService.getTopicWords` guards against negative pages (`if (page < 0)`) and invalid page sizes (`if (size < 1 || size > MAX_PAGE_SIZE)`), throwing a standardized `ParroTalkException` mapped to HTTP 400 `BAD_REQUEST`.
   - The controller sets default query parameters (`page = 0`, `size = 30`), ensuring that missing query parameters gracefully fall within the valid bounds.
2. **Deterministic Ordering and Zero Offset Drift**:
   - `VocabularyRepository.findIdsByTopicId` defines an explicit JPQL `ORDER BY v.normalizedWord ASC, v.id ASC`.
   - The tie-breaker `v.id ASC` ensures strict total order over identical normalized words. This prevents pagination anomalies (e.g., duplicated or missing records across page boundaries when rows share the same normalized word).
3. **Empty Data and Out-of-Bounds Behavior**:
   - When `page >= idPage.getTotalPages()` (e.g. `page = 10` on a 2-page dataset) or when a topic contains 0 vocabularies, `idPage.getContent()` returns an empty list `[]`.
   - The guard `if (ids.isEmpty())` immediately halts further processing and returns `new PageResponse<>(Collections.emptyList(), idPage.getNumber(), idPage.getSize(), idPage.getTotalElements(), idPage.getTotalPages())`.
   - This bypasses the subsequent database fetches (`findAllByIdWithSenses`, `loadStatuses`), returning an HTTP 200 response with empty content and accurate pagination metadata without throwing `IndexOutOfBoundsException` or `NullPointerException`.
4. **Order Preservation in Entity In-Memory Reconstruction**:
   - In SQL, fetching entities with `IN :ids` (`findAllByIdWithSenses`) returns rows in arbitrary DBMS engine order.
   - `VocabularyTopicService` maps the fetched entities to `byId = new HashMap<>()` and streams over the original ordered `ids` list (`ids.stream().map(byId::get).filter(Objects::nonNull)...`).
   - This maintains the exact sorting produced by `findIdsByTopicId` while skipping any dangling or concurrently soft-deleted references.

### 2.2 Logic Chain for Spring Boot Cache Handling
1. **Zero Heap Reference Pollution via Defensive Copying**:
   - `PublicVocabularyService.getTopics()` is annotated with `@Cacheable(value = "vocabularyTopics")`.
   - When an authenticated user calls `GET /api/vocabulary/topics`, the controller retrieves the cached `topics` list and executes defensive copying (`VocabularyTopicSummaryDto copy = new VocabularyTopicSummaryDto()`).
   - It assigns `copy.setId(t.getId())`, `copy.setName(t.getName())`, `copy.setWordCount(t.getWordCount())`, etc., and only sets `learnedWordCount` on the newly allocated copy.
   - The reference `t` belonging to the cached list is never mutated. In-memory heap cache corruption and cross-user state leakage are prevented.
2. **Topic Detail Separation from List Cache**:
   - `VocabularyTopicService.getTopicSummary(UUID topicId, User user)` deliberately does not use `@Cacheable`.
   - It directly calls `topicRepository.countDistinctVocabulariesByTopicId(topicId)` and `userVocabularyRepository.countLearnedWordsForTopic(user.getId(), topicId)`.
   - This prevents caching user-specific learned counts under shared keys, ensuring individual users immediately see accurate progress on the topic detail page.
3. **Cache Governance Gaps**:
   - Because `"vocabularyTopics"` is omitted from `CacheNames.java` and `CacheConfig.CACHE_TTLS`, Redis defaults to 30 minutes TTL.
   - No `@CacheEvict(value = "vocabularyTopics", allEntries = true)` is wired into vocabulary write/import operations (`AdminCoreVocabularyService`, `VocabularyImporterService`).
   - Consequently, when words or topics are modified by administrators, `GET /api/vocabulary/topics` retains stale counts for up to 30 minutes, creating a visible discrepancy where the topics list displays $N$ words while the topic detail page displays $N+k$ words.

### 2.3 Logic Chain for Query Performance and N+1 Query Risks
1. **Two-Phase ID-Pagination Pattern Eliminates In-Memory Fetch Join Penalty**:
   - A naive query doing `JOIN FETCH v.senses` with `Pageable` causes Hibernate 6 to emit `HHH000104: firstResult/maxResults specified with collection fetch; applying in memory!`, which fetches the entire table into JVM memory to perform client-side pagination.
   - By decoupling the query into:
     - Phase 1: `findIdsByTopicId` (paginates lightweight UUIDs via semi-join `WHERE EXISTS`)
     - Phase 2: `findAllByIdWithSenses` (fetches the exact 30 entities via `WHERE v.id IN :ids` with `@EntityGraph(attributePaths = {"senses"})`)
   - The database executes the pagination query with `LIMIT 30 OFFSET X` on indexes, completely avoiding memory-heavy row hydration.
2. **Pronunciation and Status Batching**:
   - When iterating over the 30 words in `toDto`, `v.getPronunciations()` is accessed.
   - Because `Vocabulary.pronunciations` is annotated with `@BatchSize(size = 50)` and `application.yml` configures `hibernate.default_batch_fetch_size: 50`, Hibernate issues **exactly 1 batch SQL query** for all 30 entities (`WHERE vocabulary_id IN (?, ?, ...)`).
   - Word learning statuses are fetched via `loadStatuses` in **1 single query** (`WHERE uv.normalizedWord IN :words`).
   - Total database round-trips for `GET /api/vocabulary/topics/{id}/words` is strictly bounded ($O(1)$ constant queries: 1 for topic validation, 2 for ID page + count, 1 for entity graph fetch, 1 for pronunciations batch, and 1 for user statuses). Zero N+1 query loops occur.
3. **Harmonized Distinct Word Metric**:
   - In `TopicRepository.findTopicsWithCounts()`:
     Previous: `COUNT(vs)` (counted senses)
     Current: `COUNT(DISTINCT v.id)` (counts distinct active vocabularies)
   - In `TopicRepository.countDistinctVocabulariesByTopicId`:
     Counts `COUNT(DISTINCT v.id)`.
   - In `VocabularyRepository.findIdsByTopicId`:
     Counts `COUNT(v)` where `EXISTS (senses in topic)`.
   - In `UserVocabularyRepository.countLearnedWordsForTopic`:
     Counts `COUNT(DISTINCT uv.normalizedWord)`.
   - All four count queries now evaluate distinct vocabularies rather than senses, resolving metric skew and ensuring progress calculations reach 100% when all words in a topic are learned.

### 2.4 Logic Chain for DI, Transactional Boundaries, and Security
1. **Clean Dependency Injection & Transaction Scoping**:
   - All components (`VocabularyTopicService`, `PublicVocabularyService`, `PublicVocabularyController`, `VocabularyRepositoryImpl`) strictly use constructor injection with `final` fields via Lombok `@RequiredArgsConstructor`.
   - All read operations are correctly annotated with `@Transactional(readOnly = true)`. This prevents unnecessary dirty checking during flush, optimizes Hibernate session memory, and allows connection pooling optimizations.
   - Controllers remain free of `@Transactional` annotations, respecting layer separation.
2. **Critical Security Finding in `application.yml`**:
   - In `application.yml:126`, `/api/admin/vocabulary-sys/**` is configured under `application.security.public-endpoints`.
   - `SecurityConfig.apiSecurityFilterChain` loops over `publicEndpoints` and permits all matching requests (`.requestMatchers(trimmedPublicEndpoints).permitAll()`).
   - Consequently, `SysAdminVocabularyController.importVocabulary` (`POST /api/admin/vocabulary-sys/import?filePath=...`) is exposed publicly without any authentication or authorization checks.
   - This endpoint spawns an unmanaged platform thread (`new Thread(...)`) and opens an arbitrary server-side file (`new File(filePath)`), posing a severe Remote Denial-of-Service and Local File Inclusion / parsing vulnerability.

---

## 3. Caveats

1. **Frontend Integration Desynchronization**:
   - In `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx`, `api.getTopicSummary(topicId)` returns a raw `VocabularyTopicSummaryDto` from the backend.
   - However, the consuming child components (`TopicDetailHero.tsx:35`, `TopicProgressCard.tsx:13`, `TopicSidebar.tsx`) expect `TopicWithProgress` (which is produced by `enrichTopic` in `topicMeta.ts`).
   - Specifically, `TopicDetailHero` evaluates `{topic.category.toUpperCase()}`. When `category` is `undefined`, the browser throws an unhandled `TypeError: Cannot read properties of undefined (reading 'toUpperCase')`, crashing the entire page.
   - While this is a frontend defect, it directly impacts the consumer of the backend `GET /api/vocabulary/topics/{id}` endpoint.
2. **UUID Path Variable vs Slug Routing**:
   - `PublicVocabularyController` declares `@PathVariable UUID id` on `/topics/{id}` and `/topics/{id}/words`.
   - Unlike `GET /api/vocabulary/{id}` (which parses either a UUID or a normalized word string in `getDetailByIdOrWord`), the topic endpoints strictly require valid RFC 4122 UUIDs.
   - If a client navigates to `/vocabulary/topics/Travel`, Spring throws `MethodArgumentTypeMismatchException`, returning HTTP 400 instead of HTTP 404.
3. **JPQL Literal Enum Comparison**:
   - `UserVocabularyRepository.countLearnedWordsForTopic` uses `uv.status IN ('LEARNING', 'MASTERED')`.
   - While supported by Hibernate 6 for `@Enumerated(EnumType.STRING)` properties, using type-safe enum parameters (`uv.status IN :statuses`) is more resilient against schema and enum refactoring.

---

## 4. Conclusion

### Summary Verdict by Category

| Category | Assessment | Finding Summary |
| :--- | :---: | :--- |
| **1. Pagination Bounds** | **PASS / EXCELLENT** | Strict boundary guards (`page < 0`, `size < 1 \|\| size > 50`). Deterministic tie-breaker sorting (`ORDER BY normalizedWord, id`). Empty pages and out-of-bounds requests return clean empty `PageResponse` without exceptions. In-memory order reconstruction preserves DB sort order. |
| **2. Cache Handling** | **PASS WITH MINOR NIT** | Defensive copying in `PublicVocabularyController` completely prevents in-memory cache poisoning. Cache staleness is bounded by 30-min TTL, but `"vocabularyTopics"` should be added to `CacheNames` and evicted on admin mutations. |
| **3. Query & JPA Performance** | **PASS / EXCELLENT** | Zero N+1 queries. Two-phase ID pagination avoids HHH000104 in-memory pagination. `@BatchSize(50)` batches child collection queries. Harmonized `COUNT(DISTINCT v.id)` aligns word counts across summary and detail queries. |
| **4. DI & Transactions** | **PASS** | Flawless constructor injection and `@Transactional(readOnly = true)` annotations. |
| **5. Security Configuration** | **BLOCKING DEFECT** | **CRITICAL**: `/api/admin/vocabulary-sys/**` is mistakenly included in `application.yml` `public-endpoints`, exposing the unauthenticated file import endpoint to the public internet. Must be removed immediately. |

---

## 5. Verification Method

### 5.1 Compilation and Test Verification
Run the following commands in `parro-talk-backend`:
```powershell
mvn test-compile
mvn test -Dtest=VocabularyRepositoryTest
```
- **Observed Result**: Both commands exited with code 0 (`BUILD SUCCESS`).

### 5.2 Security Verification Command
To verify that `/api/admin/vocabulary-sys/**` is currently exposed to public unauthenticated requests:
```powershell
curl -i -X POST "http://localhost:8080/api/admin/vocabulary-sys/import?filePath=test"
```
- **Current Behavior**: Returns HTTP 200 / initiates thread without 401/403.
- **Required Fix**: Remove `, /api/admin/vocabulary-sys/**` from `application.yml:126`.

### 5.3 Pagination Bounds Manual Test Matrix

| Test Case | Request | Expected Backend Behavior |
| :--- | :--- | :--- |
| Negative page | `GET /api/vocabulary/topics/{id}/words?page=-1&size=30` | HTTP 400 (`VALIDATION_ERROR`, "page must be >= 0") |
| Zero / Negative size | `GET /api/vocabulary/topics/{id}/words?page=0&size=0` | HTTP 400 (`VALIDATION_ERROR`, "size must be between 1 and 50") |
| Oversized size | `GET /api/vocabulary/topics/{id}/words?page=0&size=100` | HTTP 400 (`VALIDATION_ERROR`, "size must be between 1 and 50") |
| Beyond total pages | `GET /api/vocabulary/topics/{id}/words?page=999&size=30` | HTTP 200, `content: []`, `page: 999`, `totalElements: N` |
| Non-existent topic | `GET /api/vocabulary/topics/00000000-0000-0000-0000-000000000000/words` | HTTP 404 (`TOPIC_NOT_FOUND`) |
| Invalid UUID format | `GET /api/vocabulary/topics/travel/words` | HTTP 400 (`VALIDATION_ERROR`, type mismatch) |

---

## 6. Proposed Remediations

### Remediation R-01: Remove Sensitive Admin Endpoint from Public Endpoints [CRITICAL]
**Target File**: `parro-talk-backend/src/main/resources/application.yml:126`
```yaml
# BEFORE:
    public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics/**, /api/vocabulary, /api/library/**, /api/admin/vocabulary-sys/**

# AFTER:
    public-endpoints: /api/auth/**, /api/lessons/featured, /api/lessons/sse/**, /api/health/**, /api/vocabulary/featured, /api/vocabulary/topics/**, /api/vocabulary, /api/library/**
```

### Remediation R-02: Standardize Cache Name & Add Eviction [IMPORTANT]
**Target File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/constant/CacheNames.java`
Add constant:
```java
public static final String VOCABULARY_TOPICS = "vocabularyTopics";
```
**Target File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/config/CacheConfig.java`
Add `CacheNames.VOCABULARY_TOPICS, Duration.ofHours(1)` to `CACHE_TTLS`.
**Target File**: `AdminCoreVocabularyService.java` & `VocabularyImporterService.java`
Annotate vocabulary mutation methods with `@CacheEvict(value = CacheNames.VOCABULARY_TOPICS, allEntries = true)`.

### Remediation R-03: Wrap Topic Summary with `enrichTopic` in Frontend [IMPORTANT]
**Target File**: `parro-talk-frontend/app/(main)/vocabulary/topics/[id]/page.tsx:32`
```typescript
// BEFORE:
api.getTopicSummary(topicId)
   .then(res => { if (active) setTopicData(res); })

// AFTER:
import { enrichTopic } from "@/features/vocabulary/lib/topicMeta";
...
api.getTopicSummary(topicId)
   .then(res => { if (active) setTopicData(enrichTopic(res, 0)); })
```
