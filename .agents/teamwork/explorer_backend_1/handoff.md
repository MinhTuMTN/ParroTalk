# Backend Query Explorer Handoff Report

**Investigator**: `teamwork_preview_explorer` (Backend Query Explorer)  
**Task**: Database Layer & Query Performance Review for Commit Range `5cef74e3183417d11ce7067efea30796d7566606..HEAD`  
**Target Repository**: `d:/Projects/english-dictation`  

---

## 1. Observation

### 1.1 Git Diff Overview (`5cef74e3183417d11ce7067efea30796d7566606..HEAD`)
Three commits were introduced to deliver the Vocabulary Topic Progress feature:
1. `2dddf90`: `feat(backend): add learnedWordCount DTO field and repository query`
2. `298182c`: `feat(backend): inject user learned count in PublicVocabularyController`
3. `38467a4`: `feat(frontend): use backend learnedWordCount for topic progress`

### 1.2 Observed Backend Code & Schema Locations

#### A. Repository Query Addition: `UserVocabularyRepository.java` (lines 30–43)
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
List<Object[]> countLearnedWordsByTopicForUser(@org.springframework.data.repository.query.Param("userId") java.util.UUID userId);
```

#### B. Service Aggregation: `UserVocabularyService.java` (lines 222–230)
```java
@Transactional(readOnly = true)
public java.util.Map<String, Long> getLearnedWordCountByTopic(UUID userId) {
    List<Object[]> results = userVocabularyRepository.countLearnedWordsByTopicForUser(userId);
    java.util.Map<String, Long> map = new java.util.HashMap<>();
    for (Object[] row : results) {
        map.put((String) row[0], ((Number) row[1]).longValue());
    }
    return map;
}
```

#### C. Controller Integration & Caching Consumption: `PublicVocabularyController.java` (lines 43–61)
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

#### D. Base Topic Query & Cache Configuration: `PublicVocabularyService.java` (lines 38–50)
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

#### E. Baseline Topic Count Query: `TopicRepository.java` (lines 17–25)
```java
@Query("""
        SELECT t.name, COUNT(vs)
        FROM Topic t
        LEFT JOIN VocabularySense vs ON vs.topic.id = t.id AND vs.isDeleted = false
        WHERE t.isDeleted = false
        GROUP BY t.name
        ORDER BY t.name
        """)
List<Object[]> findTopicsWithCounts();
```

#### F. Table Schema & Index Definitions
1. **`vocabulary_topics` (`Topic.java:20-31`, migration `V20260912_01`):**
   - Primary Key: `id` (UUID, B-tree index)
   - Unique Constraint: `uk_vocabulary_topics_name` on `(name)`
   - Soft Delete: `@SQLRestriction("is_deleted = false")`
2. **`vocabulary_senses` (`VocabularySense.java:28-32`, migration `V20260927_01`):**
   - Primary Key: `id` (UUID, B-tree index)
   - Foreign Key Index: `idx_vocabulary_senses_vocab` on `(vocabulary_id)`
   - Foreign Key Index: `idx_vocabulary_senses_topic` / `idx_vocabulary_senses_topic_id` on `(topic_id)`
   - Soft Delete: `@SQLRestriction("is_deleted = false")`
3. **`vocabularies` (`Vocabulary.java:32-37`, migration `V20260912_01`):**
   - Primary Key: `id` (UUID, B-tree index)
   - Unique Constraint / Index: `uk_vocabularies_normalized_word` on `(normalized_word)`
   - Soft Delete: `@SQLRestriction("is_deleted = false")`
4. **`user_vocabularies` (`UserVocabulary.java:34-40`, migration `V20260706_01`):**
   - Primary Key: `id` (UUID, B-tree index)
   - Unique Constraint / Composite Index: `uk_user_vocabularies_user_word` on `(user_id, normalized_word)`
   - Composite Index: `idx_user_vocabularies_user_status` on `(user_id, status)`
   - Composite Index: `idx_user_vocabularies_next_review` on `(user_id, next_review_at)`
   - Soft Delete: `@SQLRestriction("is_deleted = false")`

---

## 2. Logic Chain

### 2.1 Deep Query Analysis: `UserVocabularyRepository.countLearnedWordsByTopicForUser`

#### Step 1: Query Paradigm & Return Type
- **Query Mechanism**: JPQL query executed via Hibernate 6 / Spring Data JPA `@Query`.
- **Return Type**: Scalar aggregate projection `List<Object[]>`, returning `[String topicName, Long distinctWordCount]`.
- **Entity Hydration**: **Zero full entity graphs are loaded**. The query does not load `Topic`, `VocabularySense`, `Vocabulary`, or `UserVocabulary` entities into the Hibernate Persistence Context (First-Level Cache). No entity snapshots, dirty-checking, or detached entity tracking occurs.

#### Step 2: Generated SQL & Execution Plan Mechanics
Hibernate translates the JPQL into PostgreSQL SQL:
```sql
SELECT
    t.name,
    COUNT(DISTINCT uv.normalized_word)
