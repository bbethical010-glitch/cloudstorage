import { env } from 'cloudflare:test';
import { beforeEach, describe, expect, it } from 'vitest';
import app from '../src/api/index';
import { nodeCanonical } from '../src/api/nodeAuth';
import { parseServiceAccount, resetFcmTokenCache, sendPush, signServiceAccountJwt, type ServiceAccount } from '../src/shared/fcm';
import { OFFLINE_ALERT_GAP_MS, OFFLINE_GRACE_MS, runOfflineAlerts, sendToNode, TEST_MESSAGE } from '../src/jobs/pushAlerts';
import { base64UrlToBytes, bytesToBase64Url, randomToken, sha256Hex } from '../src/shared/crypto';
import { call, rawToDer, seedSession } from './helpers';

async function makeServiceAccount(): Promise<{ sa: ServiceAccount; raw: string; publicKey: CryptoKey }> {
  const keys = (await crypto.subtle.generateKey(
    { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' },
    true,
    ['sign', 'verify'],
  )) as CryptoKeyPair;
  const pkcs8 = new Uint8Array((await crypto.subtle.exportKey('pkcs8', keys.privateKey)) as ArrayBuffer);
  let b64 = '';
  for (const b of pkcs8) b64 += String.fromCharCode(b);
  const pem = `-----BEGIN PRIVATE KEY-----\n${btoa(b64).replace(/(.{64})/g, '$1\n')}\n-----END PRIVATE KEY-----\n`;
  const json = {
    type: 'service_account',
    project_id: 'esc-push-test',
    client_email: 'control-backend-fcm@esc-push-test.iam.gserviceaccount.com',
    private_key: pem,
    token_uri: 'https://oauth2.googleapis.com/token',
  };
  return { sa: parseServiceAccount(JSON.stringify(json))!, raw: JSON.stringify(json), publicKey: keys.publicKey };
}

interface FakeGoogle {
  fetcher: typeof fetch;
  oauthCalls: number;
  sends: { url: string; auth: string; body: any }[];
  fcmStatuses: { status: number; body?: string }[];
}

function fakeGoogle(): FakeGoogle {
  const state: FakeGoogle = { fetcher: undefined as unknown as typeof fetch, oauthCalls: 0, sends: [], fcmStatuses: [] };
  state.fetcher = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    if (url === 'https://oauth2.googleapis.com/token') {
      state.oauthCalls++;
      const form = new URLSearchParams(String(init?.body));
      expect(form.get('grant_type')).toBe('urn:ietf:params:oauth:grant-type:jwt-bearer');
      expect(form.get('assertion')?.split('.')).toHaveLength(3);
      return Response.json({ access_token: `ya29.token-${state.oauthCalls}`, expires_in: 3600 });
    }
    if (url.startsWith('https://fcm.googleapis.com/')) {
      state.sends.push({ url, auth: new Headers(init?.headers).get('authorization') ?? '', body: JSON.parse(String(init?.body)) });
      const next = state.fcmStatuses.shift() ?? { status: 200, body: '{"name":"projects/x/messages/1"}' };
      return new Response(next.body ?? '{}', { status: next.status });
    }
    return new Response('not found', { status: 404 });
  }) as typeof fetch;
  return state;
}

beforeEach(() => resetFcmTokenCache());

