import { canonicalPath } from '../../app/lib/offline/OfflineContext';

/** One item in the phone's Bin (see NodeBinRoutes on the phone). */
export interface BinItem {
  id: string;
  name: string;
  /** Where it was, storage-relative; Restore puts it back there. */
  originalPath: string;
  isDirectory: boolean;
  size: number;
  deletedAt: number;
  expiresAt: number;
  /** Who deleted it; only the owner sees this. */
  deletedBy: string | null;
}

export interface BinList { items: BinItem[]; retentionDays: number }

type Request = (path: string, init?: RequestInit) => Promise<Pick<Response, 'ok' | 'status' | 'json'>>;

/** [kind] lets the page tell an older phone app (no Bin) and people who can't delete apart from other failures. */
export class BinError extends Error {
  constructor(message: string, readonly kind: 'unsupported' | 'not-allowed' | 'gone' | 'failed') { super(message); }
}

const ID = /^[a-f0-9]{32}$/;
const bad = () => new BinError('Your phone sent a Bin list this page can’t read. Refresh to try again.', 'failed');

function parseItem(value: unknown): BinItem {
  if (!value || typeof value !== 'object') throw bad();
  const item = value as Record<string, unknown>;
  if (typeof item.id !== 'string' || !ID.test(item.id) || typeof item.name !== 'string' || !item.name ||
      typeof item.originalPath !== 'string' || typeof item.isDirectory !== 'boolean' ||
      !Number.isSafeInteger(item.size) || (item.size as number) < 0 ||
      !Number.isSafeInteger(item.deletedAt) || !Number.isSafeInteger(item.expiresAt) || (item.expiresAt as number) < (item.deletedAt as number) ||
      (item.deletedBy !== null && item.deletedBy !== undefined && typeof item.deletedBy !== 'string')) throw bad();
  let originalPath: string;
  try { originalPath = canonicalPath(item.originalPath); } catch { throw bad(); }
  if (!originalPath) throw bad();
  return {
    id: item.id, name: item.name, originalPath, isDirectory: item.isDirectory, size: item.size as number,
    deletedAt: item.deletedAt as number, expiresAt: item.expiresAt as number, deletedBy: (item.deletedBy as string | null | undefined) ?? null,
  };
}

async function failure(response: Pick<Response, 'status' | 'json'>, action: string): Promise<BinError> {
  const body = await response.json().catch(() => null) as { error?: string } | null;
  if (response.status === 404 && body?.error === 'UNKNOWN_API_ROUTE') {
    return new BinError('Update the Enablit app on your phone to use the Bin. Until then, deleting erases straight away.', 'unsupported');
  }
  if (response.status === 403) return new BinError('Only people who can delete files have a Bin.', 'not-allowed');
  if (response.status === 404) return new BinError('That item isn’t in the Bin any more. Refresh to see what’s left.', 'gone');
  if (response.status === 503) return new BinError(`Your phone couldn’t ${action} just now. Nothing was changed. Try again.`, 'failed');
  return new BinError(`Couldn’t ${action} (error ${response.status}). Try again.`, 'failed');
}

export async function fetchBin(request: Request): Promise<BinList> {
  const response = await request('/api/bin');
  if (!response.ok) throw await failure(response, 'load the Bin');
  const data = await response.json() as { items?: unknown; retentionDays?: unknown };
  if (!Array.isArray(data?.items) || data.items.length > 10_000 || !Number.isSafeInteger(data.retentionDays)) throw bad();
  const items = data.items.map(parseItem);
  if (new Set(items.map(item => item.id)).size !== items.length) throw bad();
  return { items, retentionDays: data.retentionDays as number };
}

export async function restoreBinItem(request: Request, id: string): Promise<string> {
  if (!ID.test(id)) throw bad();
  const response = await request(`/api/bin/${id}/restore`, { method: 'POST' });
  if (!response.ok) throw await failure(response, 'put that back');
  const data = await response.json() as { path?: unknown };
  if (typeof data?.path !== 'string') throw bad();
  return canonicalPath(data.path);
}

export async function eraseBinItem(request: Request, id: string): Promise<void> {
  if (!ID.test(id)) throw bad();
  const response = await request(`/api/bin/${id}`, { method: 'DELETE' });
  if (!response.ok) throw await failure(response, 'erase that');
}

export async function emptyBin(request: Request): Promise<number> {
  const response = await request('/api/bin/empty', { method: 'POST' });
  if (!response.ok) throw await failure(response, 'empty the Bin');
  const data = await response.json() as { erased?: unknown };
  if (!Number.isSafeInteger(data?.erased)) throw bad();
  return data.erased as number;
}
