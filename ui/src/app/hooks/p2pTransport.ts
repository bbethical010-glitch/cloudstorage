/**
 * P2P Transport Layer — WebRTC DataChannel API Communication
 * Standardized on 24-byte binary header protocol for large file transfers.
 */

import { uuidToBytes, bytesToUuid } from '../lib/p2p/uuidUtils';
import { encryptChunk, decryptChunk, getVaultKey, getVaultKeyId, encryptFilename } from '../lib/crypto';
import { DirectStream, DOWNLOAD_STOPPED, RouteLostError, stoppedError, type ByteSource } from '../lib/p2p/directStream';
import { assertVersionedUploadPath } from '../lib/upload/uploadContract';
import { sha256 as nobleSha256 } from '@noble/hashes/sha2.js';

const isSafari = /^((?!chrome|android).)*safari/i.test(navigator.userAgent);
const DEFAULT_CHUNK_SIZE = isSafari ? 16348 : 65536;
let currentChunkSize = DEFAULT_CHUNK_SIZE;

// Fix 5 & Phase 3: Adaptive chunk sizing limits based on browser
const MIN_CHUNK_SIZE = 8 * 1024;   // 8 KB min
const MAX_CHUNK_SIZE = isSafari ? 16348 : 65536;
const MAX_STREAM_RESPONSE_BYTES = 50 * 1024 * 1024;

function ownedBytes(value: Uint8Array): Uint8Array<ArrayBuffer> {
  const copy = new Uint8Array(value.length);
  copy.set(value);
  return copy;
}

// Binary Protocol Message Types (used for Uploads)
const MSG_TYPE_DATA = 0;
const MSG_TYPE_START = 1;
const MSG_TYPE_END = 2;
const MSG_TYPE_ACK = 3;
const MSG_TYPE_ERROR = 4;

export interface P2PResponse {
  ok: boolean;
  status: number;
  headers: Record<string, string>;
  arrayBuffer(): Promise<ArrayBuffer>;
  json(): Promise<any>;
  text(): Promise<string>;
  blob(): Promise<Blob>;
}

/**
 * An API reply the phone streams instead of sending in one message (any GET reply over one 16 348-byte chunk, such as
 * a folder listing of more than about 45 files): `res-start`, then data frames on the files channel, each acknowledged
 * with `download_progress`, then `download_complete` with the SHA-256. Without this the reply was never acknowledged:
 * the phone marked it "Interrupted" in Activity after 30 s and the request waited for its timeout.
 */
interface StreamedReply {
  status: number;
  headers: Record<string, string>;
  size: number;
  chunks: Uint8Array[];
  received: number;
  digest: ReturnType<typeof nobleSha256.create>;
}
/** A streamed reply the browser could not accept as sent. Not retried over the direct link; the relay is used instead. */
class StreamedReplyRefused extends Error {}

/** A streamed API reply larger than this is refused; the request then falls back to the relay. */
const MAX_STREAMED_REPLY_BYTES = 16 * 1024 * 1024;

interface PendingRequest {
  resolve: (value: P2PResponse) => void;
  reject: (reason: any) => void;
  chunks?: Uint8Array[];
  headers?: Record<string, string>;
  status?: number;
  ackTimeout?: any;
  connectionFailedHandler?: () => void;
}

/** A part of an upload on its way over the direct link, until the device has answered. */
interface SentPart {
  answer(response: P2PResponse): void;
  fail(error: Error): void;
  /** How much must have left this browser before the device can answer; unknown until all of it is handed over. */
  endsAt: number;
  waitingSince: number;
}
/** 64 KiB with the header, as the app sends them; Safari takes less. */
const PART_FRAME_BYTES = (isSafari ? 16_348 : 65_536) - 21;
/** No more on its way than the link carries off, so that a cancel takes effect soon. */
const PART_BUFFER_BYTES = 1024 * 1024;
const PART_BEAT_MS = 2_000;
/** As for a download: shorter than a person waits before they wonder. */
const PART_QUIET_MS = 8_000;
/** Its drive has to write the part first, and may have to wake up. */
const PART_ANSWER_MS = 60_000;
/** An app from before 1.0.4 doesn't answer the greeting; over a slow link the answer takes a while. */
const GREETING_MS = 5_000;

interface UploadStreamOptions {
  method?: string;
  headers?: Record<string, string>;
  fileName?: string;
  displayName?: string;
  size?: number;
  onProgress?: (sentBytes: number) => void;
}

export class P2PFileReceiver {
  public transferId: string;
  public fileName: string;
  public fileSize: number;
  public offset: number = 0;
  
  private writable: any | null = null;
  private chunks: Uint8Array[] = [];
  private inMemoryOnly: boolean;
  private onProgress: (bytes: number) => void;
  private onComplete: (blob?: Blob) => void;
  private onError: (err: any) => void;
  private readonly digest = nobleSha256.create();
  public isSecureVault: boolean = false;

  constructor(
    transferId: string,
    fileName: string,
    fileSize: number,
    inMemoryOnly: boolean,
    onProgress: (bytes: number) => void,
    onComplete: (blob?: Blob) => void,
    onError: (err: any) => void,
    isSecureVault: boolean = false
  ) {
    this.transferId = transferId;
    this.fileName = fileName;
    this.fileSize = fileSize;
    this.inMemoryOnly = inMemoryOnly;
    this.onProgress = onProgress;
    this.onComplete = onComplete;
    this.onError = onError;
    this.isSecureVault = isSecureVault;
  }

