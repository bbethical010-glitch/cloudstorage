import { boundHeaders, canonicalPath, captureOfflineContext, childPath, relayOrigin, sameScope, sha256, type QueueScope } from './OfflineContext';
import { changeAction, claimAction, discardAllLocalRecords, getAllActions, type QueuedAction, type StoredAction, type UploadPayload, type RenamePayload, type DeletePayload, type MkdirPayload } from './OfflineQueueStore';
import { BrowserStore } from './BrowserStore';

const running = new Map<string, AbortController>();
type HeadersSource = () => Record<string, string>;
type ReplayResult = { success: number; failed: number; blocked: number };
const leases = new BrowserStore('offline_replay_leases', 1, 'leases', db => db.createObjectStore('leases', { keyPath: 'id' }));
async function withLease(id: string, run: () => Promise<ReplayResult>): Promise<ReplayResult> {
  const owner = crypto.randomUUID();
  const acquire = await leases.transaction<boolean>('readwrite', (store, result) => {
    const request = store.get(id);
    request.onsuccess = () => {
      if (request.result?.expiresAt > Date.now()) { result(false); return; }
      store.put({ id, owner, expiresAt: Date.now() + 30_000 }); result(true);
    };
  });
  if (!acquire) return { success: 0, failed: 0, blocked: 1 };
  const heartbeat = setInterval(() => {
    void leases.transaction<void>('readwrite', (store, result, fail) => {
      const request = store.get(id);
      request.onsuccess = () => {
        if (request.result?.owner !== owner) { fail(new Error('Replay ownership changed.')); return; }
        store.put({ id, owner, expiresAt: Date.now() + 30_000 }); result(undefined);
      };
    }).catch(() => running.forEach(controller => controller.abort()));
  }, 5_000);
  try { return await run(); }
  finally {
    clearInterval(heartbeat);
    await leases.transaction<void>('readwrite', (store, result) => {
      const request = store.get(id);
      request.onsuccess = () => { if (request.result?.owner === owner) store.delete(id); result(undefined); };
    });
  }
}

async function request(scope: QueueScope, getHeaders: HeadersSource, endpoint: string, options: RequestInit = {}, signal?: AbortSignal): Promise<Response> {
  const headers = await boundHeaders(scope, getHeaders);
  signal?.throwIfAborted();
  return fetch(`${scope.origin}${endpoint}`, { ...options, headers: { ...headers, ...options.headers }, signal, cache: 'no-store', credentials: 'omit' });
}
function receiptIsComplete(value: any, id: string, fingerprint: string): boolean {
  return value?.id === id && value.fingerprint === fingerprint && value.state === 'COMPLETED';
}

async function readReceipt(row: QueuedAction, getHeaders: HeadersSource, signal?: AbortSignal): Promise<boolean> {
  if (!row.activeUnit || !row.activeFingerprint) return false;
  const response = await request(row.scope, getHeaders, `/api/offline/actions/${encodeURIComponent(row.activeUnit)}`, {}, signal);
  return response.ok && receiptIsComplete(await response.json(), row.activeUnit, row.activeFingerprint);
}

async function finishUnit(row: StoredAction, fileIndex?: number): Promise<StoredAction | null> {
  let finished = false;
  const updated = await changeAction(row.id, row.scope, current => {
    if (current.status !== 'REPLAYING' || current.runId !== row.runId) return current;
    finished = true;
    return { ...current, activeUnit: undefined, activeFingerprint: undefined,
      completedFiles: fileIndex === undefined ? current.completedFiles : [...new Set([...(current.completedFiles ?? []), fileIndex])],
      status: fileIndex === undefined ? 'COMPLETED' : 'REPLAYING' };
  });
  return finished ? updated : null;
}

