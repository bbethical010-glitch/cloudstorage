import { bytesToBase64Url } from './crypto';

/**
 * Signing in to Google APIs from a Worker, without Google's SDKs (which don't run on Workers).
 * A service account's JSON key signs an RS256 JWT that is exchanged for a short-lived OAuth access token,
 * cached until shortly before it expires. Each API has its own account and scope.
 */
export interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
  token_uri: string;
}

export function parseServiceAccount(raw: string | undefined): ServiceAccount | null {
  if (!raw) return null;
  try {
    const json = JSON.parse(raw) as Partial<ServiceAccount> & { type?: string };
    if (json.type && json.type !== 'service_account') return null;
    if (!json.project_id || !json.client_email || !json.private_key) return null;
    if (!/^[a-z][a-z0-9-]{4,61}$/.test(json.project_id)) return null;
    return {
      project_id: json.project_id,
      client_email: json.client_email,
      private_key: json.private_key,
      token_uri: json.token_uri && json.token_uri.startsWith('https://') ? json.token_uri : 'https://oauth2.googleapis.com/token',
    };
  } catch {
    return null;
  }
}

/**
 * Why a configured value is unusable, without ever echoing its contents (length only).
 * Null when it parses as a service-account key.
 */
export function serviceAccountProblem(raw: string | undefined, secretName = 'FCM_SERVICE_ACCOUNT'): string | null {
  if (!raw) return 'not set';
  if (parseServiceAccount(raw)) return null;
  const length = raw.length;
  let json: Record<string, unknown>;
  try {
    json = JSON.parse(raw);
  } catch {
    const trimmed = raw.trim();
    if (trimmed.startsWith('{') && !trimmed.endsWith('}')) {
      return `value is cut off (${length} characters). It was probably pasted into the prompt, which keeps only the first line; pipe the file instead: cat key.json | npx wrangler secret put ${secretName} -c wrangler.admin.jsonc`;
    }
    return `value isn't JSON (${length} characters). Upload the downloaded key file itself.`;
  }
  if (json.type && json.type !== 'service_account') return `this is a "${String(json.type).slice(0, 30)}" credential, not a service-account key (from Google Cloud → Service accounts → Keys).`;
  for (const field of ['project_id', 'client_email', 'private_key']) {
    if (!json[field]) return `the key has no "${field}". Download a new JSON key for the service account.`;
  }
  return 'project_id has an unexpected format.';
}

const encoder = new TextEncoder();

function pemToDer(pem: string): Uint8Array {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s+/g, '');
  const binary = atob(body);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

export async function signServiceAccountJwt(sa: ServiceAccount, nowSec: number, scope: string): Promise<string> {
  const header = bytesToBase64Url(encoder.encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const claims = bytesToBase64Url(
    encoder.encode(JSON.stringify({ iss: sa.client_email, scope, aud: sa.token_uri, iat: nowSec, exp: nowSec + 3600 })),
  );
  const key = await crypto.subtle.importKey('pkcs8', pemToDer(sa.private_key), { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const signature = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, encoder.encode(`${header}.${claims}`));
  return `${header}.${claims}.${bytesToBase64Url(signature)}`;
}

/** By account and scope: a token for one Google API must never be sent to another. */
const tokenCache = new Map<string, { token: string; expiresAt: number }>();
const cacheKey = (sa: ServiceAccount, scope: string) => `${sa.client_email} ${scope}`;

/** Test hook. */
export function resetGoogleTokenCache(): void {
  tokenCache.clear();
}

/** Google refused the token: the next call signs in again. */
export function forgetGoogleToken(sa: ServiceAccount, scope: string): void {
  tokenCache.delete(cacheKey(sa, scope));
}

export async function googleAccessToken(sa: ServiceAccount, scope: string, fetcher: typeof fetch, now: number): Promise<string> {
  const known = tokenCache.get(cacheKey(sa, scope));
  if (known && known.expiresAt - 5 * 60_000 > now) return known.token;
  const assertion = await signServiceAccountJwt(sa, Math.floor(now / 1000), scope);
  const res = await fetcher(sa.token_uri, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }).toString(),
    signal: AbortSignal.timeout(10_000),
  });
  if (!res.ok) throw new Error(`google oauth ${res.status}`);
  const json = (await res.json()) as { access_token?: string; expires_in?: number };
  if (!json.access_token) throw new Error('google oauth: no access token');
  tokenCache.set(cacheKey(sa, scope), { token: json.access_token, expiresAt: now + (json.expires_in ?? 3600) * 1000 });
  return json.access_token;
}