  async init() {
    if (!this.inMemoryOnly && 'showSaveFilePicker' in window) {
      try {
        const handle = await (window as any).showSaveFilePicker({
          suggestedName: this.fileName,
        });
        this.writable = await handle.createWritable();
        console.log('[P2PFileReceiver] Initialized with File System Access API');
        return true;
      } catch (e) {
        console.warn('[P2PFileReceiver] File System Access API picker failed or dismissed, falling back to memory', e);
      }
    }
    console.log('[P2PFileReceiver] Initialized with in-memory fallback');
    return false;
  }

  async writeChunk(chunkOffset: number, data: Uint8Array) {
    if (chunkOffset !== this.offset) {
      if (chunkOffset < this.offset) {
        console.log(`[P2PFileReceiver] Ignoring duplicate chunk at offset ${chunkOffset}`);
        return;
      }
      throw new Error(`Out of order chunk received: expected ${this.offset}, got ${chunkOffset}`);
    }

    if (this.offset + data.length > MAX_STREAM_RESPONSE_BYTES ||
        (this.fileSize > 0 && this.offset + data.length > this.fileSize)) {
      throw new Error('Stream size limit exceeded');
    }

    if (this.writable) {
      await this.writable.write({
        type: 'write',
        position: chunkOffset,
        data: data
      });
    } else {
      this.chunks.push(data);
    }

    this.digest.update(data);
    this.offset += data.length;
    this.onProgress(this.offset);
  }

  async complete(receivedSha256: string) {
    try {
      if (this.writable) {
        await this.writable.close();
        this.writable = null;
        console.log('[P2PFileReceiver] File closed successfully');
        if (receivedSha256) {
          const calculatedSha256 = Array.from(this.digest.digest()).map(b => b.toString(16).padStart(2, '0')).join('');
          if (calculatedSha256 !== receivedSha256) throw new Error('Integrity check failed: SHA-256 mismatch');
        }
        this.onComplete();
      } else {
        const blob = new Blob(this.chunks.map(ownedBytes).map(value => value.buffer), { type: 'application/octet-stream' });
        this.chunks = []; // free memory immediately
        
        if (receivedSha256) {
          const stream = blob.stream();
          const reader = stream.getReader();
          const parts: Uint8Array[] = [];
          while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            if (value) parts.push(value);
          }
          const totalLen = parts.reduce((acc, p) => acc + p.length, 0);
          const combinedBytes = new Uint8Array(totalLen);
          let cur = 0;
          for (const p of parts) {
            combinedBytes.set(p, cur);
            cur += p.length;
          }
          const hashBuffer = await crypto.subtle.digest('SHA-256', combinedBytes.buffer);
          const hashArray = Array.from(new Uint8Array(hashBuffer));
          const calculatedSha256 = hashArray.map(b => b.toString(16).padStart(2, '0')).join('');
          
          if (calculatedSha256 !== receivedSha256) {
            console.error(`[SHA256] Expected ${receivedSha256}, got ${calculatedSha256}`);
            throw new Error('Integrity check failed: SHA-256 mismatch');
          } else {
            console.log('[SHA256] Verification passed!');
          }
        }
        
        this.onComplete(blob);
      }
    } catch (e) {
      this.onError(e);
    }
  }

  async abort(err: any) {
    if (this.writable) {
      try {
        await this.writable.abort();
      } catch (e) {}
      this.writable = null;
    }
    this.chunks = [];
    this.onError(err);
  }

  async destroy() {
    if (this.writable) {
      try {
        await this.writable.abort();
      } catch (e) {}
      this.writable = null;
    }
    this.chunks = [];
  }
}

export class P2PTransport {
  private controlDc: RTCDataChannel | null = null;
  private filesDc: RTCDataChannel | null = null;
  private pending = new Map<string, PendingRequest>();
  private streamedReplies = new Map<string, StreamedReply>();
  /** Files being read over the direct link. Each has its own id, so several run side by side. */
  private directStreams = new Map<string, DirectStream>();
  private linkHeardAt = 0;
  private sentParts = new Map<string, SentPart>();
  /** What the app at the other end said it can do. */
  partsWelcome = false;
  private greetedAt = 0;
  /** The link went quiet while a part was being sent. It can take half a minute to say that it is dead. */
  private partsQuiet = false;
  private partsHeardAt = 0;
  private partBytes = 0;
  private partWatch: ReturnType<typeof setInterval> | null = null;
  private _ready = false;
  private activeReceiver: P2PFileReceiver | null = null;
  // Deferred completion: stores sha256 when download_complete arrives before all bytes
  private pendingCompletion: { transferId: string; sha256: string } | null = null;

  public get dataChannel(): RTCDataChannel | null {
    return this.controlDc;
  }

  get ready(): boolean {
    return this._ready && this.controlDc?.readyState === 'open' && this.filesDc?.readyState === 'open';
  }

  /** Whether parts of an upload can go over the direct link now. */
  get takesParts(): boolean { return this.ready && this.partsWelcome && !this.partsQuiet; }
  /** Whether the app's word on that may still come. */
  get awaitsGreeting(): boolean { return this.ready && !this.partsWelcome && Date.now() - this.greetedAt < GREETING_MS; }

  /** Asks what the app at the other end can do. Without a piece size, which would change how it sends files. */
  private greet(control: RTCDataChannel) {
    this.greetedAt = Date.now();
    try { control.send(JSON.stringify({ type: 'handshake', answer: true })); }
    catch (error) { console.warn('[P2P] The greeting was not sent:', error); }
  }

