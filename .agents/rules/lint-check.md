---
description: Always run ESLint checks before completing tasks.
---

# Lint Check Requirement

Before finishing any task and presenting the work to the user, you MUST run the linter on the modified files to ensure there are no syntax or linting errors.

1. Use `npm run lint` or `npx eslint <path_to_modified_files>` to check your work.
2. If any errors are found, fix them before replying to the user.
3. Do not leave `any` types or unescaped entities if the linter complains about them.