describe('FCM sender', () => {
  it('parses only real service-account keys', async () => {
    const { raw } = await makeServiceAccount();
    expect(parseServiceAccount(raw)?.project_id).toBe('esc-push-test');
    expect(parseServiceAccount('{"type":"authorized_user"}')).toBeNull();
    expect(parseServiceAccount('not json')).toBeNull();
    expect(parseServiceAccount(undefined)).toBeNull();
  });

  it('signs a Google OAuth JWT the public key verifies', async () => {
    const { sa, publicKey } = await makeServiceAccount();
    const jwt = await signServiceAccountJwt(sa, 1_800_000_000);
    const [h, c, sig] = jwt.split('.');
    const claims = JSON.parse(new TextDecoder().decode(base64UrlToBytes(c)));
    expect(claims).toMatchObject({ iss: sa.client_email, aud: 'https://oauth2.googleapis.com/token', scope: 'https://www.googleapis.com/auth/firebase.messaging', iat: 1_800_000_000, exp: 1_800_003_600 });
    const ok = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', publicKey, base64UrlToBytes(sig), new TextEncoder().encode(`${h}.${c}`));
    expect(ok).toBe(true);
  });

  it('sends a high-priority notification on the cloud_status channel and caches the access token', async () => {
    const { sa } = await makeServiceAccount();
    const google = fakeGoogle();
    expect(await sendPush(sa, 'tok-1', TEST_MESSAGE, google.fetcher)).toEqual({ ok: true });
    expect(await sendPush(sa, 'tok-2', TEST_MESSAGE, google.fetcher)).toEqual({ ok: true });
    expect(google.oauthCalls).toBe(1);
    expect(google.sends[0].url).toBe('https://fcm.googleapis.com/v1/projects/esc-push-test/messages:send');
    expect(google.sends[0].auth).toBe('Bearer ya29.token-1');
    expect(google.sends[0].body.message).toMatchObject({
      token: 'tok-1',
      notification: { title: TEST_MESSAGE.title },
      data: { kind: 'test' },
      android: { priority: 'HIGH', notification: { channel_id: 'cloud_status' } },
    });
  });

  it('reports dead tokens and retries a transient failure once', async () => {
    const { sa } = await makeServiceAccount();
    const google = fakeGoogle();
    google.fcmStatuses = [{ status: 404, body: '{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}' }];
    expect(await sendPush(sa, 'dead', TEST_MESSAGE, google.fetcher)).toMatchObject({ ok: false, unregistered: true });
    google.fcmStatuses = [{ status: 503 }, { status: 200 }];
    expect(await sendPush(sa, 'tok', TEST_MESSAGE, google.fetcher)).toEqual({ ok: true });
    google.fcmStatuses = [{ status: 400, body: '{"error":{"status":"INVALID_ARGUMENT"}}' }];
    expect(await sendPush(sa, 'tok', TEST_MESSAGE, google.fetcher)).toMatchObject({ ok: false, unregistered: false, retryable: false });
  });
});

async function checkIn(body: object) {
  const keys = (await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify'])) as CryptoKeyPair;
  const spki = new Uint8Array((await crypto.subtle.exportKey('spki', keys.publicKey)) as ArrayBuffer);
  const nodeId = (await sha256Hex(spki)).toUpperCase();
  const send = async (payload: object) => {
    const text = JSON.stringify(payload);
    const ts = String(Date.now());
    const nonce = randomToken(16);
    const raw = new Uint8Array(
      await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, keys.privateKey, new TextEncoder().encode(nodeCanonical(nodeId, ts, nonce, await sha256Hex(text)))),
    );
    return app.request(
      '/v1/node/checkin',
      {
        method: 'POST',
        headers: {
          'X-Node-Id': nodeId,
          'X-Node-Public-Key': bytesToBase64Url(spki),
          'X-Node-Timestamp': ts,
          'X-Node-Nonce': nonce,
          'X-Node-Signature': bytesToBase64Url(rawToDer(raw)),
        },
        body: text,
      },
      { CONTROL_DB: env.CONTROL_DB },
    );
  };
  expect((await send(body)).status).toBe(200);
  return { nodeId, send };
}

const TOKEN = 'fcm-token_abc:APA91bExampleTokenValue-1234567890';

describe('push tokens on check-in', () => {
  it('stores the token while notifications are allowed and removes it when they are not', async () => {
    const base = { appVersionName: '1.19', appVersionCode: 19, androidSdk: 35 };
    const { nodeId, send } = await checkIn({ ...base, notificationsEnabled: true, fcmToken: TOKEN });
    const stored = () => env.CONTROL_DB.prepare('SELECT token FROM push_tokens WHERE node_id = ?1').bind(nodeId).first<{ token: string }>();
    expect((await stored())?.token).toBe(TOKEN);
    await send({ ...base, notificationsEnabled: true }); // no token sent: keep the old one
    expect((await stored())?.token).toBe(TOKEN);
    await send({ ...base, notificationsEnabled: true, fcmToken: '<script>' }); // invalid: ignored
    expect((await stored())?.token).toBe(TOKEN);
    await send({ ...base, notificationsEnabled: false, fcmToken: TOKEN });
    expect(await stored()).toBeNull();
  });
});

async function seedOfflineNode(nodeId: string, offlineSince: number, token = TOKEN) {
  await env.CONTROL_DB.batch([
    env.CONTROL_DB.prepare(
      'INSERT INTO nodes (node_id, public_key, first_seen_at, last_seen_at, relay_online, relay_state_at) VALUES (?1, ?2, 1, 1, 0, ?3)',
    ).bind(nodeId, 'x', offlineSince),
    env.CONTROL_DB.prepare('INSERT INTO push_tokens (node_id, token, updated_at) VALUES (?1, ?2, 1)').bind(nodeId, token),
  ]);
}

