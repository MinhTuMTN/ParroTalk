## 2026-10-04T04:00:00Z
You are teamwork_preview_worker (Code Review Report Author).

Working Directory: d:/Projects/english-dictation/.agents/teamwork/worker_report_1
Project Directory: d:/Projects/english-dictation
Original Request File: d:/Projects/english-dictation/.agents/teamwork/ORIGINAL_REQUEST.md
Code Review Skill Path: C:/Users/Admin/.gemini/config/skills/code-review-skill/SKILL.md
Exclusive File Ownership: docs/superpowers/reviews/vocabulary-topic-progress.md

MANDATORY INTEGRITY WARNING:
DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A teamwork_preview_auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

MANDATORY FIRST STEPS:
1. Read d:/Projects/english-dictation/.agents/teamwork/ORIGINAL_REQUEST.md.
2. Read C:/Users/Admin/.gemini/config/skills/code-review-skill/SKILL.md.
3. Read the three Explorer handoff reports:
   - d:/Projects/english-dictation/.agents/teamwork/explorer_backend_1/handoff.md
   - d:/Projects/english-dictation/.agents/teamwork/explorer_cache_controller_1/handoff.md
   - d:/Projects/english-dictation/.agents/teamwork/explorer_frontend_1/handoff.md

TASK OBJECTIVE:
Synthesize all findings and author the authoritative, comprehensive code review markdown report for the Vocabulary Topic Progress feature (git diff 5cef74e3183417d11ce7067efea30796d7566606..HEAD) and save it to:
`docs/superpowers/reviews/vocabulary-topic-progress.md`

ACCEPTANCE CRITERIA REQUIREMENTS:
The review report MUST explicitly, prominently, and unambiguously satisfy these criteria:
1. File created at `docs/superpowers/reviews/vocabulary-topic-progress.md`.
2. Explicitly answer whether the `UserVocabularyRepository` query has performance issues:
   - Clear verdict: NO performance issues.
   - Detailed justification: Single batch aggregation query with GROUP BY t.name (avoids N+1 query patterns), returns scalar projection Object[] without hydrating full JPA entity graphs into Hibernate persistence context, fully covered by existing composite and foreign key B-tree indexes (`idx_user_vocabularies_user_status`, `uk_user_vocabularies_user_word`, `uk_vocabularies_normalized_word`, `idx_vocabulary_senses_vocab`, `idx_vocabulary_senses_topic`).
3. Explicitly answer whether the caching mechanism in `PublicVocabularyService` is safe from being corrupted by the new controller logic:
   - Clear verdict: YES, it is SAFE from being corrupted.
   - Detailed justification: `PublicVocabularyController.getTopics()` performs defensive copying (`copy = new VocabularyTopicSummaryDto()`) for authenticated users before enriching with `learnedWordCount`. It never mutates elements in the cached list returned by `publicVocabularyService.getTopics()`, preventing in-memory heap reference mutation and cross-user cache pollution.

ADDITIONAL CORE TOPICS TO DETAIL:
1. Backend findings:
   - `[praise]` Zero N+1 query pattern in `UserVocabularyRepository.countLearnedWordsByTopicForUser`.
   - `[praise]` Defensive copying preserves `@Cacheable(value = "vocabularyTopics")` integrity.
   - `[important]` Semantic metric mismatch between `TopicRepository.findTopicsWithCounts()` (counts senses `COUNT(vs)`) and `UserVocabularyRepository.countLearnedWordsByTopicForUser()` (counts distinct words `COUNT(DISTINCT uv.normalizedWord)`).
   - `[important]` Leaky controller abstraction (business orchestration & manual DTO copying inside `PublicVocabularyController` instead of service layer).
   - `[important]` Cache governance gaps: hardcoded `"vocabularyTopics"` string literal, missing entry in `CacheNames` and `CacheConfig.CACHE_TTLS` (relies on default 30 min TTL), absence of `@CacheEvict` on vocabulary mutations in admin/importer services.
   - `[important]` Unmanaged `new Thread()` creation in `SysAdminVocabularyController`.
   - `[nit]` Untyped `Object[]` projection in repository/service vs type-safe Spring Data projection/Record DTO.
   - `[nit]` Redundant JPQL soft-delete filters (`isDeleted = false`) when entity is annotated with `@SQLRestriction("is_deleted = false")`.
   - `[nit]` Inlined fully qualified class name in controller dependency injection.
2. Frontend findings:
   - 🔴 `[blocking]` Missing `id` in backend `VocabularyTopicSummaryDto` vs required `id: string` in frontend `VocabularyTopicDto`. Calling `topicHref(topic.id)` generates `/vocabulary/topics/undefined`, causing all topic cards to fall back to topic 0. In addition, `key={topic.id}` assigns `key={undefined}` across all topic card lists, breaking React DOM reconciliation.
   - 🟡 `[important]` `if (learned === undefined)` in `topicMeta.ts:124` fails to handle backend `null` for unauthenticated requests, leaving `learned` as `null` and rendering blank text in `TopicProgressCard`.
   - 🟡 `[important]` Missing math bounds/clamping: `progress` can be negative if `learned < 0`; `remaining: topic.wordCount - learned` can be negative if `learned > wordCount`.
   - 🟡 `[important]` Hardcoded `isCurrent: index === 0` in `topicMeta.ts:148` forces Dashboard "Continue Learning" to always display topic 0, ignoring user's actual progress in topics 1..N.
   - 🟢 `[nit]` Missing null/undefined guards on `topic.name.toLowerCase()`.
   - 🟢 `[nit]` Duplicated granular stats calculation across `TopicProgressCard` and `TopicSidebar`.
   - 🎉 `[praise]` Literal tint map `TINT_CLASSES` prevents Tailwind purge issues.
   - 🎉 `[praise]` High-performance search filtering with React 18/19 `useDeferredValue` in `useTopicFilters`.
3. Provide concrete before/after remediation code snippets for all blocking and important findings.
4. Provide structured verification checklist and summary decision (e.g. Request Changes due to blocking frontend routing/key bugs).