  attach(controlChannel: RTCDataChannel, filesChannel: RTCDataChannel) {
    this.loseParts('The direct connection was replaced.');
    this.partsWelcome = false;
    this.partsQuiet = false;
    this.controlDc = controlChannel;
    this.filesDc = filesChannel;

    controlChannel.binaryType = 'arraybuffer';
    filesChannel.binaryType = 'arraybuffer';
    filesChannel.bufferedAmountLowThreshold = 512 * 1024;

    controlChannel.addEventListener('open', () => {
      this._ready = true;
      console.log('[P2P] Control channel open — transport ready');
      
      try {
        // Phase 3: Send browser capability handshake for MTU negotiation
        this.controlDc?.send(JSON.stringify({
          type: 'handshake',
          browser: isSafari ? 'Safari' : 'Other',
          maxChunkSize: MAX_CHUNK_SIZE,
          answer: true
        }));
        this.greetedAt = Date.now();
      } catch (e) {
        console.error('[P2P] Failed to send MTU handshake', e);
      }
    });

    controlChannel.addEventListener('close', () => {
      this._ready = false;
      console.log('[P2P] Control channel closed');
      const error = new Error('Control channel closed');
      this.pending.forEach((req) => req.reject(error));
      this.pending.clear();
      this.streamedReplies.clear();
      this.loseDirectStreams();
      if (this.controlDc === controlChannel) this.loseParts('The direct connection closed.');
    });

    controlChannel.addEventListener('message', (event: MessageEvent) => {
      if (typeof event.data === 'string') {
        this.handleControlTextMessage(event.data);
      }
    });

    filesChannel.addEventListener('open', () => {
      console.log('[P2P] Files channel open');
    });

    filesChannel.addEventListener('close', () => {
      console.log('[P2P] Files channel closed');
      this.loseDirectStreams();
      if (this.filesDc === filesChannel) this.loseParts('The direct connection closed.');
      if (this.activeReceiver) {
        this.activeReceiver.abort(new Error('Files channel closed mid-transfer'));
        this.activeReceiver = null;
      }
    });

    filesChannel.addEventListener('message', (event: MessageEvent) => {
      if (event.data instanceof ArrayBuffer) {
        this.partsHeard();
        this.handleFilesBinaryChunk(event.data);
      }
    });

    if (controlChannel.readyState === 'open' && filesChannel.readyState === 'open') {
      this._ready = true;
    }
    // The page attaches once both channels are open, and then no 'open' comes any more.
    if (controlChannel.readyState === 'open') this.greet(controlChannel);

    // Fix 5: Start ping/pong health monitoring
    this.startHealthMonitor();
  }

  // Fix 5: Periodic ping/pong to detect zombie connections
  private pingInterval: any = null;
  private lastPong: number = Date.now();

  private startHealthMonitor() {
    this.stopHealthMonitor();
    this.lastPong = Date.now();
    this.pingInterval = setInterval(() => {
      if (!this.controlDc || this.controlDc.readyState !== 'open') {
        this.stopHealthMonitor();
        return;
      }
      if (Date.now() - this.lastPong > 30000) {
        console.warn('[P2P] No pong received in 30s, connection may be dead');
        currentChunkSize = Math.max(MIN_CHUNK_SIZE, currentChunkSize / 2);
      }
      try {
        this.controlDc.send(JSON.stringify({ type: 'ping', ts: Date.now() }));
      } catch (e) {
        console.warn('[P2P] Ping send failed:', e);
      }
    }, 10000);
  }

  private stopHealthMonitor() {
    if (this.pingInterval) {
      clearInterval(this.pingInterval);
      this.pingInterval = null;
    }
  }

  private async sendWithBackpressure(data: Uint8Array): Promise<void> {
    if (!this.filesDc || this.filesDc.readyState !== 'open') {
      throw new Error('DataChannel closed mid-transfer');
    }

    if (this.filesDc.bufferedAmount > 1024 * 1024) {
      await new Promise<void>((resolve, reject) => {
        const onLow = () => {
          this.filesDc?.removeEventListener('bufferedamountlow', onLow);
          resolve();
        };
        this.filesDc?.addEventListener('bufferedamountlow', onLow);
        setTimeout(resolve, 15000);
      });
    }

    if (this.filesDc.readyState === 'open') {
      this.filesDc.send(ownedBytes(data).buffer);
    } else {
      throw new Error('DataChannel closed before send');
    }
  }

  async fetch(path: string, options: any = {}): Promise<P2PResponse> {
    if (!this.controlDc || this.controlDc.readyState !== 'open') throw new Error('Control data channel is not open');

    const id = crypto.randomUUID();
    const [pathPart, queryPart] = path.split('?');

    // Only reads are asked again. A change (delete, move, rename…) the phone may already have made must never be
    // sent twice; the caller reports it as unconfirmed instead.
    const maxRetries = (options.method || 'GET').toUpperCase() === 'GET' ? 2 : 0;
    let lastError: any;

    for (let attempt = 0; attempt <= maxRetries; attempt++) {
      if (attempt > 0) {
        console.log(`[P2P] Retry attempt ${attempt} for ${path}`);
        await new Promise(r => setTimeout(r, 1000 * attempt));
        if (!this.controlDc || this.controlDc.readyState !== 'open') {
          throw new Error('Data channel closed during retry');
        }
      }

      try {
        const result = await new Promise<P2PResponse>((resolve, reject) => {
          this.pending.set(id, { resolve, reject });

          const request = {
            type: 'req',
            id,
            method: options.method || 'GET',
            path: pathPart,
            query: queryPart || '',
            headers: options.headers || {},
            body: options.bodyB64 || null
          };

          try {
            this.controlDc!.send(JSON.stringify(request));
          } catch (e) {
            this.pending.delete(id);
            reject(e);
          }

          setTimeout(() => {
            if (this.pending.has(id)) {
              this.pending.delete(id);
              this.streamedReplies.delete(id);
              reject(new Error(`P2P request timed out: ${path}`));
            }
          }, 120000);
        });
        return result;
      } catch (e) {
        lastError = e;
        // A refused streamed reply would be refused again: go straight to the relay instead of asking twice more.
        if (e instanceof StreamedReplyRefused) throw e;
        if (attempt < maxRetries && this.controlDc?.readyState === 'open') {
          continue;
        }
        throw e;
      }
    }
    throw lastError;
  }

