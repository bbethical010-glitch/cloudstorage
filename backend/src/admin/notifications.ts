import { Hono } from 'hono';
import { randomToken } from '../shared/crypto';
import { parseServiceAccount, sendPush, serviceAccountProblem, type PushMessage, type ServiceAccount } from '../shared/fcm';
import { audit, rateLimit } from '../shared/store';
import { sendToNode } from '../jobs/pushAlerts';
import { actorOf, apiError, readJson, requireSession, requireStepUp, type AdminApp } from './context';

/**
 * Notifications control room: operator-written notifications to many phones.
 *
 * A Worker invocation on the free plan can make ~50 outbound requests, so sending is batched:
 * recipients are fixed when sending starts, then each `process` call (driven by the dashboard, and
 * by the 5-minute cron if the tab is closed) sends up to BATCH_SIZE of them. Rows are claimed with a
 * timestamp so the dashboard and the cron never send the same notification twice.
 */
export const BATCH_SIZE = 20;
const CLAIM_MS = 60_000;
export const TITLE_MAX = 65;
export const BODY_MAX = 240;
const MAX_NODE_IDS = 500;

export type Channel = 'announcements' | 'cloud_status';
export type Audience =
  | { type: 'all' }
  | { type: 'filter'; minVersionCode?: number; maxVersionCode?: number; minAndroidSdk?: number; activeWithinDays?: number }
  | { type: 'nodes'; nodeIds: string[] };

export class InputError extends Error {}

function cleanText(value: unknown, max: number, field: string, multiline: boolean): string {
  if (typeof value !== 'string') throw new InputError(`${field} is required`);
  // Plain text only: drop control characters (keep newlines in the body).
  const text = value.replace(multiline ? /[\u0000-\u0009\u000b-\u001f\u007f]/g : /[\u0000-\u001f\u007f]/g, '').trim();
  if (!text) throw new InputError(`${field} is required`);
  if (text.length > max) throw new InputError(`${field} must be ${max} characters or fewer`);
  return text;
}

function optInt(value: unknown, min: number, max: number, field: string): number | undefined {
  if (value === undefined || value === null || value === '') return undefined;
  if (typeof value !== 'number' || !Number.isInteger(value) || value < min || value > max) throw new InputError(`${field} must be between ${min} and ${max}`);
  return value;
}

export function parseAudience(value: unknown): Audience {
  const v = (value ?? {}) as Record<string, unknown>;
  if (v.type === 'all') return { type: 'all' };
  if (v.type === 'filter') {
    const a: Audience = {
      type: 'filter',
      minVersionCode: optInt(v.minVersionCode, 0, 2_000_000_000, 'Minimum version'),
      maxVersionCode: optInt(v.maxVersionCode, 0, 2_000_000_000, 'Maximum version'),
      minAndroidSdk: optInt(v.minAndroidSdk, 1, 100, 'Android API level'),
      activeWithinDays: optInt(v.activeWithinDays, 1, 365, 'Active within days'),
    };
    if (a.minVersionCode !== undefined && a.maxVersionCode !== undefined && a.minVersionCode > a.maxVersionCode) {
      throw new InputError('Minimum version is above the maximum version');
    }
    return a;
  }
  if (v.type === 'nodes') {
    if (!Array.isArray(v.nodeIds) || v.nodeIds.length === 0) throw new InputError('Choose at least one phone');
    if (v.nodeIds.length > MAX_NODE_IDS) throw new InputError(`At most ${MAX_NODE_IDS} phones`);
    const ids = [...new Set(v.nodeIds.map((id) => String(id).toUpperCase()))];
    if (!ids.every((id) => /^[A-F0-9]{64}$/.test(id))) throw new InputError('Invalid phone ID');
    return { type: 'nodes', nodeIds: ids };
  }
  throw new InputError('Choose an audience');
}

export function parseChannel(value: unknown): Channel {
  return value === 'cloud_status' ? 'cloud_status' : 'announcements';
}

