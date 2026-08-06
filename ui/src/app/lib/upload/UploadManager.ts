import { createTarArchiveStream, filesToArchiveEntries } from "./tarStream";
import { consoleFetch } from "../../lib/apiUtils";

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

async function streamToBlob(stream: ReadableStream<Uint8Array>): Promise<Blob> {
  const reader = stream.getReader();
  const chunks: Uint8Array[] = [];
  
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    if (value) chunks.push(value);
  }
  
  return new Blob(chunks, { type: 'application/octet-stream' });
}

async function supportsRequestStreaming(): Promise<boolean> {
  try {
    const request = new Request('', {
      body: new ReadableStream(),
      method: 'POST',
      // @ts-ignore
      duplex: 'half'
    });
    return request.body instanceof ReadableStream;
  } catch {
    return false;
  }
}

class UploadManager {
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

    const batch: UploadBatch = {
      id: crypto.randomUUID(),
      files,
      archiveLabel,
      targetPath,
      sessionToken,
      relayBaseUrl,
      callbacks,
      headers,
    };

    this.queue.push(batch);
    if (!this.isProcessing) {
      await this.processQueue();
    }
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
        console.error(`Failed to upload batch ${batch.id}:`, normalizedError);
        batch.callbacks.onError?.(normalizedError);
      }
    }

    this.queue = [];
    this.isProcessing = false;
    this.currentBatchId = null;
  }

  private async uploadBatch(batch: UploadBatch): Promise<UploadResult> {
    const archiveEntries = filesToArchiveEntries(batch.files);
    const archive = createTarArchiveStream(archiveEntries);
    const uploadId = batch.id;
    const onProgress = batch.callbacks.onProgress ?? (() => {});
    let lastError: Error | null = null;

    for (let attempt = 0; attempt < 2; attempt += 1) {
      try {
        const result = await this.uploadArchiveViaRelay(
          batch,
          uploadId,
          archive.byteLength,
          () => createTarArchiveStream(archiveEntries).stream,
          attempt,
          (sent: number) => {
            const status: UploadStatus = sent >= archive.byteLength ? 'extracting' : 'uploading';
            onProgress(sent, archive.byteLength, status);
          }
        );

        if (result.success) {
          onProgress(archive.byteLength, archive.byteLength, 'success');
          return result;
        }

        throw new Error(result.error || 'Upload failed');
      } catch (error) {
        lastError = error instanceof Error ? error : new Error(String(error));
        if (lastError.message.includes('Upload sent but confirmation not received')) {
          onProgress(archive.byteLength, archive.byteLength, 'partial', lastError.message);
          throw lastError;
        }
        if (attempt === 0) {
          await new Promise((resolve) => setTimeout(resolve, 1200));
        }
      }
    }

    onProgress(0, 0, 'error', lastError?.message);
    throw lastError || new Error('Upload failed after retries');
  }

  private async uploadArchiveViaRelay(
    batch: UploadBatch,
    uploadId: string,
    totalBytes: number,
    streamFactory: () => ReadableStream<Uint8Array>,
    attempt: number,
    onProgress: (sent: number) => void,
  ): Promise<UploadResult> {
    const normalizedBaseUrl = batch.relayBaseUrl.replace(/\/+$/, '');
    const targetPath = normalizeTargetPath(batch.targetPath);
    const params = new URLSearchParams();
    if (targetPath) {
      params.set('targetPath', targetPath);
    }

    const uploadUrl = `${normalizedBaseUrl}/api/upload/archive${params.toString() ? `?${params.toString()}` : ''}`;
    const headers: Record<string, string> = {
      ...batch.headers,
      'Content-Type': 'application/x-tar',
      'X-Archive-Name': encodeURIComponent(batch.archiveLabel),
      'X-Upload-Id': uploadId,
      'X-Batch-Id': uploadId,
      'X-Target-Path': encodeURIComponent(targetPath),
    };

    if (batch.sessionToken) {
      headers.Authorization = headers.Authorization || `Bearer ${batch.sessionToken}`;
      headers['X-Session-Token'] = headers['X-Session-Token'] || batch.sessionToken;
    }

    let response: Response;
    let fallbackUsed = false;
    const stream = this.withProgress(streamFactory(), totalBytes, onProgress);

    try {
      const streamingSupported = await supportsRequestStreaming();
      
      if (streamingSupported) {
        response = await consoleFetch(uploadUrl, {
          method: 'POST',
          headers,
          body: stream,
          // @ts-ignore
          duplex: 'half',
        } as RequestInit & { duplex: 'half' });
      } else {
        throw new Error('ReadableStream uploading is not supported');
      }
    } catch (error: any) {
      if (
        error?.message?.includes('ReadableStream') || 
        error?.message?.includes('not supported') ||
        error?.name === 'TypeError'
      ) {
        console.warn('[Upload] Stream upload not supported, retrying with blob');
        fallbackUsed = true;
        const freshStream = this.withProgress(streamFactory(), totalBytes, onProgress);
        const blob = await streamToBlob(freshStream);
        
        headers['Content-Length'] = String(blob.size);
        
        response = await consoleFetch(uploadUrl, {
          method: 'POST',
          headers,
          body: blob,
        });
      } else {
        throw error;
      }
    }

    const responsePayload = await parseResponsePayload(response);
    if (!response.ok) {
      const message = extractErrorMessage(responsePayload) || `Archive upload failed (${response.status})`;
      throw new Error(attempt > 0 ? `${message} after retry` : message);
    }

    return {
      success: true,
      uploadId,
      archiveName: batch.archiveLabel,
      status: typeof responsePayload === 'object' && responsePayload && 'status' in responsePayload
        ? String((responsePayload as { status?: unknown }).status)
        : undefined,
      response: responsePayload,
    };
  }

  private withProgress(
    stream: ReadableStream<Uint8Array>,
    totalBytes: number,
    onProgress: (sent: number) => void,
  ): ReadableStream<Uint8Array> {
    const reader = stream.getReader();
    let sent = 0;

    return new ReadableStream<Uint8Array>({
      async pull(controller) {
        const { done, value } = await reader.read();
        if (done) {
          controller.close();
          return;
        }

        if (value && value.byteLength > 0) {
          sent += value.byteLength;
          onProgress(Math.min(sent, totalBytes));
          controller.enqueue(value);
        }
      },
      async cancel(reason) {
        await reader.cancel(reason);
      },
    });
  }
}

function normalizeTargetPath(path: string): string {
  const trimmed = path.trim();
  if (!trimmed || trimmed === '/') {
    return '';
  }
  return trimmed.replace(/\\/g, '/').replace(/^\/+/, '').replace(/\/+$/, '').replace(/\/+/g, '/');
}

async function parseResponsePayload(response: Response): Promise<unknown> {
  const text = await response.text().catch(() => '');
  if (!text) {
    return null;
  }

  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

function extractErrorMessage(payload: unknown): string | null {
  if (!payload) {
    return null;
  }
  if (typeof payload === 'string') {
    return payload;
  }
  if (typeof payload === 'object') {
    const maybePayload = payload as { error?: unknown; message?: unknown; details?: unknown };
    return [maybePayload.message, maybePayload.error, maybePayload.details]
      .find((value): value is string => typeof value === 'string' && value.trim().length > 0) ?? null;
  }
  return null;
}

export const uploadManager = new UploadManager();
