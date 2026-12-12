# parro-talk-e2e

Playwright (TypeScript) base for UI E2E + API tests of ParroTalk.

## Setup
```bash
cd parro-talk-e2e
npm install && npm run install:browsers
cp .env.example .env   # fill in test accounts
npm run test:smoke
```

## Structure
- `src/config/env.ts` – env/URL/credentials, auth file paths
- `src/api/api-client.ts` – `ApiClient` (login, authenticated requests)
- `src/pages/` – Page Objects (`BasePage` + pages)
- `src/fixtures/` – custom `test` (pages, `userApi`, `adminApi`, `contextAs`)
- `src/data/factory.ts` – test data factories (prefixed `e2e`)
- `src/utils/` – logger, wait helpers
- `tests/setup/auth.setup.ts` – API login once per role → `.auth/<role>.json`
- `tests/spec/<function>/` – test cases, one subfolder per function under test (e.g. `tests/spec/smoke/`)
- `tests/spec/e2e/` – multi-step end-to-end user journeys

Targets staging/prod URLs: only use dedicated test accounts and avoid destructive writes.