async function dispatch(row: StoredAction, unit: string, fingerprint: string, endpoint: string, options: RequestInit,
  getHeaders: HeadersSource, signal: AbortSignal): Promise<void> {
  const current = await changeAction(row.id, row.scope, stored => {
    if (stored.status !== 'REPLAYING' || stored.runId !== row.runId) return stored;
    return { ...stored, activeUnit: unit, activeFingerprint: fingerprint };
  });
  if (current?.status !== 'REPLAYING' || current.runId !== row.runId) throw new Error('Work was cancelled or changed before dispatch.');
  const response = await request(row.scope, getHeaders, endpoint, { ...options,
    headers: { ...options.headers, 'X-Offline-Fingerprint': fingerprint } }, signal);
  if (!response.ok) {
    const error = new Error(response.status === 409 ? 'Source/destination or storage context changed. Review before queuing new work.' :
      `Host rejected offline work (HTTP ${response.status}). Verify the destination before retrying.`);
    Object.assign(error, { status: response.status });
    throw error;
  }
  const receipt = await response.json();
  if (!receiptIsComplete(receipt, unit, fingerprint)) throw new Error('No matching completed receipt. The effect is unconfirmed; automatic retry is stopped.');
  row.activeUnit = unit; row.activeFingerprint = fingerprint;
}

export async function reviewAction(id: string, baseUrl: string, getHeaders: HeadersSource, scope: QueueScope): Promise<{ revision: string; entry: any }> {
  const context = await captureOfflineContext(baseUrl, getHeaders);
  if (!sameScope(scope, context.scope)) throw new Error('Storage or identity changed. This action cannot be retargeted.');
  const row = (await getAllActions(scope)).find(action => action.id === id);
  if (!row || row.status !== 'NEEDS_REVIEW' || row.activeUnit || !['delete', 'rename'].includes(row.type)) {
    throw new Error('Inspect uncertain destination effects and cancel/requeue deliberately; this action is not automatically retryable.');
  }
  const source = row.type === 'delete' ? canonicalPath((row.payload as DeletePayload).path) : childPath((row.payload as RenamePayload).path, (row.payload as RenamePayload).oldName);
  const response = await request(scope, getHeaders, `/api/offline/inspect?path=${encodeURIComponent(source)}`);
  if (!response.ok) throw new Error(response.status === 413 ? 'Source review exceeds 100 MiB, 10,000 entries or depth 64. No offline mutation was approved; inspect this source online.' : `Source review failed (HTTP ${response.status}). No mutation was approved.`);
  const data = await response.json();
  if (!/^[a-f0-9]{64}$/.test(data.revision) || data.entry?.path !== source) throw new Error('Invalid source revision. No mutation was approved.');
  return data;
}

export async function approveReviewedAction(id: string, scope: QueueScope, revision: string): Promise<void> {
  if (!/^[a-f0-9]{64}$/.test(revision)) throw new Error('A strong current source revision is required.');
  const row = await changeAction(id, scope, current => {
    if (!sameScope(current.scope, scope) || current.status !== 'NEEDS_REVIEW' || current.activeUnit || !['delete', 'rename'].includes(current.type)) {
      throw new Error('This work cannot be approved automatically. Inspect its effects and queue a fresh operation.');
    }
    return { ...current, sourceRevision: revision, status: 'PENDING', error: undefined };
  });
  if (!row) throw new Error('Work is not owned by the current identity.');
}

export async function reconcileAction(id: string, baseUrl: string, getHeaders: HeadersSource, scope: QueueScope): Promise<void> {
  const context = await captureOfflineContext(baseUrl, getHeaders);
  if (!sameScope(scope, context.scope)) throw new Error('Storage or identity changed. No work was retargeted.');
  const key = `offline-replay:${scope.origin}:${scope.nodeId}:${scope.sessionHash}`;
  const result = await withLease(key, async () => {
    const original = (await getAllActions(scope)).find(row => row.id === id);
    if (!original || original.status !== 'NEEDS_REVIEW' || !original.activeUnit) throw new Error('No uncertain receipt to check.');
    if (!await readReceipt(original, getHeaders)) throw new Error('The host has no matching completed receipt. Inspect the destination; automatic retry remains stopped.');
    await changeAction(id, scope, row => row.status !== 'NEEDS_REVIEW' || row.activeUnit !== original.activeUnit ? row : {
      ...row, activeUnit: undefined, activeFingerprint: undefined, error: undefined,
      completedFiles: row.type === 'upload' ? [...new Set([...(row.completedFiles ?? []), Number(original.activeUnit!.split('_f').pop())])] : row.completedFiles,
      status: row.type === 'upload' ? 'PENDING' : 'COMPLETED',
    });
    return { success: 1, failed: 0, blocked: 0 };
  });
  if (result.blocked) throw new Error('Another tab is replaying this queue. Wait before checking receipts.');
}

