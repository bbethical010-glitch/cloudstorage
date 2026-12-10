import { base64UrlToBytes } from '../shared/crypto';
import type { AdminEnv } from '../shared/env';

/**
 * Outer layer: Cloudflare Access. When ACCESS_TEAM_DOMAIN and ACCESS_AUD are set, every request must
 * carry a valid Access JWT (RS256, signed by the team's keys, right audience, not expired).
 * When ACCESS_REQUIRED is "true" but the settings are missing, everything is refused (fail closed).
 */
export type AccessResult = { ok: true; email: string | null; enforced: boolean } | { ok: false; reason: string };

interface Jwk extends JsonWebKey {
  kid?: string;
}

let jwksCache: { issuer: string; keys: Jwk[]; fetchedAt: number } | null = null;
const JWKS_TTL_MS = 10 * 60 * 1000;

export function accessIssuer(teamDomain: string): string {
  const host = teamDomain
    .trim()
    .replace(/^https?:\/\//, '')
    .replace(/\/.*$/, '');
  const full = host.includes('.') ? host : `${host}.cloudflareaccess.com`;
  return `https://${full}`;
}

async function loadKeys(issuer: string, fetcher: typeof fetch, forceRefresh: boolean): Promise<Jwk[]> {
  const now = Date.now();
  if (!forceRefresh && jwksCache && jwksCache.issuer === issuer && now - jwksCache.fetchedAt < JWKS_TTL_MS) {
    return jwksCache.keys;
  }
  const res = await fetcher(`${issuer}/cdn-cgi/access/certs`, { headers: { accept: 'application/json' } });
  if (!res.ok) throw new Error(`access certs ${res.status}`);
  const body = (await res.json()) as { keys?: Jwk[] };
  const keys = Array.isArray(body.keys) ? body.keys : [];
  jwksCache = { issuer, keys, fetchedAt: now };
  return keys;
}

function decodeJson(segment: string): Record<string, unknown> {
  return JSON.parse(new TextDecoder().decode(base64UrlToBytes(segment)));
}

export async function verifyAccessJwt(
  token: string,
  opts: { teamDomain: string; audience: string; now?: number; fetcher?: typeof fetch },
): Promise<{ email: string | null }> {
  const parts = token.split('.');
  if (parts.length !== 3) throw new Error('malformed token');
  const header = decodeJson(parts[0]);
  const payload = decodeJson(parts[1]);
  if (header.alg !== 'RS256' || typeof header.kid !== 'string') throw new Error('unexpected token algorithm');

  const issuer = accessIssuer(opts.teamDomain);
  const fetcher = opts.fetcher ?? fetch;
  let keys = await loadKeys(issuer, fetcher, false);
  let jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) {
    keys = await loadKeys(issuer, fetcher, true); // key rotation
    jwk = keys.find((k) => k.kid === header.kid);
  }
  if (!jwk) throw new Error('unknown signing key');

  const key = await crypto.subtle.importKey('jwk', jwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
  const valid = await crypto.subtle.verify(
    'RSASSA-PKCS1-v1_5',
    key,
    base64UrlToBytes(parts[2]),
    new TextEncoder().encode(`${parts[0]}.${parts[1]}`),
  );
  if (!valid) throw new Error('bad signature');

  const nowSec = Math.floor((opts.now ?? Date.now()) / 1000);
  const aud = Array.isArray(payload.aud) ? payload.aud : [payload.aud];
  if (!aud.includes(opts.audience)) throw new Error('wrong audience');
  if (payload.iss !== issuer) throw new Error('wrong issuer');
  if (typeof payload.exp !== 'number' || payload.exp < nowSec - 30) throw new Error('expired');
  if (typeof payload.nbf === 'number' && payload.nbf > nowSec + 30) throw new Error('not yet valid');
  return { email: typeof payload.email === 'string' ? payload.email : null };
}

export async function checkAccess(request: Request, env: AdminEnv): Promise<AccessResult> {
  const configured = Boolean(env.ACCESS_TEAM_DOMAIN?.trim() && env.ACCESS_AUD?.trim());
  if (!configured) {
    if (env.ACCESS_REQUIRED === 'true') return { ok: false, reason: 'access_misconfigured' };
    return { ok: true, email: null, enforced: false };
  }
  const token = request.headers.get('Cf-Access-Jwt-Assertion');
  if (!token) return { ok: false, reason: 'access_token_missing' };
  try {
    const { email } = await verifyAccessJwt(token, { teamDomain: env.ACCESS_TEAM_DOMAIN, audience: env.ACCESS_AUD.trim() });
    return { ok: true, email, enforced: true };
  } catch {
    return { ok: false, reason: 'access_token_invalid' };
  }
}

/** Test hook. */
export function resetAccessKeyCache(): void {
  jwksCache = null;
}
