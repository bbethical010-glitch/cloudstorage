export class AuthFailure extends Error {
  constructor(message: string, readonly retryable = false) { super(message); }
}

export async function authFetch(url: string, init: RequestInit): Promise<Response> {
  try { return await fetch(url, init); }
  catch {
    throw new AuthFailure('The host could not be reached. Keep the Android host online and retry; your credentials have not been reset.', true);
  }
}

/** Gateway failures are not evidence of an incorrect password. Never echo server bodies. */
export async function authFailure(response: Response): Promise<AuthFailure> {
  if (response.status >= 500) return new AuthFailure(
    `The host or relay is temporarily unavailable (HTTP ${response.status}). Keep the Android host online and retry; your credentials have not been reset.`, true);
  if (response.status === 429) return new AuthFailure('Too many sign-in attempts. Wait a minute and retry.', true);
  let code = '';
  try { code = (await response.json()).error; } catch { /* No trusted error code. */ }
  if (['INVITE_ALREADY_USED', 'INVITE_EXPIRED', 'INVITE_NOT_FOUND', 'INVITE_INVALID_OR_USED'].includes(code)) {
    return new AuthFailure('This invitation is used, expired, or revoked. Ask for a new invite, or choose “Sign in with host credentials” to use your existing account. Your password has not changed.');
  }
  return new AuthFailure(`Authentication failed (HTTP ${response.status}). Check your username and password.`);
}