/** Phones with a push token that match the audience. */
function audienceQuery(a: Audience, now: number): { where: string; binds: unknown[] } {
  const conds: string[] = [];
  const binds: unknown[] = [];
  if (a.type === 'filter') {
    if (a.minVersionCode !== undefined) conds.push(`n.app_version_code >= ?${binds.push(a.minVersionCode)}`);
    if (a.maxVersionCode !== undefined) conds.push(`n.app_version_code <= ?${binds.push(a.maxVersionCode)}`);
    if (a.minAndroidSdk !== undefined) conds.push(`n.android_sdk >= ?${binds.push(a.minAndroidSdk)}`);
    if (a.activeWithinDays !== undefined) conds.push(`n.last_seen_at >= ?${binds.push(now - a.activeWithinDays * 86_400_000)}`);
  } else if (a.type === 'nodes') {
    conds.push(`n.node_id IN (SELECT value FROM json_each(?${binds.push(JSON.stringify(a.nodeIds))}))`);
  }
  return { where: conds.length ? `WHERE ${conds.join(' AND ')}` : '', binds };
}

export async function countAudience(db: D1Database, a: Audience, now = Date.now()): Promise<number> {
  const q = audienceQuery(a, now);
  const row = await db
    .prepare(`SELECT COUNT(*) AS n FROM nodes n JOIN push_tokens t ON t.node_id = n.node_id ${q.where}`)
    .bind(...q.binds)
    .first<{ n: number }>();
  return row?.n ?? 0;
}

export function describeAudience(a: Audience): string {
  if (a.type === 'all') return 'All phones with push';
  if (a.type === 'nodes') return `${a.nodeIds.length} chosen phone${a.nodeIds.length === 1 ? '' : 's'}`;
  const parts: string[] = [];
  if (a.minVersionCode !== undefined || a.maxVersionCode !== undefined) parts.push(`version ${a.minVersionCode ?? 0}–${a.maxVersionCode ?? '∞'}`);
  if (a.minAndroidSdk !== undefined) parts.push(`Android API ${a.minAndroidSdk}+`);
  if (a.activeWithinDays !== undefined) parts.push(`active in ${a.activeWithinDays} d`);
  return parts.length ? parts.join(', ') : 'All phones with push';
}

interface CampaignRow {
  id: string;
  created_at: number;
  created_by: string;
  title: string;
  body: string;
  channel: Channel;
  priority: 'normal' | 'high';
  audience: string;
  status: 'scheduled' | 'sending' | 'sent' | 'cancelled';
  scheduled_for: number | null;
  started_at: number | null;
  finished_at: number | null;
  total: number;
  sent: number;
  failed: number;
  removed: number;
  cancelled_by: string | null;
}

function present(row: CampaignRow) {
  const audience = JSON.parse(row.audience) as Audience;
  return {
    id: row.id,
    createdAt: row.created_at,
    createdBy: row.created_by,
    title: row.title,
    body: row.body,
    channel: row.channel,
    priority: row.priority,
    audience,
    audienceLabel: describeAudience(audience),
    status: row.status,
    scheduledFor: row.scheduled_for,
    startedAt: row.started_at,
    finishedAt: row.finished_at,
    total: row.total,
    sent: row.sent,
    failed: row.failed,
    removed: row.removed,
    pending: Math.max(0, row.total - row.sent - row.failed - row.removed),
    cancelledBy: row.cancelled_by,
  };
}

async function loadCampaign(db: D1Database, id: string): Promise<CampaignRow | null> {
  return db.prepare('SELECT * FROM notification_campaigns WHERE id = ?1').bind(id).first<CampaignRow>();
}

