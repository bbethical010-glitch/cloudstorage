import { BrowserStore } from '../offline/BrowserStore';
import { boundHeaders, canonicalPath, captureUploadContext, childPath, sameOwner, sameScope, sha256, type QueueScope } from '../offline/OfflineContext';
import { hashSource } from '../offline/SourceHash';

export type UploadState = 'uploading' | 'paused' | 'failed' | 'completed' | 'unconfirmed' | 'cancelled';
interface Callbacks {
  onProgress?: (percent: number, uploadedBytes: number) => void;
  onPaused?: () => void;
  onState?: (state: UploadState) => void;
  onError?: (message: string) => void;
  onNotice?: (message: string) => void;
}
interface Options {
  baseUrl: string;
  getHeaders: () => Record<string, string>;
  transformationId?: string;
  chunkOverhead?: number;
  assertSourceCurrent?: () => Promise<void>;
  signal?: AbortSignal;
}
interface ResumeRecord {
  fingerprint: string; version: 2; scope: QueueScope; descriptor: string; uploadId?: string;
  status: UploadState | 'initializing'; activeChunk?: number;
  leaseOwner?: string; leaseExpiresAt?: number;
}
const store = new BrowserStore('resumable_uploads_db', 2, 'uploads', (db, tx, version) => {
  if (!db.objectStoreNames.contains('uploads')) db.createObjectStore('uploads', { keyPath: 'fingerprint' });
  else if (version < 2) {
    const request = tx.objectStore('uploads').openCursor();
    request.onsuccess = () => { const row = request.result; if (row) { row.update({ ...row.value, status: 'QUARANTINED' }); row.continue(); } };
  }
});
async function read(fingerprint: string): Promise<ResumeRecord | undefined> {
  return store.transaction('readonly', (records, result) => { const request = records.get(fingerprint); request.onsuccess = () => result(request.result); });
}
async function write(row: ResumeRecord): Promise<void> {
  await store.transaction<void>('readwrite', (records, result, fail) => {
    const request = records.get(row.fingerprint);
    request.onsuccess = () => {
      if (!request.result) { fail(new Error('Resume metadata was explicitly discarded; this callback cannot recreate it.')); return; }
      if (request.result?.status === 'cancelled' && row.status !== 'cancelled') { fail(new Error('This transfer was locally cancelled.')); return; }
      if (request.result?.leaseOwner && request.result.leaseOwner !== row.leaseOwner) { fail(new Error('Another tab owns this transfer.')); return; }
      // Only the atomic claim owns leases. Status callbacks must never resurrect a released lease.
      records.put({ ...row, leaseOwner: request.result.leaseOwner, leaseExpiresAt: request.result.leaseExpiresAt }); result(undefined);
    };
  });
}
function abortable<T>(promise: Promise<T>, signal: AbortSignal): Promise<T> {
  return new Promise((resolve, reject) => {
    const aborted = () => reject(signal.reason ?? new DOMException('Upload paused.', 'AbortError'));
    signal.addEventListener('abort', aborted, { once: true });
    if (signal.aborted) aborted();
    promise.then(resolve, reject).finally(() => signal.removeEventListener('abort', aborted));
  });
}
export async function legacyResumeCount(): Promise<number> {
  return store.transaction('readonly', (records, result) => { const request = records.getAll(); request.onsuccess = () => result(request.result.filter(row => row.version !== 2).length); });
}
export async function discardLegacyResumes(): Promise<void> {
  await store.transaction<void>('readwrite', (records, result) => {
    const request = records.getAll(); request.onsuccess = () => { request.result.filter(row => row.version !== 2).forEach(row => records.delete(row.fingerprint)); result(undefined); };
  });
}
export async function terminalResumeCount(scope: QueueScope): Promise<number> {
  return store.transaction('readonly', (records, result) => {
    const request = records.getAll(); request.onsuccess = () => result(request.result.filter(row => row.version === 2 && row.scope && sameOwner(row.scope, scope) && ['completed', 'cancelled'].includes(row.status)).length);
  });
}
export async function clearTerminalResumes(scope: QueueScope): Promise<void> {
  await store.transaction<void>('readwrite', (records, result) => {
    const request = records.getAll(); request.onsuccess = () => {
      request.result.filter(row => row.version === 2 && row.scope && sameOwner(row.scope, scope) && ['completed', 'cancelled'].includes(row.status) && !row.leaseOwner).forEach(row => records.delete(row.fingerprint)); result(undefined);
    };
  });
}

