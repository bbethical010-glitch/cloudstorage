import { filesToArchiveEntries } from "./tarStream";
import { consoleFetch } from "../../lib/apiUtils";
import { canonicalPath, sha256, tokenDigest } from '../offline/OfflineContext';
import { hashSource } from '../offline/SourceHash';
import { browserTransportController } from '../p2p/TransportController';
import { RELAY_MOST_BYTES, RELAY_SAFE_UPLOAD_CHUNK_BYTES } from './uploadContract';
import { describeUploadRejection, NODE_NOT_FOUND, readUploadErrorCode } from './uploadErrors';

export type UploadStatus = 'idle' | 'uploading' | 'finalizing' | 'extracting' | 'success' | 'error' | 'partial' | 'cancelled' | 'paused' | 'ambiguous';

export interface UploadBatch {
  id: string;
  files: File[];
  archiveLabel: string;
  targetPath: string;
  sessionToken: string | null;
  relayBaseUrl: string;
  callbacks: UploadCallbacks;
  headers: Record<string, string>;
  sources: { path: string; size: number; sha256: string }[];
  verifiedResults: UploadResult[];
  request?: typeof consoleFetch;
  shared?: SharedUploadContext;
}

/** Files sent together ask the phone for its upload context once. Pass the same empty object for each of them. */
export interface SharedUploadContext {
  context?: Promise<{ headers: Record<string, string>; context: UploadContext }>;
  /** Until when these files wait for a cloud that is connecting again: once for all of them, not once each. */
  reconnectBy?: number;
  /** Ends when the direct link is there, or won't be soon: waited for once, not for each file. */
  direct?: Promise<boolean>;
}

interface UploadContext {
  version: 1;
  nodeId: string;
  sessionHash: string;
  storageId: string;
  expiresAt: number;
  permissions: string[];
}

export class UploadRejectedError extends Error {
  readonly kind = 'rejected';
}

export class UploadCancelledError extends Error {
  readonly kind = 'cancelled';
}

export class UploadAmbiguousError extends Error {
  readonly kind = 'ambiguous';
  readonly ambiguous = true;
}

export interface UploadAcceptance {
  uploadId: string;
  sourcePath: string;
  destinationPath: string;
  totalBytes: number;
  sessionHash: string;
  storageId: string;
}

export type ProgressCallback = (sent: number, total: number, status: UploadStatus, errorMessage?: string) => void;

export interface UploadResult {
  success: boolean;
  uploadId: string;
  archiveName: string;
  status?: string;
  responseStatus?: number;
  bytesWritten?: number;
  sha256?: string;
  destinationPath?: string;
  response?: unknown;
  error?: string;
}

export interface UploadCallbacks {
  signal?: AbortSignal;
  onAccepted?: (acceptance: UploadAcceptance) => void;
  onProgress?: ProgressCallback;
  onComplete?: (result: UploadResult) => void;
  onError?: (error: Error) => void;
  /** The cloud isn't connected right now; the upload waits for it and starts by itself. */
  onWaiting?: () => void;
}

/** Right after sign-in the direct link needs about a second. Files sent then wait for it instead of using the relay. */
const DIRECT_WAIT_MS = 4_000;
/** A large file has no other way. */
const LARGE_DIRECT_WAIT_MS = 15_000;

/** A large file only starts over the direct link: a few of them would use up what the relay may send in a month for everyone. */
async function readyForLargeUpload(bytes: number, hadLink: boolean, signal?: AbortSignal): Promise<void> {
  if (bytes <= RELAY_MOST_BYTES) return;
  // Without any sign of a link this is said at once; one that was there comes back.
  if (await (hadLink ? browserTransportController.insistOnParts(LARGE_DIRECT_WAIT_MS, signal) : browserTransportController.waitForParts(LARGE_DIRECT_WAIT_MS, signal))) return;
  const older = browserTransportController.directReady && !browserTransportController.linkTakesParts;
  console.warn(`[ROUTE] large upload refused: ${older ? 'the app takes no parts over the direct link' : 'no direct link'}`);
  throw new Error(older
    ? 'Update Enablit on the phone or computer your cloud runs on to send files larger than 64 MB. Nothing was sent.'
    : "Files larger than 64 MB need a direct connection to your cloud, and there isn't one right now. Nothing was sent.");
}

