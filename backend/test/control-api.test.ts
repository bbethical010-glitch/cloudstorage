import { env } from 'cloudflare:test';
import { describe, expect, it } from 'vitest';
import app from '../src/api/index';
import { nodeCanonical, relayCanonical } from '../src/api/nodeAuth';
import { bytesToBase64Url, derToRawEcdsa, hmacSha256Hex, randomToken, sha256Hex } from '../src/shared/crypto';
import { rawToDer } from './helpers';

const apiEnv = () => ({ CONTROL_DB: env.CONTROL_DB, RELAY_HMAC_SECRET: env.RELAY_HMAC_SECRET, IP_HASH_SALT: env.IP_HASH_SALT });

async function makeNode() {
  const keys = (await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify'])) as CryptoKeyPair;
  const spki = new Uint8Array((await crypto.subtle.exportKey('spki', keys.publicKey)) as ArrayBuffer);
  const nodeId = (await sha256Hex(spki)).toUpperCase();
  return { keys, publicKey: bytesToBase64Url(spki), nodeId };
}

/** Mirrors what the Android app will do with its Keystore key (SHA256withECDSA → DER). */
async function signedCheckin(node: Awaited<ReturnType<typeof makeNode>>, body: object, overrides: Partial<Record<string, string>> = {}, signedBody?: string, path = '/v1/node/checkin') {
  const text = JSON.stringify(body);
  const timestamp = overrides.timestamp ?? String(Date.now());
  const nonce = overrides.nonce ?? randomToken(16);
  const canonical = nodeCanonical(overrides.nodeId ?? node.nodeId, timestamp, nonce, await sha256Hex(signedBody ?? text));
  const raw = new Uint8Array(await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, node.keys.privateKey, new TextEncoder().encode(canonical)));
  return app.request(
    path,
    {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Node-Id': overrides.nodeId ?? node.nodeId,
        'X-Node-Public-Key': overrides.publicKey ?? node.publicKey,
        'X-Node-Timestamp': timestamp,
        'X-Node-Nonce': nonce,
        'X-Node-Signature': bytesToBase64Url(rawToDer(raw)),
      },
      body: text,
    },
    apiEnv(),
  );
}

const checkinBody = { appVersionName: '1.4.0', appVersionCode: 140, androidSdk: 35, manufacturer: 'OnePlus', model: 'CPH2661', notificationsEnabled: true };

describe('signed phone check-in', () => {
  it('registers a phone whose key matches its node ID', async () => {
    const node = await makeNode();
    const res = await signedCheckin(node, checkinBody);
    expect(res.status).toBe(200);
    const json = (await res.json()) as { ok: boolean; blocked: boolean; config: Record<string, unknown> };
    expect(json).toMatchObject({ ok: true, blocked: false });
    expect(json.config.remote_access_enabled).toBe(true);
    const row = await env.CONTROL_DB.prepare('SELECT * FROM nodes WHERE node_id = ?1').bind(node.nodeId).first<Record<string, unknown>>();
    expect(row).toMatchObject({ app_version_code: 140, android_sdk: 35, manufacturer: 'OnePlus', notifications_enabled: 1 });
  });

  it('refuses a replayed nonce', async () => {
    const node = await makeNode();
    const nonce = randomToken(16);
    expect((await signedCheckin(node, checkinBody, { nonce })).status).toBe(200);
    const replay = await signedCheckin(node, checkinBody, { nonce });
    expect(replay.status).toBe(401);
    expect(((await replay.json()) as { error: string }).error).toBe('replayed');
  });

  it('refuses a key that does not hash to the claimed node ID', async () => {
    const node = await makeNode();
    const other = await makeNode();
    const res = await signedCheckin(node, checkinBody, { nodeId: other.nodeId });
    expect(((await res.json()) as { error: string }).error).toBe('key_mismatch');
  });

  it('refuses old timestamps and tampered bodies', async () => {
    const node = await makeNode();
    const stale = await signedCheckin(node, checkinBody, { timestamp: String(Date.now() - 10 * 60_000) });
    expect(((await stale.json()) as { error: string }).error).toBe('stale_request');
    const tampered = await signedCheckin(node, { ...checkinBody, appVersionCode: 999 }, {}, JSON.stringify(checkinBody));
    expect(((await tampered.json()) as { error: string }).error).toBe('bad_signature');
  });

  it('tells a blocked phone it is blocked', async () => {
    const node = await makeNode();
    await env.CONTROL_DB.prepare("INSERT INTO blocklist (kind, value, reason, created_at, created_by) VALUES ('node', ?1, 'test', 1, 'test')").bind(node.nodeId).run();
    const json = (await (await signedCheckin(node, checkinBody)).json()) as { blocked: boolean };
    expect(json.blocked).toBe(true);
  });
});

