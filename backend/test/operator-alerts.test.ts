import { createScheduledController, env } from 'cloudflare:test';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import worker from '../src/admin/index';
import api from '../src/api/index';
import { beat, HEARTBEAT_STALE_MS, REPEAT_MS, runOperatorAlerts } from '../src/jobs/operatorAlerts';
import { runCampaigns } from '../src/admin/notifications';
import { runHousekeeping } from '../src/jobs/housekeeping';
import { runOfflineAlerts } from '../src/jobs/pushAlerts';
import { probeIsDue, probeRelay } from '../src/jobs/relayProbe';
import { resetFcmTokenCache } from '../src/shared/fcm';
import { recordServiceError } from '../src/shared/serviceErrors';
import type { AdminEnv } from '../src/shared/env';
import { call, seedSession } from './helpers';

const NODE = 'A'.repeat(64);
const MIN = 60_000;
const T0 = 1_800_000_000_000;
const db = env.CONTROL_DB;

let titles: string[];
let pushStatus: number;
const google = (async (input: RequestInfo | URL, init?: RequestInit) => {
  if (String(input).startsWith('https://oauth2')) return Response.json({ access_token: 't', expires_in: 3600 });
  if (pushStatus === 200) titles.push(JSON.parse(String(init?.body)).message.notification.title);
  return new Response('{}', { status: pushStatus });
}) as typeof fetch;
const run = (now: number, reachable = true) => runOperatorAlerts(db, env.FCM_SERVICE_ACCOUNT, async () => reachable, google, now);
const probe = (at: number, ok: boolean) => db.prepare("INSERT INTO relay_samples (at, ok, error, trigger) VALUES (?1, ?2, ?3, 'cron')").bind(at, ok ? 1 : 0, ok ? null : 'unreachable').run();
const choosePhone = () =>
  db.batch([
    db.prepare("INSERT INTO config (key, value, updated_at) VALUES ('operator_alert_node', ?1, 1)").bind(JSON.stringify(NODE)),
    db.prepare("INSERT INTO push_tokens (node_id, token, updated_at) VALUES (?1, 'tok', 1)").bind(NODE),
  ]);

beforeEach(() => {
  titles = [];
  pushStatus = 200;
  resetFcmTokenCache();
});

describe('alerts to the operator', () => {
  it('sends nothing until a phone is chosen', async () => {
    await probe(T0 - 5 * MIN, false);
    await probe(T0, false);
    expect(await run(T0)).toEqual({ sent: [] });
  });

  it('reports a relay outage once, after two failures in a row, and once when it is back', async () => {
    await choosePhone();
    await probe(T0, true);
    await probe(T0 + 30 * MIN, false);
    await run(T0 + 30 * MIN);
    expect(titles).toEqual([]);
    await probe(T0 + 35 * MIN, false);
    await run(T0 + 35 * MIN);
    await probe(T0 + 40 * MIN, false);
    await run(T0 + 40 * MIN);
    expect(titles).toEqual(['The relay is down']);
    await probe(T0 + 45 * MIN, true);
    await run(T0 + 45 * MIN);
    await run(T0 + 50 * MIN);
    expect(titles).toEqual(['The relay is down', 'The relay is back']);
  });

  it('tries again when the notification could not be delivered', async () => {
    await choosePhone();
    await probe(T0, false);
    await probe(T0 + 5 * MIN, false);
    pushStatus = 500;
    expect(await run(T0 + 5 * MIN)).toEqual({ sent: [] });
    pushStatus = 200;
    expect(await run(T0 + 10 * MIN)).toEqual({ sent: ['relay'] });
  });

  it('reports the control API after two missed answers', async () => {
    await choosePhone();
    await run(T0, false);
    expect(titles).toEqual([]);
    await run(T0 + 5 * MIN, false);
    await run(T0 + 10 * MIN, true);
    expect(titles).toEqual(['The control API is down', 'The control API is back']);
  });

  it('reports abuse, failed sign-ins and errors, and not again for six hours', async () => {
    await choosePhone();
    const happen = (at: number) =>
      db.batch([
        db.prepare("INSERT INTO abuse_reports (id, created_at, link, category) VALUES (?1, ?2, 'https://x.test', 'malware')").bind(`r${at}`, at),
        ...Array.from({ length: 5 }, () => db.prepare("INSERT INTO admin_audit (at, action, outcome) VALUES (?1, 'auth.login', 'failed')").bind(at)),
      ]);
    await happen(T0);
    await recordServiceError(db, 'api', 'POST /v1/x', new TypeError('boom'), T0);
    await db.prepare("INSERT INTO problem_reports (id, received_at, happened_at, kind, title, code, screen, logs) VALUES ('p', ?1, ?1, 'error', 'x', 'x', 'Files', '')").bind(T0).run();
    expect([...(await run(T0 + 1)).sent].sort()).toEqual(['abuse', 'errors', 'problems', 'signins']);
    expect(titles).toContain('People reported a problem');
    expect((await run(T0 + 5 * MIN)).sent).toEqual([]);
    await happen(T0 + REPEAT_MS);
    expect((await run(T0 + REPEAT_MS + 1)).sent).toEqual(['abuse', 'signins']);
  });
});