export async function cancel(id: string, scope: QueueScope, baseUrl?: string, getHeaders?: HeadersSource): Promise<void> {
  let activeUnit: string | undefined;
  const current = await changeAction(id, scope, row => {
    activeUnit = row.activeUnit;
    if (row.status === 'REPLAYING' || row.activeUnit) {
      return { ...row, status: 'CANCELLED', sources: row.sources?.map(({ blob, ...source }) => source),
        error: 'Cancellation requested. A sent operation may already have committed; inspect the destination before requeuing.' };
    }
    return null;
  });
  running.get(id)?.abort();
  if (activeUnit && current && baseUrl && getHeaders) {
    if (relayOrigin(baseUrl) !== scope.origin) throw new Error('Cancellation remains local: original host is not selected.');
    const response = await request(scope, getHeaders, `/api/offline/actions/${encodeURIComponent(activeUnit)}`, { method: 'DELETE' });
    if (!response.ok) throw new Error('Local work stopped; host cancellation is unconfirmed. Inspect the destination.');
    const receipt = await response.json();
    await changeAction(id, scope, row => row.status !== 'CANCELLED' ? row : { ...row,
      error: receipt.state === 'COMPLETED' ? 'Host reports the operation already completed. Local cancellation did not undo it.' :
        receipt.state === 'CANCELLED' ? 'Host cancellation confirmed. Already completed earlier files remain at the destination.' :
          'Host may still be stopping the operation. Inspect the destination before requeuing.' });
  }
}
/** Explicit browser-wide recovery for expired/other-node records whose original session cannot return. */
export async function discardLocalQueues(): Promise<void> {
  running.forEach(controller => controller.abort());
  await discardAllLocalRecords(); // Late callbacks use compare/update, never insert missing records.
}

