import { browserTransportController, type ControllerFetchOptions } from './p2p/TransportController';
import { lockVault } from './crypto';

export class ApiError extends Error {
  status: number;
  constructor(status: number, statusText: string) {
    super(`HTTP ${status}: ${statusText}`);
    this.name = 'ApiError';
    this.status = status;
  }
}

const SESSION_CRITICAL_ENDPOINTS = [
  '/api/auth/verify',
  '/api/auth/me',
  '/api/files',
  '/api/storage',
  '/api/status'
]

export async function consoleFetch(url: string, options: ControllerFetchOptions = {}): Promise<Response> {
  const token = sessionStorage.getItem('node_session_token');
  const headers = new Headers(options.headers as Record<string, string> || {});

  // An explicitly selected caller token is authoritative. Do not inject a stale
  // global token alongside it and create conflicting sessions during login/reset.
  if (token && token.trim().length > 0 && !headers.has('Authorization') && !headers.has('X-Session-Token')) {
    headers.set('X-Session-Token', token);
  }

  const response = await browserTransportController.fetch(url, {
    ...options,
    headers: Object.fromEntries(headers.entries()),
  });

  if (response.status === 410) {
    // Gone — force session expiry immediately
    lockVault();
    sessionStorage.clear();
    window.dispatchEvent(new CustomEvent('session-expired'));
    return response;
  }

  if (response.status === 401) {
    // Only trigger a global session expiry for session-critical endpoints
    const isSessionCritical = SESSION_CRITICAL_ENDPOINTS.some(path => url.includes(path));
    if (isSessionCritical) {
      const loginTimestamp = Number(sessionStorage.getItem('node_login_timestamp') || '0');
      const timeSinceLogin = Date.now() - loginTimestamp;
      if (timeSinceLogin > 3000) {
        lockVault();
        sessionStorage.clear();
        window.dispatchEvent(new CustomEvent('session-expired'));
      } else {
        // Within grace period after login — do not force logout
        console.warn('[consoleFetch] 401 on critical endpoint within grace period; not logging out');
      }
    }
    // For non-critical endpoints, return the response and let callers handle it gracefully
  } else if (response.status === 507) {
    throw new Error('INSUFFICIENT_STORAGE');
  }

  return response;
}

/** Public capability/auth exchanges must never inherit a console session. */
export async function publicFetch(url: string, options: RequestInit = {}): Promise<Response> {
  const headers = new Headers(options.headers as Record<string, string> || {});
  headers.delete('Authorization');
  headers.delete('X-Session-Token');
  return browserTransportController.fetch(url, {
    ...options,
    credentials: 'omit',
    headers: Object.fromEntries(headers.entries()),
  });
}