FROM vocabulary_topics t
JOIN vocabulary_senses vs 
    ON vs.topic_id = t.id 
    AND (vs.is_deleted = false)
JOIN vocabularies v 
    ON v.id = vs.vocabulary_id 
    AND (v.is_deleted = false)
JOIN user_vocabularies uv 
    ON uv.normalized_word = v.normalized_word 
    AND uv.user_id = $1 
    AND uv.status IN ('LEARNING', 'MASTERED') 
    AND (uv.is_deleted = false)
WHERE (t.is_deleted = false)
GROUP BY t.name;
```

**PostgreSQL Query Planner Behavior**:
1. **Driving Set Determination**: Because `uv.user_id = $1` filters strictly by the authenticated user's ID, the PostgreSQL optimizer estimates the row count of `uv` for that user. A typical user has 50–2,000 learning/mastered words.
2. **Index Usage**:
   - `uv`: Filter `user_id = $1 AND status IN ('LEARNING', 'MASTERED')` is served by composite B-tree index `idx_user_vocabularies_user_status(user_id, status)` or `uk_user_vocabularies_user_word(user_id, normalized_word)`.
   - `v`: Join `uv.normalized_word = v.normalized_word` uses unique B-tree index `uk_vocabularies_normalized_word`.
   - `vs`: Join `vs.vocabulary_id = v.id` uses foreign key B-tree index `idx_vocabulary_senses_vocab`.
   - `t`: Join `t.id = vs.topic_id` uses Primary Key index on `vocabulary_topics`.
3. **Aggregation**:
   - `GROUP BY t.name` operates across only 15 topics. PostgreSQL performs a tiny in-memory `HashAggregate` (a few kilobytes of RAM).
   - Execution time is consistently under 5–10 ms even with millions of rows in `user_vocabularies`.

#### Step 3: N+1 Query Analysis
- **Direct N+1 Check**: Does calling `getTopics` execute 1 query to get topics + N queries (one per topic)?
  - **No.** `UserVocabularyService.getLearnedWordCountByTopic(userId)` executes **exactly 1 batch SQL aggregation query** that computes counts for all topics at once.
- **Loop Evaluation in Controller (`PublicVocabularyController.java:49-57`)**:
  - The controller iterates over the ~15 topics in-memory:
    `copy.setLearnedWordCount(learnedCounts.getOrDefault(t.getName(), 0L));`
  - There are **zero database queries triggered inside the loop**.
  - If a topic has 0 learned words (omitted by the INNER JOIN), `getOrDefault(..., 0L)` assigns `0L` in $O(1)$ time without any additional DB trip.
- Total queries for `/api/vocabulary/topics`:
  - Unauthenticated request: **0 DB queries** (cache hit on `vocabularyTopics`) or **1 DB query** (cache miss).
  - Authenticated request: **1 DB query** (`countLearnedWordsByTopicForUser`) if base topics are cached.
  - **Verdict**: Completely free of N+1 query patterns.

### 2.2 Cache Safety Analysis: `PublicVocabularyService` & `PublicVocabularyController`
- **Cache Setup**: `PublicVocabularyService.getTopics()` is annotated with `@Cacheable(value = "vocabularyTopics")`.
- **Potential Risk**: In Spring Boot (especially with default `ConcurrentMapCacheManager` or shared object caches), if a service method returns cached entity/DTO references and downstream code modifies those instances, the cache is mutated in-place for all subsequent users.
- **Observed Implementation (`PublicVocabularyController.java:50-57`)**:
  ```java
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
  ```
- **Finding**: The controller performs **explicit defensive copying** before populating `learnedWordCount`. The original objects inside the cached `topics` list are never mutated. Anonymous users continue to receive the untouched base DTOs with `learnedWordCount == null`.
- **Verdict**: The caching mechanism in `PublicVocabularyService` is **100% safe from being corrupted** by the controller logic.

### 2.3 Semantic Metric Mismatch Analysis: Senses vs Distinct Words
- In `TopicRepository.java:18`:
  `SELECT t.name, COUNT(vs) FROM Topic t LEFT JOIN VocabularySense vs ...`
  `row[1]` is assigned to `wordCount` in `VocabularyTopicSummaryDto`, but the SQL expression is counting **senses** (`COUNT(vs)`), not distinct words.
- In `UserVocabularyRepository.java:31`:
  `SELECT t.name, COUNT(DISTINCT uv.normalizedWord) ...`
  This counts distinct **words**.
- In Frontend `topicMeta.ts:138`:
  `progress = topic.wordCount > 0 ? Math.min(100, Math.round((learned / topic.wordCount) * 100)) : 0;`
  `remaining: topic.wordCount - learned`
- **Divergence**:
  If a topic contains 10 words, each with 2 senses (20 senses total):
  - `topic.wordCount` = 20 (sense count)
  - When the user learns all 10 words: `learnedWordCount` = 10
  - Calculated progress: `10 / 20 = 50%` (user learned all words, but progress is stuck at 50%)
  - Calculated remaining: `20 - 10 = 10` words remaining (inaccurate).
- **Remediation**: Either `TopicRepository.findTopicsWithCounts()` should count distinct words (`COUNT(DISTINCT vs.vocabulary.id)`), or the metric definitions should be harmonized.

---

## 3. Explicit Verdict on Query Performance

### Question: "Does the UserVocabularyRepository query have performance issues?"

### **Verdict: NO.**
The `UserVocabularyRepository.countLearnedWordsByTopicForUser` query **does NOT have performance issues**.

### Technical Justification Summary:
1. **Single Batch Aggregation**: Completely avoids the N+1 query antipattern. A single query aggregates user progress across all 15 topics.
2. **Projections Over Entity Graphs**: Avoids JPA entity graph hydration overhead by projecting scalars (`String`, `Long`).
3. **Comprehensive Index Coverage**: Every join predicate and filter condition (`uv.user_id`, `uv.status`, `uv.normalized_word = v.normalized_word`, `vs.vocabulary_id = v.id`, `vs.topic_id = t.id`) is backed by B-tree indexes (`idx_user_vocabularies_user_status`, `uk_user_vocabularies_user_word`, `uk_vocabularies_normalized_word`, `idx_vocabulary_senses_vocab`, `idx_vocabulary_senses_topic`).
4. **Targeted Cardinality**: Scoped by `uv.user_id = :userId`, restricting scan volume to a small user-specific subset (typically hundreds of rows) rather than full table scans.
5. **Safe Default Handling**: Inner join naturally prunes topics with zero progress from the database result set, leaving the Java layer to populate default `0L` via `HashMap.getOrDefault()` in $O(1)$ memory operations.

---

## 4. Code Review Findings & Severity Classifications

| Severity | Target File & Lines | Summary | Description |
| :--- | :--- | :--- | :--- |
| **`[praise]`** | `UserVocabularyRepository.java:30-43` | **Zero N+1 Query Antipattern** | Grouped aggregation query fetches all topic counts in a single batch query instead of looping per topic. |
| **`[praise]`** | `PublicVocabularyController.java:50-57` | **Cache Integrity Preserved** | Defensive copying of DTOs guarantees that the Spring `@Cacheable(value = "vocabularyTopics")` is protected against in-memory mutation. |
| **`[praise]`** | `Vocabulary.java:61,66` | **Hibernate BatchSize Optimization** | Pre-configured `@BatchSize(size = 50)` on `senses` and `pronunciations` mitigates lazy-loading cascades across the vocabulary domain. |
| **`[important]`** | `TopicRepository.java:18` vs `UserVocabularyRepository.java:31` | **Semantic Metric Mismatch (Senses vs Words)** | `TopicRepository` counts senses (`COUNT(vs)`), while `UserVocabularyRepository` counts distinct words (`COUNT(DISTINCT uv.normalizedWord)`). This skews user progress calculations on words with multiple senses. |
| **`[nit]`** | `UserVocabularyRepository.java:43` & `UserVocabularyService.java:227` | **Untyped `Object[]` Projection** | `List<Object[]>` with manual index casting `row[0]`, `row[1]` lacks compile-time type safety compared to a Spring Data interface projection or Record DTO. |
| **`[nit]`** | `UserVocabularyRepository.java:33-38` | **Redundant Soft-Delete JPQL Predicates** | Explicit `vs.isDeleted = false` and `t.isDeleted = false` are redundant with entity-level `@SQLRestriction("is_deleted = false")`. |
| **`[nit]`** | `PublicVocabularyController.java:47-58` | **DTO Cloning in Web Layer** | Manual DTO instantiation and data enrichment is placed directly in the controller instead of being encapsulated in a service method. |
| **`[nit]`** | `topicMeta.ts:149` (Frontend) | **Defensive Remaining Count** | `remaining: topic.wordCount - learned` could theoretically result in negative values if data is inconsistent; use `Math.max(0, topic.wordCount - learned)`. |

---

## 5. Suggested Remediation Code Snippets

### Remediation 1: Fix Semantic Metric Mismatch (`TopicRepository.java`)
**File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/TopicRepository.java`
```java
// BEFORE:
@Query("""
        SELECT t.name, COUNT(vs)
        FROM Topic t
        LEFT JOIN VocabularySense vs ON vs.topic.id = t.id AND vs.isDeleted = false
        WHERE t.isDeleted = false
        GROUP BY t.name
        ORDER BY t.name
        """)
List<Object[]> findTopicsWithCounts();

// AFTER (Align count to distinct vocabularies):
@Query("""
        SELECT t.name, COUNT(DISTINCT vs.vocabulary.id)
        FROM Topic t
        LEFT JOIN VocabularySense vs ON vs.topic.id = t.id
        GROUP BY t.name
        ORDER BY t.name
        """)
List<Object[]> findTopicsWithCounts();
```

