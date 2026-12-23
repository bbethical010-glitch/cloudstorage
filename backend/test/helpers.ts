import { env, SELF } from 'cloudflare:test';
import { isoCBOR } from '@simplewebauthn/server/helpers';
import app from '../src/api/index';
import { nodeCanonical } from '../src/api/nodeAuth';
import { bytesToBase64Url, randomToken, sha256Hex } from '../src/shared/crypto';

export const ORIGIN = 'http://localhost:8787';
export const RP_ID = 'localhost';
export const SETUP_TOKEN = 'test-setup-token-0123456789abcdef';

const enc = new TextEncoder();

export function concat(...parts: Uint8Array[]): Uint8Array {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let o = 0;
  for (const p of parts) {
    out.set(p, o);
    o += p.length;
  }
  return out;
}

/** raw r||s → ASN.1 DER, the form WebAuthn authenticators and Java's SHA256withECDSA produce. */
export function rawToDer(raw: Uint8Array): Uint8Array {
  const int = (bytes: Uint8Array) => {
    let i = 0;
    while (i < bytes.length - 1 && bytes[i] === 0) i++;
    let v: Uint8Array = bytes.slice(i);
    if (v[0] & 0x80) v = concat(new Uint8Array([0]), v);
    return concat(new Uint8Array([0x02, v.length]), v);
  };
  const body = concat(int(raw.slice(0, 32)), int(raw.slice(32)));
  return concat(new Uint8Array([0x30, body.length]), body);
}

async function sha256(bytes: Uint8Array): Promise<Uint8Array> {
  return new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
}

/** A software passkey: ES256, user verification always reported. */
export class SoftAuthenticator {
  credentialId = crypto.getRandomValues(new Uint8Array(16));
  counter = 0;
  private keys!: CryptoKeyPair;

  static async create(): Promise<SoftAuthenticator> {
    const a = new SoftAuthenticator();
    a.keys = (await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify'])) as CryptoKeyPair;
    return a;
  }

  get id(): string {
    return bytesToBase64Url(this.credentialId);
  }

  async register(options: { challenge: string }, origin = ORIGIN, rpId = RP_ID, attachment: 'platform' | 'cross-platform' = 'platform') {
    const jwk = (await crypto.subtle.exportKey('jwk', this.keys.publicKey)) as JsonWebKey;
    const b64 = (s: string) => Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/')), (ch) => ch.charCodeAt(0));
    const cose = isoCBOR.encode(
      new Map<number, number | Uint8Array>([
        [1, 2],
        [3, -7],
        [-1, 1],
        [-2, b64(jwk.x!)],
        [-3, b64(jwk.y!)],
      ]),
    );
    const idLen = new Uint8Array([this.credentialId.length >> 8, this.credentialId.length & 0xff]);
    const authData = concat(await sha256(enc.encode(rpId)), new Uint8Array([0x45]), new Uint8Array(4), new Uint8Array(16), idLen, this.credentialId, cose);
    const attestationObject = isoCBOR.encode(
      new Map<string, unknown>([
        ['fmt', 'none'],
        ['attStmt', new Map()],
        ['authData', authData],
      ]) as never,
    );
    const clientDataJSON = enc.encode(JSON.stringify({ type: 'webauthn.create', challenge: options.challenge, origin, crossOrigin: false }));
    return {
      id: this.id,
      rawId: this.id,
      type: 'public-key',
      clientExtensionResults: {},
      authenticatorAttachment: attachment,
      response: {
        clientDataJSON: bytesToBase64Url(clientDataJSON),
        attestationObject: bytesToBase64Url(attestationObject),
        transports: ['internal'],
      },
    };
  }

  async assert(options: { challenge: string }, opts: { origin?: string; rpId?: string; counter?: number } = {}) {
    this.counter = opts.counter ?? this.counter + 1;
    const count = new Uint8Array([(this.counter >>> 24) & 0xff, (this.counter >>> 16) & 0xff, (this.counter >>> 8) & 0xff, this.counter & 0xff]);
    const authData = concat(await sha256(enc.encode(opts.rpId ?? RP_ID)), new Uint8Array([0x05]), count);
    const clientDataJSON = enc.encode(JSON.stringify({ type: 'webauthn.get', challenge: options.challenge, origin: opts.origin ?? ORIGIN, crossOrigin: false }));
    const signed = concat(authData, await sha256(clientDataJSON));
    const raw = new Uint8Array(await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, this.keys.privateKey, signed));
    return {
      id: this.id,
      rawId: this.id,
      type: 'public-key',
      clientExtensionResults: {},
      authenticatorAttachment: 'platform',
      response: {
        clientDataJSON: bytesToBase64Url(clientDataJSON),
        authenticatorData: bytesToBase64Url(authData),
        signature: bytesToBase64Url(rawToDer(raw)),
        userHandle: bytesToBase64Url(enc.encode('easy-storage-cloud-owner')),
      },
    };
  }
}

