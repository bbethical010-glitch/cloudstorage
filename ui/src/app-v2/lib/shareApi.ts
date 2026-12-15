export interface CreateShareParams {
  folderPath: string;
  role: 'VIEWER' | 'EDITOR' | 'MANAGER';
  password?: string;
  expiry?: string;
  isDirectory?: boolean;
}

export interface ShareApiContext {
  nodeId: string;
  /** The caller owns authenticated transport, node routing, and cancellation. */
  request: (path: string, init: RequestInit) => Promise<Pick<Response, 'ok' | 'status' | 'json'>>;
  signal?: AbortSignal;
  /** Defaults to the current browser origin; use the configured public origin if different. */
  shareOrigin?: string;
}

export interface ShareRecord {
  token: string;
  path: string;
  isDirectory: boolean;
  permission: 'READ_ONLY' | 'READ_WRITE';
  passwordProtected: boolean;
  createdAt: number;
  expiresAt: number;
  shareUrl: string;
}

export class ShareApiError extends Error {}

const capabilityPattern = /^[A-Za-z0-9_-]{43}$/;
export const isShareCapability = (value: unknown): value is string => typeof value === 'string' && capabilityPattern.test(value);
export const isShareNodeId = (value: string) => /^[A-Fa-f0-9]{64}$/.test(value);

export function canonicalSharePath(value: unknown): string {
  if (typeof value !== 'string' || value.length > 4096 || /[\u0000-\u001f\u007f-\u009f]/.test(value)) {
    throw new ShareApiError('Your phone sent a share link this page can’t read. Refresh to try again.');
  }
  const normalized = value.replace(/\\/g, '/');
  if (/^[A-Za-z][A-Za-z0-9+.-]*:/.test(normalized.replace(/^\/+/, ''))) throw new ShareApiError('Invalid share scope.');
  const parts = normalized.split('/').filter(part => part && part !== '.');
  if (parts.includes('..')) throw new ShareApiError('Invalid share scope.');
  return parts.join('/');
}

/** Validate the complete server capability URL; never synthesize or repair it. */
export function validateShareUrl(value: unknown, nodeId: string, origin = window.location.origin): string {
  const invalid = () => new ShareApiError('Your phone didn’t send back a working link. No link was made. Try again.');
  if (typeof value !== 'string' || value.length > 2048 || !isShareNodeId(nodeId)) throw invalid();
  let url: URL;
  try { url = new URL(value); } catch { throw invalid(); }
  if (!['https:', 'http:'].includes(url.protocol) || url.origin !== new URL(origin).origin ||
      url.username || url.password || url.pathname !== '/' || url.search) throw invalid();
  const match = url.hash.match(/^#\/share\/([A-Za-z0-9_-]{43})\?([^#]+)$/);
  if (!match) throw invalid();
  const query = new URLSearchParams(match[2]);
  if (query.getAll('nodeId').length !== 1 || query.get('nodeId') !== nodeId ||
      query.getAll('v').length !== 1 || query.get('v') !== '1' ||
      [...query.keys()].some(key => key !== 'nodeId' && key !== 'v')) throw invalid();
  return value;
}

/** POST NodeShareRoutes' contract and accept only confirmed URL/scope/protection. */
export async function createShare(params: CreateShareParams, context: ShareApiContext): Promise<string> {
  if (!isShareNodeId(context.nodeId)) throw new ShareApiError('Connect to your phone before sharing.');
  const path = canonicalSharePath(params.folderPath);
  const permission = params.role === 'VIEWER' ? 'READ_ONLY' : params.role === 'EDITOR' ? 'READ_WRITE' : null;
  if (!permission) throw new ShareApiError('Public shares support read-only or read-and-upload permission.');
  const expiryHours: Record<string, number> = { '1h': 1, '24h': 24, '7d': 168 };
  const expiresInHours = expiryHours[params.expiry ?? '24h'];
  if (!expiresInHours) throw new ShareApiError('Select a supported share expiration.');
  const passwordProtected = params.password !== undefined;
  if (passwordProtected && (params.password!.length < 8 || params.password!.length > 1024)) {
    throw new ShareApiError('Share passwords must contain 8–1024 characters.');
  }
  let response: Pick<Response, 'ok' | 'status' | 'json'>;
  try {
    response = await context.request('/api/shares', {
      method: 'POST', signal: context.signal,
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ path, permission, expiresInHours, passwordProtected,
        ...(passwordProtected ? { password: params.password } : {}) }),
    });
  } catch {
    throw new ShareApiError('Couldn’t reach your phone, so no link was made. Try again.');
  }
  if (!response.ok) {
    if (response.status === 401) throw new ShareApiError('Your sign-in ended. Sign in again, then share.');
    if (response.status === 403) throw new ShareApiError('You’re not allowed to share that.');
    throw new ShareApiError(`Couldn’t make that link (error ${response.status}). No link was made. Try again.`);
  }
  let data: any;
  try { data = await response.json(); } catch { throw new ShareApiError('Your phone didn’t send back a working link. No link was made. Try again.'); }
  if (!data || typeof data !== 'object' || !isShareCapability(data.token)) throw new ShareApiError('Your phone didn’t send back a working link. No link was made. Try again.');
  const link = validateShareUrl(data.shareUrl, context.nodeId, context.shareOrigin);
  if (new URL(link).hash.split('?')[0] !== `#/share/${data.token}`) throw new ShareApiError('Your phone didn’t send back a working link. No link was made. Try again.');
  if (canonicalSharePath(data.path) !== path || typeof data.isDirectory !== 'boolean' ||
      (params.isDirectory !== undefined && data.isDirectory !== params.isDirectory) ||
      data.permission !== permission || data.passwordProtected !== passwordProtected) {
    throw new ShareApiError('Your phone didn’t confirm the link’s settings, so it wasn’t made. Try again.');
  }
  if (!Number.isSafeInteger(data.createdAt) || data.createdAt < 0 || !Number.isSafeInteger(data.expiresAt) ||
      data.expiresAt <= Date.now() || data.expiresAt - data.createdAt !== expiresInHours * 3_600_000) {
    throw new ShareApiError('Your phone didn’t confirm when the link runs out, so it wasn’t made. Try again.');
  }
  if (context.signal?.aborted) throw new ShareApiError('Share creation was interrupted. No link was confirmed.');
  return link;
}

