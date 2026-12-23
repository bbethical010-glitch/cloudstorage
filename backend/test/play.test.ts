import { createExecutionContext, createScheduledController, env, waitOnExecutionContext } from 'cloudflare:test';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import worker from '../src/admin/index';
import { runCampaigns } from '../src/admin/notifications';
import { PLAY_CRON, readMeta, readReleases, RECHECK_MS, REQUIRE_AFTER_MS, runPlaySync, ANNOUNCE_AFTER_MS } from '../src/jobs/playSync';
import { configValue, readPublicConfig } from '../src/shared/config';
import { resetFcmTokenCache } from '../src/shared/fcm';
import wranglerConfig from '../wrangler.admin.jsonc?raw';
import { call, seedSession } from './helpers';

const db = env.CONTROL_DB;
const START = 1_800_000_000_000;
const MIN = 60_000;
const HOUR = 60 * MIN;
const PACKAGE = 'com.example.app';

type Listed = { code: number | number[]; state: string };
type Tracked = { code: number; status: string; userFraction?: number };

/** Google, as the sync sees it. */
class FakeGoogle {
  listed: Listed[] = [];
  track: Tracked[] = [];
  calls: string[] = [];
  pushes: string[] = [];
  tokensUsed: Record<string, string> = {};
  failOn: { match: string; status: number; message?: string } | null = null;

  fetcher = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    const method = init?.method ?? 'GET';
    if (url.includes('oauth2.googleapis.com')) {
      const claims = JSON.parse(atob(new URLSearchParams(String(init?.body)).get('assertion')!.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
      return Response.json({ access_token: `token for ${claims.scope}`, expires_in: 3600 });
    }
    const auth = new Headers(init?.headers).get('authorization') ?? '';
    if (url.startsWith('https://fcm.googleapis.com/')) {
      this.tokensUsed.fcm = auth;
      this.pushes.push(JSON.parse(String(init?.body)).message.token);
      return Response.json({});
    }
    this.tokensUsed.play = auth;
    const path = url.replace(`https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE}`, '');
    this.calls.push(`${method} ${path}`);
    if (this.failOn && `${method} ${path}`.includes(this.failOn.match)) return Response.json({ error: { message: this.failOn.message ?? 'no' } }, { status: this.failOn.status });
    if (path === '/tracks/production/releases')
      return Response.json({
        releases: this.listed.map((r) => ({
          releaseName: `Release ${r.code}`,
          releaseLifecycleState: `RELEASE_LIFECYCLE_STATE_${r.state}`,
          activeArtifacts: [r.code].flat().map((versionCode) => ({ versionCode })),
        })),
      });
    if (method === 'POST' && path === '/edits') return Response.json({ id: 'edit-1' });
    if (method === 'GET' && path === '/edits/edit-1/tracks/production')
      // Google sends these version codes as text.
      return Response.json({ track: 'production', releases: this.track.map((t) => ({ versionCodes: [String(t.code)], status: t.status, userFraction: t.userFraction })) });
    if (method === 'DELETE' && path === '/edits/edit-1') return new Response(null, { status: 204 });
    return new Response('unexpected', { status: 404 });
  }) as typeof fetch;

  everyone(...codes: number[]) {
    this.listed = codes.map((code) => ({ code, state: 'PUBLISHED' }));
    this.track = codes.map((code) => ({ code, status: 'completed' }));
  }
}

let google: FakeGoogle;
let seq = 0;

async function phone(version: number) {
  const id = (++seq).toString(16).toUpperCase().padStart(64, 'A');
  await db.batch([
    db.prepare('INSERT INTO nodes (node_id, public_key, first_seen_at, last_seen_at, app_version_code, android_sdk) VALUES (?1, ?2, 1, ?3, ?4, 35)').bind(id, 'x', Date.now(), version),
    db.prepare('INSERT INTO push_tokens (node_id, token, updated_at) VALUES (?1, ?2, 1)').bind(id, `phone-on-${version}-${seq}`),
  ]);
}

