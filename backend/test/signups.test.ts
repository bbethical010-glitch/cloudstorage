import { env } from 'cloudflare:test';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import app from '../src/api/index';
import { SIGNUPS_PER_DAY, SIGNUPS_PER_HOUR } from '../src/api/signups';
import { runHousekeeping } from '../src/jobs/housekeeping';
import { MAIL_BATCH, sendSignupMail } from '../src/jobs/signupMail';
import { cleanEmail, cleanPhone, emailFor, MOST_SENDS, whatsappFor, type SignupLinks } from '../src/shared/signups';
import { call, seedSession } from './helpers';

const db = env.CONTROL_DB;
const MINUTE = 60_000;
const DAY = 24 * 60 * MINUTE;
const GROUP = 'https://groups.google.com/g/enablit-first';
const TEST = 'https://play.google.com/apps/testing/com.pratham.cloudstorage';
const EARLY: SignupLinks = { mode: 'early', groupLink: GROUP, testLink: TEST };

let person: boolean | 'down' = true;
beforeEach(() => {
  person = true;
  vi.stubGlobal('fetch', async (input: RequestInfo | URL) => {
    if (String(input) !== 'https://challenges.cloudflare.com/turnstile/v0/siteverify') throw new Error('unexpected request');
    return person === 'down' ? new Response('', { status: 500 }) : Response.json({ success: person });
  });
});
afterEach(() => vi.unstubAllGlobals());

const ask = (body: unknown, ip = '198.51.100.20', secret: string | undefined = 'turnstile') =>
  app.request('/v1/public/signups', { method: 'POST', headers: { 'Content-Type': 'application/json', 'CF-Connecting-IP': ip }, body: typeof body === 'string' ? body : JSON.stringify(body) },
    { CONTROL_DB: db, IP_HASH_SALT: env.IP_HASH_SALT, TURNSTILE_SECRET: secret });
const signup = (contact = 'asha@example.com', extra: object = {}) => ({ device: 'android', channel: 'email', contact, check: 'token', ...extra });
const rows = async () => (await db.prepare('SELECT * FROM signups ORDER BY created_at, contact').all<Record<string, any>>()).results;
const set = (key: string, value: unknown) => db.prepare('INSERT INTO config (key, value, updated_at) VALUES (?1, ?2, 1) ON CONFLICT(key) DO UPDATE SET value = ?2').bind(key, JSON.stringify(value)).run();
const mode = async (m: string) => { await set('signup_group_link', GROUP); await set('signup_test_link', TEST); await set('signup_mode', m); };

/** Stands in for the Google script; remembers keys like the real one. */
function mailer(answer: (m: { key: string; to: string }) => string = () => 'sent') {
  const inbox: { key: string; to: string; text: string }[] = [];
  const known = new Set<string>();
  const fetcher = (async (_url: string, init: RequestInit) => {
    const body = JSON.parse(String(init.body)) as { secret: string; messages: { key: string; to: string; text: string }[] };
    expect(body.secret).toBe('m'.repeat(40));
    const results: Record<string, string> = {};
    for (const m of body.messages) {
      results[m.key] = known.has(m.key) ? 'sent' : answer(m);
      if (results[m.key] === 'sent' && !known.has(m.key)) { known.add(m.key); inbox.push(m); }
    }
    return Response.json({ ok: true, results });
  }) as unknown as typeof fetch;
  return { inbox, fetcher };
}
const mailEnv = { CONTROL_DB: db, SIGNUP_MAILER_URL: 'https://script.google.com/macros/s/x/exec', SIGNUP_MAILER_SECRET: 'm'.repeat(40) };