  async uploadStream(
    path: string,
    query: string,
    stream: ReadableStream<Uint8Array>,
    options: UploadStreamOptions = {},
  ): Promise<P2PResponse> {
    assertVersionedUploadPath(path);
    if (!this.filesDc || this.filesDc.readyState !== 'open') throw new Error('Files data channel is not open');

    const id = crypto.randomUUID();
    const idBytes = uuidToBytes(id);
    const method = options.method || 'POST';

    return new Promise<P2PResponse>((resolve, reject) => {
      this.pending.set(id, { resolve, reject });

      const uploadProcess = async () => {
        try {
          const isSecureVault = path.includes('/SecureVault') || query.includes('SecureVault');
          let safeFileName = options.fileName || options.displayName || 'upload.tar';
          if (isSecureVault) {
            const key = await getVaultKey();
            if (!key) throw new Error('VAULT_UNAVAILABLE');
            safeFileName = await encryptFilename(key, safeFileName);
          }

          const startPayload = JSON.stringify({
            method, path, query,
            headers: options.headers || {},
            contentLength: options.size ?? -1,
            fileName: safeFileName
          });
          const startPayloadBytes = new TextEncoder().encode(startPayload);
          let seqNum = 0;

          const startPacket = new Uint8Array(16 + 1 + 4 + startPayloadBytes.length);
          startPacket.set(idBytes, 0);
          startPacket.set([MSG_TYPE_START], 16);
          new DataView(startPacket.buffer).setUint32(17, seqNum++, false);
          startPacket.set(startPayloadBytes, 21);
          await this.sendWithBackpressure(startPacket);

          const reader = stream.getReader();
          let sentBytes = 0;
          try {
            while (true) {
              const { done, value } = await reader.read();
              if (done) break;

              const data = value instanceof Uint8Array ? value : new Uint8Array(value);
              let offset = 0;
              while (offset < data.length) {
                const chunkLen = Math.min(currentChunkSize, data.length - offset);
                let chunkSlice = data.slice(offset, offset + chunkLen);
                
                if (isSecureVault) {
                  const key = await getVaultKey();
                  if (!key) throw new Error('VAULT_UNAVAILABLE');
                  chunkSlice = ownedBytes(await encryptChunk(key, chunkSlice));
                }
                
                const packet = new Uint8Array(16 + 1 + 4 + chunkSlice.length);
                packet.set(idBytes, 0);
                packet.set([MSG_TYPE_DATA], 16);
                new DataView(packet.buffer).setUint32(17, seqNum++, false);
                packet.set(chunkSlice, 21);

                await this.sendWithBackpressure(packet);
                offset += chunkLen;
                sentBytes += chunkLen;
                options.onProgress?.(sentBytes);
              }
            }

            const endPacket = new Uint8Array(16 + 1 + 4);
            endPacket.set(idBytes, 0);
            endPacket.set([MSG_TYPE_END], 16);
            new DataView(endPacket.buffer).setUint32(17, seqNum++, false);
            await this.sendWithBackpressure(endPacket);

            const req = this.pending.get(id);
            const cleanupAckWait = () => {
              if (req?.ackTimeout) clearTimeout(req.ackTimeout);
              if (req?.connectionFailedHandler) {
                window.removeEventListener('connection-failed', req.connectionFailedHandler);
              }
            };

            const ackTimeout = setTimeout(() => {
              if (this.pending.has(id)) {
                cleanupAckWait();
                this.pending.delete(id);
                reject(new Error('Upload sent but confirmation not received. Check your Drive to see if the file arrived.'));
              }
            }, 300000);

            if (req) {
              req.ackTimeout = ackTimeout;
              req.connectionFailedHandler = () => {
                if (this.pending.has(id)) {
                  cleanupAckWait();
                  this.pending.delete(id);
                  reject(new Error('Connection lost while waiting for upload confirmation'));
                }
              };
              window.addEventListener('connection-failed', req.connectionFailedHandler, { once: true });
            }

          } finally {
            reader.releaseLock();
          }
        } catch (error) {
          this.pending.delete(id);
          reject(error);
        }
      };

      uploadProcess();
    });
  }

