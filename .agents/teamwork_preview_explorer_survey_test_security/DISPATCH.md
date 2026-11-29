## 2026-08-23T15:58:45+07:00
You are the Test and Security Explorer for the Library UI & Backend API project.

Working Directory: d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security
Original Request: d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md

Your mission:
1. Read d:\Projects\english-dictation\.agents\ORIGINAL_REQUEST.md carefully.
2. Investigate the test and security setup in d:\Projects\english-dictation:
   - Identify build tools and commands for backend and frontend (e.g. `./mvnw test`, `./gradlew test`, `npm test`, `pnpm test`, etc.).
   - Inspect existing backend tests (unit tests, integration tests, MockMvc, test database / H2 / Testcontainers).
   - Inspect existing frontend tests (Vitest, Jest, Cypress, Playwright, React Testing Library).
   - Analyze security rules: how public vs private lessons are filtered, user context retrieval, unauthorized access prevention.
   - Identify indexing and query optimization opportunities for search, category lesson listing, and section retrieval (avoiding full transcript scans and N+1 queries).
3. Write your findings and recommendations in d:\Projects\english-dictation\.agents\teamwork_preview_explorer_survey_test_security\handoff.md.
4. Send a message to your caller (parent) when complete with the path to your handoff report.