describe('a phone that asks to be forgotten', () => {
  const forget = (node: Awaited<ReturnType<typeof makeNode>>, body: object = { forget: true }) => signedCheckin(node, body, {}, undefined, '/v1/node/forget');
  const rows = async (table: string, nodeId: string) =>
    (await env.CONTROL_DB.prepare(`SELECT COUNT(*) AS n FROM ${table} WHERE node_id = ?1`).bind(nodeId).first<{ n: number }>())!.n;

  it('leaves nothing behind, and no other phone is touched', async () => {
    const [node, other] = [await makeNode(), await makeNode()];
    for (const n of [node, other]) {
      expect((await signedCheckin(n, { ...checkinBody, notificationsEnabled: true, fcmToken: `token-${'x'.repeat(40)}` })).status).toBe(200);
      await env.CONTROL_DB.batch([
        env.CONTROL_DB.prepare("INSERT INTO push_log (node_id, kind, at, status) VALUES (?1, 'offline', 1, 'sent')").bind(n.nodeId),
        env.CONTROL_DB.prepare("INSERT INTO notification_deliveries (campaign_id, node_id, status) VALUES ('c', ?1, 'sent')").bind(n.nodeId),
      ]);
    }
    // Every table that names a phone must be covered here, so a new one can't be left out by accident.
    const all = await env.CONTROL_DB.prepare("SELECT m.name FROM sqlite_master m JOIN pragma_table_info(m.name) c ON c.name = 'node_id' WHERE m.type = 'table' ORDER BY m.name").all<{ name: string }>();
    const tables = all.results.map((r) => r.name);
    expect(tables).toEqual(['node_events', 'nodes', 'notification_deliveries', 'push_log', 'push_tokens']);
    for (const t of tables) expect(await rows(t, node.nodeId), t).toBe(1);

    await env.CONTROL_DB.prepare("INSERT INTO config (key, value, updated_at) VALUES ('operator_alert_node', ?1, 1)").bind(JSON.stringify(node.nodeId)).run();
    expect((await forget(node)).status).toBe(200);
    expect(await env.CONTROL_DB.prepare("SELECT 1 FROM config WHERE key = 'operator_alert_node'").first()).toBeNull();
    for (const t of tables) {
      expect(await rows(t, node.nodeId), t).toBe(0);
      expect(await rows(t, other.nodeId), t).toBe(1);
    }
    const traces = await env.CONTROL_DB.prepare("SELECT COUNT(*) AS n FROM rate_limits WHERE instr(key, ?1)").bind(node.nodeId).first<{ n: number }>();
    expect(traces?.n).toBe(0);

    // The relay still sees the phone come and go; that must not start a new record.
    await relayCall('POST', '/v1/relay/events', JSON.stringify({ events: [{ nodeId: node.nodeId, type: 'offline', at: Date.now() }] }));
    expect(await rows('node_events', node.nodeId)).toBe(0);
  });

  it('needs the phone\'s own signature and the exact request', async () => {
    const node = await makeNode();
    await signedCheckin(node, checkinBody);
    expect((await app.request('/v1/node/forget', { method: 'POST', body: '{"forget":true}' }, apiEnv())).status).toBe(401);
    expect((await forget(node, checkinBody)).status).toBe(400);
    expect(await rows('nodes', node.nodeId)).toBe(1);
  });
});

async function relayCall(method: 'GET' | 'POST', path: string, body: string, secret = env.RELAY_HMAC_SECRET, timestamp = String(Date.now())) {
  const nonce = randomToken(16);
  const signature = await hmacSha256Hex(secret, relayCanonical(method, path, timestamp, nonce, body));
  return app.request(
    path,
    {
      method,
      headers: { 'Content-Type': 'application/json', 'X-Relay-Timestamp': timestamp, 'X-Relay-Nonce': nonce, 'X-Relay-Signature': signature },
      body: method === 'POST' ? body : undefined,
    },
    apiEnv(),
  );
}