const playEnv = (over: Record<string, unknown> = {}) => ({ ...env, PLAY_SERVICE_ACCOUNT: env.FCM_SERVICE_ACCOUNT, PLAY_PACKAGE_NAME: PACKAGE, ...over }) as never;
const sync = (now: number, over = {}) => runPlaySync(playEnv(over), google.fetcher, now);
const campaigns = async () => (await db.prepare('SELECT * FROM notification_campaigns').all<Record<string, unknown>>()).results;
const release = async (code: number) => (await readReleases(db)).find((r) => r.version_code === code);
const minimum = () => configValue<number>(db, 'min_app_version_code');
const require = (code: number, at = START) => db.prepare('UPDATE play_releases SET required_requested_at = ?2 WHERE version_code = ?1').bind(code, at).run();

/** Version 20 was out before the sync began. */
async function begun() {
  google.everyone(20);
  await sync(START - 60 * MIN);
}

beforeEach(async () => {
  // Tests in one file share the database.
  const tables = ['play_releases', 'notification_campaigns', 'notification_deliveries', 'config', 'admin_meta', 'admin_audit', 'admin_sessions', 'nodes', 'push_tokens', 'relay_samples', 'rate_limits'];
  await db.batch(tables.map((t) => db.prepare(`DELETE FROM ${t}`)));
  resetFcmTokenCache();
  google = new FakeGoogle();
});
afterEach(() => {
  // Whatever a test did, nothing may ever be submitted to Google Play.
  expect(google.calls.filter((c) => c.includes('commit') || c.startsWith('PUT') || c.startsWith('PATCH'))).toEqual([]);
  vi.unstubAllGlobals();
});

describe('reading Google Play', () => {
  it('does nothing without the key', async () => {
    expect(await sync(START, { PLAY_SERVICE_ACCOUNT: undefined })).toEqual({ status: 'off' });
    expect(google.calls).toEqual([]);
    expect((await readMeta(db)).checkedAt).toBeNull();
  });

  it('tells a partial, halted, waiting and full rollout apart', async () => {
    const cases: [Listed[], Tracked[], string, number | null][] = [
      [[{ code: 21, state: 'NOT_SENT_FOR_REVIEW' }], [], 'not_sent', null],
      [[{ code: 21, state: 'IN_REVIEW' }], [{ code: 21, status: 'completed' }], 'in_review', null],
      [[{ code: 21, state: 'APPROVED_NOT_PUBLISHED' }], [], 'approved', null],
      [[{ code: 21, state: 'NOT_APPROVED' }], [], 'rejected', null],
      [[{ code: 21, state: 'PUBLISHED' }], [{ code: 21, status: 'inProgress', userFraction: 0.1 }], 'rolling_out', 0.1],
      [[{ code: 21, state: 'PUBLISHED' }], [{ code: 21, status: 'halted', userFraction: 0.1 }], 'halted', 0.1],
      // Going from 50% to everyone, but that change itself still waits for review.
      [[{ code: 21, state: 'PUBLISHED' }, { code: 21, state: 'IN_REVIEW' }], [{ code: 21, status: 'completed' }], 'rolling_out', null],
      [[{ code: 21, state: 'PUBLISHED' }], [], 'published', null],
      [[{ code: 21, state: 'PUBLISHED' }], [{ code: 21, status: 'completed' }], 'live', null],
    ];
    await begun();
    let at = START;
    for (const [listed, track, state, rollout] of cases) {
      google.listed = [{ code: 20, state: 'PUBLISHED' }, ...listed];
      google.track = [{ code: 20, status: 'completed' }, ...track];
      expect((await sync((at += 15 * MIN))).status).toBe('ok');
      expect(await release(21)).toMatchObject({ state, rollout });
      expect(await campaigns()).toEqual([]);
    }
  });

  it('opens an edit only when it needs the rollout, and always closes it', async () => {
    await begun();
    expect(google.calls).toEqual(['GET /tracks/production/releases', 'POST /edits', 'GET /edits/edit-1/tracks/production', 'DELETE /edits/edit-1']);
    google.calls = [];
    await sync(START - 45 * MIN);
    expect(google.calls).toEqual(['GET /tracks/production/releases']);
    google.calls = [];
    await sync(START - 60 * MIN + RECHECK_MS);
    expect(google.calls).toContain('POST /edits');
    google.calls = [];
    google.everyone(20, 21);
    google.failOn = { match: 'GET /edits', status: 500 };
    expect((await sync(START + RECHECK_MS)).status).toBe('failed');
    expect(google.calls.at(-1)).toBe('DELETE /edits/edit-1');
  });

  it('keeps what it knew when Google refuses, fails or answers with nothing', async () => {
    await begun();
    for (const status of [403, 404, 500]) {
      google.failOn = { match: 'releases', status, message: 'The caller does not have permission' };
      const result = await sync(START);
      expect(result).toMatchObject({ status: 'failed' });
      expect((await readMeta(db)).error).toContain(`${status} while listing releases`);
      expect((await release(20))?.state).toBe('live');
    }
    google.failOn = null;
    google.listed = [];
    expect((await sync(START + MIN)).status).toBe('ok');
    expect((await release(20))?.state).toBe('live');
    expect((await readMeta(db)).error).toBeNull();
    expect(await sync(START, { PLAY_SERVICE_ACCOUNT: '{"type":"authorized_user"}' })).toMatchObject({ status: 'failed' });
  });

  it('calls fetch the way Workers allow', async () => {
    const callers: unknown[] = [];
    const strict = function (this: unknown, input: RequestInfo | URL, init?: RequestInit) {
      callers.push(this);
      return google.fetcher(input, init);
    } as typeof fetch;
    google.everyone(20);
    expect((await runPlaySync(playEnv(), strict, START)).status).toBe('ok');
    expect(callers.length).toBeGreaterThan(3);
    expect(callers.every((c) => c === undefined)).toBe(true);
  });

  it('an empty first answer is not the starting point', async () => {
    await sync(START);
    expect((await readMeta(db)).begun).toBe(false);
    google.everyone(20);
    await sync(START + MIN);
    expect((await release(20))?.announcement).toBe('baseline');
  });
});