describe('offline alerts', () => {
  const NODE = 'A'.repeat(64);

  it('alerts once per outage after the grace period', async () => {
    const { raw } = await makeServiceAccount();
    const google = fakeGoogle();
    const now = 1_800_000_000_000;
    await seedOfflineNode(NODE, now - OFFLINE_GRACE_MS + 60_000);
    expect((await runOfflineAlerts(env.CONTROL_DB, raw, google.fetcher, now)).sent).toBe(0); // still in grace
    expect((await runOfflineAlerts(env.CONTROL_DB, raw, google.fetcher, now + 2 * 60_000)).sent).toBe(1);
    expect((await runOfflineAlerts(env.CONTROL_DB, raw, google.fetcher, now + 10 * 60_000)).sent).toBe(0); // same outage
    expect(google.sends[0].body.message.data.kind).toBe('node_offline');
  });

  it('caps alerts at one per 6 hours across outages', async () => {
    const { raw } = await makeServiceAccount();
    const google = fakeGoogle();
    const now = 1_800_000_000_000;
    await seedOfflineNode(NODE, now - OFFLINE_GRACE_MS - 1);
    expect((await runOfflineAlerts(env.CONTROL_DB, raw, google.fetcher, now)).sent).toBe(1);
    // Came back and went offline again an hour later.
    await env.CONTROL_DB.prepare('UPDATE nodes SET relay_state_at = ?1').bind(now + 60 * 60_000).run();
    expect((await runOfflineAlerts(env.CONTROL_DB, raw, google.fetcher, now + 60 * 60_000 + OFFLINE_GRACE_MS + 1)).sent).toBe(0);
    await env.CONTROL_DB.prepare('UPDATE nodes SET relay_state_at = ?1').bind(now + OFFLINE_ALERT_GAP_MS + 1).run();
    expect((await runOfflineAlerts(env.CONTROL_DB, raw, google.fetcher, now + OFFLINE_ALERT_GAP_MS + OFFLINE_GRACE_MS + 2)).sent).toBe(1);
  });

  it('does nothing when switched off or not configured, and removes dead tokens', async () => {
    const { raw, sa } = await makeServiceAccount();
    const google = fakeGoogle();
    const now = 1_800_000_000_000;
    await seedOfflineNode(NODE, now - OFFLINE_GRACE_MS - 1);
    expect((await runOfflineAlerts(env.CONTROL_DB, undefined, google.fetcher, now)).sent).toBe(0);
    await env.CONTROL_DB.prepare("INSERT INTO config (key, value, updated_at) VALUES ('offline_alerts_enabled', 'false', 1)").run();
    expect((await runOfflineAlerts(env.CONTROL_DB, raw, google.fetcher, now)).sent).toBe(0);
    expect(google.sends).toHaveLength(0);

    google.fcmStatuses = [{ status: 404, body: '{"error":{"details":[{"errorCode":"UNREGISTERED"}]}}' }];
    const result = await sendToNode(env.CONTROL_DB, sa, NODE, 'test', TEST_MESSAGE, google.fetcher, now);
    expect(result).toMatchObject({ ok: false, unregistered: true });
    expect(await env.CONTROL_DB.prepare('SELECT 1 FROM push_tokens WHERE node_id = ?1').bind(NODE).first()).toBeNull();
    const log = await env.CONTROL_DB.prepare('SELECT status FROM push_log WHERE node_id = ?1').bind(NODE).first<{ status: string }>();
    expect(log?.status).toBe('token_removed');
  });
});

describe('dashboard test notification', () => {
  it('explains when the phone has no token and validates the node', async () => {
    const session = await seedSession();
    expect((await call(`/api/fleet/${'A'.repeat(64)}/test-push`, { body: {}, session })).json.error).toBe('no_push_token');
    expect((await call('/api/fleet/nope/test-push', { body: {}, session })).status).toBe(400);
  });
});

describe('service account diagnostics', () => {
  it('explains what is wrong without echoing the value', async () => {
    const { serviceAccountProblem } = await import('../src/shared/fcm');
    expect(serviceAccountProblem(undefined)).toBe('not set');
    const pastedFirstLine = serviceAccountProblem('{')!;
    expect(pastedFirstLine).toContain('cut off (1 characters)');
    expect(pastedFirstLine).toContain('cat key.json');
    expect(serviceAccountProblem('secret-value-here')).toContain("isn't JSON");
    expect(serviceAccountProblem('secret-value-here')).not.toContain('secret-value-here');
    expect(serviceAccountProblem('{"type":"authorized_user"}')).toContain('not a service-account key');
    expect(serviceAccountProblem('{"type":"service_account","project_id":"abcde"}')).toContain('client_email');
    const { raw } = await makeServiceAccount();
    expect(serviceAccountProblem(raw)).toBeNull();
  });
});
