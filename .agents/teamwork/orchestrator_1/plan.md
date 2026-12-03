# Execution Plan: Vocabulary Topic Progress Code Review

## Objective
Coordinate the full code review of the Vocabulary Topic Progress feature (git diff `5cef74e3183417d11ce7067efea30796d7566606`..`HEAD`) in accordance with `code-review-skill` standards, addressing backend queries, caching safety, dependency injection, and frontend React/TypeScript practices. Generate the final review report at `docs/superpowers/reviews/vocabulary-topic-progress.md` and satisfy all acceptance criteria.

## Phases

### Phase 1: Deep Exploration & Code Investigation
- **Explorer 1 (Backend Query & Persistence)**: Inspect diff for `UserVocabularyRepository`, JPQL/native queries, potential N+1 query patterns, entity fetching, and database performance.
- **Explorer 2 (Architecture, Cache Safety & Controller)**: Inspect diff for `PublicVocabularyController`, `PublicVocabularyService`, Spring Boot cache handling, cache key isolation/corruption risks, and Spring DI.
- **Explorer 3 (Frontend & End-to-End Integration)**: Inspect diff for `topicMeta.ts`, React/TypeScript state management, hook usage, component rendering, error handling, and type safety.

### Phase 2: Synthesis & Report Authoring
- **Worker 1**: Synthesize Explorer findings, apply `code-review-skill` guidelines (architecture, performance, security, maintainability), categorize findings with severity labels (`[blocking]`, `[important]`, `[nit]`, `[praise]`), explicitly address the two acceptance criteria, and generate `docs/superpowers/reviews/vocabulary-topic-progress.md`.

### Phase 3: Review & Forensic Audit Gate
- **Reviewer 1 & Reviewer 2**: Independently verify `docs/superpowers/reviews/vocabulary-topic-progress.md` against git diff, `ORIGINAL_REQUEST.md`, and code-review standards. Verify acceptance criteria are explicitly satisfied.
- **Auditor 1**: Verify integrity of the review report (clean, authentic analysis, no hallucinations or shortcuts).
- **Gate Check**: Verify all criteria pass (APPROVE from reviewers, CLEAN from auditor).

### Phase 4: Final Reporting to Parent (Sentinel)
- Finalize handoff and send completion report to parent agent (`a0995ac8-e56b-4058-93db-bd2489516b9e`).
