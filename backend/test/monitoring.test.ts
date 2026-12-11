import { env } from 'cloudflare:test';
import { describe, expect, it } from 'vitest';
import { counterDelta, parseMetrics, probeIsDue, probeRelay } from '../src/jobs/relayProbe';
import { runHousekeeping } from '../src/jobs/housekeeping';
import { apiHealth } from '../src/admin/integrations';
import type { AdminEnv } from '../src/shared/env';
import { resetAccessKeyCache, verifyAccessJwt } from '../src/admin/access';
import { bytesToBase64Url } from '../src/shared/crypto';
import { call, seedSession } from './helpers';

function fakeRelay(metrics: Record<string, number>, opts: { status?: number; delayMs?: number; fail?: boolean } = {}): typeof fetch {
  return (async (input: RequestInfo | URL) => {
    if (opts.fail) throw new TypeError('network');
    const url = String(input);
    if (opts.delayMs) await new Promise((r) => setTimeout(r, opts.delayMs));
    if (url.endsWith('/api/relay/status')) {
      return new Response(JSON.stringify({ ready: true, degradedReasons: [], connectedNodes: 2, connectedBrowsers: 1, pendingRequests: 0, activeStreams: 0 }), {
        status: opts.status ?? 200,
      });
    }
    return new Response(Object.entries(metrics).map(([k, v]) => `${k} ${v}`).join('\n'));
  }) as typeof fetch;
}

describe('relay probe', () => {
  it('parses Prometheus-style lines and ignores junk', () => {
    expect(parseMetrics('relay_requests_total 12\n# comment\nbad line\nrelay_active_streams 0\n')).toEqual({ relay_requests_total: 12, relay_active_streams: 0 });
  });

  it('treats counters going backwards as a restart', () => {
    expect(counterDelta(15, 10)).toEqual({ delta: 5, reset: false });
    expect(counterDelta(3, 10)).toEqual({ delta: 3, reset: true });
    expect(counterDelta(3, undefined)).toEqual({ delta: null, reset: false });
  });

  it('stores samples with deltas and flags restarts', async () => {
    const db = env.CONTROL_DB;
    await probeRelay(db, 'https://relay.test', 'cron', fakeRelay({ relay_requests_total: 100, relay_streamed_bytes_total: 1000, relay_timeouts_total: 1 }), 1_000);
    await probeRelay(db, 'https://relay.test', 'cron', fakeRelay({ relay_requests_total: 160, relay_streamed_bytes_total: 5000, relay_timeouts_total: 1 }), 2_000);
    await probeRelay(db, 'https://relay.test', 'cron', fakeRelay({ relay_requests_total: 20, relay_streamed_bytes_total: 10, relay_timeouts_total: 0 }), 3_000);
    const rows = await db.prepare('SELECT at, d_requests, d_streamed_bytes, restarted, connected_nodes FROM relay_samples ORDER BY at').all();
    expect(rows.results).toEqual([
      { at: 1_000, d_requests: null, d_streamed_bytes: null, restarted: 0, connected_nodes: 2 },
      { at: 2_000, d_requests: 60, d_streamed_bytes: 4000, restarted: 0, connected_nodes: 2 },
      { at: 3_000, d_requests: 20, d_streamed_bytes: 10, restarted: 1, connected_nodes: 2 },
    ]);
  });

  it('treats a counter reset on a slow (woken) probe as a wake-up, not a restart', async () => {
    const db = env.CONTROL_DB;
    await probeRelay(db, 'https://relay.test', 'cron', fakeRelay({ relay_requests_total: 500 }), 1_000);
    const woke = await probeRelay(db, 'https://relay.test', 'cron', fakeRelay({ relay_requests_total: 3 }, { delayMs: 30 }), 2_000, 20);
    expect(woke).toMatchObject({ coldStart: true, restarted: false });
  });

  it('records an unreachable relay as down', async () => {
    const result = await probeRelay(env.CONTROL_DB, 'https://relay.test', 'cron', fakeRelay({}, { fail: true }), 5_000);
    expect(result).toMatchObject({ ok: false, error: 'unreachable' });
  });

  it('respects the configured probe interval', async () => {
    const db = env.CONTROL_DB;
    expect((await probeIsDue(db, 10_000_000)).due).toBe(true);
    await probeRelay(db, 'https://relay.test', 'cron', fakeRelay({}), 10_000_000);
    expect((await probeIsDue(db, 10_000_000 + 20 * 60_000)).due).toBe(false); // default 30 min
    expect((await probeIsDue(db, 10_000_000 + 29 * 60_000)).due).toBe(true); // one minute of slack
  });
});

