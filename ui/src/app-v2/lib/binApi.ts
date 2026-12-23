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

/**
 * Work on a large folder that outlived the request that asked for it. The phone answers such a request with 202 and the
 * work's id, and lists the work here until some minutes after it ends.
 */
export interface BinWork {
  id: string;
  action: string;
  path: string;
  binId: string | null;
  state: 'RUNNING' | 'DONE' | 'FAILED';
  result: string | null;
}

/** [working] is null on a phone app from before it could say. */
export interface BinList { items: BinItem[]; retentionDays: number; working: BinWork[] | null }

type Request = (path: string, init?: RequestInit) => Promise<Pick<Response, 'ok' | 'status' | 'json'>>;

/** [kind] lets the page tell an older phone app (no Bin) and people who can't delete apart from other failures. */
export class BinError extends Error {
  constructor(message: string, readonly kind: 'unsupported' | 'not-allowed' | 'gone' | 'failed') { super(message); }
}

const ID = /^[a-f0-9]{32}$/;
const bad = () => new BinError('Your cloud sent a Bin list this page can’t read. Refresh to try again.', 'failed');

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

function parseWork(value: unknown): BinWork | null {
  if (!value || typeof value !== 'object') return null;
  const work = value as Record<string, unknown>;
  if (typeof work.id !== 'string' || typeof work.action !== 'string' || typeof work.path !== 'string' ||
      !['RUNNING', 'DONE', 'FAILED'].includes(work.state as string)) return null;
  return { id: work.id, action: work.action, path: work.path.replace(/^\/+/, ''), state: work.state as BinWork['state'],
    binId: typeof work.binId === 'string' ? work.binId : null, result: typeof work.result === 'string' ? work.result : null };
}

async function failure(response: Pick<Response, 'status' | 'json'>, action: string): Promise<BinError> {
  const body = await response.json().catch(() => null) as { error?: string } | null;
  if (response.status === 404 && body?.error === 'UNKNOWN_API_ROUTE') {
    return new BinError('Update the Enablit app your cloud runs on to use the Bin. Until then, deleting erases straight away.', 'unsupported');
  }
  if (response.status === 403) return new BinError('Only people who can delete files have a Bin.', 'not-allowed');
  if (response.status === 404) return new BinError('That item isn’t in the Bin any more. Refresh to see what’s left.', 'gone');
  if (response.status === 503) return new BinError(`Your cloud couldn’t ${action} just now. Nothing was changed. Try again.`, 'failed');
  return new BinError(`Couldn’t ${action} (error ${response.status}). Try again.`, 'failed');
}

export async function fetchBin(request: Request): Promise<BinList> {
  const response = await request('/api/bin');
  if (!response.ok) throw await failure(response, 'load the Bin');
  const data = await response.json() as { items?: unknown; retentionDays?: unknown; working?: unknown };
  if (!Array.isArray(data?.items) || data.items.length > 10_000 || !Number.isSafeInteger(data.retentionDays)) throw bad();
  const items = data.items.map(parseItem);
  if (new Set(items.map(item => item.id)).size !== items.length) throw bad();
  const working = Array.isArray(data.working) ? data.working.map(parseWork).filter((work): work is BinWork => work !== null) : null;
  return { items, retentionDays: data.retentionDays as number, working };
}

const POLL_MS = 2_000;
const SLOWEST_POLL_MS = 8_000;
const WAIT_MS = 30 * 60_000;
/** An older phone app can't say whether it is still busy, so this page gives up on it sooner. */
const WAIT_OLDER_APP_MS = 5 * 60_000;

interface Follow {
  /** The id from a 202 answer; null when the connection gave up waiting (504) and nobody knows how the work went. */
  id: string | null;
  matches: (work: BinWork) => boolean;
  /** Whether the drive shows the work as done, asked when the phone lists no such work. */
  isDone: (list: BinList | null) => boolean | Promise<boolean>;
  /** What to tell the person when it failed. */
  failed: string;
  /** True once nobody is waiting any more (signed out, or another phone). */
  abandoned?: () => boolean;
}