describe('addresses and numbers', () => {
  it('are one address or one number, in one form', () => {
    expect(cleanEmail('  Asha.K+x@Example.co.in ')).toBe('asha.k+x@example.co.in');
    for (const bad of ['', 'asha', 'a@b', 'a@example.com,b@example.com', 'a@example.com\nBcc: b@example.com', 'a b@example.com', '<a@example.com>', `${'a'.repeat(250)}@example.com`, 5, null]) expect(cleanEmail(bad)).toBeNull();
    for (const good of ['+91 98765 43210', '+91-98765-43210', '0091 9876543210', '+91 098765 43210']) expect(cleanPhone(good)).toBe('+919876543210');
    expect(cleanPhone('+44 7700 900123')).toBe('+447700900123');
    for (const bad of ['9876543210', '+91 12345 67890', '+91 98765', '+91', '+1', 'call me', '+919876543210,+919876543211', null]) expect(cleanPhone(bad)).toBeNull();
  });
});

describe('signing up on the website', () => {
  it('stores what was asked for, once, and answers the same way to everybody', async () => {
    const first = await ask(signup());
    expect([first.status, first.headers.get('Access-Control-Allow-Origin'), await first.json()]).toEqual([201, '*', { ok: true, mode: 'collecting' }]);
    const again = await ask(signup('ASHA@example.com', { device: 'macos' }));
    expect([again.status, await again.json()]).toEqual([201, { ok: true, mode: 'collecting' }]);
    await ask(signup('+91 98765 43210', { channel: 'whatsapp' }));
    expect(await rows()).toMatchObject([{ contact: 'asha@example.com', device: 'macos', status: 'waiting' }, { contact: '+919876543210', channel: 'whatsapp', status: 'waiting' }]);
  });

  it('refuses what is no sign-up, and says when only the address is wrong', async () => {
    for (const bad of ['{', 'null', '[]', signup('a@example.com', { device: 'iphone' }), signup('a@example.com', { channel: 'instagram' })]) expect((await ask(bad)).status).toBe(400);
    const wrong = await ask(signup('a@example'));
    expect([wrong.status, await wrong.json()]).toEqual([400, { error: 'invalid_contact' }]);
    expect((await ask(signup('a@example.com', { note: 'x'.repeat(5000) }))).status).toBe(413);
    expect(await rows()).toEqual([]);
  });

  it('refuses robots, and is closed without the robot check', async () => {
    person = false;
    expect((await ask(signup())).status).toBe(403);
    expect((await ask(signup('a@example.com', { check: undefined }))).status).toBe(403);
    const quiet = vi.spyOn(console, 'error').mockImplementation(() => {});
    person = 'down';
    const down = await ask(signup());
    expect([down.status, down.headers.get('Access-Control-Allow-Origin')]).toEqual([503, '*']);
    quiet.mockRestore();
    person = true;
    expect((await ask(signup(), '198.51.100.20', '')).status).toBe(503);
    expect(await rows()).toEqual([]);
  });

  it('stops a flood from one connection and in all', async () => {
    for (let i = 0; i < SIGNUPS_PER_HOUR; i++) expect((await ask(signup(`p${i}@example.com`))).status).toBe(201);
    expect((await ask(signup('last@example.com'))).status).toBe(429);
    await db.prepare("UPDATE rate_limits SET count = ?1 WHERE key = 'signup-all'").bind(SIGNUPS_PER_DAY).run();
    expect((await ask(signup('last@example.com'), '198.51.100.99')).status).toBe(429);
    expect(await rows()).toHaveLength(SIGNUPS_PER_HOUR);
  });
});

