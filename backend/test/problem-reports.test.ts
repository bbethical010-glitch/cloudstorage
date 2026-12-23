import { env } from 'cloudflare:test';
import { describe, expect, it } from 'vitest';
import app from '../src/api/index';
import { REPORTS_PER_DAY, REPORTS_PER_HOUR } from '../src/api/problemReports';
import { runHousekeeping } from '../src/jobs/housekeeping';
import { call, seedSession } from './helpers';

const db = env.CONTROL_DB;
const DAY = 24 * 60 * 60_000;
const id = (n: number) => n.toString(16).padStart(32, '0');
const report = (n: number, extra: object = {}) => ({
  id: id(n), kind: 'error', title: "Couldn't move your files", code: 'FILES_MOVE NativeFileProblem', screen: 'Files', happenedAt: Date.now() - 1000,
  appVersionName: '1.18', appVersionCode: 18, androidSdk: 35, logs: '10:00:00 APP_START\n10:00:05 PROBLEM_SHOWN', ...extra,
});
const post = (body: unknown, ip = '198.51.100.9') =>
  app.request('/v1/public/problem-reports', { method: 'POST', headers: { 'Content-Type': 'application/json', 'CF-Connecting-IP': ip }, body: typeof body === 'string' ? body : JSON.stringify(body) },
    { CONTROL_DB: db, RELAY_HMAC_SECRET: env.RELAY_HMAC_SECRET, IP_HASH_SALT: env.IP_HASH_SALT });
const stored = async () => (await db.prepare('SELECT * FROM problem_reports ORDER BY id').all<Record<string, unknown>>()).results;

describe('reports from the app', () => {
  it('are stored once, however often the phone sends them', async () => {
    expect((await post(report(1, { note: 'I moved 3 photos.', device: 'vivo V2238' }))).status).toBe(201);
    expect((await post(report(1))).status).toBe(201);
    expect(await stored()).toMatchObject([{ id: id(1), kind: 'error', screen: 'Files', note: 'I moved 3 photos.', app_version_code: 18, device: 'vivo V2238', status: 'open' }]);
  });

  // The same text as in app/src/test/.../ProblemReportsTest.kt, so both sides agree on the fields.
  it('read every field the app writes', async () => {
    const body = '{"id":"0123456789abcdef0123456789abcdef","kind":"crash","title":"Enablit closed unexpectedly","code":"java.lang.IllegalStateException at com.pratham.cloudstorage.X.y","screen":"Files","happenedAt":1797000000000,"note":"a=b \\"c\\"","appVersionName":"1.18","appVersionCode":18,"androidSdk":35,"device":"vivo V2238","logs":"line 1\\nline 2"}';
    expect((await post(body)).status).toBe(201);
    const { received_at, happened_at, ...row } = (await stored())[0];
    expect(row).toEqual({
      id: '0123456789abcdef0123456789abcdef', kind: 'crash', title: 'Enablit closed unexpectedly', code: 'java.lang.IllegalStateException at com.pratham.cloudstorage.X.y',
      screen: 'Files', note: 'a=b "c"', app_version_name: '1.18', app_version_code: 18, android_sdk: 35, device: 'vivo V2238', logs: 'line 1\nline 2',
      status: 'open', resolved_at: null, resolved_by: null, platform: 'android',
    });
    expect([typeof received_at, typeof happened_at]).toEqual(['number', 'number']);
  });

  it('take a full log, and refuse what is no report', async () => {
    const line = '10:00:00 TUNNEL_STATUS Connected\n';
    expect((await post(report(2, { logs: line.repeat(1900) }))).status).toBe(201);
    expect(String((await stored())[0].logs).length).toBeGreaterThan(60_000);
    expect((await post(report(3, { logs: 'x'.repeat(100 * 1024) }))).status).toBe(413);
    for (const bad of ['{', 'null', '[]', '"x"', report(4, { id: 'short' }), report(4, { kind: 'spam' }), report(4, { title: ' ' })])
      expect((await post(bad, '198.51.100.10')).status).toBe(400);
    expect(await stored()).toHaveLength(1);
  });

  it('never keep a phone code, a token or the sender’s address, and odd values are replaced', async () => {
    const node = 'AB12'.repeat(16);
    await post(report(5, { note: `my phone ${node}`, logs: `a ${node.toLowerCase()} b\nAuthorization: Bearer abc.def \u202egnp`, happenedAt: 5, androidSdk: 'x', appVersionCode: -1 }));
    const [row] = await stored();
    const all = JSON.stringify(row).toLowerCase();
    for (const secret of [node.toLowerCase(), 'abc.def', '198.51', '\u202e']) expect(all).not.toContain(secret);
    expect(row).toMatchObject({ android_sdk: null, app_version_code: null });
    expect(row.happened_at).toBe(row.received_at);
    expect(Object.keys(row).filter((k) => /node|ip/.test(k))).toEqual([]);
  });

  it('are limited per sender and for everyone together', async () => {
    let last = 0;
    for (let i = 0; i <= REPORTS_PER_HOUR; i++) last = (await post(report(100 + i))).status;
    expect(last).toBe(429);
    expect((await post(report(200), '198.51.100.11')).status).toBe(201);
    await db.prepare("UPDATE rate_limits SET count = ?1 WHERE key = 'problem-all'").bind(REPORTS_PER_DAY).run();
    expect((await post(report(201), '198.51.100.12')).status).toBe(429);
  });

  it('go away after 90 days, and only the newest 2,000 are kept', async () => {
    const now = Date.now();
    const add = (n: number, at: number) =>
      db.prepare("INSERT INTO problem_reports (id, received_at, happened_at, kind, title, code, screen, logs) VALUES (?1, ?2, ?2, 'error', 't', 'c', 's', '')").bind(id(n), at);
    await db.batch([add(1, now - 91 * DAY), add(2, now - 89 * DAY)]);
    await runHousekeeping(db, now);
    expect((await stored()).map((r) => r.id)).toEqual([id(2)]);
    await db.batch(Array.from({ length: 2000 }, (_, i) => add(10 + i, now - i)));
    await runHousekeeping(db, now);
    const left = await stored();
    expect(left).toHaveLength(2000);
    expect(left.some((r) => r.id === id(2))).toBe(false);
  });
});