export function sessionFrom(res: Response): string | null {
  const cookie = res.headers.get('Set-Cookie') ?? '';
  const match = /__Host-esc_session=([^;]*)/.exec(cookie);
  return match && match[1] ? match[1] : null;
}

export async function call(path: string, init: { method?: string; body?: unknown; session?: string | null; origin?: string | null; headers?: Record<string, string> } = {}) {
  const headers: Record<string, string> = { 'CF-Connecting-IP': '203.0.113.7', ...(init.headers ?? {}) };
  const method = init.method ?? (init.body === undefined ? 'GET' : 'POST');
  if (init.body !== undefined) headers['Content-Type'] = 'application/json';
  if (method !== 'GET' && init.origin !== null) headers.Origin = init.origin ?? ORIGIN;
  if (init.session) headers.Cookie = `__Host-esc_session=${init.session}`;
  const res = await SELF.fetch(`${ORIGIN}${path}`, { method, headers, body: init.body === undefined ? undefined : JSON.stringify(init.body) });
  let json: any = null;
  try {
    json = await res.clone().json();
  } catch {
    json = null;
  }
  return { res, json, status: res.status };
}

/** Enrolls a passkey through the real setup flow and returns its authenticator and session. */
export async function enroll(name = 'Laptop', attachment: 'platform' | 'cross-platform' = 'platform'): Promise<{ auth: SoftAuthenticator; session: string }> {
  const auth = await SoftAuthenticator.create();
  const opts = await call('/api/auth/setup/options', { body: { setupToken: SETUP_TOKEN, name } });
  if (opts.status !== 200) throw new Error(`setup options ${opts.status} ${JSON.stringify(opts.json)}`);
  const verify = await call('/api/auth/setup/verify', {
    body: { challengeId: opts.json.challengeId, setupToken: SETUP_TOKEN, name, response: await auth.register(opts.json.options, ORIGIN, RP_ID, attachment) },
  });
  if (verify.status !== 200) throw new Error(`setup verify ${verify.status} ${JSON.stringify(verify.json)}`);
  return { auth, session: sessionFrom(verify.res)! };
}

/** Inserts a credential + session directly, for tests that aren't about auth. */
export async function seedSession(): Promise<string> {
  const token = randomToken(32);
  const now = Date.now();
  await env.CONTROL_DB.batch([
    env.CONTROL_DB.prepare("INSERT OR IGNORE INTO admin_credentials (id, public_key, name, created_at) VALUES ('seed', 'x', 'Seed', ?1)").bind(now),
    env.CONTROL_DB.prepare(
      'INSERT INTO admin_sessions (token_hash, credential_id, created_at, last_seen_at, expires_at, stepup_at) VALUES (?1, ?2, ?3, ?3, ?4, ?3)',
    ).bind(await sha256Hex(token), 'seed', now, now + 3600_000),
  ]);
  return token;
}

export const apiEnv = () => ({ CONTROL_DB: env.CONTROL_DB, RELAY_HMAC_SECRET: env.RELAY_HMAC_SECRET, IP_HASH_SALT: env.IP_HASH_SALT });

export async function makeNode() {
  const keys = (await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify'])) as CryptoKeyPair;
  const spki = new Uint8Array((await crypto.subtle.exportKey('spki', keys.publicKey)) as ArrayBuffer);
  const nodeId = (await sha256Hex(spki)).toUpperCase();
  return { keys, publicKey: bytesToBase64Url(spki), nodeId };
}

/** Mirrors what the apps do with their key (SHA256withECDSA → DER). */
export async function signedCheckin(node: Awaited<ReturnType<typeof makeNode>>, body: object, overrides: Partial<Record<string, string>> = {}, signedBody?: string, path = '/v1/node/checkin') {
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