describe('sending the link', () => {
  it('sends nothing while only collecting, then everybody who waited gets one email', async () => {
    const box = mailer();
    await ask(signup('a@example.com'));
    await ask(signup('b@example.com', { device: 'windows' }));
    await ask(signup('+919876543210', { channel: 'whatsapp' }));
    await sendSignupMail(mailEnv, box.fetcher);
    expect(box.inbox).toEqual([]);
    await mode('early');
    expect(await sendSignupMail(mailEnv, box.fetcher)).toEqual({ sent: 2, failed: 0, waiting: 0 });
    await sendSignupMail(mailEnv, box.fetcher);
    expect(box.inbox.map((m) => m.to).sort()).toEqual(['a@example.com', 'b@example.com']);
    expect(box.inbox.find((m) => m.to.startsWith('a'))!.text).toContain(TEST);
    expect(box.inbox.find((m) => m.to.startsWith('b'))!.text).toContain('/download/');
    expect((await rows()).map((r) => [r.contact, r.status, r.sent_mode])).toEqual(expect.arrayContaining([['a@example.com', 'sent', 'early'], ['+919876543210', 'waiting', null]]));
  });

  it('asking again sends nothing new, except for another device or a new kind of link, and never without end', async () => {
    const box = mailer();
    await mode('early');
    const round = async (extra: object = {}) => { await ask(signup('a@example.com', extra)); await sendSignupMail(mailEnv, box.fetcher); return box.inbox.length; };
    expect([await round(), await round(), await round({ device: 'macos' })]).toEqual([1, 1, 2]);
    await mode('launched');
    expect([await round({ device: 'macos' }), await round({ device: 'android' }), await round({ device: 'windows' })]).toEqual([MOST_SENDS, MOST_SENDS, MOST_SENDS]);
  });

  it('a lost answer or a broken script loses nobody and mails nobody twice', async () => {
    const box = mailer();
    await mode('early');
    await ask(signup('a@example.com'));
    const now = Date.now() + 1000;
    const lost = (async (...args: Parameters<typeof fetch>) => { await box.fetcher(...args); throw new Error('timeout for a@example.com'); }) as typeof fetch;
    await expect(sendSignupMail(mailEnv, lost, now)).rejects.toThrow('The mailer could not be reached');
    expect(await rows()).toMatchObject([{ status: 'waiting', attempts: 0 }]);
    // A Google script that breaks answers 200 with a page.
    await expect(sendSignupMail(mailEnv, (async () => new Response('<html>Error</html>')) as unknown as typeof fetch, now + 11 * MINUTE)).rejects.toThrow('without a result');
    await sendSignupMail(mailEnv, box.fetcher, now + 22 * MINUTE);
    expect([box.inbox.length, (await rows())[0].status]).toEqual([1, 'sent']);
  });

  it('takes up a run that was cut off', async () => {
    const box = mailer();
    await mode('early');
    await ask(signup('a@example.com'));
    const now = Date.now() + 1000;
    await db.prepare("UPDATE signups SET status = 'sending', last_attempt_at = ?1").bind(now).run();
    await sendSignupMail(mailEnv, box.fetcher, now + 5 * MINUTE);
    expect(box.inbox).toHaveLength(0);
    await sendSignupMail(mailEnv, box.fetcher, now + 11 * MINUTE);
    expect(box.inbox).toHaveLength(1);
  });

  it('waits when Gmail’s limit is reached, and shows what can’t be delivered', async () => {
    await mode('early');
    await ask(signup('full@example.com'));
    await ask(signup('bad@example.com'));
    await ask(signup('odd@example.com'));
    const box = mailer((m) => (m.to.startsWith('full') ? 'quota' : m.to.startsWith('bad') ? 'refused' : 'error'));
    let now = Date.now() + 1000;
    for (let i = 0; i < 12; i++, now += 120 * MINUTE) await sendSignupMail(mailEnv, box.fetcher, now);
    expect(Object.fromEntries((await rows()).map((r) => [r.contact, r.status]))).toEqual({ 'full@example.com': 'waiting', 'bad@example.com': 'failed', 'odd@example.com': 'failed' });
    await sendSignupMail(mailEnv, mailer().fetcher, now);
    expect((await rows()).find((r) => r.contact === 'full@example.com')!.status).toBe('sent');
  });

  it('goes in small groups, and complains when the mailer is missing', async () => {
    const box = mailer();
    await mode('early');
    for (let i = 0; i <= MAIL_BATCH; i++) await ask(signup(`p${i}@example.com`));
    await sendSignupMail(mailEnv, box.fetcher);
    expect(box.inbox).toHaveLength(MAIL_BATCH);
    await expect(sendSignupMail({ CONTROL_DB: db }, box.fetcher)).rejects.toThrow('not set up');
  });
});