/** Waits for work the phone is still doing. Resolves with its result, or rejects with what to tell the person. */
export async function followBinWork(request: Request, follow: Follow): Promise<string | null> {
  const started = Date.now();
  let older = false;
  for (let turn = 0; ; turn++) {
    await new Promise<void>(resolve => setTimeout(resolve, Math.min(SLOWEST_POLL_MS, POLL_MS + turn * 250)));
    if (follow.abandoned?.()) throw new BinError('You signed out before your cloud finished.', 'failed');
    if (Date.now() - started > (older ? WAIT_OLDER_APP_MS : WAIT_MS)) {
      throw new BinError('Your cloud is taking very long over this. Refresh in a while to see whether it finished.', 'failed');
    }
    let list: BinList | null = null;
    try { list = await fetchBin(request); }
    catch (error) {
      if (error instanceof BinError && error.kind === 'not-allowed') throw error;
      // No answer this time: the phone is busy or the connection dropped. The work goes on without this page.
      if (!(error instanceof BinError) || error.kind !== 'unsupported') continue;
    }
    older = !list?.working;
    const work = list?.working?.filter(item => follow.id ? item.id === follow.id : follow.matches(item)).at(-1);
    if (work?.state === 'RUNNING') continue;
    if (work?.state === 'DONE') return work.result;
    if (work?.state === 'FAILED') throw new BinError(follow.failed, 'failed');
    let done = false;
    try { done = await follow.isDone(list); } catch { continue; }
    if (done) return null;
    if (list?.working) throw new BinError(follow.failed, 'failed');
  }
}

/** The id of work the phone is still doing, null when the outcome is unknown, or undefined when the reply is the outcome. */
async function unfinished(response: Pick<Response, 'status' | 'json'>): Promise<string | null | undefined> {
  if (response.status === 504) return null;
  if (response.status !== 202) return undefined;
  const body = await response.json().catch(() => null) as { working?: unknown } | null;
  return typeof body?.working === 'string' ? body.working : null;
}

export async function restoreBinItem(request: Request, item: Pick<BinItem, 'id' | 'originalPath'>): Promise<string> {
  const { id } = item;
  if (!ID.test(id)) throw bad();
  const response = await request(`/api/bin/${id}/restore`, { method: 'POST' });
  const working = await unfinished(response);
  if (working !== undefined) {
    return canonicalPath(await followBinWork(request, { id: working, matches: work => work.action === 'restore' && work.binId === id,
      isDone: list => Boolean(list) && !list!.items.some(entry => entry.id === id), failed: 'Your cloud couldn’t put that back. It is still in the Bin.' })
      ?? item.originalPath);
  }
  if (!response.ok) throw await failure(response, 'put that back');
  const data = await response.json() as { path?: unknown };
  if (typeof data?.path !== 'string') throw bad();
  return canonicalPath(data.path);
}

export async function eraseBinItem(request: Request, id: string): Promise<void> {
  if (!ID.test(id)) throw bad();
  const response = await request(`/api/bin/${id}`, { method: 'DELETE' });
  const working = await unfinished(response);
  if (working !== undefined) {
    await followBinWork(request, { id: working, matches: work => work.action === 'erase' && work.binId === id,
      isDone: list => Boolean(list) && !list!.items.some(entry => entry.id === id), failed: 'Your cloud couldn’t erase that. It is still in the Bin.' });
    return;
  }
  if (!response.ok) throw await failure(response, 'erase that');
}

/** How many items were erased; null when the phone finished without saying. */
export async function emptyBin(request: Request): Promise<number | null> {
  const response = await request('/api/bin/empty', { method: 'POST' });
  const working = await unfinished(response);
  if (working !== undefined) {
    const erased = await followBinWork(request, { id: working, matches: work => work.action === 'empty',
      isDone: list => list?.items.length === 0, failed: 'Your cloud couldn’t empty the Bin. Refresh to see what’s left.' });
    return erased !== null && /^\d+$/.test(erased) ? Number(erased) : null;
  }
  if (!response.ok) throw await failure(response, 'empty the Bin');
  const data = await response.json() as { erased?: unknown };
  if (!Number.isSafeInteger(data?.erased)) throw bad();
  return data.erased as number;
}
