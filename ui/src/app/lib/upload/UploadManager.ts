import { filesToArchiveEntries } from "./tarStream";
import { consoleFetch } from "../../lib/apiUtils";
import { canonicalPath, sha256, tokenDigest } from '../offline/OfflineContext';
import { hashSource } from '../offline/SourceHash';

export type UploadStatus = 'idle' | 'uploading' | 'finalizing' | 'extracting' | 'success' | 'error' | 'partial';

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
  request?: typeof consoleFetch;
}

interface UploadContext {
  version: 1;
  nodeId: string;
  sessionHash: string;
  storageId: string;
  expiresAt: number;
  permissions: string[];
}

export type ProgressCallback = (sent: number, total: number, status: UploadStatus, errorMessage?: string) => void;

export interface UploadResult {
  success: boolean;
  uploadId: string;
  archiveName: string;
  status?: string;
  response?: unknown;
  error?: string;
}

export interface UploadCallbacks {
  onProgress?: ProgressCallback;
  onComplete?: (result: UploadResult) => void;
  onError?: (error: Error) => void;
}

class UploadManager {
  private readonly chunkSize = 5 * 1024 * 1024;
  private queue: UploadBatch[] = [];
  private isProcessing = false;
  private currentBatchId: string | null = null;

  async enqueue(
    files: File[],
    targetPath: string,
    sessionToken: string | null,
    relayBaseUrl: string,
    callbacks: UploadCallbacks = {},
    headers: Record<string, string> = {},
    request?: typeof consoleFetch,
  ) {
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
      sources: await Promise.all(files.map(async (file, index) => {
        const source = file.slice();
        if (source.size !== file.size) throw new Error('Source bytes do not match their declared size.');
        return { path: canonicalPath([canonicalPath(targetPath), archiveEntries[index].path].filter(Boolean).join('/')),
          size: source.size, sha256: await hashSource(source) };
      })),
    };

