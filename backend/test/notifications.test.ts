import { env } from 'cloudflare:test';
import { beforeEach, describe, expect, it } from 'vitest';
import { countAudience, describeAudience, InputError, parseAudience, processCampaign, runCampaigns, BATCH_SIZE } from '../src/admin/notifications';
import { parseServiceAccount, resetFcmTokenCache } from '../src/shared/fcm';
import { call, seedSession } from './helpers';

const DAY = 86_400_000;

let seq = 0;
async function seedPhones(count: number, opts: { version?: number; sdk?: number; lastSeen?: number; withToken?: boolean } = {}) {
  const ids: string[] = [];
  for (let i = 0; i < count; i++) {
    const id = (++seq).toString(16).toUpperCase().padStart(64, '0');
    ids.push(id);
    const statements = [
      env.CONTROL_DB.prepare(
        'INSERT INTO nodes (node_id, public_key, first_seen_at, last_seen_at, app_version_code, android_sdk) VALUES (?1, ?2, 1, ?3, ?4, ?5)',
      ).bind(id, 'x', opts.lastSeen ?? Date.now(), opts.version ?? 18, opts.sdk ?? 35),
    ];
    if (opts.withToken !== false) {
      statements.push(env.CONTROL_DB.prepare('INSERT INTO push_tokens (node_id, token, updated_at) VALUES (?1, ?2, 1)').bind(id, `tok-${id.slice(0, 8)}-${i}-abcdefghijklmnop`));
    }
    await env.CONTROL_DB.batch(statements);
  }
  return ids;
}

function fakeFcm(statusFor: (token: string) => number = () => 200) {
  const sent: string[] = [];
  const fetcher = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    if (url.includes('oauth2.googleapis.com')) return Response.json({ access_token: 'ya29.x', expires_in: 3600 });
    const body = JSON.parse(String(init?.body));
    sent.push(body.message.token);
    const status = statusFor(body.message.token);
    return new Response(status === 404 ? '{"error":{"details":[{"errorCode":"UNREGISTERED"}]}}' : '{}', { status });
  }) as typeof fetch;
  return { fetcher, sent };
}

const message = { title: 'New version available', body: 'Version 1.19 fixes uploads. Update from the Play Store.' };

beforeEach(() => resetFcmTokenCache());

describe('audiences', () => {
  it('validates and describes audiences', () => {
    expect(parseAudience({ type: 'all' })).toEqual({ type: 'all' });
    expect(describeAudience(parseAudience({ type: 'filter', minVersionCode: 18, activeWithinDays: 7 }))).toBe('version 18–∞, active in 7 d');
    expect(() => parseAudience({ type: 'filter', minVersionCode: 20, maxVersionCode: 10 })).toThrow(InputError);
    expect(() => parseAudience({ type: 'nodes', nodeIds: [] })).toThrow(InputError);
    expect(() => parseAudience({ type: 'nodes', nodeIds: ['nope'] })).toThrow(InputError);
    expect(() => parseAudience({})).toThrow(InputError);
  });

  it('counts only phones with a push token that match', async () => {
    const now = Date.now();
    const recent = await seedPhones(3, { version: 18, sdk: 35 });
    await seedPhones(2, { version: 19, sdk: 33, lastSeen: now - 40 * DAY });
    await seedPhones(4, { version: 19, withToken: false });
    expect(await countAudience(env.CONTROL_DB, { type: 'all' })).toBe(5);
    expect(await countAudience(env.CONTROL_DB, { type: 'filter', minVersionCode: 19 })).toBe(2);
    expect(await countAudience(env.CONTROL_DB, { type: 'filter', minAndroidSdk: 34 })).toBe(3);
    expect(await countAudience(env.CONTROL_DB, { type: 'filter', activeWithinDays: 30 })).toBe(3);
    expect(await countAudience(env.CONTROL_DB, { type: 'nodes', nodeIds: [recent[0], recent[2]] })).toBe(2);
  });
});

