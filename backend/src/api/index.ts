import { Hono, type Context } from 'hono';
import { routePath } from 'hono/route';
import { configValue, readPublicConfig } from '../shared/config';
import { hashIp, randomToken } from '../shared/crypto';
import { parsePlatform } from '../shared/platform';
import type { ApiEnv } from '../shared/env';
import type { SignupMode } from '../shared/signups';
import { recordServiceError } from '../shared/serviceErrors';
import { HEARTBEAT_STALE_MS, lastBeat } from '../jobs/operatorAlerts';
import { clientIp, consumeNonce, rateLimit } from '../shared/store';
import { problemReportStatement, REPORT_MAX_BODY, REPORTS_PER_DAY, REPORTS_PER_HOUR } from './problemReports';
import { passedRobotCheck, readSignup, signupStatement, SIGNUPS_PER_DAY, SIGNUPS_PER_HOUR } from './signups';
import { CLOCK_SKEW_MS, verifyNodeRequest, verifyRelayRequest } from './nodeAuth';

type ApiApp = { Bindings: ApiEnv };
const MAX_BODY = 16 * 1024;
/** Must equal ControlCheckinProtocol.FORGET_BODY in the app. */
const FORGET_BODY = '{"forget":true}';

export const app = new Hono<ApiApp>();

app.use('*', async (c, next) => {
  await next();
  c.res.headers.set('X-Content-Type-Options', 'nosniff');
  c.res.headers.set('Referrer-Policy', 'no-referrer');
  if (!c.res.headers.has('Cache-Control')) c.res.headers.set('Cache-Control', 'no-store');
});

function err(c: Context<ApiApp>, status: 400 | 401 | 403 | 404 | 409 | 413 | 429 | 503, error: string) {
  return c.json({ error }, status);
}

async function readBody(c: Context<ApiApp>, max = MAX_BODY): Promise<string | null> {
  if (Number(c.req.header('Content-Length') ?? '0') > max) return null;
  const text = await c.req.text();
  return text.length > max ? null : text;
}