describe('housekeeping', () => {
  it('drops data past its retention', async () => {
    const now = Date.now();
    const db = env.CONTROL_DB;
    await db.batch([
      db.prepare('INSERT INTO relay_samples (at, ok) VALUES (?1, 1)').bind(now - 91 * 86_400_000),
      db.prepare('INSERT INTO relay_samples (at, ok) VALUES (?1, 1)').bind(now - 1_000),
      db.prepare("INSERT INTO node_events (node_id, at, type) VALUES ('A', ?1, 'checkin')").bind(now - 91 * 86_400_000),
    ]);
    await runHousekeeping(db, now);
    expect((await db.prepare('SELECT COUNT(*) AS n FROM relay_samples').first<{ n: number }>())?.n).toBe(1);
    expect((await db.prepare('SELECT COUNT(*) AS n FROM node_events').first<{ n: number }>())?.n).toBe(0);
  });
});

describe('dashboard data', () => {
  it('summarises relay health on the overview', async () => {
    const session = await seedSession();
    const now = Date.now();
    await probeRelay(env.CONTROL_DB, 'https://relay.test', 'cron', fakeRelay({ relay_requests_total: 10 }), now - 120_000);
    await probeRelay(env.CONTROL_DB, 'https://relay.test', 'cron', fakeRelay({ relay_requests_total: 40 }), now - 60_000);
    const res = await call('/api/overview', { session });
    expect(res.status).toBe(200);
    expect(res.json.relay.status).toBe('ready');
    expect(res.json.relay.day.requests).toBe(30);
    expect(res.json.relay.day.uptime).toBe(1);
    expect(res.json.fleet.wired).toBe(false);
  });

  it('rejects unknown config keys and bad values', async () => {
    const session = await seedSession();
    expect((await call('/api/config/nope', { method: 'PUT', body: { value: 1 }, session })).status).toBe(404);
    const bad = await call('/api/config/relay_probe_interval_minutes', { method: 'PUT', body: { value: 7 }, session });
    expect(bad.status).toBe(400);
    expect((await call('/api/config/maintenance_banner', { method: 'PUT', body: { value: '<script>' }, session })).status).toBe(400);
    expect((await call('/api/config/relay_probe_interval_minutes', { method: 'PUT', body: { value: 15 }, session })).status).toBe(200);
  });

  it('never returns secret values from the credentials page', async () => {
    const session = await seedSession();
    const res = await call('/api/credentials', { session });
    const text = JSON.stringify(res.json);
    expect(text).not.toContain('test-setup-token');
    expect(text).not.toContain('test-salt');
    expect(res.json.items.find((i: { name: string }) => i.name === 'IP_HASH_SALT').status).toBe('configured');
  });

  it('reports TURN from the newest relay probe sample', async () => {
    const session = await seedSession();
    const turnItem = async () =>
      (await call('/api/credentials', { session })).json.items.find((i: { name: string }) => i.name === 'TURN_SHARED_SECRET');
    expect((await turnItem()).status).toBe('external');
    const insert = (at: number, value: number) =>
      env.CONTROL_DB.prepare('INSERT INTO relay_samples (at, ok, metrics) VALUES (?1, 1, ?2)')
        .bind(at, JSON.stringify({ relay_turn_configured: value }))
        .run();
    await insert(1_000, 0);
    expect((await turnItem()).status).toBe('missing');
    expect((await call('/api/overview', { session })).json.turn).toEqual({ configured: false, sampledAt: 1_000 });
    await insert(2_000, 1);
    expect((await turnItem()).status).toBe('configured');
    expect((await call('/api/overview', { session })).json.turn).toEqual({ configured: true, sampledAt: 2_000 });
  });

  it('validates blocklist entries and audits them', async () => {
    const session = await seedSession();
    expect((await call('/api/blocklist', { body: { kind: 'node', value: 'xyz', reason: 'r' }, session })).status).toBe(400);
    expect((await call('/api/blocklist', { body: { kind: 'share', value: 'abcdef123', reason: '' }, session })).status).toBe(400);
    expect((await call('/api/blocklist', { body: { kind: 'share', value: 'abcdef123', reason: 'malware' }, session })).status).toBe(200);
    expect((await call('/api/blocklist', { body: { kind: 'share', value: 'abcdef123', reason: 'again' }, session })).status).toBe(409);
    const audit = await env.CONTROL_DB.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE action = 'blocklist.add'").first<{ n: number }>();
    expect(audit?.n).toBe(1);
  });
});

