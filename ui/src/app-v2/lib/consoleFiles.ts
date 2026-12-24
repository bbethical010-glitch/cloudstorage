import type { FileNode } from '../../app/components/web/console/types';
import { canonicalPath, childPath } from '../../app/lib/offline/OfflineContext';
import { decryptFilename, getVaultKey } from '../../app/lib/crypto';
import { driveProblemIn, driveProblemOf } from '../../app/lib/driveProblems';
import { sha256 } from '@noble/hashes/sha2.js';
import type { DiskSpool } from './diskSpool';

type Request = (path: string, init?: RequestInit) => Promise<Response>;

/** Items asked for per page, and the most a folder may hold here. Large drives come first (CLAUDE.md core strategy). */
export const LISTING_PAGE_SIZE = 500;
export const LISTING_MAX_ITEMS = 200_000;

/** The phone's storage gave no usable answer about a folder. Never shown as an empty folder. */
export const STORAGE_SILENT_TITLE = "Can't show this folder right now";
export const STORAGE_SILENT = "Your drive isn't answering. That doesn't mean the folder is empty. Try again in a moment.";

/** A clearer title than the usual one for what a message says about the storage. */
export const storageTitle = (message?: string | null): string | undefined =>
  message === STORAGE_SILENT ? STORAGE_SILENT_TITLE : driveProblemIn(message)?.title;

/** Whether a reply is the phone's STORAGE_NOT_ANSWERING; leaves the reply readable for others. */
export async function storageIsSilent(response: Response): Promise<boolean> {
  if (response.status !== 503) return false;
  const body = await response.clone().json().catch(() => null);
  return body?.error === 'STORAGE_NOT_ANSWERING' || body?.error === 'SHARE_STORAGE_UNAVAILABLE';
}

/**
 * Consume complete, bounded host pagination; malformed data is not an empty folder. [onPage] gets everything so far
 * after each page (never for SecureVault, whose names are decrypted at the end), so a large folder shows its first
 * files at once instead of after every page has arrived. Once [wanted] says no (the person went to another folder), the
 * rest is not asked for, so the phone works only on the folder being looked at.
 */
export async function listConsoleFiles(path: string, request: Request,
  onPage?: (soFar: readonly FileNode[], total: number) => void, wanted: () => boolean = () => true): Promise<FileNode[]> {
  const directory = canonicalPath(path);
  const items: FileNode[] = [];
  const seen = new Set<string>();
  let total: number | undefined;
  for (;;) {
    if (!wanted()) throw new Error('This folder is no longer open.');
    const query = new URLSearchParams({ path: path || '/', offset: String(items.length), limit: String(LISTING_PAGE_SIZE) });
    const response = await request(`/api/files?${query}`);
    if (await storageIsSilent(response)) throw new Error(STORAGE_SILENT);
    const drive = await driveProblemOf(response);
    if (drive) throw new Error(drive.message);
    if (!response.ok) throw new Error(`Could not load this folder (HTTP ${response.status}). Try again.`);
    const data = await response.json();
    const page = data?.items ?? data?.files;
    if (!Array.isArray(page) || page.length > LISTING_PAGE_SIZE || !Number.isSafeInteger(data.total) || data.total < 0 || data.total > LISTING_MAX_ITEMS ||
        typeof data.hasMore !== 'boolean' || (data.offset !== undefined && data.offset !== items.length) ||
        (data.path !== undefined && canonicalPath(data.path) !== directory) || (total !== undefined && total !== data.total)) {
      throw new Error('The host returned an invalid or changed folder listing. Refresh this folder.');
    }
    total = data.total;
    for (const item of page) {
      if (!item || typeof item.id !== 'string' || !item.id || typeof item.name !== 'string' ||
          typeof item.path !== 'string' || canonicalPath(item.path) !== childPath(directory, item.name) ||
          typeof item.isDirectory !== 'boolean' || !Number.isSafeInteger(item.size) || item.size < 0 ||
          !Number.isSafeInteger(item.lastModified) || item.lastModified < 0 || seen.has(canonicalPath(item.path))) {
        throw new Error('The host returned invalid or duplicate file metadata. Refresh this folder.');
      }
      seen.add(canonicalPath(item.path));
      items.push(item);
    }
    if (items.length > total! || (data.hasMore && (!page.length || items.length >= total!)) ||
        (!data.hasMore && items.length !== total)) throw new Error('The host returned incomplete folder pagination. Refresh this folder.');
    if (!data.hasMore) break;
    if (onPage && !directory.split('/').includes('SecureVault')) onPage(items.slice(), total!);
  }
  // SecureVault is turned off for now (owner decision 2026-12-22): a SecureVault folder an older app made stays on the
  // drive, untouched, but is not listed. The vault code below still guards it if it is reached directly.
  if (directory === '') return items.filter(item => !(item.isDirectory && item.name === 'SecureVault'));
  if (directory.split('/').includes('SecureVault')) {
    const key = await getVaultKey();
    if (!key) throw new Error('Encrypted vault is locked. Unlock it before browsing.');
    return Promise.all(items.map(async item => ({ ...item, originalName: item.name, name: await decryptFilename(key, item.name) })));
  }
  return items;
}