class UploadManager {
  private readonly chunkSize = RELAY_SAFE_UPLOAD_CHUNK_BYTES;
  // Two chunks in flight: on device about half of each sequential chunk cycle was the acknowledgement
  // round trip (relay → phone 1–2 s, save ~0.8 s, idle ~3 s). Chunks are independent (index + SHA-256)
  // and the phone saves them one at a time under its upload lock.
  private readonly chunksInFlight = 2;
  // The node answers relay control requests within 20 s (RelayControlRequests). Publishing a large
  // file (final hash + SAF commit) can take longer on slow storage, so a 504 from /complete means
  // "still publishing", not failure. complete() is idempotent and /status waits on the same lock,
  // so the console asks /status for the real outcome instead of reporting a false failure.
  private readonly completionWaitMs = 10 * 60_000;
  private readonly completionPollMs = 3_000;
  // A new relay doesn't know a cloud until the old one has stopped: 60 s, and up to 30 s more (see NODE_NOT_FOUND).
  private readonly reconnectWaitMs = 2 * 60_000;
  private readonly reconnectPollMs = 3_000;
  // Small files (one chunk each) go three at a time: each one waits mostly on round trips and on the phone's saving, so
  // one after another took about 2 s a file (device run 2026-12-22). A larger file already has two chunks in flight and
  // goes alone. The phone takes four relayed requests at once (RelayControlRequests), which leaves one for the page;
  // past that it answers "busy" and the transport asks again (TransportController).
  private readonly smallAtOnce = 3;
  private queue: UploadBatch[] = [];
  private running = 0;
  private largeRunning = false;

  async enqueue(
    files: File[],
    targetPath: string,
    sessionToken: string | null,
    relayBaseUrl: string,
    callbacks: UploadCallbacks = {},
    headers: Record<string, string> = {},
    request?: typeof consoleFetch,
    shared?: SharedUploadContext,
  ) {
    // Said before a long file is read. Anything smaller doesn't wait here, but goes on while the link is being made.
    const largest = files.reduce((most, file) => Math.max(most, file.size), 0);
    const once: SharedUploadContext = shared ?? {};
    const direct = once.direct ??= browserTransportController.waitForParts(DIRECT_WAIT_MS);
    await readyForLargeUpload(largest, browserTransportController.hasSentDirectly, callbacks.signal);
    const archiveEntries = filesToArchiveEntries(files);
    const rootNames = new Set(
      archiveEntries
        .map((entry) => entry.path.split('/')[0])
        .filter((segment) => segment && segment.length > 0)
    );
    const archiveLabel = rootNames.size === 1
      ? `${[...rootNames][0]}.tar`
      : `upload-${new Date().getTime()}.tar`;

    let settle!: () => void;
    const settled = new Promise<void>(resolve => { settle = resolve; });
    const batch: UploadBatch = {
      id: crypto.randomUUID(),
      files,
      archiveLabel,
      targetPath,
      sessionToken,
      relayBaseUrl,
      callbacks: { ...callbacks,
        onComplete: result => { try { callbacks.onComplete?.(result); } finally { settle(); } },
        onError: error => { try { callbacks.onError?.(error); } finally { settle(); } },
      },
      headers: { ...headers },
      request,
      shared,
      verifiedResults: [],
      sources: await Promise.all(files.map(async (file, index) => {
        const source = file.slice();
        if (source.size !== file.size) throw new Error('Source bytes do not match their declared size.');
        return { path: canonicalPath([canonicalPath(targetPath), archiveEntries[index].path].filter(Boolean).join('/')),
          size: source.size, sha256: await hashSource(source) };
      })),
    };

    await direct;
    this.queue.push(batch);
    this.startWaiting();
    await settled;
  }

  /** Starts what may run now, strictly in order, so a large file is never overtaken for ever. */
  private startWaiting() {
    while (this.queue.length > 0) {
      const next = this.queue[0];
      const small = next.files.length === 1 && next.sources[0].size <= this.chunkSize;
      if (small ? this.largeRunning || this.running >= this.smallAtOnce : this.running > 0) return;
      this.queue.shift();
      this.running++;
      if (!small) this.largeRunning = true;
      void this.runBatch(next).finally(() => {
        this.running--;
        if (!small) this.largeRunning = false;
        this.startWaiting();
      });
    }
  }

  private async runBatch(batch: UploadBatch) {
    try {
      const result = await this.uploadBatch(batch);
      batch.callbacks.onComplete?.(result);
    } catch (error) {
      batch.callbacks.onError?.(error instanceof Error ? error : new Error(String(error)));
    }
  }

  /** The context the files sent together share. Any trouble with it, and this file asks for its own. */
  private async contextFor(batch: UploadBatch): ReturnType<UploadManager['captureUploadContext']> {
    const shared = batch.shared;
    if (!shared) return this.captureUploadContext(batch);
    const pending = shared.context ??= this.captureUploadContext(batch);
    try {
      const context = await pending;
      if (context.context.expiresAt > Date.now()) return context;
    } catch (error) {
      if (shared.context === pending) shared.context = undefined;
      // The file that asked reports the failure itself. (Another one may have been stopped while asking for all.)
      if (batch.callbacks.signal?.aborted) throw error;
    }
    return this.captureUploadContext(batch);
  }