describe('Cloudflare Access token check', () => {
  async function makeIssuer() {
    const keys = (await crypto.subtle.generateKey(
      { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' },
      true,
      ['sign', 'verify'],
    )) as CryptoKeyPair;
    const jwk = { ...((await crypto.subtle.exportKey('jwk', keys.publicKey)) as JsonWebKey), kid: 'k1' };
    const fetcher = (async () => new Response(JSON.stringify({ keys: [jwk] }))) as unknown as typeof fetch;
    const sign = async (payload: object, kid = 'k1') => {
      const enc = (o: object) => bytesToBase64Url(new TextEncoder().encode(JSON.stringify(o)));
      const head = `${enc({ alg: 'RS256', kid })}.${enc(payload)}`;
      const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', keys.privateKey, new TextEncoder().encode(head));
      return `${head}.${bytesToBase64Url(sig)}`;
    };
    return { fetcher, sign };
  }
  const base = () => ({ aud: ['aud-123'], iss: 'https://team.cloudflareaccess.com', exp: Math.floor(Date.now() / 1000) + 600, email: 'owner@example.com' });

  it('accepts a valid token and rejects wrong audience, issuer, expiry or key', async () => {
    resetAccessKeyCache();
    const { fetcher, sign } = await makeIssuer();
    const opts = { teamDomain: 'team', audience: 'aud-123', fetcher };
    expect(await verifyAccessJwt(await sign(base()), opts)).toEqual({ email: 'owner@example.com' });
    await expect(verifyAccessJwt(await sign({ ...base(), aud: ['other'] }), opts)).rejects.toThrow();
    await expect(verifyAccessJwt(await sign({ ...base(), iss: 'https://evil.cloudflareaccess.com' }), opts)).rejects.toThrow();
    await expect(verifyAccessJwt(await sign({ ...base(), exp: 1 }), opts)).rejects.toThrow();
    await expect(verifyAccessJwt(await sign(base(), 'unknown'), opts)).rejects.toThrow();
    const forged = (await makeIssuer()).sign;
    resetAccessKeyCache();
    await expect(verifyAccessJwt(await forged(base()), opts)).rejects.toThrow();
  });
});

describe('control API health', () => {
  it('uses the service binding instead of the public workers.dev URL', async () => {
    const seen: string[] = [];
    const binding = {
      fetch: async (input: RequestInfo | URL) => {
        seen.push(String(input));
        return Response.json({ ok: true, relayIngestConfigured: true, ipSaltConfigured: true, version: null });
      },
    } as unknown as Fetcher;
    const result = await apiHealth({ CONTROL_DB: env.CONTROL_DB, CONTROL_API: binding, API_BASE_URL: 'https://unreachable.invalid' } as unknown as AdminEnv);
    expect(result.data?.relayIngestConfigured).toBe(true);
    expect(seen).toEqual(['https://control-api.internal/v1/health']);
  });
});
