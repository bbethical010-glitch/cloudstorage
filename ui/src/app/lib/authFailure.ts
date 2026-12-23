export class AuthFailure extends Error {
  constructor(message: string, readonly retryable = false) { super(message); }
}

/** The same whether the cloud is off, asleep or paused: from here they look alike. */
const UNREACHABLE = "Can't reach your cloud. It may be turned off, or its phone or computer may be asleep. Your password hasn't changed.";

export async function authFetch(url: string, init: RequestInit): Promise<Response> {
  try { return await fetch(url, init); }
  catch {
    throw new AuthFailure(UNREACHABLE, true);
  }
}

/** Gateway failures are not evidence of an incorrect password. Never echo server bodies. */
export async function authFailure(response: Response): Promise<AuthFailure> {
  if (response.status >= 500) {
    console.warn(`Sign-in: HTTP ${response.status}`);
    return new AuthFailure(response.status === 500 ? "Your cloud had a problem. Your password hasn't changed. Try again in a moment." : UNREACHABLE, true);
  }
  if (response.status === 429) return new AuthFailure('Too many tries. Wait a minute, then try again.', true);
  let code = '';
  try { code = (await response.json()).error; } catch { /* No trusted error code. */ }
  if (['INVITE_ALREADY_USED', 'INVITE_EXPIRED', 'INVITE_NOT_FOUND', 'INVITE_INVALID_OR_USED'].includes(code)) {
    return new AuthFailure("This invite was already used or has run out. Ask for a new one, or sign in with a name and password you already have. Your password hasn't changed.");
  }
  return new AuthFailure("Sign-in didn't work. Check your name and password, then try again.");
}
