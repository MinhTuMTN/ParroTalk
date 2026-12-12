import { APIRequestContext, APIResponse, request } from '@playwright/test';
import fs from 'fs';
import { authFile, env, Role } from '../config/env';

function readSavedToken(role: Role): string | undefined {
  try {
    const state = JSON.parse(fs.readFileSync(authFile(role), 'utf8'));
    return state.origins?.[0]?.localStorage?.find((i: { name: string }) => i.name === 'token')?.value;
  } catch {
    return undefined;
  }
}

export interface LoginResult {
  token: string;
  refreshToken: string;
  user: { role: string; [k: string]: unknown };
}

/** Thin wrapper over Playwright's APIRequestContext for the Spring Boot backend. */
export class ApiClient {
  private constructor(private ctx: APIRequestContext, readonly token?: string) {}

  static async create(token?: string): Promise<ApiClient> {
    const ctx = await request.newContext({
      baseURL: env.apiUrl + '/',
      extraHTTPHeaders: token ? { Authorization: `Bearer ${token}` } : {},
    });
    return new ApiClient(ctx, token);
  }

  /** Login via API, return raw result (backend envelope: { result: {token, refreshToken, user} }). */
  static async login(email: string, password: string): Promise<LoginResult> {
    const anon = await ApiClient.create();
    try {
      const res = await anon.post('auth/login', { email, password });
      if (!res.ok()) throw new Error(`Login failed (${res.status()}): ${await res.text()}`);
      return (await res.json()).result as LoginResult;
    } finally {
      await anon.dispose();
    }
  }

  /**
   * Authenticated client for a role. Reuses the token saved by auth.setup.ts
   * (avoids one login call per test against prod); falls back to a fresh login.
   */
  static async asRole(role: Role): Promise<ApiClient> {
    const cached = readSavedToken(role);
    if (cached) return ApiClient.create(cached);
    const { email, password } = env.credentials(role);
    const { token } = await ApiClient.login(email, password);
    return ApiClient.create(token);
  }

  // paths are relative (no leading slash) to apiUrl
  get(path: string, params?: Record<string, string | number | boolean>) {
    return this.ctx.get(path, { params });
  }
  post(path: string, data?: unknown) { return this.ctx.post(path, { data }); }
  put(path: string, data?: unknown) { return this.ctx.put(path, { data }); }
  patch(path: string, data?: unknown) { return this.ctx.patch(path, { data }); }
  delete(path: string) { return this.ctx.delete(path); }

  /** Parse JSON and return backend `result` field. */
  static async result<T = unknown>(res: APIResponse): Promise<T> {
    return (await res.json()).result as T;
  }

  dispose() { return this.ctx.dispose(); }
}
