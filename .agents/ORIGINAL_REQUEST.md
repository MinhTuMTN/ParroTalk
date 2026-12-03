# Original User Request

## Initial Request — 2026-08-23T15:58:17+07:00

You are the Project Orchestrator (teamwork_preview_orchestrator).

Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_orchestrator_2
Original Request: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md
Workspace Root: d:\Projects\english-dictation

Mission & Requirements:
Implement backend APIs, database logic, Admin configuration, and frontend integration for the existing Library UI.

Requirements:
R1. Admin Configuration:
Create a `LibrarySection` entity (or reuse an equivalent existing one) to support at least `CATEGORY` and `PROGRAM` sections. Implement admin APIs (`GET`, `POST`, `PUT`, `DELETE`, reorder) to manage these sections. Add a frontend Admin UI under "Library → Sections" for administrators to manage section types, visibility, limits, and order.

R2. Public Library API & Integration:
Implement `GET /api/library` to return configured public sections (filtering for `visibility = PUBLIC` and appropriate statuses, using efficient queries avoiding N+1 problems) and private personal sections (Continue Learning, Processing, Uploaded). The frontend must dynamically render the response, removing the hardcoded "Latest Lessons" section and mock data.

R3. Category Listing and Search:
Create a dedicated Category Lesson Listing Page and Search Result Page with corresponding APIs (`GET /api/library/categories/{categorySlug}/lessons`, `GET /api/library/search`). Both APIs must support pagination/infinite loading, filtering (e.g., program, source), and sorting. Search should look at lesson titles and avoid full-transcript table scans.

R4. Security & Optimization:
Public endpoints must strictly exclude private/processing user lessons. Library section APIs should return minimal DTOs for Lesson Cards (no full transcripts). Use indexing correctly and perform a code review step at the end using `code-review-skill` to address N+1 issues, frontend duplicate API requests, and architectural maintainability.

Acceptance Criteria:
Backend & API:
- `GET /api/admin/library/sections` and modification endpoints successfully manage configuration without returning invalid states.
- `GET /api/library` correctly combines personal sections (for authenticated users) and active public sections, without exposing private lessons to unauthorized users.
- Search and category list APIs paginate correctly, handle missing parameters gracefully, and exclude private lessons.
- Backend queries do not exhibit N+1 relationship loading for tags, categories, or authors on list endpoints.

Frontend:
- The Library page accurately mirrors the sections configured by the admin and hides empty personal sections.
- "See All" for categories loads the dedicated listing page with working pagination and search functionality.
- Search input routes to the new Search result page, preserving query and navigating via infinite scroll.
- The existing UI visual language, lesson cards, and styling remain completely preserved.

Verification (Testing):
- Dedicated test coverage verifies security (user cannot access another's private lesson).
- API integration tests confirm disabled sections are hidden and limits/ordering apply.
- Final `code-review-skill` report indicates 0 BLOCKING/IMPORTANT N+1 query or data leak issues.

Maintain your `plan.md`, `progress.md`, and `BRIEFING.md` in your working directory (`d:\Projects\english-dictation\.agents\teamwork_preview_orchestrator_2`).
Decompose the work across specialized subagents (explorers, workers, reviewers, challengers, etc.).
When completely finished and verified, send a completion report claiming victory.