describe('problem reports on the dashboard', () => {
  it('are grouped, found by reference, marked fixed, and open again when it happens again', async () => {
    const session = await seedSession();
    await post(report(1, { id: 'aaaaaaaa'.padEnd(32, '1') }));
    await post(report(2, { note: 'again', appVersionName: '1.17', screen: 'Home' }));
    await post(report(3, { kind: 'crash', title: 'Enablit closed unexpectedly', code: 'java.lang.IllegalStateException' }));
    const list = async (status = 'open') => (await call(`/api/problems?status=${status}`, { session })).json.problems as Record<string, any>[];
    const groups = await list();
    expect(groups).toHaveLength(2);
    const moved = groups.find((g) => g.kind === 'error')!;
    expect(moved).toMatchObject({ count: 2, notes: 1 });
    expect(moved.versions.split(',').sort()).toEqual(['1.17', '1.18']);
    expect((await call('/api/overview', { session })).json.security.openProblems).toBe(2);

    const query = new URLSearchParams({ kind: 'error', title: moved.title, code: moved.code });
    const { reports } = (await call(`/api/problems/reports?${query}`, { session })).json;
    expect(reports).toHaveLength(2);
    expect(reports[0].logs).toBeUndefined();
    expect((await call('/api/problems/reports/AAAAAAAA', { session })).json.report).toMatchObject({ logs: expect.stringContaining('PROBLEM_SHOWN') });
    expect((await call('/api/problems/reports/bbbbbbbb', { session })).status).toBe(404);
    expect((await call('/api/problems/reports/a', { session })).status).toBe(400);

    const body = { kind: 'error', title: moved.title, code: moved.code, upTo: moved.last_at };
    expect((await call('/api/problems/resolve', { method: 'POST', session, body: { ...body, upTo: undefined } })).status).toBe(400);
    expect((await call('/api/problems/resolve', { method: 'POST', session, body })).json).toMatchObject({ resolved: 2 });
    expect((await call('/api/problems/resolve', { method: 'POST', session, body })).status).toBe(404);
    expect((await list()).map((g) => g.kind)).toEqual(['crash']);
    expect((await list('resolved'))[0].count).toBe(2);
    await post(report(9));
    expect(await list()).toHaveLength(2);
  });
});