  /**
   * Reads a file over the direct link. Unlike [fetch], nothing is collected here: the reader gets the bytes as they come
   * and the phone waits for a slow reader.
   */
  async openStream(path: string, headers: Record<string, string>, quietMs: number, signal?: AbortSignal): Promise<ByteSource> {
    signal?.throwIfAborted();
    const control = this.controlDc;
    if (!this.ready || !control) throw new RouteLostError('There is no direct connection.');
    const id = crypto.randomUUID();
    const [pathname, query] = path.split('?');
    const stream = new DirectStream(
      message => { if (control.readyState === 'open') control.send(JSON.stringify({ ...message, transferId: id })); },
      () => { this.directStreams.delete(id); },
      quietMs,
      () => this.linkHeardAt,
    );
    this.directStreams.set(id, stream);
    const stop = () => stream.cancel();
    signal?.addEventListener('abort', stop, { once: true });
    try {
      control.send(JSON.stringify({ type: 'req', id, method: 'GET', path: pathname, query: query || '', headers, body: null }));
      await stream.answered();
      return stream;
    } catch (error) {
      this.directStreams.delete(id);
      signal?.throwIfAborted();
      throw error instanceof RouteLostError ? error : new RouteLostError(error instanceof Error ? error.message : String(error));
    } finally { signal?.removeEventListener('abort', stop); }
  }

  /**
   * Sends one part of a verified upload over the direct link and gives the device's answer. Fails with [RouteLostError]
   * if the link did; the same part can then go another way, because the device keeps each part only once. The app does
   * the same between two devices (DirectWay.kt, `put`).
   */
  async putPart(path: string, headers: Record<string, string>, part: Blob, signal?: AbortSignal | null): Promise<P2PResponse> {
    signal?.throwIfAborted();
    const bytes = new Uint8Array(await part.arrayBuffer());
    signal?.throwIfAborted();
    const files = this.filesDc;
    if (!this.takesParts || !files) throw new RouteLostError('There is no direct connection for this part.');
    const id = crypto.randomUUID();
    const idBytes = uuidToBytes(id);
    const [pathname, query] = path.split('?');
    let answer: P2PResponse | null = null;
    let failure: Error | null = null;
    let wake = () => {};
    const news = () => new Promise<void>(resolve => { wake = resolve; });
    const sent: SentPart = {
      answer: response => { answer = response; wake(); },
      fail: error => { failure ??= error; wake(); },
      endsAt: Infinity,
      waitingSince: 0,
    };
    let number = 0;
    let ended = false;
    const frame = (type: number, data: Uint8Array) => {
      const packet = new Uint8Array(21 + data.byteLength);
      packet.set(idBytes);
      packet[16] = type;
      new DataView(packet.buffer).setUint32(17, number, false);
      packet.set(data, 21);
      try {
        if (files.readyState !== 'open') throw new Error('closed');
        files.send(packet);
      } catch { throw new RouteLostError('The direct connection takes nothing more.'); }
      number++;
      this.partBytes += packet.byteLength;
    };
    const check = () => { if (failure) throw failure; };
    const stop = () => sent.fail(signal!.reason);
    const drained = () => wake();
    this.sentParts.set(id, sent);
    this.watchParts();
    signal?.addEventListener('abort', stop, { once: true });
    files.addEventListener('bufferedamountlow', drained);
    try {
      frame(MSG_TYPE_START, new TextEncoder().encode(JSON.stringify({ method: 'PUT', path: pathname, query: query ?? '', headers, contentLength: bytes.byteLength })));
      for (let at = 0; at < bytes.byteLength && !answer; at += PART_FRAME_BYTES) {
        while (files.bufferedAmount > PART_BUFFER_BYTES && !failure && !answer) await news();
        check();
        frame(MSG_TYPE_DATA, bytes.subarray(at, at + PART_FRAME_BYTES));
      }
      frame(MSG_TYPE_END, new Uint8Array(0));
      ended = true;
      sent.endsAt = this.partBytes;
      sent.waitingSince = Date.now();
      while (!answer) { check(); await news(); }
      return answer;
    } finally {
      this.sentParts.delete(id);
      signal?.removeEventListener('abort', stop);
      files.removeEventListener('bufferedamountlow', drained);
      // Stopped halfway: the end, too early, makes the device drop what it has of the part. It would keep it otherwise.
      if (!ended && number > 0) try { frame(MSG_TYPE_END, new Uint8Array(0)); } catch { /* dropped there with the link */ }
    }
  }

  private partsHeard() { this.partsHeardAt = Date.now(); this.partsQuiet = false; }

  private loseParts(why: string) {
    for (const part of [...this.sentParts.values()]) part.fail(new RouteLostError(why));
  }

  /** While parts are on their way the device is made to answer: a dead link can take half a minute to say so. */
  private watchParts() {
    if (this.partWatch) return;
    const left = () => this.partBytes - (this.filesDc?.bufferedAmount ?? 0);
    let gone = left();
    let ticked = Date.now();
    this.partsHeardAt = ticked;
    this.partWatch = setInterval(() => {
      if (this.sentParts.size === 0) { clearInterval(this.partWatch!); this.partWatch = null; return; }
      const now = Date.now();
      // On a slow line the device's word waits behind a part. But the line only takes more once what came before arrived.
      // After a sleep, or in a page the browser slowed down, the device first gets a chance to answer.
      if (left() > gone || now - ticked > 2 * PART_BEAT_MS) { gone = Math.max(gone, left()); this.partsHeardAt = now; }
      ticked = now;
      if (now - this.partsHeardAt > PART_QUIET_MS) {
        this.partsQuiet = true;
        this.loseParts('The direct connection went quiet.');
        return;
      }
      for (const part of [...this.sentParts.values()]) {
        if (gone < part.endsAt) part.waitingSince = now;
        else if (now - part.waitingSince > PART_ANSWER_MS) part.fail(new RouteLostError('The device did not answer for this part.'));
      }
      try { this.controlDc?.send(JSON.stringify({ type: 'heartbeat', ts: now })); }
      catch { this.loseParts('The direct connection closed.'); }
    }, PART_BEAT_MS);
  }

