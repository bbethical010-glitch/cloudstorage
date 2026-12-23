import { canonicalPath } from '../../app/lib/offline/OfflineContext';
import { NODE_NOT_FOUND } from '../../app/lib/upload/uploadErrors';

/** A favorite or recent file as the phone reports it. Paths are storage-relative without a leading slash. */
export interface LibraryItem {
  path: string;
  name: string;
  isDirectory: boolean;
  size: number;
  modifiedAt: number;
  /** Favorites only: false when the starred item was moved or deleted on the phone. */
  exists?: boolean;
  addedAt?: number;
}

type Request = (path: string, init?: RequestInit) => Promise<Pick<Response, 'ok' | 'status' | 'json'>>;

export class LibraryError extends Error {
  constructor(message: string, readonly status?: number) { super(message); }
}

const bad = () => new LibraryError('Your cloud sent a list this page can’t read. Refresh to try again.');

function parseItem(value: unknown, favorites: boolean): LibraryItem {
  if (!value || typeof value !== 'object') throw bad();
  const item = value as Record<string, unknown>;
  if (typeof item.path !== 'string' || typeof item.name !== 'string' || !item.name || typeof item.isDirectory !== 'boolean' ||
      !Number.isSafeInteger(item.size) || (item.size as number) < 0 ||
      !Number.isSafeInteger(item.modifiedAt) || (item.modifiedAt as number) < 0) throw bad();
  let path: string;
  try { path = canonicalPath(item.path); } catch { throw bad(); }
  if (!path) throw bad();
  const parsed: LibraryItem = { path, name: item.name, isDirectory: item.isDirectory, size: item.size as number, modifiedAt: item.modifiedAt as number };
  if (favorites) {
    if (typeof item.exists !== 'boolean' || !Number.isSafeInteger(item.addedAt)) throw bad();
    parsed.exists = item.exists;
    parsed.addedAt = item.addedAt as number;
  }
  return parsed;
}

async function readList(request: Request, url: string, favorites: boolean): Promise<LibraryItem[]> {
  const response = await request(url);
  if (response.status === 404) throw new LibraryError('Update the Enablit app your cloud runs on to use this page.', 404);
  if (response.status === 503 && (await response.json().catch(() => null))?.error === NODE_NOT_FOUND) {
    throw new LibraryError('Can’t reach your cloud right now. If it’s on, it connects again by itself within two minutes. Try again then.', 503);
  }
  if (response.status === 503) throw new LibraryError('Your cloud is still getting your files ready. Try again in a minute.', 503);
  if (!response.ok) throw new LibraryError(`Couldn’t load this list (error ${response.status}). Try again.`, response.status);
  const data = await response.json() as { items?: unknown };
  if (!Array.isArray(data?.items) || data.items.length > 500) throw bad();
  const items = data.items.map(item => parseItem(item, favorites));
  if (new Set(items.map(item => item.path)).size !== items.length) throw bad();
  return items;
}

export const fetchFavorites = (request: Request) => readList(request, '/api/favorites', true);
export const fetchRecent = (request: Request, limit = 50) => readList(request, `/api/recent?limit=${Math.min(200, Math.max(1, Math.floor(limit)))}`, false);

async function setFavorite(request: Request, path: string, favorite: boolean): Promise<void> {
  const canonical = canonicalPath(path);
  if (!canonical) throw new LibraryError('Your main folder can’t be a favorite.');
  const response = await request(`/api/favorites?${new URLSearchParams({ path: canonical })}`, { method: favorite ? 'POST' : 'DELETE' });
  if (response.ok) return;
  if (response.status === 404) {
    // An older phone app has no favorites route at all; tell that apart from an item that is gone.
    const body = await response.json().catch(() => null) as { error?: string } | null;
    throw new LibraryError(body?.error === 'UNKNOWN_API_ROUTE' || !favorite
      ? 'Update the Enablit app your cloud runs on to use favorites.'
      : 'That item isn’t on your drive any more.', 404);
  }
  if (response.status === 409) throw new LibraryError('You have the most favorites allowed (500). Remove some first.', 409);
  if (response.status === 403) throw new LibraryError('You can’t star items in that folder.', 403);
  throw new LibraryError(`Couldn’t change that favorite (error ${response.status}). Try again.`, response.status);
}

export const addFavorite = (request: Request, path: string) => setFavorite(request, path, true);
export const removeFavorite = (request: Request, path: string) => setFavorite(request, path, false);

/** The folder that contains [path] ('' for the main folder), for opening an item where it lives. */
export function parentOf(path: string): string {
  const canonical = canonicalPath(path);
  return canonical.includes('/') ? canonical.slice(0, canonical.lastIndexOf('/')) : '';
}
