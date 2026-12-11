import { env } from 'cloudflare:test';
import { describe, expect, it } from 'vitest';
import { sha256Hex } from '../src/shared/crypto';
import { call, enroll, SETUP_TOKEN, sessionFrom, SoftAuthenticator } from './helpers';

describe('first passkey enrollment', () => {
  it('offers setup only while no passkey exists', async () => {
    const before = await call('/api/auth/state');
    expect(before.json).toMatchObject({ enrolled: false, setupAvailable: true, session: null });

    const { session } = await enroll();
    const after = await call('/api/auth/state', { session });
    expect(after.json).toMatchObject({ enrolled: true, setupAvailable: false, setupBlockedReason: 'already_enrolled' });
    expect(after.json.session.passkeyName).toBe('Laptop');
  });

  it('refuses a wrong setup token and records the attempt', async () => {
    const res = await call('/api/auth/setup/options', { body: { setupToken: 'wrong-token-wrong-token-wrong', name: 'X' } });
    expect(res.status).toBe(403);
    const row = await env.CONTROL_DB.prepare("SELECT outcome FROM admin_audit WHERE action = 'auth.setup'").first<{ outcome: string }>();
    expect(row?.outcome).toBe('denied');
  });

  it('cannot enroll a second "first" passkey with the same token after use', async () => {
    await enroll();
    const res = await call('/api/auth/setup/options', { body: { setupToken: SETUP_TOKEN, name: 'Attacker' } });
    expect(res.status).toBe(403);
  });

  it('refuses a setup token once it was consumed, even if passkeys were wiped', async () => {
    await enroll();
    await env.CONTROL_DB.prepare('DELETE FROM admin_credentials').run();
    const state = await call('/api/auth/state');
    expect(state.json).toMatchObject({ setupAvailable: false, setupBlockedReason: 'setup_token_already_used' });
  });

  it('rejects a registration made for another origin', async () => {
    const auth = await SoftAuthenticator.create();
    const opts = await call('/api/auth/setup/options', { body: { setupToken: SETUP_TOKEN, name: 'Phish' } });
    const reg = await auth.register(opts.json.options, 'https://evil.example');
    const res = await call('/api/auth/setup/verify', { body: { challengeId: opts.json.challengeId, setupToken: SETUP_TOKEN, name: 'Phish', response: reg } });
    expect(res.status).toBe(400);
    expect((await call('/api/auth/state')).json.enrolled).toBe(false);
  });

  it('sets a hardened session cookie', async () => {
    const auth = await SoftAuthenticator.create();
    const opts = await call('/api/auth/setup/options', { body: { setupToken: SETUP_TOKEN, name: 'Laptop' } });
    const res = await call('/api/auth/setup/verify', {
      body: { challengeId: opts.json.challengeId, setupToken: SETUP_TOKEN, name: 'Laptop', response: await auth.register(opts.json.options) },
    });
    const cookie = res.res.headers.get('Set-Cookie')!;
    expect(cookie).toContain('__Host-esc_session=');
    expect(cookie).toContain('HttpOnly');
    expect(cookie).toContain('Secure');
    expect(cookie).toContain('SameSite=Strict');
    expect(cookie).toContain('Path=/');
    // Only the hash is stored.
    const token = sessionFrom(res.res)!;
    const raw = await env.CONTROL_DB.prepare('SELECT COUNT(*) AS n FROM admin_sessions WHERE token_hash = ?1').bind(token).first<{ n: number }>();
    const hashed = await env.CONTROL_DB.prepare('SELECT COUNT(*) AS n FROM admin_sessions WHERE token_hash = ?1').bind(await sha256Hex(token)).first<{ n: number }>();
    expect(raw?.n).toBe(0);
    expect(hashed?.n).toBe(1);
  });
});

describe('sign in', () => {
  it('signs in with a registered passkey', async () => {
    const { auth } = await enroll();
    const opts = await call('/api/auth/login/options', { body: {} });
    const res = await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options) } });
    expect(res.status).toBe(200);
    const session = sessionFrom(res.res);
    expect((await call('/api/overview', { session })).status).toBe(200);
  });

  it('uses each challenge once', async () => {
    const { auth } = await enroll();
    const opts = await call('/api/auth/login/options', { body: {} });
    const assertion = await auth.assert(opts.json.options);
    expect((await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: assertion } })).status).toBe(200);
    expect((await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: assertion } })).status).toBe(400);
  });

  it('rejects an unknown passkey and a wrong RP ID', async () => {
    await enroll();
    const stranger = await SoftAuthenticator.create();
    let opts = await call('/api/auth/login/options', { body: {} });
    expect((await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: await stranger.assert(opts.json.options) } })).status).toBe(401);
  });

  it('rejects an assertion signed for another site', async () => {
    const { auth } = await enroll();
    const opts = await call('/api/auth/login/options', { body: {} });
    const res = await call('/api/auth/login/verify', {
      body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options, { rpId: 'evil.example' }) },
    });
    expect(res.status).toBe(401);
  });

  it('rejects a cloned authenticator whose counter went backwards', async () => {
    const { auth } = await enroll();
    let opts = await call('/api/auth/login/options', { body: {} });
    expect((await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options, { counter: 10 }) } })).status).toBe(200);
    opts = await call('/api/auth/login/options', { body: {} });
    expect((await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options, { counter: 5 }) } })).status).toBe(401);
  });

  it('records failed sign-ins in the audit log', async () => {
    await enroll();
    const opts = await call('/api/auth/login/options', { body: {} });
    await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: { id: 'nope', response: {} } } });
    const row = await env.CONTROL_DB.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE action = 'auth.login' AND outcome = 'failed'").first<{ n: number }>();
    expect(row?.n).toBe(1);
  });

  it('rate-limits sign-in verification per client', async () => {
    await enroll();
    let last = 0;
    for (let i = 0; i < 12; i++) last = (await call('/api/auth/login/verify', { body: { challengeId: 'x', response: {} } })).status;
    expect(last).toBe(429);
  });
});