function validateShareRecord(value: unknown, context: ShareApiContext): ShareRecord {
  if (!value || typeof value !== 'object') throw new ShareApiError('Your phone sent a share link this page can’t read. Refresh to try again.');
  const record = value as Partial<ShareRecord>;
  if (!isShareCapability(record.token) || typeof record.isDirectory !== 'boolean' ||
      !['READ_ONLY', 'READ_WRITE'].includes(record.permission || '') || typeof record.passwordProtected !== 'boolean' ||
       typeof record.createdAt !== 'number' || typeof record.expiresAt !== 'number' ||
       !Number.isSafeInteger(record.createdAt) || !Number.isSafeInteger(record.expiresAt) ||
       record.createdAt < 0 || record.expiresAt <= Date.now() || record.expiresAt <= record.createdAt ||
       record.expiresAt - record.createdAt > 720 * 3_600_000 || typeof record.path !== 'string') {
      throw new ShareApiError('Your phone sent a share link this page can’t read. Refresh to try again.');
  }
  const createdAt = record.createdAt;
  const expiresAt = record.expiresAt;
  const path = canonicalSharePath(record.path);
  const shareUrl = validateShareUrl(record.shareUrl, context.nodeId, context.shareOrigin);
  if (new URL(shareUrl).hash.split('?')[0] !== `#/share/${record.token}`) {
    throw new ShareApiError('Your phone sent a share link this page can’t read. Refresh to try again.');
  }
  return {
    token: record.token,
    path,
    isDirectory: record.isDirectory,
    permission: record.permission as ShareRecord['permission'],
    passwordProtected: record.passwordProtected,
    createdAt,
    expiresAt,
    shareUrl,
  };
}

export async function listShares(context: ShareApiContext): Promise<ShareRecord[]> {
  let response: Pick<Response, 'ok' | 'status' | 'json'>;
  try {
    response = await context.request('/api/shares', { method: 'GET', signal: context.signal });
  } catch {
    throw new ShareApiError('Couldn’t reach your phone to load your share links. Try again.');
  }
  if (!response.ok) {
    if (response.status === 401) throw new ShareApiError('Your sign-in ended. Sign in again to see your share links.');
    if (response.status === 403) throw new ShareApiError('Only the owner and managers can see share links.');
    throw new ShareApiError(`Couldn’t load your share links (error ${response.status}). Try again.`);
  }
  let data: any;
  try { data = await response.json(); } catch { throw new ShareApiError('Your phone sent a list of links this page can’t read. Refresh to try again.'); }
  if (!data || !Array.isArray(data.shares)) throw new ShareApiError('Your phone sent a list of links this page can’t read. Refresh to try again.');
  return data.shares.map((record: unknown) => validateShareRecord(record, context));
}

export async function revokeShare(token: string, context: ShareApiContext): Promise<void> {
  if (!isShareCapability(token)) throw new ShareApiError('The selected share token is invalid.');
  let response: Pick<Response, 'ok' | 'status' | 'json'>;
  try {
    response = await context.request(`/api/shares/${encodeURIComponent(token)}`, {
      method: 'DELETE', signal: context.signal,
    });
  } catch {
    throw new ShareApiError('Couldn’t reach your phone to stop that link. Try again.');
  }
  if (response.ok) return;
  if (response.status === 404 || response.status === 410) throw new ShareApiError('That link already ran out or was stopped.');
  if (response.status === 401) throw new ShareApiError('Your sign-in ended. Sign in again, then stop the link.');
  if (response.status === 403) throw new ShareApiError('Only the owner and managers can stop share links.');
  throw new ShareApiError(`Couldn’t stop that link (error ${response.status}). Try again.`);
}
