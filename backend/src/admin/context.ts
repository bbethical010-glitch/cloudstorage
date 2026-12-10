import type { Context, MiddlewareHandler } from 'hono';
import type { AdminEnv } from '../shared/env';
import { stepUpValid, type AdminSession } from './session';

export type AdminApp = {
  Bindings: AdminEnv;
  Variables: {
    session: AdminSession | null;
    ipHash: string | null;
    accessEmail: string | null;
  };
};

export type AdminContext = Context<AdminApp>;

export function apiError(c: Context, status: 400 | 401 | 403 | 404 | 409 | 410 | 413 | 415 | 429 | 500 | 502 | 503, error: string, message?: string) {
  return c.json({ error, ...(message ? { message } : {}) }, status);
}

export const requireSession: MiddlewareHandler<AdminApp> = async (c, next) => {
  if (!c.get('session')) return apiError(c, 401, 'not_signed_in');
  await next();
};

export const requireStepUp: MiddlewareHandler<AdminApp> = async (c, next) => {
  const session = c.get('session');
  if (!session) return apiError(c, 401, 'not_signed_in');
  if (!stepUpValid(session)) return apiError(c, 403, 'step_up_required', 'Confirm with your passkey to continue.');
  await next();
};

export function actorOf(c: AdminContext): string {
  const session = c.get('session');
  const email = c.get('accessEmail');
  const who = session ? `passkey:${session.passkeyName}` : 'anonymous';
  return email ? `${who} (${email})` : who;
}

export async function readJson<T>(c: AdminContext, maxBytes = 64 * 1024): Promise<T | null> {
  const length = Number(c.req.header('Content-Length') ?? '0');
  if (length > maxBytes) return null;
  const text = await c.req.text();
  if (text.length > maxBytes) return null;
  try {
    return JSON.parse(text) as T;
  } catch {
    return null;
  }
}