    this.queue.push(batch);
    if (!this.isProcessing) {
      void this.processQueue();
    }
    await settled;
  }

  private async processQueue() {
    this.isProcessing = true;

    for (const batch of this.queue) {
      this.currentBatchId = batch.id;
      try {
        const result = await this.uploadBatch(batch);
        batch.callbacks.onComplete?.(result);
      } catch (error) {
        const normalizedError = error instanceof Error ? error : new Error(String(error));
        batch.callbacks.onError?.(normalizedError);
      }
    }

    this.queue = [];
    this.isProcessing = false;
    this.currentBatchId = null;
  }

  private async uploadBatch(batch: UploadBatch): Promise<UploadResult> {
    const uploadId = batch.id;
    const onProgress = batch.callbacks.onProgress ?? (() => {});
    const totalBytes = batch.sources.reduce((total, source) => total + source.size, 0);
    let sentBytes = 0;
    try {
      const headers = await this.captureUploadContext(batch);
      for (let index = 0; index < batch.files.length; index++) {
        const file = batch.files[index];
        const source = batch.sources[index];
        await this.uploadFileViaV1(batch, headers, file, source, (bytes) => {
          sentBytes += bytes;
          onProgress(sentBytes, totalBytes, 'uploading');
        });
        onProgress(sentBytes, totalBytes, sentBytes === totalBytes ? 'finalizing' : 'uploading');
      }
      onProgress(totalBytes, totalBytes, 'success');
      return { success: true, uploadId, archiveName: batch.archiveLabel, status: 'COMPLETED' };
    } catch (error) {
      const failure = error instanceof Error ? error : new Error(String(error));
      // An extraction/network failure may follow publication. Never blindly resend an archive.
      onProgress(sentBytes, totalBytes, 'partial', failure.message);
      throw failure;
    }
  }

  private async captureUploadContext(batch: UploadBatch): Promise<Record<string, string>> {
    const base = batch.relayBaseUrl.replace(/\/+$/, '');
    const headers: Record<string, string> = { ...batch.headers };
    if (batch.sessionToken) headers.Authorization = headers.Authorization || `Bearer ${batch.sessionToken}`;
    const contextResponse = await (batch.request ?? consoleFetch)(`${base}/api/uploads/v1/context`, { headers });
    if (!contextResponse.ok) throw new Error(`Upload context unavailable (HTTP ${contextResponse.status}).`);
    const context = await contextResponse.json() as UploadContext;
    const nodeId = headers['X-Node-Id'] || headers['x-node-id'];
    if (context.version !== 1 || typeof nodeId !== 'string' || context.nodeId !== nodeId ||
      typeof context.sessionHash !== 'string' || typeof context.storageId !== 'string' ||
      !Number.isSafeInteger(context.expiresAt) || context.expiresAt <= Date.now() ||
      !Array.isArray(context.permissions) || !context.permissions.includes('UPLOAD') ||
      await tokenDigest(batch.sessionToken || headers.Authorization?.replace(/^Bearer\s+/i, '') || '') !== context.sessionHash) {
      throw new Error('The host returned an invalid or mismatched versioned upload context.');
    }
    return { ...headers, Authorization: headers.Authorization || `Bearer ${batch.sessionToken}`, 'X-Storage-Context': context.storageId };
  }

  private async uploadFileViaV1(batch: UploadBatch, headers: Record<string, string>, file: File, source: { path: string; size: number; sha256: string }, onProgress: (bytes: number) => void): Promise<void> {
    const destination = canonicalPath(source.path);
    const filename = destination.split('/').pop()!;
    const targetPath = destination.split('/').slice(0, -1).join('/');
    const fingerprint = await sha256(new Blob([JSON.stringify({ destination, source })]));
    const totalChunks = Math.max(1, Math.ceil(file.size / this.chunkSize));
    const init = await (batch.request ?? consoleFetch)(`${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/init`, {
      method: 'POST', headers: { ...headers, 'Content-Type': 'application/json' },
      body: JSON.stringify({ version: 1, filename, targetPath, totalSize: file.size, totalChunks, chunkSize: this.chunkSize, sha256: source.sha256, fingerprint }),
    });
    if (!init.ok) throw new Error(`Upload initialization failed (HTTP ${init.status}).`);
    const identity = await init.json();
    if (typeof identity.uploadId !== 'string' || !/^[a-f0-9]{64}$/.test(identity.uploadId) || identity.fingerprint !== fingerprint) throw new Error('Upload initialization returned no verified identity.');
    for (let index = 0; index < totalChunks; index++) {
      const body = file.slice(index * this.chunkSize, Math.min((index + 1) * this.chunkSize, file.size));
      const hash = await sha256(body);
      const response = await (batch.request ?? consoleFetch)(`${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/${identity.uploadId}/chunk?chunkIndex=${index}`, {
        method: 'PUT', headers: { ...headers, 'Content-Type': 'application/octet-stream', 'X-Chunk-Sha256': hash }, body,
      });
      if (!response.ok) throw new Error(`Chunk ${index} outcome is unconfirmed (HTTP ${response.status}).`);
      const acknowledgement = await response.json();
      if (acknowledgement.chunkIndex !== index) throw new Error(`Chunk ${index} acknowledgement is mismatched. Upload is unconfirmed.`);
      onProgress(body.size);
    }
    const complete = await (batch.request ?? consoleFetch)(`${batch.relayBaseUrl.replace(/\/+$/, '')}/api/uploads/v1/${identity.uploadId}/complete`, {
      method: 'POST', headers,
    });
    if (!complete.ok) throw new Error(`Upload finalization is unconfirmed (HTTP ${complete.status}).`);
    const proof = await complete.json();
    if (proof.state !== 'COMPLETED' || proof.path !== destination || proof.sha256 !== source.sha256 || proof.bytesWritten !== file.size || proof.fingerprint !== fingerprint) {
      throw new Error('Upload final-file proof is invalid. Inspect the destination; no automatic resend was attempted.');
    }
  }

}

export const uploadManager = new UploadManager();
