import { Locator, Page, expect } from '@playwright/test';

/** Base Page Object providing shared navigation, locator, action, and assertion helpers. */
export abstract class BasePage {
  /** Relative path of the page, used by goto(). */
  protected abstract path: string;

  /** @param page Playwright Page instance for browser interactions. */
  constructor(protected readonly page: Page) {}

  /** Navigates to {@link path} and waits until the page is ready. */
  async goto() {
    await this.page.goto(this.path);
    await this.waitForReady();
  }

  /** Waits for the page DOM content to finish loading. Override for custom readiness checks. */
  async waitForReady() {
    await this.page.waitForLoadState('domcontentloaded');
  }

  /** Finds an element by its `data-testid` attribute. */
  byTestId(id: string): Locator { return this.page.getByTestId(id); }

  /** Finds an element by its ARIA role and optional accessible name/attributes. */
  byRole(...args: Parameters<Page['getByRole']>) { return this.page.getByRole(...args); }

  /** Finds a form control by its associated label text. */
  byLabel(...args: Parameters<Page['getByLabel']>) { return this.page.getByLabel(...args); }

  /** Finds an element containing the specified text. */
  byText(...args: Parameters<Page['getByText']>) { return this.page.getByText(...args); }

  /** Clicks the given locator. */
  async click(l: Locator) { await l.click(); }

  /** Clears and fills the given input locator with a value. */
  async fill(l: Locator, v: string) { await l.fill(v); }

  /** Asserts that the current page URL matches the expected string or pattern. */
  async expectUrl(re: RegExp | string) { await expect(this.page).toHaveURL(re); }

  /** Asserts that the given locator is visible on the page. */
  async expectVisible(l: Locator) { await expect(l).toBeVisible(); }

  /** Asserts that the given locator contains the expected text or pattern. */
  async expectText(l: Locator, t: string | RegExp) { await expect(l).toContainText(t); }

  /** Captures a full-page screenshot saved under `test-results/<name>.png`. */
  async screenshot(name: string) {
    await this.page.screenshot({ path: `test-results/${name}.png`, fullPage: true });
  }
}
