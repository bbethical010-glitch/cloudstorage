/**
 * P2P Transport Layer — WebRTC DataChannel API Communication
 * Standardized on 21-byte binary header protocol.
 */

import { uuidToBytes, bytesToUuid } from '../lib/p2p/uuidUtils';

const DEFAULT_CHUNK_SIZE = 16 * 1024;
let currentChunkSize = DEFAULT_CHUNK_SIZE;

// Fix 5: Adaptive chunk sizing limits
const MIN_CHUNK_SIZE = 8 * 1024;   // 8 KB min
const MAX_CHUNK_SIZE = 16 * 1024;  // 16 KB max (safest for cross-browser WebRTC)

// Binary Protocol Message Types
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

interface PendingRequest {
  resolve: (value: P2PResponse) => void;
  reject: (reason: any) => void;
  chunks?: Uint8Array[];
  headers?: Record<string, string>;
  status?: number;
  ackTimeout?: any;
  connectionFailedHandler?: () => void;
}

interface UploadStreamOptions {
  method?: string;
  headers?: Record<string, string>;
  fileName?: string;
  displayName?: string;
  size?: number;
  onProgress?: (sentBytes: number) => void;
}

export class P2PTransport {
  private dc: RTCDataChannel | null = null;
  private pending = new Map<string, PendingRequest>();
  private _ready = false;

  public get dataChannel(): RTCDataChannel | null {
    return this.dc;
  }

  get ready(): boolean {
    return this._ready && this.dc?.readyState === 'open';
  }