export async function replayAll(baseUrl: string, getHeaders: HeadersSource, selected?: QueueScope): Promise<ReplayResult> {
  const context = await captureOfflineContext(baseUrl, getHeaders);
  if (selected && !sameScope(selected, context.scope)) return { success: 0, failed: 0, blocked: 1 };
  const scope = context.scope;
  const run = async (): Promise<ReplayResult> => {
    const result = { success: 0, failed: 0, blocked: 0 };
    for (const action of await getAllActions(scope)) {
      if (['COMPLETED', 'CANCELLED'].includes(action.status)) continue;
      if (!sameScope(action.scope, scope) || !['PENDING', 'REPLAYING'].includes(action.status)) { result.blocked++; break; }
      if (running.has(action.id)) { result.blocked++; break; }
      const controller = new AbortController();
      running.set(action.id, controller);
      let row: StoredAction | null = null;
      try {
        if (action.status === 'REPLAYING') {
          // Fence an expired/crashed runner before recovery; a late callback cannot adopt this claim.
          const recoveredClaim = await changeAction(action.id, scope, current => current.status !== 'REPLAYING' || current.runId !== action.runId ? current : { ...current, runId: crypto.randomUUID() });
          if (recoveredClaim?.status !== 'REPLAYING') { result.blocked++; break; }
          action.runId = recoveredClaim.runId;
          if (!action.activeUnit) {
            await changeAction(action.id, scope, current => current.status === 'REPLAYING' && !current.activeUnit ? { ...current, status: 'PENDING' } : current);
          } else {
            if (!await readReceipt(action, getHeaders, controller.signal)) {
              await changeAction(action.id, scope, current => current.status === 'CANCELLED' ? current : { ...current, status: 'NEEDS_REVIEW', error: 'Interrupted operation has no matching completion receipt. Inspect effects; no automatic resend.' });
              result.blocked++; break;
            }
            const index = action.type === 'upload' ? Number(action.activeUnit.split('_f').pop()) : undefined;
            const recovered = await finishUnit(action as StoredAction, index);
            if (action.type !== 'upload') { if (recovered?.status === 'COMPLETED') result.success++; continue; }
            await changeAction(action.id, scope, current => current.status === 'REPLAYING' ? { ...current, status: 'PENDING' } : current);
          }
        }
        row = await claimAction(action.id, scope);
        if (!row) { result.blocked++; break; }
        if (row.type === 'upload') {
          const refreshed = (await getAllActions(scope)).find(item => item.id === row!.id);
          const payload = refreshed?.payload as UploadPayload | undefined;
          if (!payload || refreshed?.status !== 'REPLAYING' || !row.sources || payload.files.length !== row.sources.length) throw new Error('Source bytes unavailable. Reselect the originals.');
          const sources = row.sources;
          for (let index = 0; index < sources.length; index++) {
            if (row.completedFiles?.includes(index)) continue;
            const source = sources[index];
            const relative = canonicalPath(source.relativePath || source.name);
            const path = canonicalPath([payload.targetPath, relative].filter(Boolean).join('/'));
            const descriptor = `${path}\n${source.sha256}\n${source.size}`;
            const fingerprint = await sha256(new Blob([descriptor]));
            const unit = `${row.id}_f${index}`;
            const query = new URLSearchParams({ path, sha256: source.sha256, size: String(source.size) });
            await dispatch(row, unit, fingerprint, `/api/offline/actions/${encodeURIComponent(unit)}/file?${query}`,
              { method: 'PUT', headers: { 'Content-Type': 'application/octet-stream' }, body: payload.files[index] }, getHeaders, controller.signal);
            const updated = await finishUnit(row, index);
            if (updated?.status !== 'REPLAYING') throw new Error('Local action was cancelled; previously acknowledged files are retained.');
            row = updated;
          }
          const completed = await changeAction(row.id, scope, current => current.status !== 'REPLAYING' || current.runId !== row!.runId ? current :
            { ...current, status: 'COMPLETED', sources: current.sources?.map(({ blob, ...source }) => source), activeUnit: undefined, activeFingerprint: undefined });
          if (completed?.status === 'COMPLETED') result.success++;
        } else {
          let body: string;
          if (row.type === 'delete') body = JSON.stringify({ type: row.type, path: (row.payload as DeletePayload).path, sourceRevision: row.sourceRevision });
          else if (row.type === 'rename') {
            const payload = row.payload as RenamePayload;
            body = JSON.stringify({ type: row.type, path: payload.path, oldName: payload.oldName, newName: payload.newName, sourceRevision: row.sourceRevision });
          } else body = JSON.stringify({ type: row.type, ...(row.payload as MkdirPayload) });
          const fingerprint = await sha256(new Blob([body]));
          await dispatch(row, row.id, fingerprint, `/api/offline/actions/${encodeURIComponent(row.id)}`,
            { method: 'POST', headers: { 'Content-Type': 'application/json' }, body }, getHeaders, controller.signal);
          if ((await finishUnit(row))?.status === 'COMPLETED') result.success++;
        }
      } catch (error) {
        const status = (error as any)?.status;
        await changeAction(action.id, scope, current => ['CANCELLED', 'COMPLETED', 'NEEDS_RESELECTION'].includes(current.status) || (row && current.runId !== row.runId) ? current :
          { ...current, status: status === 409 ? 'CONFLICT' : 'NEEDS_REVIEW', error: error instanceof Error ? error.message : 'Unconfirmed operation; inspect the destination before requeuing.' });
        result.failed++; break; // Preserve FIFO/dependencies; an unknown mutation is never silently retried.
      } finally { running.delete(action.id); }
    }
    return result;
  };
  const key = `offline-replay:${scope.origin}:${scope.nodeId}:${scope.sessionHash}`;
  if (navigator.locks) return navigator.locks.request(key, { ifAvailable: true }, lock => lock ? withLease(key, run) : Promise.resolve({ success: 0, failed: 0, blocked: 1 }));
  return withLease(key, run); // Heartbeated transactional lease also prevents recovery of another live tab.
}

let connectionRestoredListener: (() => void) | null = null;
export function setConnectionRestoredListener(listener: (() => void) | null): void { connectionRestoredListener = listener; }
export function notifyConnectionRestored(): void { connectionRestoredListener?.(); }
export function showToast(message: string): void { window.dispatchEvent(new CustomEvent('action-queue-toast', { detail: { message } })); }
if (typeof window !== 'undefined') {
  window.addEventListener('connection-restored', notifyConnectionRestored);
  window.addEventListener('session-expired', () => running.forEach(controller => controller.abort()));
}