  private async uploadBatch(batch: UploadBatch): Promise<UploadResult> {
    const uploadId = batch.id;
    const onProgress = batch.callbacks.onProgress ?? (() => {});
    const totalBytes = batch.sources.reduce((total, source) => total + source.size, 0);
    let sentBytes = 0;
    try {
      const context = await this.contextFor(batch);
      for (let index = 0; index < batch.files.length; index++) {
        const file = batch.files[index];
        const source = batch.sources[index];
        await this.uploadFileViaV1(batch, context, file, source, (bytes) => {
          sentBytes += bytes;
          onProgress(sentBytes, totalBytes, 'uploading');
        });
        onProgress(sentBytes, totalBytes, sentBytes === totalBytes ? 'finalizing' : 'uploading');
      }
      onProgress(totalBytes, totalBytes, 'success');
      const verified = batch.verifiedResults.at(-1);
      return { success: true, uploadId, archiveName: batch.archiveLabel, status: 'COMPLETED', ...verified };
    } catch (error) {
      if (batch.shared) batch.shared.context = undefined; // The next file checks the phone afresh.
      const failure = error instanceof Error ? error : new Error(String(error));
      // An extraction/network failure may follow publication. Never blindly resend an archive.
      const status: UploadStatus = failure instanceof UploadCancelledError ? 'cancelled'
        : failure instanceof UploadAmbiguousError ? 'ambiguous' : 'partial';
      onProgress(sentBytes, totalBytes, status, failure.message);
      throw failure;
    }
  }

  private async captureUploadContext(batch: UploadBatch): Promise<{ headers: Record<string, string>; context: UploadContext }> {
    const base = batch.relayBaseUrl.replace(/\/+$/, '');
    const headers: Record<string, string> = { ...batch.headers };
    if (batch.sessionToken) headers.Authorization = headers.Authorization || `Bearer ${batch.sessionToken}`;
    const contextResponse = await this.askForContext(batch, `${base}/api/uploads/v1/context`, headers);
    if (!contextResponse.ok) {
      const { status } = contextResponse;
      const code = await readUploadErrorCode(contextResponse);
      if (code === NODE_NOT_FOUND || status === 410) throw new Error(describeUploadRejection('init', status, code));
      // The app itself says 404 or 406 when it is older than this page (seen with an 11 Dec build: HTTP 406).
      throw new Error(status === 404 || status === 406
        ? `The Enablit app your cloud runs on is older than this page, so it can’t take uploads from it. Update the app, then try again. (Error ${status})`
        : `Your cloud couldn’t get ready for this upload (error ${status}). Try again.`);
    }
    if (batch.shared) batch.shared.reconnectBy = undefined;
    const context = await contextResponse.json() as UploadContext;
    const nodeId = headers['X-Node-Id'] || headers['x-node-id'];
    if (context.version !== 1 || typeof nodeId !== 'string' || context.nodeId !== nodeId ||
      typeof context.sessionHash !== 'string' || typeof context.storageId !== 'string' ||
      !Number.isSafeInteger(context.expiresAt) || context.expiresAt <= Date.now() ||
      !Array.isArray(context.permissions) || !context.permissions.includes('UPLOAD') ||
      await tokenDigest(batch.sessionToken || headers.Authorization?.replace(/^Bearer\s+/i, '') || '') !== context.sessionHash) {
      throw new Error('The host returned an invalid or mismatched versioned upload context.');
    }
    return {
      headers: { ...headers, Authorization: headers.Authorization || `Bearer ${batch.sessionToken}`, 'X-Storage-Context': context.storageId },
      context,
    };
  }

  /** Asks for the upload context, and again while the relay doesn't know the cloud. Only this question, which changes nothing. */
  private async askForContext(batch: UploadBatch, url: string, headers: Record<string, string>): Promise<Response> {
    const { signal, onWaiting } = batch.callbacks;
    const waiting: SharedUploadContext = batch.shared ?? {};
    for (;;) {
      if (signal?.aborted) throw new UploadCancelledError('You cancelled this upload. Nothing was saved.');
      const response = await (batch.request ?? consoleFetch)(url, { headers, signal });
      if (response.ok || await readUploadErrorCode(response) !== NODE_NOT_FOUND) return response;
      if (waiting.reconnectBy === undefined) {
        waiting.reconnectBy = Date.now() + this.reconnectWaitMs;
        onWaiting?.();
      }
      if (Date.now() + this.reconnectPollMs > waiting.reconnectBy) return response;
      await new Promise<void>(resolve => {
        const done = () => { clearTimeout(timer); signal?.removeEventListener('abort', done); resolve(); };
        const timer = setTimeout(done, this.reconnectPollMs);
        signal?.addEventListener('abort', done, { once: true });
      });
    }
  }