/** Fixes the recipient list and moves the campaign to "sending". */
async function startSending(db: D1Database, row: CampaignRow, now: number): Promise<void> {
  const q = audienceQuery(JSON.parse(row.audience) as Audience, now);
  const shift = (sql: string) => sql.replace(/\?(\d+)/g, (_, n) => `?${Number(n) + 1}`);
  await db.batch([
    db
      .prepare(
        `INSERT OR IGNORE INTO notification_deliveries (campaign_id, node_id, status)
         SELECT ?1, n.node_id, 'pending' FROM nodes n JOIN push_tokens t ON t.node_id = n.node_id ${shift(q.where)}`,
      )
      .bind(row.id, ...q.binds),
    db
      .prepare(
        `UPDATE notification_campaigns SET status = 'sending', started_at = ?2,
           total = (SELECT COUNT(*) FROM notification_deliveries WHERE campaign_id = ?1)
         WHERE id = ?1 AND status IN ('scheduled', 'sending')`,
      )
      .bind(row.id, now),
  ]);
}

async function refreshCounts(db: D1Database, id: string, now: number): Promise<void> {
  await db
    .prepare(
      `UPDATE notification_campaigns SET
         sent = (SELECT COUNT(*) FROM notification_deliveries WHERE campaign_id = ?1 AND status = 'sent'),
         failed = (SELECT COUNT(*) FROM notification_deliveries WHERE campaign_id = ?1 AND status IN ('failed', 'skipped')),
         removed = (SELECT COUNT(*) FROM notification_deliveries WHERE campaign_id = ?1 AND status = 'token_removed'),
         status = CASE WHEN status = 'sending' AND NOT EXISTS (
             SELECT 1 FROM notification_deliveries WHERE campaign_id = ?1 AND status = 'pending'
           ) THEN 'sent' ELSE status END,
         finished_at = CASE WHEN status = 'sending' AND NOT EXISTS (
             SELECT 1 FROM notification_deliveries WHERE campaign_id = ?1 AND status = 'pending'
           ) THEN ?2 ELSE finished_at END
       WHERE id = ?1`,
    )
    .bind(id, now)
    .run();
}

export function campaignMessage(row: Pick<CampaignRow, 'id' | 'title' | 'body' | 'channel' | 'priority'>): PushMessage {
  return {
    title: row.title,
    body: row.body,
    channelId: row.channel,
    priority: row.priority,
    data: { kind: 'announcement', campaignId: row.id, tag: `announcement-${row.id}`, channel: row.channel },
  };
}

/** Sends the next batch of one campaign. Safe to call from the dashboard and the cron at the same time. */
export async function processCampaign(
  db: D1Database,
  sa: ServiceAccount | null,
  id: string,
  fetcher: typeof fetch = fetch,
  now = Date.now(),
  batch = BATCH_SIZE,
) {
  let row = await loadCampaign(db, id);
  if (!row) return null;
  if (row.status === 'scheduled' && (row.scheduled_for ?? 0) <= now) {
    await startSending(db, row, now);
    row = (await loadCampaign(db, id))!;
  }
  if (row.status !== 'sending' || !sa) return present(row);

  const claimed = await db
    .prepare(
      `UPDATE notification_deliveries SET at = ?2
       WHERE rowid IN (
         SELECT rowid FROM notification_deliveries
         WHERE campaign_id = ?1 AND status = 'pending' AND (at IS NULL OR at < ?3)
         LIMIT ?4
       )
       RETURNING node_id`,
    )
    .bind(id, now, now - CLAIM_MS, batch)
    .all<{ node_id: string }>();

  const message = campaignMessage(row);
  for (const { node_id } of claimed.results) {
    const tokenRow = await db.prepare('SELECT token FROM push_tokens WHERE node_id = ?1').bind(node_id).first<{ token: string }>();
    if (!tokenRow) {
      await db.prepare("UPDATE notification_deliveries SET status = 'skipped', error = 'no_token', at = ?3 WHERE campaign_id = ?1 AND node_id = ?2").bind(id, node_id, now).run();
      continue;
    }
    const result = await sendPush(sa, tokenRow.token, message, fetcher, now);
    const status = result.ok ? 'sent' : result.unregistered ? 'token_removed' : 'failed';
    const statements = [
      db
        .prepare('UPDATE notification_deliveries SET status = ?3, error = ?4, at = ?5 WHERE campaign_id = ?1 AND node_id = ?2')
        .bind(id, node_id, status, result.ok ? null : result.error.slice(0, 120), now),
    ];
    if (!result.ok && result.unregistered) {
      statements.push(db.prepare('DELETE FROM push_tokens WHERE node_id = ?1 AND token = ?2').bind(node_id, tokenRow.token));
    }
    await db.batch(statements);
  }
  await refreshCounts(db, id, now);
  return present((await loadCampaign(db, id))!);
}