/** Resume authority is immutable; legacy chunk acknowledgements are never final-file proof. */
export default class ResumableUploadManager {
  private readonly chunkSize = 5 * 1024 * 1024;
  constructor(private options: Options) {}

  async upload(file: File, targetPath: string | undefined, callbacks: Callbacks = {},
    transform?: (chunk: Blob) => Promise<Blob | Uint8Array | ArrayBuffer>) {
    this.options.signal?.throwIfAborted();
    const context = await captureUploadContext(this.options.baseUrl, this.options.getHeaders, this.options.signal);
    if (!context.permissions.includes('UPLOAD')) throw new Error('This session cannot upload.');
    const scope = Object.freeze({ ...context.scope });
    const source = file.slice();
    if (source.size !== file.size) throw new Error('Original source bytes must match their advertised size.');
    const relativePath = canonicalPath(file.webkitRelativePath || file.name);
    childPath('', file.name);
    if (relativePath.split('/').pop() !== file.name) throw new Error('Source name/path mismatch.');
    const destination = canonicalPath([canonicalPath(targetPath ?? ''), relativePath].filter(Boolean).join('/'));
    const destinationDirectory = destination.split('/').slice(0, -1).join('/');
    const totalChunks = Math.max(1, Math.ceil(source.size / this.chunkSize));
    const overhead = this.options.chunkOverhead ?? 0;
    if (!Number.isSafeInteger(overhead) || overhead < 0 || overhead > 1024 || (transform && !this.options.transformationId)) throw new Error('A fixed transformation identity/size contract is required.');
    const sourceSha256 = await hashSource(source, this.options.signal);
    await this.options.assertSourceCurrent?.();
    await boundHeaders(scope, this.options.getHeaders);
    const descriptor = JSON.stringify({ scope, destination, sourceSha256, name: file.name, size: source.size, lastModified: file.lastModified,
      relativePath: file.webkitRelativePath || '', type: file.type, transformation: this.options.transformationId ?? 'identity-v1', chunkSize: this.chunkSize, overhead });
    const fingerprint = await sha256(new Blob([descriptor]));
    let record = await read(fingerprint);
    if (record && (record.version !== 2 || record.descriptor !== descriptor || !sameScope(record.scope, scope))) throw new Error('Unbound or mismatched resume metadata cannot be adopted.');
    if (record?.status === 'cancelled') throw new Error('This transfer was cancelled. Inspect/clean its original destination before starting new work.');
    if (await legacyResumeCount()) callbacks.onNotice?.('Legacy unbound resume metadata is quarantined and will not be reused.');

    let state: UploadState = 'paused';
    let generation = 0;
    let controller: AbortController | null = null;
    let inFlight: Promise<UploadState> | null = null;
    const setState = (next: UploadState) => { state = next; callbacks.onState?.(next); };
    const leaseOwner = crypto.randomUUID();
    const check = async (signal: AbortSignal) => {
      this.options.signal?.throwIfAborted();
      signal.throwIfAborted(); await this.options.assertSourceCurrent?.();
      const headers = await boundHeaders(scope, this.options.getHeaders); signal.throwIfAborted(); return headers;
    };
    const request = async (endpoint: string, signal: AbortSignal, options: RequestInit = {}) => {
      const headers = await check(signal);
      const response = await fetch(`${scope.origin}${endpoint}`, { ...options, headers: { ...headers, ...options.headers }, signal, cache: 'no-store', credentials: 'omit' });
      await check(signal); return response;
    };
    const verifiedStatus = async (signal: AbortSignal) => {
      const response = await request(`/api/uploads/v1/${encodeURIComponent(record!.uploadId!)}/status`, signal);
      if (!response.ok) throw new Error(`Resume status unavailable (HTTP ${response.status}). No new upload was created.`);
      const value = await response.json();
      if (value.uploadId !== record!.uploadId || value.filename !== file.name || value.totalChunks !== totalChunks || !Array.isArray(value.completedChunks) ||
        !value.completedChunks.every((index: unknown) => Number.isSafeInteger(index) && Number(index) >= 0 && Number(index) < totalChunks) ||
        new Set(value.completedChunks).size !== value.completedChunks.length) throw new Error('Invalid or mismatched resume status. No chunks were sent.');
      return value;
    };
    const run = async (runGeneration: number, signal: AbortSignal): Promise<UploadState> => {
      let heartbeat: ReturnType<typeof setInterval> | undefined;
      let newlyInitialized = false;
      try {
        const fresh = await captureUploadContext(scope.origin, this.options.getHeaders, signal);
        if (!sameScope(scope, fresh.scope)) throw new Error('Original root/listener/session changed. Resume was not retargeted.');
        await check(signal); setState('uploading');
        record = await store.transaction<ResumeRecord>('readwrite', (records, result, fail) => {
          const request = records.get(fingerprint);
          request.onsuccess = () => {
            const current = request.result as ResumeRecord | undefined;
            if (current && (current.version !== 2 || current.descriptor !== descriptor || !sameScope(current.scope, scope))) { fail(new Error('Resume record identity changed.')); return; }
            if (current?.status === 'cancelled' || (current?.leaseOwner && current.leaseOwner !== leaseOwner && (current.leaseExpiresAt ?? 0) > Date.now())) {
              fail(new Error('This transfer is cancelled or owned by another live tab.')); return;
            }
            newlyInitialized = !current;
            const claimed = { ...(current ?? { fingerprint, version: 2 as const, scope, descriptor, status: 'initializing' as const }), leaseOwner, leaseExpiresAt: Date.now() + 30_000 };
            records.put(claimed); result(claimed);
          };
        });
        heartbeat = setInterval(() => {
          void store.transaction<void>('readwrite', (records, result, fail) => {
            const request = records.get(fingerprint);
            request.onsuccess = () => {
              if (request.result?.leaseOwner !== leaseOwner) { fail(new Error('Transfer ownership lost.')); return; }
              records.put({ ...request.result, leaseExpiresAt: Date.now() + 30_000 }); result(undefined);
            };
          }).catch(() => { controller?.abort(); setState('unconfirmed'); callbacks.onError?.('Resume storage/ownership changed. Upload requests were stopped.'); });
        }, 5000);
        await check(signal);
        if (newlyInitialized) {
          const response = await request('/api/uploads/v1/init', signal, { method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ version: 1, filename: file.name, totalSize: source.size, totalChunks, chunkSize: this.chunkSize,
              targetPath: destinationDirectory, sha256: sourceSha256, fingerprint }) });
          if (!response.ok) throw new Error(`Initialization rejected/unconfirmed (HTTP ${response.status}). Inspect before restarting.`);
          const data = await response.json();
          if (typeof data.uploadId !== 'string' || !/^[A-Za-z0-9_-]{1,128}$/.test(data.uploadId)) throw new Error('No valid upload identity returned. Initialization is unconfirmed.');
          await check(signal); record = { ...record, uploadId: data.uploadId, status: 'uploading' }; await write(record);
        }
        if (!record.uploadId) throw new Error('Previous initialization has no confirmed upload ID. Inspect the host; it will not be automatically repeated.');
        const uploadId = record.uploadId;
        const status = await verifiedStatus(signal);
        const completed = new Set<number>(status.completedChunks);
        if (record.activeChunk !== undefined && !completed.has(record.activeChunk)) throw new Error('Interrupted chunk has no acknowledgement. Automatic resend is stopped; inspect/cancel the original partial.');
        record = { ...record, activeChunk: undefined, status: 'uploading' }; await write(record);
        let uploaded = [...completed].reduce((sum, index) => sum + Math.max(0, Math.min(this.chunkSize, source.size - index * this.chunkSize)), 0);
        callbacks.onProgress?.(source.size ? Math.min(99, Math.floor(uploaded * 100 / source.size)) : 0, uploaded);
        for (let index = 0; index < totalChunks; index++) {
          await check(signal);
          if (completed.has(index)) continue;
          const chunk = source.slice(index * this.chunkSize, Math.min((index + 1) * this.chunkSize, source.size));
          const transformed = transform ? await abortable(transform(chunk), signal) : chunk;
          await check(signal);
          if (transform) throw new Error('Transformed resumable uploads require the versioned transformation contract and remain unavailable until the vault format is finalized.');
          const body = transformed instanceof Blob ? transformed : new Blob([transformed as BlobPart]);
          if (body.size !== chunk.size + overhead) throw new Error('Transformation changed its declared chunk size. Nothing was sent.');
          record = { ...record, activeChunk: index }; await write(record); await check(signal);
          const response = await request(`/api/uploads/v1/${encodeURIComponent(uploadId)}/chunk?chunkIndex=${index}`, signal,
            { method: 'PUT', headers: { 'Content-Type': 'application/octet-stream', 'X-Chunk-Sha256': await sha256(body) }, body });
          if (!response.ok) throw new Error(`Chunk outcome unconfirmed (HTTP ${response.status}). Inspect status before retrying.`);
          const ack = await response.json();
          if (ack.chunkIndex !== index) throw new Error('Mismatched chunk acknowledgement. Upload is unconfirmed.');
          await check(signal); record = { ...record, activeChunk: undefined }; await write(record);
          uploaded += chunk.size;
          callbacks.onProgress?.(source.size ? Math.min(99, Math.floor(uploaded * 100 / source.size)) : 0, uploaded);
        }
        const completeResponse = await request(`/api/uploads/v1/${encodeURIComponent(uploadId)}/complete`, signal, { method: 'POST' });
        if (!completeResponse.ok) throw new Error(`Finalization rejected (HTTP ${completeResponse.status}). Inspect the destination before retrying.`);
        const final = await completeResponse.json();
        const complete = final.state === 'COMPLETED' && final.fingerprint === fingerprint && final.path === destination &&
          final.sha256 === sourceSha256 && final.bytesWritten === source.size && !transform;
        record = { ...record, status: complete ? 'completed' : 'unconfirmed' }; await write(record); await check(signal);
        setState(complete ? 'completed' : 'unconfirmed');
        if (complete) callbacks.onProgress?.(100, source.size);
        else callbacks.onError?.('Final-file completion is unverified. Inspect the original destination; do not assume a completed upload.');
      } catch (error) {
        if (runGeneration !== generation || signal.aborted) return state;
        setState(record ? 'unconfirmed' : 'failed');
        callbacks.onError?.(error instanceof Error ? error.message : 'Upload stopped with an unconfirmed result.');
      } finally {
        if (heartbeat) clearInterval(heartbeat);
        await store.transaction<void>('readwrite', (records, result) => {
          const request = records.get(fingerprint);
          request.onsuccess = () => {
            if (request.result?.leaseOwner === leaseOwner) records.put({ ...request.result, leaseOwner: undefined, leaseExpiresAt: undefined });
            result(undefined);
          };
        }).catch(() => callbacks.onError?.('Resume storage cleanup failed; local metadata remains for explicit recovery.'));
      }
      return state;
    };
    const start = (): Promise<UploadState> => {
      if (inFlight) return inFlight;
      controller = new AbortController(); const mine = ++generation;
      const promise = run(mine, controller.signal);
      inFlight = promise;
      void promise.finally(() => { if (inFlight === promise) inFlight = null; if (state === 'completed') window.removeEventListener('session-expired', onSessionExpired); }).catch(() => {});
      return promise;
    };
    const pause = () => {
      if (state === 'cancelled' || state === 'completed') return;
      generation++; controller?.abort(); setState('paused'); callbacks.onPaused?.();
    };
    const onSessionExpired = () => { pause(); callbacks.onError?.('Session expired. Remaining upload requests were stopped.'); };
    window.addEventListener('session-expired', onSessionExpired);
    const externalAbort = () => pause();
    this.options.signal?.addEventListener('abort', externalAbort, { once: true });
    const settled = start();
    return {
      settled, get state() { return state; }, pause,
      dispose: () => { pause(); window.removeEventListener('session-expired', onSessionExpired); this.options.signal?.removeEventListener('abort', externalAbort); },
      resume: async () => { if (inFlight) await inFlight; if (state === 'completed' || state === 'cancelled') return state; return start(); },
      cancel: async () => {
        generation++; controller?.abort(); setState('cancelled'); window.removeEventListener('session-expired', onSessionExpired);
        if (record) { record = { ...record, status: 'cancelled' }; await write(record); }
        if (!record?.uploadId) { callbacks.onError?.('Stopped locally; any unconfirmed host initialization must be inspected separately.'); return; }
        const signal = new AbortController().signal;
        const response = await request(`/api/uploads/v1/${encodeURIComponent(record.uploadId)}`, signal, { method: 'DELETE' });
        if (!response.ok) throw new Error('Stopped locally; cleanup on the original host is unconfirmed.');
        const value = await response.json();
        if (value.success !== true) throw new Error('Stopped locally; the original host did not confirm partial cleanup.');
      },
    };
  }
}