  /** Waits for a publication whose /complete request outlived the relay deadline. Returns the final record. */
  private async awaitPublication(send: (path: string, init?: RequestInit) => Promise<Response>, statusUrl: string,
    headers: Record<string, string>, signal?: AbortSignal): Promise<any> {
    const deadline = Date.now() + this.completionWaitMs;
    while (Date.now() < deadline) {
      signal?.throwIfAborted();
      let response: Response;
      try {
        response = await send(statusUrl, { method: 'GET', headers });
      } catch (error) {
        if (signal?.aborted) throw error;
        throw new UploadAmbiguousError('Your cloud is still saving the file, but its status could not be read. Inspect the destination before retrying.');
      }
      if (response.ok) {
        const row = await response.json();
        if (row.state === 'COMPLETED') return row;
        if (row.state !== 'VERIFYING' && row.state !== 'PUBLISHING') {
          throw new UploadAmbiguousError(`Your cloud did not confirm the saved file (${row.state}${row.error ? ` · ${row.error}` : ''}). Inspect the destination before retrying.`);
        }
      } else if (response.status !== 504 && await readUploadErrorCode(response) !== NODE_NOT_FOUND) {
        throw new UploadAmbiguousError(`The save status could not be read (HTTP ${response.status}). Inspect the destination before retrying.`);
      }
      await new Promise<void>(resolve => setTimeout(resolve, this.completionPollMs));
    }
    throw new UploadAmbiguousError('Your cloud did not confirm the saved file within 10 minutes. Inspect the destination before retrying.');
  }