/** Cron: start due scheduled campaigns and keep sending ones moving (bounded per run). */
export async function runCampaigns(db: D1Database, rawServiceAccount: string | undefined, fetcher: typeof fetch = fetch, now = Date.now()) {
  const sa = parseServiceAccount(rawServiceAccount);
  if (!sa) return;
  const rows = await db
    .prepare(
      `SELECT id FROM notification_campaigns
       WHERE status = 'sending' OR (status = 'scheduled' AND scheduled_for <= ?1)
       ORDER BY created_at LIMIT 2`,
    )
    .bind(now)
    .all<{ id: string }>();
  for (const { id } of rows.results) await processCampaign(db, sa, id, fetcher, now);
}

// ── Routes ──────────────────────────────────────────────────────────────────
export const notificationRoutes = new Hono<AdminApp>();
notificationRoutes.use('/notifications/*', requireSession);
notificationRoutes.use('/notifications', requireSession);
notificationRoutes.use('/notification-templates/*', requireSession);
notificationRoutes.use('/notification-templates', requireSession);

function inputError(c: Parameters<typeof apiError>[0], error: unknown) {
  if (error instanceof InputError) return apiError(c, 400, 'invalid_input', error.message);
  throw error;
}

notificationRoutes.get('/notifications', async (c) => {
  const db = c.env.CONTROL_DB;
  const now = Date.now();
  const [rows, reachable, sent7d] = await Promise.all([
    db.prepare('SELECT * FROM notification_campaigns ORDER BY created_at DESC LIMIT 100').all<CampaignRow>(),
    countAudience(db, { type: 'all' }, now),
    db.prepare("SELECT COALESCE(SUM(sent), 0) AS n FROM notification_campaigns WHERE created_at >= ?1").bind(now - 7 * 86_400_000).first<{ n: number }>(),
  ]);
  return c.json({
    fcmConfigured: Boolean(parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT)),
    fcmProblem: serviceAccountProblem(c.env.FCM_SERVICE_ACCOUNT),
    fcmProject: parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT)?.project_id ?? null,
    reachablePhones: reachable,
    sentLast7Days: sent7d?.n ?? 0,
    limits: { title: TITLE_MAX, body: BODY_MAX, batch: BATCH_SIZE },
    campaigns: rows.results.map(present),
  });
});

notificationRoutes.post('/notifications/audience', async (c) => {
  const body = await readJson<{ audience?: unknown }>(c);
  try {
    const audience = parseAudience(body?.audience);
    return c.json({ count: await countAudience(c.env.CONTROL_DB, audience), label: describeAudience(audience) });
  } catch (e) {
    return inputError(c, e);
  }
});

notificationRoutes.get('/notifications/recipients', async (c) => {
  const rows = await c.env.CONTROL_DB.prepare(
    `SELECT n.node_id, n.app_version_name, n.android_sdk, n.manufacturer, n.model, n.last_seen_at
     FROM nodes n JOIN push_tokens t ON t.node_id = n.node_id ORDER BY n.last_seen_at DESC LIMIT 500`,
  ).all();
  return c.json({ phones: rows.results });
});

