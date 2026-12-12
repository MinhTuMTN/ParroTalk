import dotenv from 'dotenv';
import path from 'path';

dotenv.config({ path: path.resolve(__dirname, '../../.env') });

function required(name: string): string {
  const v = process.env[name];
  if (!v) throw new Error(`Missing required env var: ${name} (see .env.example)`);
  return v;
}

export type Role = 'user' | 'admin';

export const env = {
  baseUrl: process.env.BASE_URL || 'https://parrotalk.fun',
  // normalised: no trailing slash
  apiUrl: (process.env.API_URL || 'https://api.parrotalk.fun/api').replace(/\/+$/, ''),
  credentials(role: Role) {
    return role === 'admin'
      ? { email: required('ADMIN_EMAIL'), password: required('ADMIN_PASSWORD') }
      : { email: required('USER_EMAIL'), password: required('USER_PASSWORD') };
  },
};

export const authFile = (role: Role) => path.resolve(__dirname, `../../.auth/${role}.json`);

export const hasCredentials = (role: Role) =>
  !!process.env[`${role.toUpperCase()}_EMAIL`] && !!process.env[`${role.toUpperCase()}_PASSWORD`];