  attach(dataChannel: RTCDataChannel) {
    this.dc = dataChannel;
    dataChannel.binaryType = 'arraybuffer';
    dataChannel.bufferedAmountLowThreshold = 512 * 1024;

    dataChannel.addEventListener('open', () => {
      this._ready = true;
      console.log('[P2P] DataChannel open — transport ready');
    });

    dataChannel.addEventListener('close', () => {
      this._ready = false;
      console.log('[P2P] DataChannel closed');
      const error = new Error('DataChannel closed');
      this.pending.forEach((req) => req.reject(error));
      this.pending.clear();
    });

    dataChannel.addEventListener('message', (event: MessageEvent) => {
      if (typeof event.data === 'string') {
        this.handleTextMessage(event.data);
      } else if (event.data instanceof ArrayBuffer) {
        this.handleBinaryChunk(event.data);
      }
    });

    if (dataChannel.readyState === 'open') {
      this._ready = true;
    }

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
      if (!this.dc || this.dc.readyState !== 'open') {
        this.stopHealthMonitor();
        return;
      }
      // Check if we got a pong recently
      if (Date.now() - this.lastPong > 30000) {
        console.warn('[P2P] No pong received in 30s, connection may be dead');
        // Adaptive: shrink chunk size for poor connections
        currentChunkSize = Math.max(MIN_CHUNK_SIZE, currentChunkSize / 2);
      }
      try {
        this.dc.send(JSON.stringify({ type: 'ping', ts: Date.now() }));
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
    if (!this.dc || this.dc.readyState !== 'open') {
      throw new Error('DataChannel closed mid-transfer');
    }

    if (this.dc.bufferedAmount > 1024 * 1024) {
      await new Promise<void>((resolve, reject) => {
        const onLow = () => {
          this.dc?.removeEventListener('bufferedamountlow', onLow);
          resolve();
        };
        this.dc?.addEventListener('bufferedamountlow', onLow);
        setTimeout(resolve, 15000); // safety
      });
    }

    if (this.dc.readyState === 'open') {
      this.dc.send(data);
    } else {
      throw new Error('DataChannel closed before send');
    }
  }

  async fetch(path: string, options: any = {}): Promise<P2PResponse> {
    if (!this.dc || this.dc.readyState !== 'open') throw new Error('Data channel is not open');

    const id = crypto.randomUUID();
    const [pathPart, queryPart] = path.split('?');

    // Fix 5: Retry logic with exponential backoff
    const maxRetries = 2;
    let lastError: any;

    for (let attempt = 0; attempt <= maxRetries; attempt++) {
      if (attempt > 0) {
        console.log(`[P2P] Retry attempt ${attempt} for ${path}`);
        await new Promise(r => setTimeout(r, 1000 * attempt));
        if (!this.dc || this.dc.readyState !== 'open') {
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
            this.dc!.send(JSON.stringify(request));
          } catch (e) {
            this.pending.delete(id);
            reject(e);
          }

          setTimeout(() => {
            if (this.pending.has(id)) {
              this.pending.delete(id);
              reject(new Error(`P2P request timed out: ${path}`));
            }
          }, 120000);
        });
        return result;
      } catch (e) {
        lastError = e;
        if (attempt < maxRetries && this.dc?.readyState === 'open') {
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
    if (!this.dc || this.dc.readyState !== 'open') throw new Error('Data channel is not open');

    const id = crypto.randomUUID();
    const idBytes = uuidToBytes(id);
    const method = options.method || 'POST';

    return new Promise<P2PResponse>((resolve, reject) => {
      this.pending.set(id, { resolve, reject });

      const uploadProcess = async () => {
        try {
          const startPayload = JSON.stringify({
            method, path, query,
            headers: options.headers || {},
            contentLength: options.size ?? -1,
            fileName: options.fileName || options.displayName || 'upload.tar'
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
                // Fix 5: Use adaptive chunk size
                const chunkLen = Math.min(currentChunkSize, data.length - offset);
                const chunkSlice = data.slice(offset, offset + chunkLen);
                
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
            }, 120000);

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

  private handleTextMessage(text: string) {
    try {
      const msg = JSON.parse(text);

      // Handle unsolicited push events from the server (no pending request)
      if (msg.type === 'push') {
        window.dispatchEvent(new CustomEvent('p2p-push', { detail: msg }));
        return;
      }

      // Fix 5: Handle pong response for health monitoring
      if (msg.type === 'pong') {
        this.lastPong = Date.now();
        // Adaptive: successful pong means connection is healthy, grow chunk size
        currentChunkSize = Math.min(MAX_CHUNK_SIZE, currentChunkSize * 1.1);
        return;
      }

      const req = this.pending.get(msg.id);
      if (!req) return;

      if (msg.type === 'res') {
        this.pending.delete(msg.id);
        const body = msg.body ? base64ToUint8Array(msg.body) : new Uint8Array(0);
        req.resolve(createP2PResponse(msg.status || 200, msg.headers || {}, body));
      } else if (msg.type === 'res-start') {
        req.chunks = [];
        req.headers = msg.headers || {};
        req.status = msg.status || 200;
      } else if (msg.type === 'res-end') {
        this.pending.delete(msg.id);
        const assembled = this.flattenChunks(req.chunks || []);
        req.resolve(createP2PResponse(req.status || 200, req.headers || {}, assembled));
      }
    } catch (e) {
      console.error('[P2P] Failed to parse message', e);
    }
  }

  private handleBinaryChunk(data: ArrayBuffer) {
    if (data.byteLength < 16) return;
    const view = new DataView(data);
    const idBytes = new Uint8Array(data, 0, 16);
    
    // Support legacy 36-byte text header for temporary backward compatibility if needed, 
    // but try 16-byte binary first.
    let idKey = bytesToUuid(idBytes);
    let req = this.pending.get(idKey);
    let offset = 21;
    let type = view.byteLength >= 17 ? view.getUint8(16) : -1;

    if (!req && data.byteLength >= 36) {
        // Fallback: Check if it's the legacy 36-byte text header
        const legacyId = new TextDecoder().decode(new Uint8Array(data, 0, 36)).trim();
        req = this.pending.get(legacyId);
        if (req) {
            idKey = legacyId;
            offset = 36;
            type = MSG_TYPE_DATA;
        }
    }

    if (!req) return;

    const payload = new Uint8Array(data, offset);

    if (type === MSG_TYPE_DATA || offset === 36) {
      if (req.chunks) req.chunks.push(payload);
      
      // Fix: Send ACK for flow control
      if (type === MSG_TYPE_DATA && this.dc?.readyState === 'open') {
        try {
          const ackPacket = new Uint8Array(21);
          ackPacket.set(idBytes, 0);
          ackPacket.set([MSG_TYPE_ACK], 16);
          // Echo back the sequence number
          const seqNum = view.byteLength >= 21 ? view.getUint32(17, false) : 0;
          new DataView(ackPacket.buffer).setUint32(17, seqNum, false);
          this.dc.send(ackPacket);
        } catch (e) {
          console.error('[P2P] Failed to send ACK', e);
        }
      }
    } else if (type === MSG_TYPE_ACK || type === MSG_TYPE_END) {
      if (req.ackTimeout) clearTimeout(req.ackTimeout);
      if (req.connectionFailedHandler) window.removeEventListener('connection-failed', req.connectionFailedHandler);
      this.pending.delete(idKey);
      
      if (type === MSG_TYPE_END) {
        req.resolve(createP2PResponse(req.status || 200, req.headers || {}, req.chunks || []));
      } else {
        const assembled = payload.length > 0 ? payload : this.flattenChunks(req.chunks || []);
        req.resolve(createP2PResponse(200, req.headers || {}, assembled));
      }
    } else if (type === MSG_TYPE_ERROR) {
      if (req.ackTimeout) clearTimeout(req.ackTimeout);
      if (req.connectionFailedHandler) window.removeEventListener('connection-failed', req.connectionFailedHandler);
      this.pending.delete(idKey);
      req.reject(new Error(new TextDecoder().decode(payload) || 'P2P error'));
    }
  }

  private flattenChunks(chunks: Uint8Array[]): Uint8Array {
    const totalSize = chunks.reduce((acc, c) => acc + c.length, 0);
    const result = new Uint8Array(totalSize);
    let offset = 0;
    for (const c of chunks) {
      result.set(c, offset);
      offset += c.length;
    }
    return result;
  }

  destroy() {
    this._ready = false;
    this.stopHealthMonitor();
    if (this.dc) {
      this.dc.close();
      this.dc = null;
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
      // Native Blob assembly from chunks array avoids one massive contiguous memory allocation!
      return new Blob(Array.isArray(body) ? body : [body], { type: ct });
    },
  };
}

function base64ToUint8Array(b64: string): Uint8Array {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}