  private loseDirectStreams() {
    for (const stream of [...this.directStreams.values()]) stream.fail(new RouteLostError('The direct connection closed.'), false);
    this.directStreams.clear();
  }

  private sessionHeaders(): Record<string, string> {
    const token = sessionStorage.getItem('node_session_token') || sessionStorage.getItem('cloud_storage_token') || '';
    return token ? { Authorization: `Bearer ${token}`, 'X-Session-Token': token } : {};
  }

  async downloadFile(path: string, fileName: string, onProgress: (bytes: number) => void, inMemoryOnly: boolean = false): Promise<Blob | null> {
    if (!this.controlDc || this.controlDc.readyState !== 'open') throw new Error('P2P control channel closed');
    
    const transferId = crypto.randomUUID();
    const isSecureVault = path.includes('SecureVault');
    if (isSecureVault && !(await getVaultKey())) throw new Error('VAULT_UNAVAILABLE');
    
    return new Promise<Blob | null>((resolve, reject) => {
      const receiver = new P2PFileReceiver(
        transferId,
        fileName,
        0,
        inMemoryOnly,
        onProgress,
        (blob) => {
          this.activeReceiver = null;
          resolve(blob || null);
        },
        (err) => {
          this.activeReceiver = null;
          reject(err);
        },
        isSecureVault
      );
      
      this.activeReceiver = receiver;

      receiver.init().then(() => {
        this.controlDc!.send(JSON.stringify({
          type: 'download_start_request',
          path,
          headers: this.sessionHeaders(),
          transferId
        }));
      }).catch(err => {
        this.activeReceiver = null;
        reject(err);
      });
    });
  }

  private handleControlTextMessage(text: string) {
    try {
      const msg = JSON.parse(text);
      this.partsHeard();

      if (msg.type === 'handshake_ack') { this.partsWelcome = msg.parts === true; return; }
      const part = msg.type === 'res' ? this.sentParts.get(msg.id) : undefined;
      if (part) {
        part.answer(createP2PResponse(msg.status || 502, { 'Content-Type': 'application/json' }, msg.body ? base64ToUint8Array(msg.body) : new Uint8Array(0)));
        return;
      }

      if (msg.type === 'push') {
        window.dispatchEvent(new CustomEvent('p2p-push', { detail: msg }));
        return;
      }

      if (msg.type === 'pong') {
        this.lastPong = Date.now();
        currentChunkSize = Math.min(MAX_CHUNK_SIZE, currentChunkSize * 1.1);
        return;
      }

      const direct = this.directStreams.get(msg.id ?? msg.transferId);
      if (direct) {
        if (msg.type === 'res-start') direct.start(msg.status || 200, msg.headers || {}, msg.size);
        else if (msg.type === 'res') direct.whole(msg.status || 200, msg.headers || {}, msg.body ? base64ToUint8Array(msg.body) : new Uint8Array(0));
        else if (msg.type === 'download_complete') direct.complete(typeof msg.sha256 === 'string' ? msg.sha256 : '');
        else if (msg.type === 'download_error') direct.fail(msg.error === DOWNLOAD_STOPPED ? stoppedError() : new RouteLostError(`The phone stopped sending (${msg.error || 'error'}).`), false);
        return;
      }
      if (msg.type === 'res-start' && typeof msg.id === 'string' && this.pending.has(msg.id)) {
        this.beginStreamedReply(msg);
        return;
      }
      if (msg.type === 'download_complete' && this.streamedReplies.has(msg.transferId)) {
        this.finishStreamedReply(msg.transferId, typeof msg.sha256 === 'string' ? msg.sha256 : '');
        return;
      }
      if (msg.type === 'download_error' && this.streamedReplies.has(msg.transferId)) {
        this.failStreamedReply(msg.transferId, new StreamedReplyRefused(`The phone stopped sending the reply (${msg.error || 'error'}).`), false);
        return;
      }
      if (msg.type === 'download_start') {
        this.handleDownloadStart(msg);
        return;
      }
      if (msg.type === 'download_complete') {
        this.handleDownloadComplete(msg);
        return;
      }
      if (msg.type === 'download_error') {
        this.handleDownloadError(msg);
        return;
      }

      const req = this.pending.get(msg.id);
      if (!req) return;

      if (msg.type === 'res') {
        this.pending.delete(msg.id);
        const body = msg.body ? base64ToUint8Array(msg.body) : new Uint8Array(0);
        req.resolve(createP2PResponse(msg.status || 200, msg.headers || {}, body));
      }
    } catch (e) {
      console.error('[P2P] Failed to parse control message', e);
    }
  }

  private handleDownloadStart(msg: any) {
    if (this.activeReceiver && this.activeReceiver.transferId === msg.transferId) {
      this.activeReceiver.fileSize = msg.fileSize;
      console.log(`[P2P] Download started for ${msg.fileName} (${msg.fileSize} bytes)`);
      
      if (this.controlDc?.readyState === 'open') {
        this.controlDc.send(JSON.stringify({
          type: 'resume',
          transferId: msg.transferId,
          offset: 0,
          path: msg.path || ''
        }));
      }
    }
  }