describe('announcing a version', () => {
  it('stays quiet about the version that was out before', async () => {
    await phone(18);
    await begun();
    for (let i = 0; i < 4; i++) await sync(START + i * RECHECK_MS);
    expect(await campaigns()).toEqual([]);
  });

  it('tells only phones on older versions, once, after everyone has had it for a while', async () => {
    await begun();
    for (const v of [18, 20, 21, 22]) await phone(v);
    google.listed = [{ code: 20, state: 'PUBLISHED' }, { code: 21, state: 'PUBLISHED' }];
    google.track = [{ code: 20, status: 'completed' }, { code: 21, status: 'inProgress', userFraction: 0.5 }];
    await sync(START);
    google.everyone(21);
    await sync(START + 15 * MIN);
    await sync(START + 3 * HOUR);
    expect(await campaigns()).toEqual([]);

    const at = START + 15 * MIN + ANNOUNCE_AFTER_MS;
    // The cron and "Check now" at the same moment.
    const results = await Promise.all([sync(at), sync(at)]);
    expect(results.filter((r) => r.status === 'ok' && r.announced === 21)).toHaveLength(1);
    await sync(at + 15 * MIN);
    await sync(at + 2 * RECHECK_MS);
    expect(await campaigns()).toMatchObject([{ id: 'play-21', title: 'A new version of Enablit is ready', status: 'scheduled', channel: 'announcements' }]);

    await runCampaigns(db, env.FCM_SERVICE_ACCOUNT as string, google.fetcher, at + MIN);
    expect(google.pushes.map((t) => t.split('-')[2]).sort()).toEqual(['18', '20']);
    expect(google.tokensUsed).toEqual({
      play: 'Bearer token for https://www.googleapis.com/auth/androidpublisher',
      fcm: 'Bearer token for https://www.googleapis.com/auth/firebase.messaging',
    });
    await runCampaigns(db, env.FCM_SERVICE_ACCOUNT as string, google.fetcher, at + 6 * MIN);
    expect(google.pushes).toHaveLength(2);
    expect((await release(20))?.state).toBe('replaced');
  });

  it('starts the wait over when a rollout is halted in between', async () => {
    await begun();
    google.everyone(21);
    await sync(START);
    google.track = [{ code: 21, status: 'halted' }];
    await sync(START + 3 * HOUR);
    expect((await release(21))?.state).toBe('halted');
    google.everyone(21);
    await sync(START + 4 * HOUR);
    await sync(START + 6 * HOUR);
    expect(await campaigns()).toEqual([]);
    await sync(START + 7 * HOUR);
    expect(await campaigns()).toHaveLength(1);
  });

  it.each([
    ['off', async () => void (await db.prepare("INSERT INTO config (key, value, updated_at) VALUES ('play_announcements_enabled', 'false', 1)").run()), {}],
    ['no_push', async () => undefined, { FCM_SERVICE_ACCOUNT: undefined }],
  ])('never sends old news later (%s)', async (reason, setUp, over) => {
    await begun();
    await setUp();
    google.everyone(21);
    await sync(START, over);
    await sync(START + 3 * HOUR, over);
    expect((await release(21))?.announcement).toBe(reason);
    await db.prepare('DELETE FROM config').run();
    await sync(START + RECHECK_MS * 2);
    expect(await campaigns()).toEqual([]);
  });

  it('leaves a release with several version codes to the owner', async () => {
    await begun();
    google.listed = [{ code: [121, 21], state: 'PUBLISHED' }];
    google.track = [{ code: 121, status: 'completed' }];
    await sync(START);
    await sync(START + 30 * HOUR);
    expect(await release(121)).toMatchObject({ state: 'live', several_versions: 1, announcement: null });
    expect(await campaigns()).toEqual([]);
  });
});

