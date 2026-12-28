import { env } from 'cloudflare:test';
import { describe, expect, it } from 'vitest';
import { app as admin } from '../src/admin/index';
import { app as api } from '../src/api/index';
import { sha256Hex } from '../src/shared/crypto';
import { call, seedSession } from './helpers';

/** Every route that is registered, so a new one without a guard fails here. Anything open to all must be listed below. */
const endpoints = (app: { routes: { method: string; path: string }[] }) =>
  [...new Set(app.routes.filter((r) => r.method !== 'ALL' && !r.path.endsWith('*')).map((r) => `${r.method} ${r.path}`))].sort();
const concrete = (path: string) => path.replace(/:[A-Za-z]+/g, 'x1');

const OPEN_ADMIN = ['GET /api/auth/state', 'POST /api/auth/login/options', 'POST /api/auth/login/verify', 'POST /api/auth/setup/options', 'POST /api/auth/setup/verify'];
const OPEN_API = ['GET /v1/health', 'GET /v1/health/jobs', 'GET /v1/public/config', 'POST /v1/public/abuse-reports', 'POST /v1/public/problem-reports', 'POST /v1/public/signups'];
/** Changes a signed-in operator may make without a fresh passkey confirmation. */
const NO_CONFIRMATION = [
  'POST /api/abuse/:id/resolve', 'POST /api/auth/logout', 'POST /api/auth/sessions/:id/revoke', 'POST /api/auth/stepup/options', 'POST /api/auth/stepup/verify',
  'POST /api/credentials/:name/rotated', 'POST /api/notification-templates', 'POST /api/notifications/:id/cancel', 'POST /api/notifications/:id/process',
  'POST /api/notifications/audience', 'POST /api/problems/resolve', 'POST /api/play/check', 'POST /api/relay/probe', 'DELETE /api/notification-templates/:id',
  'POST /api/signups/:id/sent', 'POST /api/signups/:id/again', 'DELETE /api/signups/:id',
];

describe('every endpoint has a guard', () => {
  it('dashboard: nothing without a session, except signing in', async () => {
    const all = endpoints(admin);
    expect(all.length).toBeGreaterThan(35);
    expect(OPEN_ADMIN.filter((r) => !all.includes(r))).toEqual([]);
    for (const route of all.filter((r) => !OPEN_ADMIN.includes(r))) {
      const [method, path] = route.split(' ');
      const { status, json } = await call(concrete(path), { method, body: method === 'GET' ? undefined : {} });
      expect([route, status, json?.error]).toEqual([route, 401, 'not_signed_in']);
    }
  });

  it('dashboard: sensitive changes need a fresh passkey confirmation', async () => {
    const session = await seedSession();
    await env.CONTROL_DB.prepare('UPDATE admin_sessions SET stepup_at = NULL WHERE token_hash = ?1').bind(await sha256Hex(session)).run();
    const changes = endpoints(admin).filter((r) => !r.startsWith('GET ') && !OPEN_ADMIN.includes(r));
    expect(NO_CONFIRMATION.filter((r) => !changes.includes(r))).toEqual([]);
    for (const route of changes.filter((r) => !NO_CONFIRMATION.includes(r))) {
      const [method, path] = route.split(' ');
      const { status } = await call(concrete(path), { method, body: {}, session });
      expect([route, status]).toEqual([route, 403]);
    }
  });

  it('control API: phones and the relay must sign', async () => {
    const all = endpoints(api).filter((r) => !r.startsWith('OPTIONS '));
    expect(OPEN_API.filter((r) => !all.includes(r))).toEqual([]);
    const signed = all.filter((r) => !OPEN_API.includes(r));
    expect(signed).toEqual(['GET /v1/relay/blocklist', 'POST /v1/node/checkin', 'POST /v1/node/forget', 'POST /v1/relay/events']);
    for (const route of signed) {
      const [method, path] = route.split(' ');
      const res = await api.request(path, { method, body: method === 'POST' ? '{}' : undefined }, { CONTROL_DB: env.CONTROL_DB, RELAY_HMAC_SECRET: env.RELAY_HMAC_SECRET, IP_HASH_SALT: 'x' });
      expect([route, res.status]).toEqual([route, 401]);
    }
  });
});