  private handleDownloadComplete(msg: any) {
    if (this.activeReceiver && this.activeReceiver.transferId === msg.transferId) {
      console.log(`[P2P] Received download_complete from host. Received ${this.activeReceiver.offset} / ${this.activeReceiver.fileSize} bytes`);
      // Defer completion if offset < fileSize (for known fileSize) or if offset === 0 for dynamic streams
      const shouldDefer = this.activeReceiver.fileSize > 0
        ? this.activeReceiver.offset < this.activeReceiver.fileSize
        : this.activeReceiver.offset === 0;

      if (shouldDefer) {
        console.log('[P2P] Deferring completion — waiting for binary chunks to complete stream');
        this.pendingCompletion = { transferId: msg.transferId, sha256: msg.sha256 };
        setTimeout(() => {
          if (this.pendingCompletion && this.pendingCompletion.transferId === msg.transferId) {
              console.warn('[P2P] Completion timeout — aborting incomplete stream');
              this.pendingCompletion = null;
              if (this.activeReceiver && this.activeReceiver.transferId === msg.transferId) {
                this.activeReceiver.abort(new Error('Incomplete stream before terminal confirmation'));
                this.activeReceiver = null;
              }
          }
        }, 30000);
      } else {
        this.pendingCompletion = null;
        this.activeReceiver.complete(msg.sha256);
      }
    }
  }

  private beginStreamedReply(msg: any) {
    const id: string = msg.id;
    const size = typeof msg.size === 'number' && Number.isSafeInteger(msg.size) ? msg.size : -1;
    if (size > MAX_STREAMED_REPLY_BYTES) {
      this.failStreamedReply(id, new StreamedReplyRefused('The reply is too large for the direct connection.'), true);
      return;
    }
    this.streamedReplies.set(id, {
      status: typeof msg.status === 'number' ? msg.status : 200,
      headers: msg.headers && typeof msg.headers === 'object' ? msg.headers : {},
      size, chunks: [], received: 0, digest: nobleSha256.create(),
    });
  }

  private writeStreamedReply(id: string, data: ArrayBuffer) {
    const reply = this.streamedReplies.get(id);
    if (!reply || data.byteLength < 25) return;
    const offset = Number(new DataView(data, 17, 8).getBigUint64(0, false));
    const payload = new Uint8Array(data.slice(25));
    // The files channel is ordered; a gap or overlap means the reply cannot be trusted.
    if (offset !== reply.received) { this.failStreamedReply(id, new StreamedReplyRefused('The reply arrived out of order.'), true); return; }
    reply.received += payload.byteLength;
    if (reply.received > MAX_STREAMED_REPLY_BYTES || (reply.size >= 0 && reply.received > reply.size)) {
      this.failStreamedReply(id, new StreamedReplyRefused('The reply is larger than the phone said.'), true);
      return;
    }
    reply.chunks.push(payload);
    reply.digest.update(payload);
    if (this.controlDc?.readyState === 'open') {
      this.controlDc.send(JSON.stringify({ type: 'download_progress', transferId: id, offset: reply.received }));
    }
  }

  private finishStreamedReply(id: string, sha256: string) {
    const reply = this.streamedReplies.get(id);
    const req = this.pending.get(id);
    this.streamedReplies.delete(id);
    if (!reply || !req) return;
    const actual = Array.from(reply.digest.digest(), byte => byte.toString(16).padStart(2, '0')).join('');
    if ((reply.size >= 0 && reply.received !== reply.size) || sha256.toLowerCase() !== actual) {
      this.pending.delete(id);
      req.reject(new StreamedReplyRefused('The reply from the phone was incomplete.'));
      return;
    }
    this.pending.delete(id);
    req.resolve(createP2PResponse(reply.status, reply.headers, reply.chunks));
  }

  /** Ends a streamed reply in error. [tellPhone] stops the phone sending more when the browser gave up first. */
  private failStreamedReply(id: string, error: Error, tellPhone: boolean) {
    this.streamedReplies.delete(id);
    if (tellPhone && this.controlDc?.readyState === 'open') {
      this.controlDc.send(JSON.stringify({ type: 'download_error', transferId: id, error: 'REPLY_REJECTED' }));
    }
    const req = this.pending.get(id);
    if (!req) return;
    this.pending.delete(id);
    req.reject(error);
  }

  private handleDownloadError(msg: any) {
    if (this.activeReceiver && this.activeReceiver.transferId === msg.transferId) {
      console.error('[P2P] Download error from host:', msg.error);
      this.activeReceiver.abort(new Error(msg.error));
    }
  }

