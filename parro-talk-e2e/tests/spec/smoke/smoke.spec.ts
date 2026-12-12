import { test, expect } from '../../../src/fixtures';
import { authFile, hasCredentials } from '../../../src/config/env';

test.describe('smoke @smoke', () => {
  test('login page renders', async ({ loginPage }) => {
    await loginPage.goto();
    await expect(loginPage.email).toBeVisible();
    await expect(loginPage.submit).toBeVisible();
  });

  test('login form validates empty input', async ({ loginPage, page }) => {
    await loginPage.goto();
    await loginPage.submit.click();
    await expect(page.getByText('Email is required.')).toBeVisible();
  });

  test.describe('authenticated user', () => {
    test.skip(!hasCredentials('user'), 'USER_EMAIL/PASSWORD not set');
    test.use({ storageState: hasCredentials('user') ? authFile('user') : undefined });

    test('can open library', async ({ libraryPage, page }) => {
      await libraryPage.goto();
      await expect(page).toHaveURL(/\/library/);
    });
  });
});
