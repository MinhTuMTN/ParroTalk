import { Locator, Page, expect } from '@playwright/test';

export abstract class BasePage {
  /** Relative path of the page, used by goto(). */
  protected abstract path: string;

  constructor(protected readonly page: Page) {}

  async goto() {
    await this.page.goto(this.path);
    await this.waitForReady();
  }

  async waitForReady() {
    await this.page.waitForLoadState('domcontentloaded');
  }

  byTestId(id: string): Locator { return this.page.getByTestId(id); }
  byRole(...args: Parameters<Page['getByRole']>) { return this.page.getByRole(...args); }
  byLabel(...args: Parameters<Page['getByLabel']>) { return this.page.getByLabel(...args); }
  byText(...args: Parameters<Page['getByText']>) { return this.page.getByText(...args); }

  async click(l: Locator) { await l.click(); }
  async fill(l: Locator, v: string) { await l.fill(v); }

  async expectUrl(re: RegExp | string) { await expect(this.page).toHaveURL(re); }
  async expectVisible(l: Locator) { await expect(l).toBeVisible(); }
  async expectText(l: Locator, t: string | RegExp) { await expect(l).toContainText(t); }

  async screenshot(name: string) {
    await this.page.screenshot({ path: `test-results/${name}.png`, fullPage: true });
  }
}