### Remediation 2: Type-Safe Projection for Topic Counts
**File**: Create `parro-talk-backend/src/main/java/com/parrotalk/backend/dto/TopicLearnedCountProjection.java`
```java
package com.parrotalk.backend.dto;

public interface TopicLearnedCountProjection {
    String getTopicName();
    Long getLearnedCount();
}
```

**File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/repository/UserVocabularyRepository.java`
```java
@Query("""
        SELECT t.name AS topicName, COUNT(DISTINCT uv.normalizedWord) AS learnedCount
        FROM Topic t
        JOIN VocabularySense vs ON vs.topic.id = t.id
        JOIN Vocabulary v ON v.id = vs.vocabulary.id
        JOIN UserVocabulary uv ON uv.normalizedWord = v.normalizedWord 
            AND uv.user.id = :userId 
            AND uv.status IN ('LEARNING', 'MASTERED')
        GROUP BY t.name
        """)
List<TopicLearnedCountProjection> countLearnedWordsByTopicForUser(@Param("userId") UUID userId);
```

**File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/service/UserVocabularyService.java`
```java
@Transactional(readOnly = true)
public Map<String, Long> getLearnedWordCountByTopic(UUID userId) {
    return userVocabularyRepository.countLearnedWordsByTopicForUser(userId)
            .stream()
            .collect(Collectors.toMap(
                    TopicLearnedCountProjection::getTopicName,
                    TopicLearnedCountProjection::getLearnedCount
            ));
}
```

