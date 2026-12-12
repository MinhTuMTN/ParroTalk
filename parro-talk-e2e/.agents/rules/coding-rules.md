---
trigger: always_on
---

# ParroTalk E2E Coding Rules

## 1. File & Naming Conventions
- **Page Objects (`src/pages/`)**: Use `PascalCase.ts` matching the exported class name (e.g., `BasePage.ts`, `LoginPage.ts`, `LibraryPage.ts`), and re-export every page from `src/pages/index.ts`.
- **Modules (`src/api/`, `src/config/`, `src/data/`, `src/utils/`)**: Use `kebab-case.ts` (e.g., `api-client.ts`, `env.ts`, `factory.ts`).
- **Test Specs (`tests/spec/`)**: Place feature tests under `tests/spec/<function>/<name>.spec.ts` and multi-step user journeys under `tests/spec/e2e/<feature-kebab-case>/<name>.spec.ts` (use `kebab-case` for subfolders under `tests/spec/e2e/`, e.g. `tests/spec/e2e/reading-ielts/`).

## 2. Page Object Model (POM)
- Every page class must extend `BasePage` and define `protected path = '/...'`.
- Prefer `BasePage` helpers (`byTestId`, `byRole`, `byLabel`, `byText`, `click`, `fill`, `expectUrl`, `expectVisible`, `expectText`) and user-facing Playwright locators over brittle CSS/XPath selectors.
- Keep page action methods focused on interactions; keep assertions inside `expect*` helpers or test specs.

## 3. TypeScript & Documentation
- Strict TypeScript (`strict: true` in `tsconfig.json`): avoid `any`, implicit `any`, and unnecessary non-null assertions (`!`).
- Use clear, descriptive variable and parameter names; avoid single-letter abbreviations in new or refactored code.
- Add concise JSDoc comments on classes, constructors, and public/protected methods.

## 4. Test & Environment Hygiene
- Import `test` and `expect` from `src/fixtures` (`@src/fixtures`) when using page objects, `userApi`, `adminApi`, or `contextAs`.
- Never hardcode credentials, tokens, or base URLs; read them from `src/config/env.ts` (`.env`).
- Prefix generated test data with `e2e` using `src/data/factory.ts` and avoid destructive writes against shared environments.

## 5. Verification
- Run `npm run typecheck` (`tsc --noEmit`) after modifying TypeScript files to confirm zero type errors before finishing.
