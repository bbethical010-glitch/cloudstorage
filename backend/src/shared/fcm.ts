import { forgetGoogleToken, googleAccessToken, resetGoogleTokenCache, signServiceAccountJwt as signJwt, type ServiceAccount } from './googleAuth';

export { parseServiceAccount, serviceAccountProblem, type ServiceAccount } from './googleAuth';

/**
 * Firebase Cloud Messaging HTTP v1 from a Worker. Signs in with FCM_SERVICE_ACCOUNT, a JSON key with only the FCM role
 * (see googleAuth.ts).
 */
const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';

export const signServiceAccountJwt = (sa: ServiceAccount, nowSec: number) => signJwt(sa, nowSec, SCOPE);

/** Test hook. */
export const resetFcmTokenCache = resetGoogleTokenCache;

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
    bearer = await googleAccessToken(sa, SCOPE, fetcher, now);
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
      forgetGoogleToken(sa, SCOPE);
      bearer = await googleAccessToken(sa, SCOPE, fetcher, now).catch(() => bearer);
      continue;
    }
    if ((res.status === 429 || res.status >= 500) && attempt === 0) continue;
    return { ok: false, unregistered: false, retryable: res.status === 429 || res.status >= 500, error: code || `fcm ${res.status}` };
  }
  return { ok: false, unregistered: false, retryable: true, error: 'fcm_failed' };
}