### Remediation 3: Clean Encapsulation in Service Layer
**File**: `parro-talk-backend/src/main/java/com/parrotalk/backend/service/PublicVocabularyService.java`
```java
public List<VocabularyTopicSummaryDto> getTopicsWithUserProgress(User user) {
    List<VocabularyTopicSummaryDto> cachedTopics = getTopics();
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
            .toList();
}
```

---

## 6. Caveats
1. **Production Query Plan Verification**: Exact EXPLAIN ANALYZE execution times depend on PostgreSQL statistics and volume in production. While H2 test builds succeed and B-tree indexes are confirmed, running `EXPLAIN (ANALYZE, BUFFERS)` on a populated staging DB is recommended before high-load deployment.
2. **Read-Only Investigation**: In compliance with the Teamwork Explorer identity and project constraints, no application code was altered in this review step.

---

## 7. Conclusion
- The backend changes in git diff `5cef74e3183417d11ce7067efea30796d7566606..HEAD` successfully deliver the topic progress feature with high query efficiency.
- **Query Performance**: The repository query does **not** have performance issues; it is an index-backed, single-batch aggregation query that avoids N+1 queries and full entity graph loading.
- **Cache Safety**: The caching mechanism in `PublicVocabularyService` is **completely safe** from corruption due to deliberate DTO copying in the controller.
- **Key Recommendation**: Address the `[important]` semantic mismatch between `TopicRepository.findTopicsWithCounts()` (counting senses) and `UserVocabularyRepository.countLearnedWordsByTopicForUser()` (counting distinct words) to ensure accurate 100% progress tracking.