  private async uploadFileViaV1(batch: UploadBatch, context: { headers: Record<string, string>; context: UploadContext }, file: File, source: { path: string; size: number; sha256: string }, onProgress: (bytes: number) => void): Promise<void> {
    const headers = context.headers;
    const destination = canonicalPath(source.path);
    const filename = destination.split('/').pop()!;
    const targetPath = destination.split('/').slice(0, -1).join('/');
    let fingerprint = await sha256(new Blob([JSON.stringify({ destination, source })]));
    const totalChunks = Math.max(1, Math.ceil(file.size / this.chunkSize));
    let uploadId: string | undefined;
    let completionStarted = false;
    const request = batch.request ?? consoleFetch;
    // Aborted by the user's signal, or by the first failing chunk so its sibling stops too.
    const transfer = new AbortController();
    const outer = batch.callbacks.signal;
    const forwardAbort = () => transfer.abort(outer?.reason);
    if (outer?.aborted) transfer.abort(outer.reason); else outer?.addEventListener('abort', forwardAbort, { once: true });
    const send = (path: string, init: RequestInit = {}) => request(path, { ...init, signal: transfer.signal });
    const cleanupAcceptedUpload = async () => {
      if (!uploadId) return;
      const response = await request(`${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/${uploadId}`, { method: 'DELETE', headers });
      if (!response.ok) throw new Error(`Upload cleanup was not confirmed (HTTP ${response.status}).`);
      const result = await response.json().catch(() => ({}));
      if (result.success !== true) throw new Error('Upload cleanup was not confirmed by the host.');
    };
    try {
      // Reading a large file takes minutes, and the link may be gone since.
      await readyForLargeUpload(file.size, true, transfer.signal);
      const begin = async () => {
        const init = await send(`${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/init`, {
          method: 'POST', headers: { ...headers, 'Content-Type': 'application/json' },
          body: JSON.stringify({ version: 1, filename, targetPath, totalSize: file.size, totalChunks, chunkSize: this.chunkSize, sha256: source.sha256, fingerprint }),
        });
        if (!init.ok) throw new UploadRejectedError(describeUploadRejection('init', init.status, await readUploadErrorCode(init)));
        return init.json();
      };
      let identity = await begin();
      // The cloud knows this file from an upload that was cancelled, has ended, or was interrupted while it was put in
      // place, and would take no part of it again. Sent anew it is a new upload; if the file is there, the cloud says that
      // its name is taken. Nothing that is there is ever replaced.
      if (identity.state && identity.state !== 'UPLOADING') {
        fingerprint = await sha256(new Blob([JSON.stringify({ destination, source, again: crypto.randomUUID() })]));
        identity = await begin();
      }
      if (typeof identity.uploadId !== 'string' || !/^[a-f0-9]{64}$/.test(identity.uploadId) || identity.fingerprint !== fingerprint) throw new UploadRejectedError('Upload initialization returned no verified identity.');
      uploadId = identity.uploadId;
      batch.callbacks.onAccepted?.({ uploadId: identity.uploadId, sourcePath: file.name, destinationPath: destination, totalBytes: file.size,
        sessionHash: context.context.sessionHash, storageId: context.context.storageId });
      const uploadChunk = async (index: number) => {
        transfer.signal.throwIfAborted();
        const body = file.slice(index * this.chunkSize, Math.min((index + 1) * this.chunkSize, file.size));
        const hash = await sha256(body);
        let response: Response;
        try {
          response = await send(`${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/${uploadId}/chunk?chunkIndex=${index}`, {
            method: 'PUT', headers: { ...headers, 'Content-Type': 'application/octet-stream', 'X-Chunk-Sha256': hash }, body,
          });
        } catch (error) {
          if (transfer.signal.aborted) throw error;
          throw new UploadAmbiguousError(`Chunk ${index} outcome is unconfirmed. Inspect the host before retrying.`);
        }
        if (!response.ok) throw new UploadRejectedError(describeUploadRejection('chunk', response.status, await readUploadErrorCode(response), index));
        const acknowledgement = await response.json();
        if (acknowledgement.chunkIndex !== index) throw new UploadAmbiguousError(`Chunk ${index} acknowledgement is mismatched. Upload is unconfirmed.`);
        onProgress(body.size);
        transfer.signal.throwIfAborted();
      };
      let nextChunk = 0;
      let firstFailure: unknown = null;
      const worker = async () => {
        while (firstFailure === null && nextChunk < totalChunks) {
          const index = nextChunk++;
          try { await uploadChunk(index); }
          catch (error) {
            if (firstFailure === null) { firstFailure = error; transfer.abort(error); }
            return;
          }
        }
      };
      await Promise.all(Array.from({ length: Math.min(this.chunksInFlight, totalChunks) }, worker));
      if (firstFailure !== null) throw firstFailure;
      completionStarted = true;
      let complete: Response;
      try {
        complete = await send(`${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/${uploadId}/complete`, { method: 'POST', headers });
      } catch {
        throw new UploadAmbiguousError('Upload publication outcome is unknown. Inspect the destination; no automatic resend was attempted.');
      }
      let proof: any;
      if (complete.status === 504) {
        proof = await this.awaitPublication(send, `${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/${uploadId}/status`, headers, batch.callbacks.signal);
      } else if (!complete.ok) {
        throw new UploadRejectedError(describeUploadRejection('complete', complete.status, await readUploadErrorCode(complete)));
      } else {
        proof = await complete.json();
      }
      if (proof.state !== 'COMPLETED' || proof.path !== destination || proof.sha256 !== source.sha256 || proof.bytesWritten !== file.size || proof.fingerprint !== fingerprint) {
        throw new UploadAmbiguousError('Upload final-file proof is invalid. Inspect the destination; no automatic resend was attempted.');
      }
      const verifiedUploadId = uploadId;
      if (!verifiedUploadId) throw new UploadAmbiguousError('Upload completion returned without an upload identity. Inspect the destination; no automatic resend was attempted.');
      batch.verifiedResults.push({
        success: true,
        uploadId: verifiedUploadId,
        archiveName: batch.archiveLabel,
        status: String(proof.state),
        responseStatus: complete.status,
        bytesWritten: Number(proof.bytesWritten),
        sha256: String(proof.sha256),
        destinationPath: String(proof.path),
        response: proof,
      });
    } catch (error) {
      if (isAbortError(error)) {
        if (completionStarted) throw new UploadAmbiguousError('Upload publication outcome is unknown after the connection stopped. Inspect the destination.');
        try {
          await cleanupAcceptedUpload();
          throw new UploadCancelledError('You cancelled this upload. Nothing was saved.');
        } catch (cleanupError) {
          if (cleanupError instanceof UploadCancelledError) throw cleanupError;
          throw new UploadAmbiguousError('This upload stopped, but your cloud didn’t confirm it. If Enablit there still shows it, stop it there too.');
        }
      }
      throw error;
    } finally {
      outer?.removeEventListener('abort', forwardAbort);
    }
  }

}

function isAbortError(error: unknown): boolean {
  return error instanceof DOMException && error.name === 'AbortError'
    || (error instanceof Error && error.name === 'AbortError');
}

export const uploadManager = new UploadManager();
