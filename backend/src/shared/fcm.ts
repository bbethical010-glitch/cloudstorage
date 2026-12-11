import { bytesToBase64Url } from './crypto';

/**
 * Firebase Cloud Messaging HTTP v1 from a Worker, without the Admin SDK (which doesn't run on Workers).
 * The service account (FCM_SERVICE_ACCOUNT, a JSON key with only the FCM role) signs an RS256 JWT that
 * is exchanged for a short-lived OAuth access token, cached until shortly before it expires.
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
export function serviceAccountProblem(raw: string | undefined): string | null {
  if (!raw) return 'not set';
  if (parseServiceAccount(raw)) return null;
  const length = raw.length;
  let json: Record<string, unknown>;
  try {
    json = JSON.parse(raw);
  } catch {
    const trimmed = raw.trim();
    if (trimmed.startsWith('{') && !trimmed.endsWith('}')) {
      return `value is cut off (${length} characters). It was probably pasted into the prompt, which keeps only the first line; pipe the file instead: cat key.json | npx wrangler secret put FCM_SERVICE_ACCOUNT -c wrangler.admin.jsonc`;
    }
    return `value isn't JSON (${length} characters). Upload the downloaded key file itself.`;
  }
  if (json.type && json.type !== 'service_account') return `this is a "${String(json.type).slice(0, 30)}" credential, not a service-account key (from Google Cloud → Service accounts → Keys).`;
  for (const field of ['project_id', 'client_email', 'private_key']) {
    if (!json[field]) return `the key has no "${field}". Download a new JSON key for the service account.`;
  }
  return 'project_id has an unexpected format.';
}

const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';
const encoder = new TextEncoder();

function pemToDer(pem: string): Uint8Array {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s+/g, '');
  const binary = atob(body);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

export async function signServiceAccountJwt(sa: ServiceAccount, nowSec: number): Promise<string> {
  const header = bytesToBase64Url(encoder.encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const claims = bytesToBase64Url(
    encoder.encode(JSON.stringify({ iss: sa.client_email, scope: SCOPE, aud: sa.token_uri, iat: nowSec, exp: nowSec + 3600 })),
  );
  const key = await crypto.subtle.importKey('pkcs8', pemToDer(sa.private_key), { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const signature = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, encoder.encode(`${header}.${claims}`));
  return `${header}.${claims}.${bytesToBase64Url(signature)}`;
}

let tokenCache: { email: string; token: string; expiresAt: number } | null = null;

/** Test hook. */
export function resetFcmTokenCache(): void {
  tokenCache = null;
}

async function accessToken(sa: ServiceAccount, fetcher: typeof fetch, now: number): Promise<string> {
  if (tokenCache && tokenCache.email === sa.client_email && tokenCache.expiresAt - 5 * 60_000 > now) return tokenCache.token;
  const assertion = await signServiceAccountJwt(sa, Math.floor(now / 1000));
  const res = await fetcher(sa.token_uri, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }).toString(),
    signal: AbortSignal.timeout(10_000),
  });
  if (!res.ok) throw new Error(`google oauth ${res.status}`);
  const json = (await res.json()) as { access_token?: string; expires_in?: number };
  if (!json.access_token) throw new Error('google oauth: no access token');
  tokenCache = { email: sa.client_email, token: json.access_token, expiresAt: now + (json.expires_in ?? 3600) * 1000 };
  return json.access_token;
}

export interface PushMessage {
  title: string;
  body: string;
  /** Small string map delivered to the app (e.g. kind). */
  data?: Record<string, string>;
  /** Android channel: 'cloud_status' (alerts) or 'announcements' (operator messages). */
  channelId?: 'cloud_status' | 'announcements';
  /** FCM delivery priority. Use 'high' only for time-critical alerts. */
  priority?: 'normal' | 'high';
}

export type PushResult =
  | { ok: true }
  | { ok: false; unregistered: boolean; retryable: boolean; error: string };

/** Sends one notification. `unregistered` means the token is dead and should be deleted. */
export async function sendPush(
  sa: ServiceAccount,
  token: string,
  message: PushMessage,
  fetcher: typeof fetch = fetch,
  now = Date.now(),
): Promise<PushResult> {
  let bearer: string;
  try {
    bearer = await accessToken(sa, fetcher, now);
  } catch (e) {
    return { ok: false, unregistered: false, retryable: true, error: e instanceof Error ? e.message : 'oauth_failed' };
  }
  const payload = {
    message: {
      token,
      notification: { title: message.title, body: message.body },
      data: message.data ?? {},
      android: {
        priority: message.priority === 'normal' ? 'NORMAL' : 'HIGH',
        ttl: message.priority === 'normal' ? '86400s' : '3600s',
        notification: { channel_id: message.channelId ?? 'cloud_status', tag: message.data?.tag ?? message.data?.kind ?? 'control' },
      },
    },
  };
  const url = `https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`;
  for (let attempt = 0; attempt < 2; attempt++) {
    let res: Response;
    try {
      res = await fetcher(url, {
        method: 'POST',
        headers: { authorization: `Bearer ${bearer}`, 'content-type': 'application/json' },
        body: JSON.stringify(payload),
        signal: AbortSignal.timeout(10_000),
      });
    } catch {
      if (attempt === 0) continue;
      return { ok: false, unregistered: false, retryable: true, error: 'fcm_unreachable' };
    }
    if (res.ok) return { ok: true };
    const text = await res.text();
    let code = '';
    try {
      const err = (JSON.parse(text) as { error?: { status?: string; details?: { errorCode?: string }[] } }).error;
      code = err?.details?.find((d) => d.errorCode)?.errorCode ?? err?.status ?? '';
    } catch {
      code = '';
    }
    const unregistered = res.status === 404 || code === 'UNREGISTERED' || code === 'SENDER_ID_MISMATCH';
    if (unregistered) return { ok: false, unregistered: true, retryable: false, error: code || `fcm ${res.status}` };
    if (res.status === 401 && attempt === 0) {
      tokenCache = null;
      bearer = await accessToken(sa, fetcher, now).catch(() => bearer);
      continue;
    }
    if ((res.status === 429 || res.status >= 500) && attempt === 0) continue;
    return { ok: false, unregistered: false, retryable: res.status === 429 || res.status >= 500, error: code || `fcm ${res.status}` };
  }
  return { ok: false, unregistered: false, retryable: true, error: 'fcm_failed' };
}
