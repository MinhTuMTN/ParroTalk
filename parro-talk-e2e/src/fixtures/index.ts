import { test as base, expect, BrowserContext } from '@playwright/test';
import { ApiClient } from '../api/api-client';
import fs from 'fs';
import { authFile, Role } from '../config/env';
import { LoginPage, LibraryPage } from '../pages';

type Fixtures = {
  loginPage: LoginPage;
  libraryPage: LibraryPage;
  /** Authenticated API client as normal user. */
  userApi: ApiClient;
  adminApi: ApiClient;
  /** Browser context pre-authenticated as the given role (storageState). */
  contextAs: (role: Role) => Promise<BrowserContext>;
};

export const test = base.extend<Fixtures>({
  loginPage: async ({ page }, use) => use(new LoginPage(page)),
  libraryPage: async ({ page }, use) => use(new LibraryPage(page)),

  userApi: async ({}, use) => {
    const api = await ApiClient.asRole('user');
    await use(api);
    await api.dispose();
  },
  adminApi: async ({}, use) => {
    const api = await ApiClient.asRole('admin');
    await use(api);
    await api.dispose();
  },

  contextAs: async ({ browser }, use) => {
    const created: BrowserContext[] = [];
    await use(async (role) => {
      if (!fs.existsSync(authFile(role))) {
        throw new Error(`No storageState for "${role}". Set ${role.toUpperCase()}_EMAIL/PASSWORD in .env`);
      }
      const ctx = await browser.newContext({ storageState: authFile(role) });
      created.push(ctx);
      return ctx;
    });
    await Promise.all(created.map((c) => c.close()));
  },
});

export { expect };
