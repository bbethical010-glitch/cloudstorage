import { NODE_NOT_FOUND } from './upload/uploadErrors';

export class AuthFailure extends Error {
  constructor(message: string, readonly retryable = false) { super(message); }
}

/** The same whether the cloud is off, asleep or paused: from here they look alike. */
const UNREACHABLE = "Can't reach your cloud. It may be turned off, or its phone or computer may be asleep. Open Enablit on it to bring your cloud back. Your password hasn't changed.";

export async function authFetch(url: string, init: RequestInit): Promise<Response> {
  try { return await fetch(url, init); }
  catch (failure) {
    console.warn('Sign-in: no answer', failure instanceof Error ? failure.name : '');
    throw new AuthFailure(UNREACHABLE, true);
  }
}

/** Gateway failures are not evidence of an incorrect password. Never echo server bodies. */
export async function authFailure(response: Response): Promise<AuthFailure> {
  console.warn(`Sign-in: HTTP ${response.status}`);
  if (response.status >= 500) {
    return new AuthFailure(response.status === 500 ? "Your cloud had a problem. Your password hasn't changed. Try again in a moment." : UNREACHABLE, true);
  }
  if (response.status === 429) return new AuthFailure('Too many tries. Wait a minute, then try again.', true);
  let code = '';
  try { code = (await response.json()).error; } catch { /* No trusted error code. */ }
  // The relay doesn't know this cloud, for now or because it is off. The sign-in itself was never judged, so it is kept.
  if (code === NODE_NOT_FOUND) return new AuthFailure(UNREACHABLE, true);
  if (['INVITE_ALREADY_USED', 'INVITE_EXPIRED', 'INVITE_NOT_FOUND', 'INVITE_INVALID_OR_USED'].includes(code)) {
    return new AuthFailure("This invite was already used or has run out. Ask for a new one, or sign in with a name and password you already have. Your password hasn't changed.");
  }
  // The operator blocked this cloud: Enablit online answers for it, so neither the password nor the cloud is to blame.
  if (code === 'node_blocked') return new AuthFailure("This cloud can't go online right now. If it's yours, the Enablit app says why. Your password hasn't changed.", true);
  if (response.status !== 401) return new AuthFailure("Your cloud didn't accept this. Try again in a moment. Your password hasn't changed.");
  return new AuthFailure("Sign-in didn't work. Check your name and password, then try again.");
}