describe('noticing a failure quickly', () => {
  it('probes again five minutes after a failure instead of waiting for the interval', async () => {
    await probe(T0, true);
    expect((await probeIsDue(db, T0 + 5 * MIN)).due).toBe(false);
    await probe(T0 + 30 * MIN, false);
    expect((await probeIsDue(db, T0 + 35 * MIN)).due).toBe(true);
    await probe(T0 + 35 * MIN, true);
    expect((await probeIsDue(db, T0 + 40 * MIN)).due).toBe(false);
  });

  it('tells an outside monitor when the jobs have stopped', async () => {
    const ask = () => api.request('/v1/health/jobs', {}, { CONTROL_DB: db });
    expect((await ask()).status).toBe(503);
    await beat(db, Date.now());
    expect((await ask()).status).toBe(200);
    await beat(db, Date.now() - HEARTBEAT_STALE_MS - 1);
    expect((await ask()).status).toBe(503);
  });

  it('keeps running the other jobs when one fails, and notes the failure', async () => {
    // A relay address that cannot be parsed and a database without the samples table: the probe job throws.
    await db.prepare('ALTER TABLE relay_samples RENAME TO relay_samples_gone').run();
    const quiet = vi.spyOn(console, 'error').mockImplementation(() => {});
    try {
      const jobEnv = { ...env, API_BASE_URL: '', CONTROL_API: undefined, RELAY_BASE_URL: 'https://relay.invalid' } as unknown as AdminEnv;
      await worker.scheduled(createScheduledController({ scheduledTime: Date.now(), cron: '*/5 * * * *' }), jobEnv);
    } finally {
      await db.prepare('ALTER TABLE relay_samples_gone RENAME TO relay_samples').run();
      quiet.mockRestore();
    }
    const failed = await db.prepare('SELECT route FROM service_errors').all<{ route: string }>();
    expect(failed.results.map((r) => r.route)).toEqual(['relay_probe']);
    expect((await api.request('/v1/health/jobs', {}, { CONTROL_DB: db })).status).toBe(200);
  });
});

describe('requests in one scheduled run', () => {
  /** Counts what Workers Free counts: each fetch, and each database call (a batch is one). */
  function counted() {
    let n = 0;
    const statement = (s: D1PreparedStatement): D1PreparedStatement =>
      new Proxy(s, {
        get(target, key) {
          if (key === 'raw-statement') return target;
          const value = Reflect.get(target, key);
          if (typeof value !== 'function') return value;
          if (key === 'bind') return (...a: unknown[]) => statement(target.bind(...a));
          return (...a: unknown[]) => (n++, value.apply(target, a));
        },
      });
    const database = {
      prepare: (sql: string) => statement(db.prepare(sql)),
      batch: (all: D1PreparedStatement[]) => (n++, db.batch(all.map((s) => (s as unknown as Record<string, D1PreparedStatement>)['raw-statement']))),
    } as unknown as D1Database;
    return { database, fetcher: ((...a: Parameters<typeof fetch>) => (n++, google(...a))) as typeof fetch, total: () => n, down: (async () => { n++; throw new TypeError('network'); }) as unknown as typeof fetch };
  }

  it('stay under 50 with many phones offline and a large announcement, and nobody gets either twice', async () => {
    const now = Date.now();
    const ids = Array.from({ length: 40 }, (_, i) => i.toString(16).toUpperCase().padStart(64, '0'));
    await db.batch(ids.flatMap((id) => [
      db.prepare("INSERT INTO nodes (node_id, public_key, first_seen_at, last_seen_at, relay_online, relay_state_at) VALUES (?1, 'k', 1, ?2, 0, ?3)").bind(id, now, now - 20 * MIN),
      db.prepare("INSERT INTO push_tokens (node_id, token, updated_at) VALUES (?1, 'tok' || ?1, 1)").bind(id),
      db.prepare("INSERT INTO notification_deliveries (campaign_id, node_id, status) VALUES ('c', ?1, 'pending')").bind(id),
    ]));
    await db.prepare("INSERT INTO notification_campaigns (id, title, body, channel, priority, audience, status, total, created_at, created_by) VALUES ('c', 'News', 'x', 'announcements', 'normal', '{\"type\":\"all\"}', 'sending', 40, 1, 't')").run();
    for (let i = 0; i < 5; i++) {
      const c = counted();
      const at = now + i * 5 * MIN;
      await runOfflineAlerts(c.database, env.FCM_SERVICE_ACCOUNT, c.fetcher, at);
      await runCampaigns(c.database, env.FCM_SERVICE_ACCOUNT, c.fetcher, at);
      await runHousekeeping(c.database, at);
      expect(c.total()).toBeLessThanOrEqual(45);
      expect(c.total()).toBeGreaterThan(2);
    }
    expect(titles.filter((t) => t === 'Your cloud is offline')).toHaveLength(40);
    expect(titles.filter((t) => t === 'News')).toHaveLength(40);
  });

  it('stay under 50 with every alert to the operator due at once', async () => {
    await choosePhone();
    await probe(T0 - 5 * MIN, false);
    await db.batch([
      db.prepare("INSERT INTO abuse_reports (id, created_at, link, category) VALUES ('r', ?1, 'https://x.test', 'malware')").bind(T0),
      ...Array.from({ length: 5 }, () => db.prepare("INSERT INTO admin_audit (at, action, outcome) VALUES (?1, 'auth.login', 'failed')").bind(T0)),
      db.prepare("INSERT INTO problem_reports (id, received_at, happened_at, kind, title, code, screen, logs) VALUES ('p', ?1, ?1, 'error', 'x', 'x', 'Files', '')").bind(T0),
    ]);
    await recordServiceError(db, 'job', 'x', new Error('x'), T0);
    await run(T0 - 5 * MIN, false);
    titles = [];
    const c = counted();
    await beat(c.database, T0);
    if ((await probeIsDue(c.database, T0)).due) await probeRelay(c.database, 'https://relay.test', 'cron', c.down, T0);
    await runOperatorAlerts(c.database, env.FCM_SERVICE_ACCOUNT, async () => false, c.fetcher, T0);
    expect(titles).toEqual(expect.arrayContaining(['The relay is down', 'The control API is down']));
    expect(c.total()).toBeLessThanOrEqual(40);
  });
});