describe('requiring a version', () => {
  it('raises the minimum a day after everyone can get it, and says so beforehand', async () => {
    await begun();
    google.listed = [{ code: 20, state: 'PUBLISHED' }, { code: 21, state: 'PUBLISHED' }];
    google.track = [{ code: 20, status: 'completed' }, { code: 21, status: 'inProgress', userFraction: 0.9 }];
    await sync(START);
    await require(21);
    await sync(START + 48 * HOUR);
    expect(await minimum()).toBe(0);
    google.everyone(21);
    const full = START + 49 * HOUR;
    await sync(full);
    expect(await sync(full + 3 * HOUR)).toEqual({ status: 'ok', required: null, announced: 21 });
    expect((await campaigns())[0]).toMatchObject({ title: 'Time to update Enablit', body: expect.stringContaining('soon need') });
    await sync(full + 23 * HOUR);
    expect(await minimum()).toBe(0);
    expect(await sync(full + REQUIRE_AFTER_MS)).toEqual({ status: 'ok', required: 21, announced: null });
    expect(await minimum()).toBe(21);
    expect((await readPublicConfig(db)).min_app_version_code).toBe(21);
    const log = await db.prepare("SELECT actor, detail FROM admin_audit WHERE action = 'play.require'").all();
    expect(log.results).toEqual([{ actor: 'Google Play sync', detail: 'Minimum version 0 → 21' }]);
  });

  it('checks the rollout once more before locking anyone out', async () => {
    await begun();
    google.everyone(21);
    await sync(START);
    await require(21);
    await sync(START + 23 * HOUR);
    google.track = [{ code: 21, status: 'halted' }];
    await sync(START + 24 * HOUR);
    expect(await minimum()).toBe(0);
  });

  it('does not raise it again after the owner lowers it, and never lowers it', async () => {
    await begun();
    google.everyone(21);
    await sync(START);
    await require(21);
    await sync(START + 24 * HOUR);
    expect(await minimum()).toBe(21);
    await db.prepare("UPDATE config SET value = '0' WHERE key = 'min_app_version_code'").run();
    await sync(START + 25 * HOUR);
    await sync(START + 31 * HOUR);
    expect(await minimum()).toBe(0);

    await db.prepare("UPDATE config SET value = '30' WHERE key = 'min_app_version_code'").run();
    google.everyone(22);
    await sync(START + 40 * HOUR);
    await require(22);
    expect(await sync(START + 64 * HOUR)).toMatchObject({ required: 22 });
    expect(await minimum()).toBe(30);
  });

  it('is asked for in the dashboard with a passkey, and can be taken back until it starts', async () => {
    await begun();
    google.listed = [{ code: 20, state: 'PUBLISHED' }, { code: 21, state: 'IN_REVIEW' }];
    await sync(START);
    await phone(18);
    const session = await seedSession();
    const put = (code: number | string, required: unknown, s = session) => call(`/api/play/releases/${code}/required`, { method: 'PUT', body: { required }, session: s });

    expect((await call('/api/play')).status).toBe(401);
    expect((await put(99, true)).status).toBe(404);
    expect((await put(21, 'yes')).status).toBe(400);
    expect((await put(21, true)).status).toBe(200);
    const shown = await call('/api/play', { session });
    expect(shown.json).toMatchObject({ everyoneVersion: 20, minVersion: 0, releases: [{ versionCode: 21, state: 'in_review', olderPhones: 1, requiredAt: null }, { versionCode: 20, state: 'live' }] });
    expect(shown.json.releases[0].requireRequestedAt).not.toBeNull();
    expect((await put(21, false)).status).toBe(200);
    google.everyone(21);
    await sync(START + 1 * HOUR);
    await sync(START + 25 * HOUR);
    expect(await minimum()).toBe(0);

    await put(21, true);
    await sync(START + 26 * HOUR);
    expect(await minimum()).toBe(21);
    expect((await put(21, false)).json.error).toBe('already_required');
    const actions = (await db.prepare("SELECT action FROM admin_audit WHERE action LIKE 'play.%' ORDER BY id").all<{ action: string }>()).results.map((r) => r.action);
    expect(actions).toEqual(['play.require_requested', 'play.require_cancelled', 'play.announce', 'play.require_requested', 'play.require']);

    await db.prepare('UPDATE admin_sessions SET stepup_at = 1').run();
    expect((await put(20, true)).json.error).toBe('step_up_required');
  });

  it('warns when phones are locked out with nothing to update to', async () => {
    const session = await seedSession();
    const warned = async () => (await call('/api/overview', { session })).json.attention.some((a: { title: string }) => a.title.startsWith('Phones are asked for a version'));
    await begun();
    await db.prepare("INSERT INTO config (key, value, updated_at) VALUES ('min_app_version_code', '21', 1)").run();
    expect(await warned()).toBe(true);
    google.everyone(21);
    await sync(START);
    expect(await warned()).toBe(false);
    google.track = [{ code: 21, status: 'halted' }];
    await sync(START + RECHECK_MS);
    expect(await warned()).toBe(true);
  });
});

describe('the schedule', () => {
  const run = async (cron: string) => {
    const ctx = createExecutionContext();
    await worker.scheduled(createScheduledController({ cron, scheduledTime: START }), playEnv(), ctx);
    await waitOnExecutionContext(ctx);
  };

  it('is the one in wrangler.admin.jsonc', () => {
    expect(wranglerConfig).toContain(`"${PLAY_CRON}"`);
  });

  it('keeps Google Play apart from the relay probe and alerts', async () => {
    const urls: string[] = [];
    vi.stubGlobal('fetch', async (input: RequestInfo | URL, init?: RequestInit) => {
      urls.push(String(input instanceof Request ? input.url : input));
      return urls.at(-1)!.includes('googleapis') ? google.fetcher(input, init) : new Response('{}');
    });
    google.failOn = { match: 'releases', status: 500 };
    await run(PLAY_CRON);
    expect(urls.length).toBeGreaterThan(0);
    expect(urls.every((u) => u.includes('googleapis.com'))).toBe(true);
    urls.length = 0;
    await run('*/5 * * * *');
    expect(urls.some((u) => u.includes('androidpublisher'))).toBe(false);
    expect(urls.length).toBeGreaterThan(0);
  });
});
