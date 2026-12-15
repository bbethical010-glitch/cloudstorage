export interface QueueScope {
  origin: string;
  nodeId: string;
  profileId: string;
  sessionHash: string;
  storageId: string;
}

export interface OfflineContext {
  scope: QueueScope;
  expiresAt: number;
  permissions: string[];
}

const CACHE_KEY = 'offline_verified_context_v1';

export function canonicalPath(raw: string): string {
  if (typeof raw !== 'string' || raw.length > 4096 || /[\u0000-\u001f\u007f-\u009f]/.test(raw)) throw new Error('Invalid storage-relative path.');
  const value = raw.replace(/\\/g, '/');
  if (/^[a-z][a-z0-9+.-]*:/i.test(value.replace(/^\/+/, ''))) throw new Error('External paths cannot be queued.');
  const parts = value.split('/').filter(part => part && part !== '.');
  if (parts.includes('..')) throw new Error('Parent traversal cannot be queued.');
  return parts.join('/');
}

export function childPath(parent: string, name: string): string {
  if (!name?.trim() || /[\\/\u0000-\u001f\u007f-\u009f]/.test(name) || name === '.' || name === '..') throw new Error('Invalid child filename.');
  return canonicalPath([canonicalPath(parent), name].filter(Boolean).join('/'));
}

export function relayOrigin(baseUrl: string): string {
  const url = new URL(baseUrl || location.origin, location.origin);
  if (url.username || url.password || url.search || url.hash || !['https:', 'http:'].includes(url.protocol) ||
    (url.protocol === 'http:' && !['localhost', '127.0.0.1', '[::1]'].includes(url.hostname))) {
    throw new Error('Offline work requires HTTPS or an explicit loopback host.');
  }
  return url.origin;
}

export function validScope(scope: QueueScope | undefined): scope is QueueScope {
  return !!scope && typeof scope.origin === 'string' && relayOrigin(scope.origin) === scope.origin &&
    /^[A-Za-z0-9_-]{1,128}$/.test(scope.nodeId) && typeof scope.profileId === 'string' && scope.profileId.length > 0 && scope.profileId.length <= 256 &&
    typeof scope.sessionHash === 'string' && scope.sessionHash.length > 0 && scope.sessionHash.length <= 128 &&
    /^[A-Za-z0-9_-]{1,128}$/.test(scope.storageId);
}

export function sameOwner(left: QueueScope, right: QueueScope): boolean {
  return left.origin === right.origin && left.nodeId === right.nodeId && left.profileId === right.profileId && left.sessionHash === right.sessionHash;
}
export function sameScope(left: QueueScope, right: QueueScope): boolean { return sameOwner(left, right) && left.storageId === right.storageId; }

export async function sha256(blob: Blob): Promise<string> {
  const hash = await crypto.subtle.digest('SHA-256', await blob.arrayBuffer());
  return [...new Uint8Array(hash)].map(value => value.toString(16).padStart(2, '0')).join('');
}

export async function tokenDigest(token: string): Promise<string> {
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(token)));
  return btoa(String.fromCharCode(...digest)); // Same representation as NodeSecurity.hashToken.
}

function credential(headers: Headers): string {
  const auth = headers.get('Authorization');
  const alternate = headers.get('X-Session-Token');
  const match = auth?.match(/^Bearer\s+(\S+)$/i);
  if ((auth && !match) || (match && alternate && match[1] !== alternate)) throw new Error('Ambiguous session credentials.');
  const token = match?.[1] ?? alternate;
  if (!token?.trim()) throw new Error('Sign in before queuing work.');
  return token;
}

/** Captures headers once; every boundary also checks the current caller has not switched identity. */
export async function boundHeaders(scope: QueueScope, getHeaders: () => Record<string, string>): Promise<Record<string, string>> {
  const headers = new Headers(getHeaders());
  const node = headers.get('X-Node-Id')?.toUpperCase();
  const token = credential(headers);
  if (node !== scope.nodeId || await tokenDigest(token) !== scope.sessionHash) throw new Error('Session or node changed. Work remains bound to its original identity.');
  const current = new Headers(getHeaders());
  if (current.get('X-Node-Id')?.toUpperCase() !== node || credential(current) !== token) throw new Error('Identity changed during validation.');
  return { 'X-Node-Id': node, Authorization: `Bearer ${token}`, 'X-Storage-Context': scope.storageId };
}

async function captureContext(baseUrl: string, getHeaders: () => Record<string, string>, endpoint: string, requiredPermission: string, signal?: AbortSignal): Promise<OfflineContext> {
  const origin = relayOrigin(baseUrl);
  const headers = new Headers(getHeaders());
  const token = credential(headers);
  const nodeId = headers.get('X-Node-Id')?.toUpperCase();
  if (!nodeId) throw new Error('Select an explicit node before queuing work.');
  const response = await fetch(`${origin}${endpoint}`, { headers: Object.fromEntries(headers), signal, cache: 'no-store', credentials: 'omit' });
  if (!response.ok) throw new Error(`Your phone couldn’t get ready for offline changes (error ${response.status}). Sign in again, then try again.`);
  const data = await response.json();
  const scope = { origin, nodeId, profileId: data.profileId, sessionHash: data.sessionHash, storageId: data.storageId };
  if (data.version !== 1 || data.nodeId !== nodeId || !validScope(scope) || data.sessionHash !== await tokenDigest(token) ||
    !Number.isSafeInteger(data.expiresAt) || data.expiresAt <= Date.now() || !Array.isArray(data.permissions) ||
    !data.permissions.every((item: unknown) => typeof item === 'string') || !data.permissions.includes(requiredPermission)) {
    throw new Error('The host did not return a valid versioned upload identity. No work was rebound.');
  }
  await boundHeaders(scope, getHeaders);
  const context = { scope, expiresAt: data.expiresAt, permissions: data.permissions };
  return context;
}

export async function captureOfflineContext(baseUrl: string, getHeaders: () => Record<string, string>, signal?: AbortSignal): Promise<OfflineContext> {
  const context = await captureContext(baseUrl, getHeaders, '/api/offline/context', 'BROWSE', signal);
  sessionStorage.setItem(CACHE_KEY, JSON.stringify(context));
  return context;
}

/** Versioned upload authority is read from the upload contract, not the offline queue cache. */
export function captureUploadContext(baseUrl: string, getHeaders: () => Record<string, string>, signal?: AbortSignal): Promise<OfflineContext> {
  return captureContext(baseUrl, getHeaders, '/api/uploads/v1/context', 'UPLOAD', signal);
}

/** Previously verified context permits local queueing offline, never authorizes network replay. */
export async function cachedOfflineContext(baseUrl: string, getHeaders: () => Record<string, string>): Promise<OfflineContext | null> {
  try {
    const context = JSON.parse(sessionStorage.getItem(CACHE_KEY) ?? 'null') as OfflineContext;
    if (!context || !validScope(context.scope) || context.scope.origin !== relayOrigin(baseUrl) || context.expiresAt <= Date.now() ||
      !Array.isArray(context.permissions)) return null;
    await boundHeaders(context.scope, getHeaders);
    return context;
  } catch { return null; }
}
