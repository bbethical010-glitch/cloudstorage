import { sha256 } from '@noble/hashes/sha2.js';
import type { FileNode } from '../../app/components/web/console/types';
import { canonicalPath } from '../../app/lib/offline/OfflineContext';

/**
 * Which files this browser already downloaded, so that the same ones needn't come again. A page can't look into the
 * Downloads folder, so this is a list of what was saved, not of what is still there: people are asked, never overruled.
 *
 * Only fingerprints are kept, no names: the list stays after signing out, maybe on somebody else's computer. A file that
 * changed (another size or time) or moved has another fingerprint and is downloaded like a new one.
 */
const KEY = 'enablit.downloaded.v1';
const MOST = 20_000;
const LENGTH = 16;

export interface Downloader { nodeId: string; person: string }

/** Null for what can't be recognised again: folders (their zip is made anew each time), the vault, and files without a time. */
export function fingerprint(who: Downloader, file: FileNode): string | null {
  if (file.isDirectory || !file.lastModified) return null;
  const path = canonicalPath(file.path);
  if (path.split('/').includes('SecureVault')) return null;
  const digest = sha256(new TextEncoder().encode(JSON.stringify([who.nodeId, who.person, path, file.size, file.lastModified])));
  return btoa(String.fromCharCode(...digest.subarray(0, LENGTH * 3 / 4)));
}

function read(): string[] {
  try {
    const kept: unknown = JSON.parse(localStorage.getItem(KEY) ?? '[]');
    return Array.isArray(kept) ? kept.filter(entry => typeof entry === 'string' && entry.length === LENGTH) : [];
  } catch (error) {
    console.warn('[DOWNLOADS] The list of downloaded files could not be read', error);
    return [];
  }
}

export function rememberDownloaded(who: Downloader, file: FileNode): void {
  const mark = fingerprint(who, file);
  if (!mark) return;
  // Read again each time: another tab may have added to it.
  const kept = read().filter(entry => entry !== mark);
  kept.push(mark);
  try { localStorage.setItem(KEY, JSON.stringify(kept.slice(-MOST))); }
  catch (error) { console.warn('[DOWNLOADS] The list of downloaded files could not be kept', error); }
}

/** Those of [files] that were downloaded before, unchanged since. */
export function alreadyDownloaded(who: Downloader, files: readonly FileNode[]): Set<FileNode> {
  const kept = new Set(read());
  return new Set(files.filter(file => { const mark = fingerprint(who, file); return mark !== null && kept.has(mark); }));
}
