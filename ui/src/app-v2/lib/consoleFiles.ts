import type { FileNode } from '../../app/components/web/console/types';
import { canonicalPath, childPath } from '../../app/lib/offline/OfflineContext';
import { decryptFilename, getVaultKey } from '../../app/lib/crypto';

type Request = (path: string, init?: RequestInit) => Promise<Response>;

/** Consume complete, bounded host pagination; malformed data is not an empty folder. */
export async function listConsoleFiles(path: string, request: Request): Promise<FileNode[]> {
  const directory = canonicalPath(path);
  const items: FileNode[] = [];
  const seen = new Set<string>();
  let total: number | undefined;
  for (;;) {
    const query = new URLSearchParams({ path: path || '/', offset: String(items.length), limit: '100' });
    const response = await request(`/api/files?${query}`);
    if (!response.ok) throw new Error(`Could not load this folder (HTTP ${response.status}). Try again.`);
    const data = await response.json();
    const page = data?.items ?? data?.files;
    if (!Array.isArray(page) || page.length > 100 || !Number.isSafeInteger(data.total) || data.total < 0 || data.total > 10_000 ||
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
  }
  if (directory.split('/').includes('SecureVault')) {
    const key = await getVaultKey();
    if (!key) throw new Error('Encrypted vault is locked. Unlock it before browsing.');
    return Promise.all(items.map(async item => ({ ...item, originalName: item.name, name: await decryptFilename(key, item.name) })));
  }
  return items;
}

/** Bounded HTTP download: a denial/truncated body never becomes an attachment. */
export async function readConsoleDownload(response: Response, onProgress: (bytes: number) => void): Promise<Blob> {
  if (!response.ok) throw new Error(`Download failed (HTTP ${response.status}). No file was saved.`);
  const maxBytes = 64 * 1024 * 1024;
  const length = response.headers.get('Content-Length');
  const expected = length === null ? undefined : Number(length);
  if (expected !== undefined && (!Number.isSafeInteger(expected) || expected < 0 || expected > maxBytes)) {
    await response.body?.cancel();
    throw new Error('This browser download is limited to 64 MiB. No file was saved.');
  }
  const reader = response.body?.getReader();
  if (!reader) throw new Error('Download body unavailable. No file was saved.');
  const chunks: ArrayBuffer[] = [];
  let received = 0;
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      received += value.byteLength;
      if (received > maxBytes || (expected !== undefined && received > expected)) throw new Error('Download exceeded its declared size or the 64 MiB browser limit.');
      chunks.push(value.slice().buffer);
      onProgress(received);
    }
    if (expected !== undefined && received !== expected) throw new Error('Download was incomplete. No file was saved.');
    return new Blob(chunks, { type: response.headers.get('Content-Type') || 'application/octet-stream' });
  } catch (error) {
    await reader.cancel().catch(() => {});
    throw error;
  } finally { reader.releaseLock(); }
}