  private handleFilesBinaryChunk(data: ArrayBuffer) {
    if (data.byteLength < 17) return;
    
    const bytes = new Uint8Array(data);
    const idBytes = bytes.slice(0, 16);
    const transferId = bytesToUuid(idBytes);
    const msgType = bytes[16];

    const direct = msgType === MSG_TYPE_DATA && data.byteLength >= 25 ? this.directStreams.get(transferId) : undefined;
    if (direct) {
      this.linkHeardAt = Date.now();
      direct.data(Number(new DataView(data, 17, 8).getBigUint64(0, false)), bytes.subarray(25));
      return;
    }
    if (msgType === MSG_TYPE_DATA && this.streamedReplies.has(transferId)) {
      this.writeStreamedReply(transferId, data);
      return;
    }

    if (msgType === MSG_TYPE_ACK || msgType === MSG_TYPE_ERROR || msgType === MSG_TYPE_END) {
      const payloadBytes = new Uint8Array(data, 21);
      const req = this.pending.get(transferId);
      if (req) {
        if (req.ackTimeout) clearTimeout(req.ackTimeout);
        if (req.connectionFailedHandler) window.removeEventListener('connection-failed', req.connectionFailedHandler);
        this.pending.delete(transferId);
        
        const payloadText = new TextDecoder().decode(payloadBytes);
        if (msgType === MSG_TYPE_ACK || msgType === MSG_TYPE_END) {
          try {
            const body = new TextEncoder().encode(payloadText);
            req.resolve(createP2PResponse(200, { 'Content-Type': 'application/json' }, body));
          } catch (e) {
            req.resolve(createP2PResponse(200, {}, payloadBytes));
          }
        } else {
          req.reject(new Error(payloadText));
        }
      }
      return;
    }

    let chunkOffset = 0;
    let payload: Uint8Array;

    if (msgType === MSG_TYPE_DATA) {
      // 25-byte header: 16B UUID + 1B Type + 8B Offset + Payload
      if (data.byteLength < 25) return;
      const view = new DataView(data, 17, 8);
      chunkOffset = Number(view.getBigUint64(0, false));
      payload = new Uint8Array(data, 25);
    } else {
      // Legacy 24-byte header: 16B UUID + 8B Offset + Payload
      if (data.byteLength < 24) return;
      const view = new DataView(data, 16, 8);
      chunkOffset = Number(view.getBigUint64(0, false));
      payload = new Uint8Array(data, 24);
    }

    if (this.activeReceiver && this.activeReceiver.transferId === transferId) {
      if (this.activeReceiver.isSecureVault) {
        getVaultKey().then(key => {
          if (!key) {
            this.activeReceiver?.abort(new Error("Vault key missing"));
            this.activeReceiver = null;
            return;
          }
          return decryptChunk(key, payload);
        }).then((decryptedPayload) => {
          if (decryptedPayload) {
            this.processDecryptedChunk(transferId, chunkOffset, decryptedPayload);
          }
        }).catch(err => {
          this.activeReceiver?.abort(err);
          this.activeReceiver = null;
        });
        return;
      }
      this.processDecryptedChunk(transferId, chunkOffset, payload);
    }
  }

  private processDecryptedChunk(transferId: string, chunkOffset: number, payload: Uint8Array) {
    if (!this.activeReceiver || this.activeReceiver.transferId !== transferId) return;
    this.activeReceiver.writeChunk(chunkOffset, payload).then(() => {
        // Send progress ack to sender
        if (this.controlDc?.readyState === 'open') {
          this.controlDc.send(JSON.stringify({
            type: 'download_progress',
            transferId: transferId,
            offset: this.activeReceiver!.offset
          }));
        }
        // Cross-channel race fix: if download_complete already arrived but we
        // were still waiting for binary chunks, check if we're now complete
        if (this.pendingCompletion &&
            this.pendingCompletion.transferId === transferId &&
            this.activeReceiver &&
            (this.activeReceiver.fileSize <= 0 || this.activeReceiver.offset >= this.activeReceiver.fileSize)) {
          console.log('[P2P] All bytes received — executing deferred completion');
          const sha256 = this.pendingCompletion.sha256;
          this.pendingCompletion = null;
          this.activeReceiver.complete(sha256);
        }
      }).catch(err => {
        console.error('[P2P] Chunk write failed:', err);
        this.pendingCompletion = null;
        if (this.controlDc?.readyState === 'open') {
          this.controlDc.send(JSON.stringify({
            type: 'download_error',
            transferId: transferId,
            error: err.message || 'Chunk write failed'
          }));
        }
        if (this.activeReceiver && this.activeReceiver.transferId === transferId) {
          this.activeReceiver.abort(err);
          this.activeReceiver = null;
        }
      });
  }

  destroy() {
    this._ready = false;
    this.pendingCompletion = null;
    this.streamedReplies.clear();
    this.loseDirectStreams();
    this.loseParts('The direct connection was closed.');
    this.stopHealthMonitor();
    if (this.controlDc) {
      this.controlDc.close();
      this.controlDc = null;
    }
    if (this.filesDc) {
      this.filesDc.close();
      this.filesDc = null;
    }
    if (this.activeReceiver) {
      this.activeReceiver.destroy();
      this.activeReceiver = null;
    }
    const error = new Error('Transport destroyed');
    this.pending.forEach((req) => {
      if (req.ackTimeout) clearTimeout(req.ackTimeout);
      if (req.connectionFailedHandler) window.removeEventListener('connection-failed', req.connectionFailedHandler);
      req.reject(error);
    });
    this.pending.clear();
  }
}

function createP2PResponse(status: number, headers: any, body: Uint8Array | Uint8Array[]): P2PResponse {
  const getFlattened = () => {
    if (body instanceof Uint8Array) return body;
    const totalSize = body.reduce((acc, c) => acc + c.length, 0);
    const result = new Uint8Array(totalSize);
    let offset = 0;
    for (const c of body) {
      result.set(c, offset);
      offset += c.length;
    }
    return result;
  };

  return {
    ok: status >= 200 && status < 300,
    status,
    headers,
    async arrayBuffer() { return getFlattened().buffer as ArrayBuffer; },
    async json() { return JSON.parse(new TextDecoder().decode(getFlattened())); },
    async text() { return new TextDecoder().decode(getFlattened()); },
    async blob() {
      const ct = headers['Content-Type'] || headers['content-type'] || 'application/octet-stream';
      return new Blob(Array.isArray(body) ? body.map(ownedBytes).map(value => value.buffer) : [ownedBytes(body).buffer], { type: ct });
    },
  };
}

function base64ToUint8Array(b64: string): Uint8Array {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}