notificationRoutes.post('/notifications/test', requireStepUp, async (c) => {
  const body = await readJson<Record<string, unknown>>(c);
  const sa = parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT);
  if (!sa) return apiError(c, 409, 'fcm_not_configured', 'Set the FCM_SERVICE_ACCOUNT secret on the admin Worker first.');
  let title: string, text: string;
  try {
    title = cleanText(body?.title, TITLE_MAX, 'Title', false);
    text = cleanText(body?.body, BODY_MAX, 'Message', true);
  } catch (e) {
    return inputError(c, e);
  }
  const nodeId = String(body?.nodeId ?? '').toUpperCase();
  if (!/^[A-F0-9]{64}$/.test(nodeId)) return apiError(c, 400, 'invalid_input', 'Choose a phone for the test.');
  if (!(await rateLimit(c.env.CONTROL_DB, `test-push:${nodeId}`, 5, 10 * 60_000))) return apiError(c, 429, 'rate_limited', 'At most 5 test notifications per phone every 10 minutes.');
  const channel = parseChannel(body?.channel);
  const result = await sendToNode(c.env.CONTROL_DB, sa, nodeId, 'test', {
    title: `[Test] ${title}`.slice(0, TITLE_MAX + 7),
    body: text,
    channelId: channel,
    priority: body?.priority === 'high' ? 'high' : 'normal',
    data: { kind: 'test', tag: 'test', channel },
  });
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'notification.test', target: `${nodeId.slice(0, 12)}…`, detail: title, outcome: result.ok ? 'ok' : 'failed', ipHash: c.get('ipHash') });
  if (!result.ok && result.error === 'no_token') return apiError(c, 409, 'no_push_token', 'That phone has no push token.');
  if (!result.ok) return apiError(c, 502, 'push_failed', result.unregistered ? 'FCM says the token is no longer valid; it was removed.' : `FCM error: ${result.error}`);
  return c.json({ ok: true });
});

notificationRoutes.post('/notifications', requireStepUp, async (c) => {
  const db = c.env.CONTROL_DB;
  const body = await readJson<Record<string, unknown>>(c);
  const now = Date.now();
  let title: string, text: string, audience: Audience;
  try {
    title = cleanText(body?.title, TITLE_MAX, 'Title', false);
    text = cleanText(body?.body, BODY_MAX, 'Message', true);
    audience = parseAudience(body?.audience);
  } catch (e) {
    return inputError(c, e);
  }
  const channel = parseChannel(body?.channel);
  const priority = body?.priority === 'high' ? 'high' : 'normal';
  let scheduledFor: number | null = null;
  if (body?.scheduledFor !== undefined && body?.scheduledFor !== null) {
    const at = Number(body.scheduledFor);
    if (!Number.isFinite(at) || at < now + 60_000 || at > now + 30 * 86_400_000) {
      return apiError(c, 400, 'invalid_input', 'Schedule between 1 minute and 30 days from now.');
    }
    scheduledFor = Math.floor(at);
  }
  if (!parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT)) return apiError(c, 409, 'fcm_not_configured', 'Set the FCM_SERVICE_ACCOUNT secret on the admin Worker first.');
  const recipients = await countAudience(db, audience, now);
  if (recipients === 0) return apiError(c, 409, 'no_recipients', 'No phone with push notifications matches this audience.');
  if (!(await rateLimit(db, 'campaign-create', 2, 60_000))) return apiError(c, 429, 'rate_limited', 'Wait a minute before sending another notification.');

  const id = randomToken(9);
  const actor = actorOf(c);
  await db
    .prepare(
      `INSERT INTO notification_campaigns (id, created_at, created_by, title, body, channel, priority, audience, status, scheduled_for, total)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)`,
    )
    .bind(id, now, actor, title, text, channel, priority, JSON.stringify(audience), scheduledFor ? 'scheduled' : 'sending', scheduledFor, recipients)
    .run();
  const row = (await loadCampaign(db, id))!;
  if (!scheduledFor) await startSending(db, row, now);
  await audit(db, {
    actor,
    action: scheduledFor ? 'notification.schedule' : 'notification.send',
    target: id,
    detail: `${describeAudience(audience)} (${recipients}): ${title}`,
    outcome: 'ok',
    ipHash: c.get('ipHash'),
  });
  return c.json({ campaign: present((await loadCampaign(db, id))!) }, 201);
});