function corsPublic(c: Context<ApiApp>) {
  c.header('Access-Control-Allow-Origin', '*');
  c.header('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  c.header('Access-Control-Allow-Headers', 'Content-Type');
  c.header('Access-Control-Max-Age', '86400');
}

app.get('/v1/health', (c) =>
  c.json({
    ok: true,
    relayIngestConfigured: Boolean(c.env.RELAY_HMAC_SECRET && c.env.RELAY_HMAC_SECRET.length >= 32),
    ipSaltConfigured: Boolean(c.env.IP_HASH_SALT),
    robotCheckConfigured: Boolean(c.env.TURNSTILE_SECRET),
    version: null,
  }),
);

/** For an outside uptime monitor: 503 once the scheduled jobs (relay probe, alerts) have stopped running. */
app.get('/v1/health/jobs', async (c) => {
  const at = await lastBeat(c.env.CONTROL_DB);
  const running = at !== null && Date.now() - at < HEARTBEAT_STALE_MS;
  return c.json({ ok: running, lastRunAt: at }, running ? 200 : 503);
});

// ── Public: config for phones, the console and the website ─────────────────
app.options('/v1/public/*', (c) => {
  corsPublic(c);
  return c.body(null, 204);
});

app.get('/v1/public/config', async (c) => {
  corsPublic(c);
  c.header('Cache-Control', 'public, max-age=60');
  return c.json(await readPublicConfig(c.env.CONTROL_DB));
});

const ABUSE_CATEGORIES = new Set(['csam', 'copyright', 'malware', 'phishing', 'harassment', 'other']);

app.post('/v1/public/abuse-reports', async (c) => {
  corsPublic(c);
  const ipHash = await hashIp(clientIp(c.req.raw), c.env.IP_HASH_SALT);
  if (!(await rateLimit(c.env.CONTROL_DB, `abuse:${ipHash ?? 'unknown'}`, 5, 60 * 60 * 1000))) return err(c, 429, 'rate_limited');
  const text = await readBody(c);
  if (text === null) return err(c, 413, 'too_large');
  let body: Record<string, unknown>;
  try {
    body = JSON.parse(text);
  } catch {
    return err(c, 400, 'invalid_json');
  }
  const link = typeof body.link === 'string' ? body.link.trim() : '';
  let parsed: URL | null = null;
  try {
    parsed = new URL(link);
  } catch {
    parsed = null;
  }
  if (!parsed || !/^https?:$/.test(parsed.protocol) || link.length > 500) return err(c, 400, 'invalid_link');
  const category = typeof body.category === 'string' && ABUSE_CATEGORIES.has(body.category) ? body.category : null;
  if (!category) return err(c, 400, 'invalid_category');
  const details = typeof body.details === 'string' ? body.details.trim().slice(0, 2000) : null;
  const contact = typeof body.contact === 'string' ? body.contact.trim().slice(0, 200) : null;
  const id = randomToken(12);
  await c.env.CONTROL_DB.prepare(
    'INSERT INTO abuse_reports (id, created_at, link, category, details, contact, ip_hash) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)',
  )
    .bind(id, Date.now(), link, category, details || null, contact || null, ipHash)
    .run();
  return c.json({ ok: true, reference: id }, 201);
});

// ── Problem reports from the app ───────────────────────────────────────────
app.post('/v1/public/problem-reports', async (c) => {
  const db = c.env.CONTROL_DB;
  const ipHash = await hashIp(clientIp(c.req.raw), c.env.IP_HASH_SALT);
  if (!(await rateLimit(db, `problem:${ipHash ?? 'unknown'}`, REPORTS_PER_HOUR, 60 * 60 * 1000))) return err(c, 429, 'rate_limited');
  const text = await readBody(c, REPORT_MAX_BODY);
  if (text === null) return err(c, 413, 'too_large');
  let body: unknown;
  try {
    body = JSON.parse(text);
  } catch {
    return err(c, 400, 'invalid_json');
  }
  const insert = body && typeof body === 'object' ? problemReportStatement(db, body as Record<string, unknown>, Date.now()) : null;
  if (!insert) return err(c, 400, 'invalid_report');
  if (!(await rateLimit(db, 'problem-all', REPORTS_PER_DAY, 24 * 60 * 60 * 1000))) return err(c, 429, 'rate_limited');
  await insert.run();
  return c.json({ ok: true }, 201);
});

// ── Sign-ups from the website (/get/) ───────────────────────────────────────
app.post('/v1/public/signups', async (c) => {
  corsPublic(c);
  const db = c.env.CONTROL_DB;
  if (!c.env.TURNSTILE_SECRET) return err(c, 503, 'not_open');
  const ip = clientIp(c.req.raw);
  if (!(await rateLimit(db, `signup:${(await hashIp(ip, c.env.IP_HASH_SALT)) ?? 'unknown'}`, SIGNUPS_PER_HOUR, 60 * 60 * 1000))) return err(c, 429, 'rate_limited');
  const text = await readBody(c, 4096);
  if (text === null) return err(c, 413, 'too_large');
  let body: unknown;
  try {
    body = JSON.parse(text);
  } catch {
    return err(c, 400, 'invalid_json');
  }
  const fields = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>;
  const signup = readSignup(fields);
  if (signup === null || signup === 'invalid_contact') return err(c, 400, signup ?? 'invalid_signup');
  let person: boolean;
  try {
    person = await passedRobotCheck(c.env.TURNSTILE_SECRET, fields.check, ip);
  } catch (error) {
    await recordServiceError(db, 'api', 'POST /v1/public/signups robot check', error);
    return err(c, 503, 'try_again');
  }
  if (!person) return err(c, 403, 'robot_check');
  if (!(await rateLimit(db, 'signup-all', SIGNUPS_PER_DAY, 24 * 60 * 60 * 1000))) return err(c, 429, 'rate_limited');
  const mode = await configValue<SignupMode>(db, 'signup_mode');
  await signupStatement(db, randomToken(12), signup, mode, Date.now()).run();
  // The same answer whether or not this address was already there: nobody can find out who signed up.
  return c.json({ ok: true, mode }, 201);
});

// ── Phones and computers: signed check-in ────────────────────────────────────────────────
function str(value: unknown, max: number): string | null {
  return typeof value === 'string' && value.length > 0 ? value.slice(0, max) : null;
}
function intOrNull(value: unknown, min: number, max: number): number | null {
  return typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max ? value : null;
}

/** FCM token: stored while notifications are allowed, removed as soon as they're not. */
const FCM_TOKEN = /^[A-Za-z0-9_:.-]{20,4096}$/;
function pushTokenStatement(db: D1Database, nodeId: string, body: Record<string, unknown>, now: number): D1PreparedStatement {
  if (body.notificationsEnabled !== true) return db.prepare('DELETE FROM push_tokens WHERE node_id = ?1').bind(nodeId);
  const token = typeof body.fcmToken === 'string' && FCM_TOKEN.test(body.fcmToken) ? body.fcmToken : null;
  if (!token) return db.prepare('SELECT 1 WHERE ?1 IS NOT NULL').bind(nodeId); // no change
  return db
    .prepare('INSERT INTO push_tokens (node_id, token, updated_at) VALUES (?1, ?2, ?3) ON CONFLICT(node_id) DO UPDATE SET token = ?2, updated_at = ?3')
    .bind(nodeId, token, now);
}

const DAY_MS = 24 * 60 * 60 * 1000;
/** 5 TB, more than a device moves between two check-ins: a made-up total can't drown the real ones. */
const MOST_BETWEEN_CHECKINS = 5e12;

/**
 * Adds what moved since the last check-in to today, and keeps the new totals. Totals that went down are from a new
 * installation and count from zero. The first totals ever seen only set the starting point.
 */
function trafficStatements(db: D1Database, nodeId: string, value: unknown, now: number): D1PreparedStatement[] {
  if (!value || typeof value !== 'object') return [];
  const given = value as Record<string, unknown>;
  const totals = [given.direct, given.turn, given.relay].map((n) => intOrNull(n, 0, Number.MAX_SAFE_INTEGER));
  if (totals.some((n) => n === null)) return [];
  const since = (n: number, column: string) =>
    `MIN(${MOST_BETWEEN_CHECKINS}, CASE WHEN ?3 >= traffic_direct AND ?4 >= traffic_turn AND ?5 >= traffic_relay THEN ?${n} - ${column} ELSE ?${n} END)`;
  return [
    db
      .prepare(
        `INSERT INTO node_traffic (day, node_id, direct, turn, relay)
         SELECT ?1, node_id, ${since(3, 'traffic_direct')}, ${since(4, 'traffic_turn')}, ${since(5, 'traffic_relay')}
         FROM nodes WHERE node_id = ?2 AND traffic_direct IS NOT NULL
         ON CONFLICT(day, node_id) DO UPDATE SET direct = direct + excluded.direct, turn = turn + excluded.turn, relay = relay + excluded.relay`,
      )
      .bind(now - (now % DAY_MS), nodeId, ...totals),
    db.prepare('UPDATE nodes SET traffic_direct = ?2, traffic_turn = ?3, traffic_relay = ?4 WHERE node_id = ?1').bind(nodeId, ...totals),
  ];
}

app.post('/v1/node/checkin', async (c) => {
  const text = await readBody(c);
  if (text === null) return err(c, 413, 'too_large');
  const auth = await verifyNodeRequest(c.req.raw.headers, text);
  if (!auth.ok) return err(c, 401, auth.error);
  if (!(await rateLimit(c.env.CONTROL_DB, `checkin:${auth.nodeId}`, 30, 60 * 60 * 1000))) return err(c, 429, 'rate_limited');
  if (!(await consumeNonce(c.env.CONTROL_DB, `node:${auth.nonce}`, 2 * CLOCK_SKEW_MS))) return err(c, 401, 'replayed');

  const blocked = await c.env.CONTROL_DB.prepare("SELECT 1 AS b FROM blocklist WHERE kind = 'node' AND value = ?1 AND removed_at IS NULL")
    .bind(auth.nodeId)
    .first();

  let body: Record<string, unknown>;
  try {
    body = text ? JSON.parse(text) : {};
  } catch {
    return err(c, 400, 'invalid_json');
  }
  const platform = parsePlatform(body.platform);
  if (!platform) return err(c, 400, 'invalid_platform');
  const phone = platform === 'android';
  // A computer has no version code, whatever it says: the number is compared with Android's minimum and releases. Nor push.
  if (!phone) body = { ...body, appVersionCode: null, androidSdk: null, manufacturer: null, model: null, notificationsEnabled: false };
  const now = Date.now();
  await c.env.CONTROL_DB.batch([
    c.env.CONTROL_DB.prepare(
      `INSERT INTO nodes (node_id, public_key, first_seen_at, last_seen_at, app_version_name, app_version_code, android_sdk, manufacturer, model, notifications_enabled, platform, os_name, os_version)
       VALUES (?1, ?2, ?3, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12)
       ON CONFLICT(node_id) DO UPDATE SET last_seen_at = ?3, app_version_name = ?4, app_version_code = ?5, android_sdk = ?6,
         manufacturer = ?7, model = ?8, notifications_enabled = ?9, platform = ?10, os_name = ?11, os_version = ?12`,
    ).bind(
      auth.nodeId,
      auth.publicKey,
      now,
      str(body.appVersionName, 40),
      intOrNull(body.appVersionCode, 0, 2_000_000_000),
      intOrNull(body.androidSdk, 1, 100),
      str(body.manufacturer, 40),
      str(body.model, 60),
      body.notificationsEnabled === true ? 1 : 0,
      platform,
      phone ? null : str(body.osName, 40),
      phone ? null : str(body.osVersion, 40),
    ),
    c.env.CONTROL_DB.prepare("INSERT INTO node_events (node_id, at, type) VALUES (?1, ?2, 'checkin')").bind(auth.nodeId, now),
    pushTokenStatement(c.env.CONTROL_DB, auth.nodeId, body, now),
    ...trafficStatements(c.env.CONTROL_DB, auth.nodeId, body.traffic, now),
  ]);

  return c.json({ ok: true, blocked: Boolean(blocked), config: await readPublicConfig(c.env.CONTROL_DB), nextCheckinSeconds: 6 * 60 * 60 });
});

/**
 * A phone or computer asks to be forgotten. Signed like a check-in, over a body only this route takes, so nobody else can ask for it
 * and a check-in can't be turned into it. An active block stays: it is the operator's record, not the phone's.
 */
app.post('/v1/node/forget', async (c) => {
  const text = await readBody(c);
  if (text === null) return err(c, 413, 'too_large');
  const auth = await verifyNodeRequest(c.req.raw.headers, text);
  if (!auth.ok) return err(c, 401, auth.error);
  // Counted by address: the phone's own counters are deleted here.
  const ipHash = await hashIp(clientIp(c.req.raw), c.env.IP_HASH_SALT);
  if (!(await rateLimit(c.env.CONTROL_DB, `forget:${ipHash ?? 'unknown'}`, 10, 60 * 60 * 1000))) return err(c, 429, 'rate_limited');
  if (text !== FORGET_BODY) return err(c, 400, 'invalid_body');
  const db = c.env.CONTROL_DB;
  if (!(await consumeNonce(db, `node:${auth.nonce}`, 2 * CLOCK_SKEW_MS))) return err(c, 401, 'replayed');
  await db.batch([
    ...['push_tokens', 'node_events', 'node_traffic', 'push_log', 'notification_deliveries', 'nodes'].map((table) =>
      db.prepare(`DELETE FROM ${table} WHERE node_id = ?1`).bind(auth.nodeId),
    ),
    db.prepare("DELETE FROM rate_limits WHERE key IN ('checkin:' || ?1, 'test-push:' || ?1)").bind(auth.nodeId),
    db.prepare("DELETE FROM config WHERE key = 'operator_alert_node' AND value = json_quote(?1)").bind(auth.nodeId),
  ]);
  return c.json({ ok: true });
});

// ── Relay: online/offline events and the blocklist (HMAC) ──────────────────
app.post('/v1/relay/events', async (c) => {
  const text = await readBody(c);
  if (text === null) return err(c, 413, 'too_large');
  const auth = await verifyRelayRequest(c.env.RELAY_HMAC_SECRET, 'POST', '/v1/relay/events', c.req.raw.headers, text);
  if (!auth.ok) return err(c, auth.status, auth.error);
  if (!(await consumeNonce(c.env.CONTROL_DB, `relay:${auth.nonce}`, 2 * CLOCK_SKEW_MS))) return err(c, 401, 'replayed');
  let events: unknown;
  try {
    events = (JSON.parse(text) as { events?: unknown }).events;
  } catch {
    return err(c, 400, 'invalid_json');
  }
  if (!Array.isArray(events) || events.length > 100) return err(c, 400, 'invalid_events');
  const db = c.env.CONTROL_DB;
  const statements: D1PreparedStatement[] = [];
  const now = Date.now();
  for (const e of events as Array<Record<string, unknown>>) {
    const nodeId = typeof e.nodeId === 'string' ? e.nodeId : '';
    const type = e.type === 'online' || e.type === 'offline' ? e.type : null;
    const at = intOrNull(e.at, now - 24 * 60 * 60 * 1000, now + 60_000) ?? now;
    if (!/^[A-F0-9]{64}$/.test(nodeId) || !type) continue;
    statements.push(
      // Only for phones that check in: one that never did, or asked to be forgotten, leaves nothing here.
      db.prepare('INSERT INTO node_events (node_id, at, type) SELECT ?1, ?2, ?3 WHERE EXISTS (SELECT 1 FROM nodes WHERE node_id = ?1)').bind(nodeId, at, `relay_${type}`),
      db
        .prepare('UPDATE nodes SET relay_online = ?1, relay_state_at = ?2 WHERE node_id = ?3 AND (relay_state_at IS NULL OR relay_state_at <= ?2)')
        .bind(type === 'online' ? 1 : 0, at, nodeId),
    );
  }
  if (statements.length) await db.batch(statements);
  return c.json({ ok: true, accepted: statements.length / 2 });
});

app.get('/v1/relay/blocklist', async (c) => {
  const auth = await verifyRelayRequest(c.env.RELAY_HMAC_SECRET, 'GET', '/v1/relay/blocklist', c.req.raw.headers, '');
  if (!auth.ok) return err(c, auth.status, auth.error);
  if (!(await consumeNonce(c.env.CONTROL_DB, `relay:${auth.nonce}`, 2 * CLOCK_SKEW_MS))) return err(c, 401, 'replayed');
  const rows = await c.env.CONTROL_DB.prepare('SELECT kind, value FROM blocklist WHERE removed_at IS NULL').all<{ kind: string; value: string }>();
  const config = await readPublicConfig(c.env.CONTROL_DB);
  return c.json({
    nodes: rows.results.filter((r) => r.kind === 'node').map((r) => r.value),
    shares: rows.results.filter((r) => r.kind === 'share').map((r) => r.value),
    remoteAccessEnabled: config.remote_access_enabled,
    fetchedAt: Date.now(),
  });
});

app.notFound((c) => err(c, 404, 'not_found'));
app.onError(async (error, c) => {
  await recordServiceError(c.env.CONTROL_DB, 'api', `${c.req.method} ${routePath(c, -1)}`, error);
  return c.json({ error: 'internal_error' }, 500);
});

export default app;