describe('the words people get', () => {
  it('hold the right links, and nothing private', () => {
    const android = emailFor('android', EARLY);
    for (const part of [GROUP, TEST, '14 days', 'early version', 'reply “delete”']) expect(android.text).toContain(part);
    expect(android.html).toContain(`href="${GROUP}"`);
    expect(emailFor('macos', EARLY).text).not.toContain(TEST);
    const later = emailFor('android', { ...EARLY, mode: 'launched' }).text;
    expect(later).toContain('store/apps/details?id=com.pratham.cloudstorage');
    expect(later).not.toMatch(/tester|early version|14 days/);
    expect(whatsappFor('android', EARLY)).toContain(TEST);
  });
});

describe('the dashboard', () => {
  it('opens WhatsApp with the message, marks it as sent, sends again and deletes, without writing who it was into the log', async () => {
    const session = await seedSession();
    await ask(signup('+919876543210', { channel: 'whatsapp' }));
    const id = (await rows())[0].id as string;
    expect((await call('/api/signups', { session })).json).toMatchObject({ mode: 'collecting', mailerReady: false, counts: { total: 1, sent: 0 }, signups: [{ whatsapp: null }] });
    expect((await call(`/api/signups/${id}/sent`, { session, body: {} })).status).toBe(409);
    await mode('early');
    const { json } = await call('/api/signups?status=waiting', { session });
    const url = new URL(json.signups[0].whatsapp);
    expect([url.origin + url.pathname, url.searchParams.get('text')]).toEqual(['https://wa.me/919876543210', whatsappFor('android', EARLY)]);
    expect((await call('/api/overview', { session })).json.security.openSignups).toBe(1);
    expect((await call(`/api/signups/${id}/sent`, { session, body: {} })).status).toBe(200);
    expect((await call(`/api/signups/${id}/sent`, { session, body: {} })).status).toBe(404);
    expect((await call('/api/signups?status=waiting', { session })).json.signups).toEqual([]);
    expect((await call(`/api/signups/${id}/again`, { session, body: {} })).status).toBe(200);
    expect((await call(`/api/signups/${id}`, { session, method: 'DELETE' })).status).toBe(200);
    expect(await rows()).toEqual([]);
    const log = JSON.stringify((await db.prepare('SELECT * FROM admin_audit').all()).results);
    expect(log).toContain('signup.delete');
    expect(log).not.toContain('9876543210');
  });

  it('lets links go out only when everything they need is there', async () => {
    const session = await seedSession();
    const put = async (key: string, value: unknown) => (await call(`/api/config/${key}`, { session, method: 'PUT', body: { value } })).status;
    expect(await put('signup_mode', 'early')).toBe(400);
    expect([await put('signup_group_link', 'https://evil.example/g'), await put('signup_group_link', 'http://groups.google.com/g/x')]).toEqual([400, 400]);
    expect([await put('signup_group_link', GROUP), await put('signup_test_link', TEST)]).toEqual([200, 200]);
    // The test environment has no mailer.
    expect([await put('signup_mode', 'early'), await put('signup_mode', 'launched'), await put('signup_mode', 'nonsense')]).toEqual([409, 409, 400]);
    await set('signup_mode', 'early');
    expect(await put('signup_test_link', '')).toBe(400);
    const open = JSON.stringify(await (await app.request('/v1/public/config', {}, { CONTROL_DB: db })).json());
    expect(open).toContain('"signup_mode":"early"');
    expect(open).not.toMatch(/groups\.google|apps\/testing/);
  });

  it('forgets people 90 days after their link, or a year after asking', async () => {
    await mode('early');
    for (const who of ['old', 'new', 'never']) await ask(signup(`${who}@example.com`));
    const now = Date.now();
    await db.batch([
      db.prepare("UPDATE signups SET status = 'sent', sent_at = ?1 WHERE contact LIKE 'old%'").bind(now - 91 * DAY),
      db.prepare("UPDATE signups SET status = 'sent', sent_at = ?1 WHERE contact LIKE 'new%'").bind(now - 89 * DAY),
      db.prepare("UPDATE signups SET created_at = ?1 WHERE contact LIKE 'never%'").bind(now - 366 * DAY),
    ]);
    await runHousekeeping(db, now);
    expect((await rows()).map((r) => r.contact)).toEqual(['new@example.com']);
  });
});