describe('errors inside the backend', () => {
  it('are counted per kind, without long strings that could be an ID or a key', async () => {
    await recordServiceError(db, 'api', 'POST /v1/node/checkin', new Error(`bad ${NODE}`), 1);
    await recordServiceError(db, 'api', 'POST /v1/node/checkin', new Error('again'), 2);
    const rows = await db.prepare('SELECT * FROM service_errors').all();
    expect(rows.results).toMatchObject([{ route: 'POST /v1/node/checkin', count: 2, message: 'again', first_at: 1, last_at: 2 }]);
    await recordServiceError(db, 'api', 'GET /x', new Error(`bad ${NODE}`), 3);
    expect(JSON.stringify((await db.prepare('SELECT message FROM service_errors').all()).results)).not.toContain(NODE);
  });

  it('answer without details and are noted with the route', async () => {
    const quiet = vi.spyOn(console, 'error').mockImplementation(() => {});
    await db.prepare('ALTER TABLE config RENAME TO config_gone').run();
    try {
      const res = await api.request('/v1/public/config', {}, { CONTROL_DB: db });
      expect([res.status, await res.json()]).toEqual([500, { error: 'internal_error' }]);
    } finally {
      await db.prepare('ALTER TABLE config_gone RENAME TO config').run();
      quiet.mockRestore();
    }
    expect(await db.prepare('SELECT source, route FROM service_errors').first()).toEqual({ source: 'api', route: 'GET /v1/public/config' });
    const { json } = await call('/api/overview', { session: await seedSession() });
    expect(json.attention.map((a: { title: string }) => a.title)).toContain('The backend ran into errors in the last 24 h');
  });

  it('only a node ID can be chosen for the alerts', async () => {
    const session = await seedSession();
    const put = (value: unknown) => call('/api/config/operator_alert_node', { method: 'PUT', body: { value }, session });
    expect((await put('someone')).status).toBe(400);
    expect((await put(NODE)).status).toBe(200);
    expect((await call('/api/fleet', { session })).json.alertNode).toBe(NODE);
    expect((await put('')).status).toBe(200);
  });

  it('a phone can be found by its whole node ID, or by part of it, its maker or model', async () => {
    const session = await seedSession();
    await db.prepare("INSERT INTO nodes (node_id, public_key, first_seen_at, last_seen_at, manufacturer, model) VALUES (?1, 'k', 1, 1, 'Vivo', 'I2221')").bind(NODE).run();
    const found = async (q: string) => (await call(`/api/fleet?q=${encodeURIComponent(q)}`, { session })).json?.nodes?.length;
    expect([await found(NODE), await found('aaaa'), await found('vivo'), await found('i22'), await found('%'), await found('')]).toEqual([1, 1, 1, 1, 0, 1]);
  });
});