describe('relay ingest', () => {
  it('records online/offline events signed with the shared secret', async () => {
    const node = await makeNode();
    await signedCheckin(node, checkinBody);
    const at = Date.now();
    const res = await relayCall('POST', '/v1/relay/events', JSON.stringify({ events: [{ nodeId: node.nodeId, type: 'online', at }] }));
    expect(res.status).toBe(200);
    const row = await env.CONTROL_DB.prepare('SELECT relay_online FROM nodes WHERE node_id = ?1').bind(node.nodeId).first<{ relay_online: number }>();
    expect(row?.relay_online).toBe(1);
  });

  it('refuses a wrong secret or stale signature', async () => {
    expect((await relayCall('POST', '/v1/relay/events', '{"events":[]}', 'wrong-secret-wrong-secret-wrong-secret')).status).toBe(401);
    expect((await relayCall('POST', '/v1/relay/events', '{"events":[]}', env.RELAY_HMAC_SECRET, String(Date.now() - 600_000))).status).toBe(401);
  });

  it('refuses everything when the secret is not configured', async () => {
    const res = await app.request('/v1/relay/blocklist', {}, { CONTROL_DB: env.CONTROL_DB });
    expect(res.status).toBe(503);
  });

  it('serves the active blocklist and kill switch', async () => {
    await env.CONTROL_DB.batch([
      env.CONTROL_DB.prepare("INSERT INTO blocklist (kind, value, reason, created_at, created_by) VALUES ('share', 'abcdef123', 'test', 1, 't')"),
      env.CONTROL_DB.prepare("INSERT INTO blocklist (kind, value, reason, created_at, created_by, removed_at) VALUES ('share', 'oldone123', 'test', 1, 't', 2)"),
    ]);
    const json = (await (await relayCall('GET', '/v1/relay/blocklist', '')).json()) as { shares: string[]; remoteAccessEnabled: boolean };
    expect(json.shares).toEqual(['abcdef123']);
    expect(json.remoteAccessEnabled).toBe(true);
  });
});

describe('public endpoints', () => {
  it('serves only public config keys', async () => {
    const json = (await (await app.request('/v1/public/config', {}, apiEnv())).json()) as Record<string, unknown>;
    expect(Object.keys(json).sort()).toEqual(['maintenance_banner', 'min_app_version_code', 'remote_access_enabled']);
  });

  it('accepts a valid abuse report and rate-limits floods', async () => {
    const post = (body: object) =>
      app.request('/v1/public/abuse-reports', { method: 'POST', headers: { 'Content-Type': 'application/json', 'CF-Connecting-IP': '198.51.100.9' }, body: JSON.stringify(body) }, apiEnv());
    expect((await post({ link: 'javascript:alert(1)', category: 'malware' })).status).toBe(400);
    expect((await post({ link: 'https://relay.example/s/abc', category: 'nope' })).status).toBe(400);
    const ok = await post({ link: 'https://relay.example/s/abc', category: 'malware', details: 'bad file' });
    expect(ok.status).toBe(201);
    const stored = await env.CONTROL_DB.prepare('SELECT ip_hash FROM abuse_reports').first<{ ip_hash: string }>();
    expect(stored?.ip_hash).not.toContain('198.51');
    let last = 0;
    for (let i = 0; i < 5; i++) last = (await post({ link: 'https://relay.example/s/abc', category: 'malware' })).status;
    expect(last).toBe(429);
  });
});

describe('DER signature conversion', () => {
  it('round-trips signatures with high bits and leading zeros', () => {
    for (const first of [0x00, 0x01, 0x7f, 0x80, 0xff]) {
      const raw = new Uint8Array(64).map((_, i) => (i * 37 + 11) & 0xff);
      raw[0] = first;
      raw[1] = first === 0 ? 0 : raw[1];
      raw[32] = first ^ 0x80;
      expect(Array.from(derToRawEcdsa(rawToDer(raw)))).toEqual(Array.from(raw));
    }
  });

  it('rejects malformed DER', () => {
    expect(() => derToRawEcdsa(new Uint8Array([0x30, 0x02, 0x02, 0x00]))).toThrow();
    expect(() => derToRawEcdsa(new Uint8Array([0x31, 0x00]))).toThrow();
  });
});