/** Bounded HTTP download: a denial/truncated body never becomes an attachment. */
export interface DownloadReadOptions {
  signal?: AbortSignal;
  expectedSha256?: string;
  expectedBytes?: number;
  onVerifying?: () => void;
  onVerified?: (actualSha256: string, bytes: number) => void;
  /** Where a download that is too large for memory goes. Without it such a download is refused. */
  openSpool?: () => Promise<DiskSpool>;
}

function expectedHashFromHeaders(response: Response): string | undefined {
  const direct = response.headers.get('X-Content-Sha256') || response.headers.get('X-File-Sha256');
  if (direct) return direct.toLowerCase();
  const digest = response.headers.get('Digest')?.match(/(?:^|,)\s*sha-256=([^,\s]+)/i)?.[1];
  if (!digest) return undefined;
  try {
    return [...new Uint8Array(atob(digest).split('').map(char => char.charCodeAt(0)))].map(byte => byte.toString(16).padStart(2, '0')).join('');
  } catch { throw new Error('Download hash metadata was invalid. No file was saved.'); }
}

/** What a page keeps in memory for one download. More goes to the disk, if the caller allows it. */
export const MEMORY_DOWNLOAD_BYTES = 64 * 1024 * 1024;

export async function readConsoleDownload(response: Response, onProgress: (bytes: number) => void, options: DownloadReadOptions = {}): Promise<Blob> {
  options.signal?.throwIfAborted();
  if (!response.ok) throw new Error(`Download failed (HTTP ${response.status}). No file was saved.`);
  const maxBytes = options.openSpool ? Number.MAX_SAFE_INTEGER : MEMORY_DOWNLOAD_BYTES;
  const length = response.headers.get('Content-Length');
  const declared = length === null ? undefined : Number(length);
  const expected = declared ?? options.expectedBytes;
  if (options.expectedBytes !== undefined && (!Number.isSafeInteger(options.expectedBytes) || options.expectedBytes < 0 || options.expectedBytes > maxBytes)) {
    await response.body?.cancel();
    throw new Error('The file declares an unsupported size. No file was saved.');
  }
  if (declared !== undefined && options.expectedBytes !== undefined && declared !== options.expectedBytes) {
    await response.body?.cancel();
    throw new Error('Download failed: response length does not match the file listing. No file was saved.');
  }
  if (expected !== undefined && (!Number.isSafeInteger(expected) || expected < 0 || expected > maxBytes)) {
    await response.body?.cancel();
    throw new Error('This browser download is limited to 64 MiB. No file was saved.');
  }
  const reader = response.body?.getReader();
  if (!reader) throw new Error('Download body unavailable. No file was saved.');
  let chunks: ArrayBuffer[] = [];
  let spool: DiskSpool | null = null;
  let received = 0;
  const digest = sha256.create();
  const expectedHash = options.expectedSha256?.toLowerCase() || expectedHashFromHeaders(response);
  try {
    for (;;) {
      options.signal?.throwIfAborted();
      const { done, value } = await reader.read();
      if (done) break;
      received += value.byteLength;
      if (received > maxBytes || (expected !== undefined && received > expected)) throw new Error('Download exceeded its declared size or the 64 MiB browser limit.');
      digest.update(value);
      if (!spool && options.openSpool && received > MEMORY_DOWNLOAD_BYTES) {
        spool = await options.openSpool();
        for (const chunk of chunks) await spool.write(new Uint8Array(chunk));
        chunks = [];
      }
      if (spool) await spool.write(value); else chunks.push(value.slice().buffer);
      onProgress(received);
    }
    if (expected !== undefined && received !== expected) throw new Error('Download was incomplete. No file was saved.');
    options.onVerifying?.();
    const actualHash = [...digest.digest()].map(byte => byte.toString(16).padStart(2, '0')).join('');
    if (expectedHash !== undefined && (!/^[a-f0-9]{64}$/.test(expectedHash) || actualHash !== expectedHash)) throw new Error('Download hash verification failed. No file was saved.');
    options.onVerified?.(actualHash, received);
    if (spool) return await spool.finish();
    return new Blob(chunks, { type: response.headers.get('Content-Type') || 'application/octet-stream' });
  } catch (error) {
    await reader.cancel().catch(() => {});
    await spool?.discard();
    if (error instanceof DOMException && error.name === 'QuotaExceededError') throw new Error('This device has no room left for the download. No file was saved.');
    throw error;
  } finally { reader.releaseLock(); }
}

/** True when [tail] (the last bytes of a stream) ends with a zip End-Of-Central-Directory record. */
export function zipArchiveComplete(tail: Uint8Array): boolean {
  for (let i = tail.length - 22; i >= 0; i--) {
    if (tail[i] === 0x50 && tail[i + 1] === 0x4b && tail[i + 2] === 0x05 && tail[i + 3] === 0x06) {
      const commentLength = tail[i + 20] | (tail[i + 21] << 8);
      return i + 22 + commentLength === tail.length;
    }
  }
  return false;
}

/** A folder download has no declared size, so only the zip's own ending proves that all of it arrived. */
export async function assertWholeZip(zip: Blob): Promise<void> {
  const tail = new Uint8Array(await zip.slice(-65_558).arrayBuffer()); // End record (22 B) plus the longest comment
  if (!zipArchiveComplete(tail)) throw new Error('The folder download was incomplete. No file was saved. Please try again.');
}
