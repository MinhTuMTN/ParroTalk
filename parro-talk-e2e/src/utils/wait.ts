import { Page, Response } from '@playwright/test';

/** Poll an async condition until truthy or timeout. */
export async function waitFor<T>(
  fn: () => Promise<T | false | null | undefined>,
  { timeout = 15_000, interval = 500, message = 'condition' } = {},
): Promise<T> {
  const end = Date.now() + timeout;
  let last: unknown;
  while (Date.now() < end) {
    try {
      const r = await fn();
      if (r) return r;
    } catch (e) {
      last = e;
    }
    await new Promise((r) => setTimeout(r, interval));
  }
  throw new Error(`Timed out waiting for ${message}${last ? `: ${last}` : ''}`);
}

/** Wait for an API response whose URL contains `urlPart` while running `action`. */
export async function waitForApi(
  page: Page,
  urlPart: string,
  action: () => Promise<unknown>,
  status = 200,
): Promise<Response> {
  const [res] = await Promise.all([
    page.waitForResponse((r) => r.url().includes(urlPart) && r.status() === status),
    action(),
  ]);
  return res;
}