describe('sending a campaign', () => {
  it('requires a fresh passkey confirmation and valid content', async () => {
    await seedPhones(1);
    const session = await seedSession();
    await env.CONTROL_DB.prepare('UPDATE admin_sessions SET stepup_at = 1').run();
    const denied = await call('/api/notifications', { body: { ...message, audience: { type: 'all' } }, session });
    expect(denied.json.error).toBe('step_up_required');

    const fresh = await seedSession();
    expect((await call('/api/notifications', { body: { title: ' ', body: 'x', audience: { type: 'all' } }, session: fresh })).status).toBe(400);
    expect((await call('/api/notifications', { body: { title: 'x', body: 'y'.repeat(241), audience: { type: 'all' } }, session: fresh })).status).toBe(400);
    const none = await call('/api/notifications', { body: { ...message, audience: { type: 'filter', minVersionCode: 999 } }, session: fresh });
    expect(none.json.error).toBe('no_recipients');
    const tooSoon = await call('/api/notifications', { body: { ...message, audience: { type: 'all' }, scheduledFor: Date.now() + 1000 }, session: fresh });
    expect(tooSoon.status).toBe(400);
  });

  it('fixes recipients, sends in claimed batches without duplicates, and finishes', async () => {
    const ids = await seedPhones(BATCH_SIZE + 5);
    const session = await seedSession();
    const created = await call('/api/notifications', { body: { ...message, audience: { type: 'all' }, channel: 'announcements' }, session });
    expect(created.status).toBe(201);
    const id = created.json.campaign.id;
    expect(created.json.campaign).toMatchObject({ status: 'sending', total: ids.length, pending: ids.length });
    const audit = await env.CONTROL_DB.prepare("SELECT detail FROM admin_audit WHERE action = 'notification.send'").first<{ detail: string }>();
    expect(audit?.detail).toContain('New version available');

    // A phone registered after sending started is not added to this campaign.
    await seedPhones(1, { version: 30 });

    const sa = parseServiceAccount(env.FCM_SERVICE_ACCOUNT as string)!;
    const deadToken = `tok-${ids[3].slice(0, 8)}-3-abcdefghijklmnop`;
    const fcm = fakeFcm((token) => (token === deadToken ? 404 : 200));
    const now = Date.now();
    // Dashboard and cron at the same moment: the second call finds the batch already claimed.
    const [a, b] = await Promise.all([processCampaign(env.CONTROL_DB, sa, id, fcm.fetcher, now), processCampaign(env.CONTROL_DB, sa, id, fcm.fetcher, now)]);
    expect(a).not.toBeNull();
    expect(b).not.toBeNull();
    const done = await processCampaign(env.CONTROL_DB, sa, id, fcm.fetcher, now + 1000);
    expect(done).toMatchObject({ status: 'sent', total: ids.length, sent: ids.length - 1, removed: 1, failed: 0, pending: 0 });
    // Every phone got exactly one notification, even with two senders racing.
    expect(fcm.sent).toHaveLength(ids.length);
    expect(new Set(fcm.sent).size).toBe(ids.length);
    // The dead token was deleted.
    expect((await env.CONTROL_DB.prepare('SELECT COUNT(*) AS n FROM push_tokens').first<{ n: number }>())?.n).toBe(ids.length - 1 + 1);

    const detail = await call(`/api/notifications/${id}`, { session });
    expect(detail.json.deliveries).toHaveLength(ids.length);
  });

  it('schedules for later, starts from the cron when due, and can be cancelled', async () => {
    await seedPhones(2);
    const session = await seedSession();
    const at = Date.now() + 10 * 60_000;
    const scheduled = await call('/api/notifications', { body: { ...message, audience: { type: 'all' }, scheduledFor: at }, session });
    expect(scheduled.json.campaign).toMatchObject({ status: 'scheduled', scheduledFor: at });
    const id = scheduled.json.campaign.id;
    const fcm = fakeFcm();

    await runCampaigns(env.CONTROL_DB, env.FCM_SERVICE_ACCOUNT as string, fcm.fetcher, Date.now());
    expect(fcm.sent).toHaveLength(0);
    await runCampaigns(env.CONTROL_DB, env.FCM_SERVICE_ACCOUNT as string, fcm.fetcher, at + 1);
    expect(fcm.sent).toHaveLength(2);

    await new Promise((r) => setTimeout(r, 0));
    const second = await call('/api/notifications', { body: { ...message, title: 'Maintenance', audience: { type: 'all' }, scheduledFor: at }, session });
    const cancelled = await call(`/api/notifications/${second.json.campaign.id}/cancel`, { body: {}, session });
    expect(cancelled.json.campaign.status).toBe('cancelled');
    await runCampaigns(env.CONTROL_DB, env.FCM_SERVICE_ACCOUNT as string, fcm.fetcher, at + 2);
    expect(fcm.sent).toHaveLength(2);
    expect((await call(`/api/notifications/${second.json.campaign.id}/cancel`, { body: {}, session })).status).toBe(409);
  });

  it('previews the audience size and lists recipients', async () => {
    await seedPhones(3);
    const session = await seedSession();
    const preview = await call('/api/notifications/audience', { body: { audience: { type: 'all' } }, session });
    expect(preview.json).toMatchObject({ count: 3, label: 'All phones with push' });
    expect((await call('/api/notifications/recipients', { session })).json.phones).toHaveLength(3);
    const list = await call('/api/notifications', { session });
    expect(list.json).toMatchObject({ fcmConfigured: true, reachablePhones: 3 });
  });
});

describe('templates', () => {
  it('saves, lists and deletes templates', async () => {
    const session = await seedSession();
    const saved = await call('/api/notification-templates', { body: { name: 'Update reminder', ...message, channel: 'announcements' }, session });
    expect(saved.status).toBe(201);
    const list = await call('/api/notification-templates', { session });
    expect(list.json.templates).toHaveLength(1);
    expect((await call(`/api/notification-templates/${saved.json.id}`, { method: 'DELETE', session })).status).toBe(200);
    expect((await call('/api/notification-templates', { session })).json.templates).toHaveLength(0);
  });
});
