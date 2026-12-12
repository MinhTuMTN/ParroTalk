import { test as setup } from '@playwright/test';
import fs from 'fs';
import path from 'path';
import { ApiClient } from '../../src/api/api-client';
import { authFile, env, hasCredentials, Role } from '../../src/config/env';

/**
 * Login once per role via API, then persist token/refreshToken/user into a
 * storageState (the frontend keeps them in localStorage).
 * Roles without credentials in .env are skipped.
 */
for (const role of ['user', 'admin'] as Role[]) {
  setup(`authenticate as ${role}`, async () => {
    const file = authFile(role);
    // remove stale state so tests never run with an old/other-env token
    fs.rmSync(file, { force: true });
    setup.skip(!hasCredentials(role), `${role.toUpperCase()}_EMAIL/PASSWORD not set`);

    const { email, password } = env.credentials(role);
    const { token, refreshToken, user } = await ApiClient.login(email, password);

    const state = {
      cookies: [],
      origins: [
        {
          origin: new URL(env.baseUrl).origin,
          localStorage: [
            { name: 'token', value: token },
            { name: 'refreshToken', value: refreshToken },
            { name: 'user', value: JSON.stringify(user) },
          ],
        },
      ],
    };
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, JSON.stringify(state, null, 2));
  });
}