notificationRoutes.get('/notifications/:id', async (c) => {
  const row = await loadCampaign(c.env.CONTROL_DB, c.req.param('id'));
  if (!row) return apiError(c, 404, 'not_found');
  const deliveries = await c.env.CONTROL_DB.prepare(
    `SELECT d.node_id, d.status, d.error, d.at, n.app_version_name, n.manufacturer, n.model
     FROM notification_deliveries d LEFT JOIN nodes n ON n.node_id = d.node_id
     WHERE d.campaign_id = ?1 ORDER BY d.status != 'failed', d.at DESC LIMIT 500`,
  )
    .bind(row.id)
    .all();
  return c.json({ campaign: present(row), deliveries: deliveries.results });
});

notificationRoutes.post('/notifications/:id/process', async (c) => {
  const sa = parseServiceAccount(c.env.FCM_SERVICE_ACCOUNT);
  const result = await processCampaign(c.env.CONTROL_DB, sa, c.req.param('id'));
  if (!result) return apiError(c, 404, 'not_found');
  return c.json({ campaign: result });
});

notificationRoutes.post('/notifications/:id/cancel', async (c) => {
  const db = c.env.CONTROL_DB;
  const id = c.req.param('id');
  const now = Date.now();
  const res = await db
    .prepare("UPDATE notification_campaigns SET status = 'cancelled', cancelled_by = ?2, finished_at = ?3 WHERE id = ?1 AND status IN ('scheduled', 'sending')")
    .bind(id, actorOf(c), now)
    .run();
  if (!res.meta.changes) return apiError(c, 409, 'not_cancellable', 'Only scheduled or sending notifications can be cancelled.');
  await db.prepare("UPDATE notification_deliveries SET status = 'skipped', error = 'cancelled', at = ?2 WHERE campaign_id = ?1 AND status = 'pending'").bind(id, now).run();
  await refreshCounts(db, id, now);
  await audit(db, { actor: actorOf(c), action: 'notification.cancel', target: id, outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ campaign: present((await loadCampaign(db, id))!) });
});

// ── Templates ───────────────────────────────────────────────────────────────
notificationRoutes.get('/notification-templates', async (c) => {
  const rows = await c.env.CONTROL_DB.prepare('SELECT id, name, title, body, channel, updated_at FROM notification_templates ORDER BY name').all();
  return c.json({ templates: rows.results });
});

notificationRoutes.post('/notification-templates', async (c) => {
  const body = await readJson<Record<string, unknown>>(c);
  try {
    const name = cleanText(body?.name, 40, 'Template name', false);
    const title = cleanText(body?.title, TITLE_MAX, 'Title', false);
    const text = cleanText(body?.body, BODY_MAX, 'Message', true);
    const now = Date.now();
    const count = await c.env.CONTROL_DB.prepare('SELECT COUNT(*) AS n FROM notification_templates').first<{ n: number }>();
    if ((count?.n ?? 0) >= 100) return apiError(c, 409, 'too_many_templates', 'Delete a template first (100 maximum).');
    const id = randomToken(9);
    await c.env.CONTROL_DB.prepare('INSERT INTO notification_templates (id, name, title, body, channel, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?6)')
      .bind(id, name, title, text, parseChannel(body?.channel), now)
      .run();
    await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'notification.template.save', target: name, outcome: 'ok', ipHash: c.get('ipHash') });
    return c.json({ id }, 201);
  } catch (e) {
    return inputError(c, e);
  }
});

notificationRoutes.delete('/notification-templates/:id', async (c) => {
  const res = await c.env.CONTROL_DB.prepare('DELETE FROM notification_templates WHERE id = ?1').bind(c.req.param('id')).run();
  if (!res.meta.changes) return apiError(c, 404, 'not_found');
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'notification.template.delete', target: c.req.param('id'), outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true });
});
