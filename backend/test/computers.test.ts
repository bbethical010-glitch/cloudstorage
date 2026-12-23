import { env } from 'cloudflare:test';
import { beforeEach, describe, expect, it } from 'vitest';
import app from '../src/api/index';
import { call, makeNode, seedSession, signedCheckin } from './helpers';

const db = env.CONTROL_DB;
const phoneBody = { appVersionName: '1.18', appVersionCode: 18, androidSdk: 35, notificationsEnabled: true, fcmToken: `token-${'x'.repeat(40)}` };
// The same text as in ControlPlaneTest.kt, so both sides agree on the fields.
const computerBody = JSON.parse('{"appVersionName":"1.0.0","notificationsEnabled":false,"platform":"macos","osName":"macOS","osVersion":"15.2"}');
const row = (nodeId: string) => db.prepare('SELECT * FROM nodes WHERE node_id = ?1').bind(nodeId).first<Record<string, unknown>>();

describe('computers beside phones', () => {
  let phone: Awaited<ReturnType<typeof makeNode>>, mac: typeof phone, pc: typeof phone;
  beforeEach(async () => {
    [phone, mac, pc] = await Promise.all([makeNode(), makeNode(), makeNode()]);
    for (const [node, body] of [[phone, phoneBody], [mac, computerBody], [pc, { ...computerBody, platform: 'windows', osName: 'Windows 11', osVersion: '10.0' }]] as const)
      expect((await signedCheckin(node, body)).status).toBe(200);
  });

  it('are kept as what they are, and a phone’s check-in without the field stays a phone', async () => {
    expect(await row(phone.nodeId)).toMatchObject({ platform: 'android', os_name: null, os_version: null, android_sdk: 35, app_version_code: 18 });
    expect(await row(mac.nodeId)).toMatchObject({ platform: 'macos', os_name: 'macOS', os_version: '15.2', android_sdk: null, app_version_code: null, app_version_name: '1.0.0' });
    expect(await row(pc.nodeId)).toMatchObject({ platform: 'windows', os_name: 'Windows 11' });
    // A later check-in updates it too.
    await signedCheckin(mac, { ...computerBody, osVersion: '15.3', appVersionName: '1.0.1' });
    expect(await row(mac.nodeId)).toMatchObject({ os_version: '15.3', app_version_name: '1.0.1' });
  });

  it('can’t have an Android version, a phone’s maker or push, whatever they send', async () => {
    await signedCheckin(mac, { ...phoneBody, ...computerBody, notificationsEnabled: true, manufacturer: 'x', model: 'y' });
    expect(await row(mac.nodeId)).toMatchObject({ app_version_code: null, android_sdk: null, manufacturer: null, model: null, notifications_enabled: 0 });
    expect((await db.prepare('SELECT node_id FROM push_tokens').all()).results).toEqual([{ node_id: phone.nodeId }]);
  });

  it('an unknown system is refused and leaves nothing', async () => {
    const other = await makeNode();
    for (const platform of ['linux', '', null, 7, "macos' OR 1=1"]) expect((await signedCheckin(other, { ...computerBody, platform })).status).toBe(400);
    expect(await row(other.nodeId)).toBeNull();
  });

  it('are never below the phones’ minimum version, and don’t count as phones without an update', async () => {
    const session = await seedSession();
    await call('/api/config/min_app_version_code', { method: 'PUT', body: { value: 100 }, session });
    const { json } = await call('/api/overview', { session });
    expect(json.fleet).toMatchObject({ total: 3, active24h: 3, active7d: 3, computers: 2, belowMinVersion: 1 });
    expect((await call('/api/notifications/audience', { body: { audience: { type: 'all' } }, session })).json.count).toBe(1);
    expect((await call('/api/notifications/recipients', { session })).json.phones).toHaveLength(1);
    const now = Date.now();
    await db.prepare("INSERT INTO play_releases (version_code, name, state, first_seen_at) VALUES (200, '2.0', 'live', ?1)").bind(now).run();
    expect((await call('/api/play', { session })).json.releases[0].olderPhones).toBe(1);
  });

  it('have a list of their own on the dashboard', async () => {
    const session = await seedSession();
    const phones = (await call('/api/fleet', { session })).json, computers = (await call('/api/fleet?kind=computers', { session })).json;
    expect([phones.counts, computers.counts]).toEqual([{ phones: 1, computers: 2 }, { phones: 1, computers: 2 }]);
    expect(phones.nodes.map((n: { node_id: string }) => n.node_id)).toEqual([phone.nodeId]);
    expect(phones.distributions).toMatchObject({ system: [{ label: '35', n: 1 }], manufacturer: [{ label: 'unknown', n: 1 }] });
    expect(computers.nodes.map((n: { node_id: string }) => n.node_id).sort()).toEqual([mac.nodeId, pc.nodeId].sort());
    expect(computers.distributions.system.map((s: { label: string }) => s.label).sort()).toEqual(['Windows 11', 'macOS 15.2']);
    expect([phones.dailyActive[0].n, computers.dailyActive[0].n]).toEqual([1, 2]);
    expect((await call('/api/fleet?kind=computers&q=windows', { session })).json.nodes).toHaveLength(1);
    expect((await call(`/api/fleet?q=${mac.nodeId}`, { session })).json.nodes).toHaveLength(0);
  });

  it('can be blocked and forgotten like a phone', async () => {
    await db.prepare("INSERT INTO blocklist (kind, value, reason, created_at, created_by) VALUES ('node', ?1, 'test', 1, 'me')").bind(mac.nodeId).run();
    expect(await (await signedCheckin(mac, computerBody)).json()).toMatchObject({ ok: true, blocked: true });
    expect((await signedCheckin(mac, { forget: true }, {}, undefined, '/v1/node/forget')).status).toBe(200);
    expect([await row(mac.nodeId), (await row(pc.nodeId))?.platform]).toEqual([null, 'windows']);
  });

  it('their problem reports say so, and an unknown system never loses a report', async () => {
    const session = await seedSession();
    const post = (n: number, extra: object) => app.request('/v1/public/problem-reports', { method: 'POST', body: JSON.stringify({ id: `${n}`.padStart(32, '0'), kind: 'error', title: 'T', code: 'C', logs: '', ...extra }) },
      { CONTROL_DB: db, RELAY_HMAC_SECRET: env.RELAY_HMAC_SECRET, IP_HASH_SALT: env.IP_HASH_SALT });
    for (const [n, extra] of [[1, {}], [2, { platform: 'windows' }], [3, { platform: 'plan9' }]] as const) expect((await post(n, extra)).status).toBe(201);
    expect((await db.prepare('SELECT platform FROM problem_reports ORDER BY id').all()).results).toEqual([{ platform: 'android' }, { platform: 'windows' }, { platform: null }]);
    expect((await call('/api/problems', { session })).json.problems[0].platforms.split(',').sort()).toEqual(['android', 'windows']);
  });
});