describe('sessions', () => {
  it('requires a session for data routes', async () => {
    expect((await call('/api/overview')).status).toBe(401);
    expect((await call('/api/overview', { session: 'A'.repeat(43) })).status).toBe(401);
  });

  it('expires after 30 idle minutes', async () => {
    const { session } = await enroll();
    await env.CONTROL_DB.prepare('UPDATE admin_sessions SET last_seen_at = ?1').bind(Date.now() - 31 * 60_000).run();
    expect((await call('/api/overview', { session })).status).toBe(401);
  });

  it('expires at the absolute limit even when active', async () => {
    const { session } = await enroll();
    await env.CONTROL_DB.prepare('UPDATE admin_sessions SET expires_at = ?1').bind(Date.now() - 1).run();
    expect((await call('/api/overview', { session })).status).toBe(401);
  });

  it('logs out and revokes the session server-side', async () => {
    const { session } = await enroll();
    expect((await call('/api/auth/logout', { body: {}, session })).status).toBe(200);
    expect((await call('/api/overview', { session })).status).toBe(401);
  });

  it('can revoke another session', async () => {
    const { auth, session } = await enroll();
    const opts = await call('/api/auth/login/options', { body: {} });
    const other = sessionFrom((await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options) } })).res)!;
    const list = await call('/api/auth/sessions', { session });
    const target = list.json.sessions.find((s: { current: boolean }) => !s.current);
    expect((await call(`/api/auth/sessions/${target.id}/revoke`, { body: {}, session })).status).toBe(200);
    expect((await call('/api/overview', { session: other })).status).toBe(401);
    expect((await call('/api/overview', { session })).status).toBe(200);
  });
});

describe('request checks', () => {
  it('refuses state changes without the dashboard Origin', async () => {
    const { session } = await enroll();
    expect((await call('/api/auth/logout', { body: {}, session, origin: null })).status).toBe(403);
    expect((await call('/api/auth/logout', { body: {}, session, origin: 'https://evil.example' })).status).toBe(403);
    expect((await call('/api/auth/logout', { body: {}, session, headers: { 'Sec-Fetch-Site': 'cross-site' } })).status).toBe(403);
  });

  it('refuses non-JSON bodies', async () => {
    const { session } = await enroll();
    const res = await call('/api/auth/logout', { session, method: 'POST', headers: { 'Content-Type': 'text/plain' } });
    expect(res.status).toBe(415);
  });

  it('sends security headers on API and pages', async () => {
    const api = await call('/api/auth/state');
    const page = await call('/');
    for (const res of [api.res, page.res]) {
      expect(res.headers.get('Content-Security-Policy')).toContain("frame-ancestors 'none'");
      expect(res.headers.get('X-Frame-Options')).toBe('DENY');
      expect(res.headers.get('Referrer-Policy')).toBe('no-referrer');
    }
    expect(api.res.headers.get('Cache-Control')).toBe('no-store');
  });
});

describe('step-up confirmation', () => {
  it('requires a fresh passkey confirmation for sensitive changes', async () => {
    const { auth, session } = await enroll();
    await env.CONTROL_DB.prepare('UPDATE admin_sessions SET stepup_at = ?1').bind(Date.now() - 6 * 60_000).run();
    const denied = await call('/api/config/remote_access_enabled', { method: 'PUT', body: { value: false }, session });
    expect(denied.status).toBe(403);
    expect(denied.json.error).toBe('step_up_required');

    const opts = await call('/api/auth/stepup/options', { body: {}, session });
    const ok = await call('/api/auth/stepup/verify', { body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options) }, session });
    expect(ok.status).toBe(200);
    const changed = await call('/api/config/remote_access_enabled', { method: 'PUT', body: { value: false }, session });
    expect(changed.status).toBe(200);
    const audit = await env.CONTROL_DB.prepare("SELECT detail FROM admin_audit WHERE action = 'config.update'").first<{ detail: string }>();
    expect(audit?.detail).toBe('true → false');
  });

  it('will not let a step-up challenge from one session be used by another', async () => {
    const { auth, session } = await enroll();
    const opts = await call('/api/auth/login/options', { body: {} });
    const other = sessionFrom((await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options) } })).res)!;
    const stepOpts = await call('/api/auth/stepup/options', { body: {}, session });
    const res = await call('/api/auth/stepup/verify', { body: { challengeId: stepOpts.json.challengeId, response: await auth.assert(stepOpts.json.options) }, session: other });
    expect(res.status).toBe(400);
  });
});