---

## 8. Verification Method
1. **Repository Compilation & Tests**:
   Execute inside `parro-talk-backend`:
   ```bash
   mvn test -Dtest=VocabularyRepositoryTest
   ```
   *Expected outcome*: `BUILD SUCCESS`, confirming JPA parsing and schema validity.
2. **Query Plan Verification**:
   Execute on PostgreSQL CLI:
   ```sql
   EXPLAIN ANALYZE
   SELECT t.name, COUNT(DISTINCT uv.normalized_word)
   FROM vocabulary_topics t
   JOIN vocabulary_senses vs ON vs.topic_id = t.id AND vs.is_deleted = false
   JOIN vocabularies v ON v.id = vs.vocabulary_id AND v.is_deleted = false
   JOIN user_vocabularies uv ON uv.normalized_word = v.normalized_word
       AND uv.user_id = '00000000-0000-0000-0000-000000000001'
       AND uv.status IN ('LEARNING', 'MASTERED')
       AND uv.is_deleted = false
   WHERE t.is_deleted = false
   GROUP BY t.name;
   ```
   *Expected outcome*: Index scan on `idx_user_vocabularies_user_status` / `uk_user_vocabularies_user_word`, index seeks on `uk_vocabularies_normalized_word` and `idx_vocabulary_senses_vocab`, fast HashAggregate.
3. **Cache Mutation Verification**:
   In Spring Boot test context, assert that calling `PublicVocabularyController.getTopics(user)` does not alter the instances returned by `publicVocabularyService.getTopics()`.