describe('passkey management', () => {
  it('adds a second passkey and refuses to delete the last one', async () => {
    const { session, auth } = await enroll();
    const list = await call('/api/auth/passkeys', { session });
    expect((await call(`/api/auth/passkeys/${encodeURIComponent(auth.id)}`, { method: 'DELETE', session })).status).toBe(409);
    expect(list.json.passkeys).toHaveLength(1);

    const second = await SoftAuthenticator.create();
    const opts = await call('/api/auth/passkeys/options', { body: { name: 'Phone' }, session });
    expect(opts.json.options.excludeCredentials).toHaveLength(1);
    const added = await call('/api/auth/passkeys/verify', { body: { challengeId: opts.json.challengeId, name: 'Phone', response: await second.register(opts.json.options) }, session });
    expect(added.status).toBe(200);

    // Removing a passkey also ends the sessions it opened.
    expect((await call(`/api/auth/passkeys/${encodeURIComponent(auth.id)}`, { method: 'DELETE', session })).status).toBe(200);
    expect((await call('/api/overview', { session })).status).toBe(401);
  });
});

describe('fingerprint sign-in (passkey on this computer)', () => {
  it('asks the browser for a platform passkey when "this device" is chosen', async () => {
    const opts = await call('/api/auth/setup/options', { body: { setupToken: SETUP_TOKEN, name: 'MacBook', kind: 'device' } });
    expect(opts.json.options.authenticatorSelection.authenticatorAttachment).toBe('platform');
    expect(opts.json.options.hints).toEqual(['client-device']);
    const phone = await call('/api/auth/setup/options', { body: { setupToken: SETUP_TOKEN, name: 'Pixel', kind: 'phone' } });
    expect(phone.json.options.hints).toEqual(['hybrid']);
  });

  it('offers fingerprint sign-in only for passkeys saved on a computer', async () => {
    const { auth } = await enroll('MacBook', 'platform');
    expect((await call('/api/auth/state')).json.devicePasskeys).toBe(1);
    const opts = await call('/api/auth/login/options', { body: { mode: 'device' } });
    expect(opts.status).toBe(200);
    expect(opts.json.options.hints).toEqual(['client-device']);
    expect(opts.json.options.allowCredentials).toEqual([{ id: auth.id, type: 'public-key', transports: ['internal'] }]);
    const res = await call('/api/auth/login/verify', { body: { challengeId: opts.json.challengeId, response: await auth.assert(opts.json.options) } });
    expect(res.status).toBe(200);
  });

  it('explains when only a phone passkey exists', async () => {
    await enroll('Pixel', 'cross-platform');
    expect((await call('/api/auth/state')).json.devicePasskeys).toBe(0);
    const opts = await call('/api/auth/login/options', { body: { mode: 'device' } });
    expect(opts.status).toBe(409);
    expect(opts.json.error).toBe('no_device_passkey');
    // Phone sign-in still works.
    expect((await call('/api/auth/login/options', { body: { mode: 'phone' } })).json.options.hints).toEqual(['hybrid']);
  });

  it('lets a phone-only owner add the laptop right after signing in, without a second phone prompt', async () => {
    const { auth, session } = await enroll('Pixel', 'cross-platform');
    // Sign-in counts as a fresh confirmation, so adding a passkey needs no extra QR scan.
    const loginOpts = await call('/api/auth/login/options', { body: {} });
    const fresh = sessionFrom((await call('/api/auth/login/verify', { body: { challengeId: loginOpts.json.challengeId, response: await auth.assert(loginOpts.json.options) } })).res)!;
    const laptop = await SoftAuthenticator.create();
    const opts = await call('/api/auth/passkeys/options', { body: { name: 'MacBook', kind: 'device' }, session: fresh });
    expect(opts.status).toBe(200);
    expect(opts.json.options.authenticatorSelection.authenticatorAttachment).toBe('platform');
    const added = await call('/api/auth/passkeys/verify', { body: { challengeId: opts.json.challengeId, name: 'MacBook', response: await laptop.register(opts.json.options) }, session: fresh });
    expect(added.status).toBe(200);
    const list = await call('/api/auth/passkeys', { session });
    expect(list.json.passkeys.map((p: { name: string; attachment: string }) => [p.name, p.attachment])).toEqual([
      ['Pixel', 'cross-platform'],
      ['MacBook', 'platform'],
    ]);
  });
});
