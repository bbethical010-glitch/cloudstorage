import { uuidToBytes, bytesToUuid } from './uuidUtils';
import { assertVersionedUploadPath } from '../upload/uploadContract';

export interface P2PResponse {
  ok: boolean;
  status: number;
  headers: Record<string, string>;
  arrayBuffer(): Promise<ArrayBuffer>;
  json(): Promise<any>;
  text(): Promise<string>;
  blob(): Promise<Blob>;
}

interface FetchOptions {
  method?: string;
  headers?: Record<string, string>;
  body?: any;
  timeout?: number;
  onData?: (data: Uint8Array) => void;
}

interface PendingRequest {
  resolve: (res: any) => void;
  reject: (err: any) => void;
  onData?: (data: Uint8Array) => void;
  chunks?: Uint8Array[];
  status?: number;
  headers?: Record<string, string>;
  timeoutId?: ReturnType<typeof setTimeout>;
  connectionFailedHandler?: () => void;
  nextSequence?: number;
  receivedBytes?: number;
}

const MSG_TYPE_DATA = 0;
const MSG_TYPE_START = 1;
const MSG_TYPE_END = 2;
const MSG_TYPE_ACK = 3;
const MSG_TYPE_ERROR = 4;
const MAX_STREAM_FRAME_BYTES = 256 * 1024;
const MAX_STREAM_RESPONSE_BYTES = 50 * 1024 * 1024;

export class RelayTransport {
  private ws: WebSocket | null = null;
  private pending = new Map<string, PendingRequest>();
  private _ready = false;
  private browserId: string;

  constructor(browserId?: string) {
    this.browserId = browserId || 'unknown';
  }

  get ready() { return this._ready && this.ws?.readyState === WebSocket.OPEN; }

  attach(ws: WebSocket) {
    this.ws = ws;
    this.ws.binaryType = 'arraybuffer';
    this._ready = ws.readyState === WebSocket.OPEN;

    ws.addEventListener('open', () => {
      this._ready = true;
      console.log('[Relay] WebSocket attached');
    });

    ws.addEventListener('close', () => {
      this._ready = false;
      console.log('[Relay] Attached WebSocket closed');
      this.pending.forEach(r => r.reject(new Error('Relay closed')));
      this.pending.clear();
    });
  }

  connect(url: string) {
    console.log('[Relay] Connecting to', url);
    this.ws = new WebSocket(url);
    this.ws.binaryType = 'arraybuffer';

    this.ws.onopen = () => {
      this._ready = true;
      console.log('[Relay] WebSocket connected');
    };

    this.ws.onmessage = (e) => this.handleMessage(e.data);

    this.ws.onclose = () => {
      this._ready = false;
      console.log('[Relay] WebSocket closed');
      this.pending.forEach(r => r.reject(new Error('Relay closed')));
      this.pending.clear();
    };
  }

  async fetch(url: string, options: FetchOptions = {}): Promise<P2PResponse> {
    if (!this.ready) throw new Error('Relay not ready');

    const id = crypto.randomUUID();
    const isFileFetch = url.includes('/api/file-content') || url.includes('/api/download-folder');
    const timeoutMs = options.timeout || 120000; // 120s default

    return new Promise((resolve, reject) => {
      const timeoutId = setTimeout(() => {
        if (this.pending.has(id)) {
          this.pending.delete(id);
          reject(new Error(`Relay request timed out after ${timeoutMs}ms`));
        }
      }, timeoutMs);

      this.pending.set(id, {
        resolve: (res) => { clearTimeout(timeoutId); resolve(res); },
        reject: (err) => { clearTimeout(timeoutId); reject(err); },
        onData: options.onData,
        nextSequence: 0,
        receivedBytes: 0
      });

      const envelope = {
        type: isFileFetch ? 'streaming-request' : 'request',
        requestId: id,
        method: options.method || 'GET',
        path: url.split('?')[0],
        query: url.split('?')[1] || '',
        headers: options.headers || {}
      };

      this.ws!.send(JSON.stringify(envelope));
    });
  }

  async uploadArchiveViaRelay(
    archiveName: string,
    uploadId: string,
    totalBytes: number,
    streamFactory: () => ReadableStream<Uint8Array>,
    currentPath: string,
    onProgress: (sent: number) => void
  ): Promise<any> {
    assertVersionedUploadPath('/api/upload/archive');
    // Kept as an explicit compatibility boundary until a v1 per-file DataChannel caller is wired.
    return this.uploadStream('/api/upload/archive', `path=${encodeURIComponent(currentPath)}`, streamFactory(), {
      headers: {
        'X-Archive-Name': archiveName,
        'X-Upload-Id': uploadId,
        'Content-Type': 'application/x-tar'
      },
      size: totalBytes,
      fileName: archiveName,
      onProgress
    });
  }

  async uploadStream(
    path: string,
    query: string,
    stream: ReadableStream<Uint8Array>,
    options: {
      headers?: Record<string, string>;
      size?: number;
      fileName?: string;
      onProgress?: (sent: number) => void;
    } = {}
  ): Promise<P2PResponse> {
    assertVersionedUploadPath(path);
    if (!this.ready) throw new Error('Relay WebSocket is not connected');

    const id = crypto.randomUUID();
    const idBytes = uuidToBytes(id);
    const timeoutMs = 300000; // 5 minutes for archive extractions

    return new Promise((resolve, reject) => {
      const cleanupAckWait = () => {
        const req = this.pending.get(id);
        if (req?.timeoutId) clearTimeout(req.timeoutId);
        if (req?.connectionFailedHandler) {
          window.removeEventListener('connection-failed', req.connectionFailedHandler);
        }
      };

      const connectionFailedHandler = () => {
        if (this.pending.has(id)) {
          cleanupAckWait();
          this.pending.delete(id);
          reject(new Error('Connection lost while waiting for upload confirmation'));
        }
      };
      window.addEventListener('connection-failed', connectionFailedHandler, { once: true });

      this.pending.set(id, { 
        resolve: (res) => { cleanupAckWait(); resolve(res); },
        reject: (err) => { cleanupAckWait(); reject(err); },
        connectionFailedHandler,
      });

      // 1. Signaling start (Type 1)
      const startPayload = JSON.stringify({
        method: 'POST',
        path,
        query,
        headers: options.headers || {},
        contentLength: options.size ?? -1,
        fileName: options.fileName || 'upload.tar'
      });
      const startPayloadBytes = new TextEncoder().encode(startPayload);
      const startPacket = new Uint8Array(16 + 1 + 4 + startPayloadBytes.length);
      startPacket.set(idBytes, 0);
      startPacket.set([MSG_TYPE_START], 16);
      new DataView(startPacket.buffer).setUint32(17, 0, false);
      startPacket.set(startPayloadBytes, 21);
      
      this.ws!.send(startPacket);

      // 2. Pump binary frames
      const reader = stream.getReader();
      let sentBytes = 0;
      let seq = 1;

      const pump = async () => {
        if (this.ws!.bufferedAmount > 256 * 1024) {
          await new Promise(r => setTimeout(r, 50));
          return pump();
        }

        const { done, value } = await reader.read();
        if (done) {
          const endPacket = new Uint8Array(16 + 1 + 4);
          endPacket.set(idBytes, 0);
          endPacket.set([MSG_TYPE_END], 16);
          new DataView(endPacket.buffer).setUint32(17, seq++, false);
          this.ws!.send(endPacket);
          const req = this.pending.get(id);
          if (req) {
            req.timeoutId = setTimeout(() => {
              if (this.pending.has(id)) {
                cleanupAckWait();
                this.pending.delete(id);
                reject(new Error('Upload sent but confirmation not received. Check your Drive to see if the file arrived.'));
              }
            }, timeoutMs);
          }
          return;
        }

        const chunk = value instanceof Uint8Array ? value : new Uint8Array(value);
        const packet = new Uint8Array(16 + 1 + 4 + chunk.length);
        packet.set(idBytes, 0);
        packet.set([MSG_TYPE_DATA], 16);
        new DataView(packet.buffer).setUint32(17, seq++, false);
        packet.set(chunk, 21);

        this.ws!.send(packet);
        sentBytes += chunk.length;
        options.onProgress?.(sentBytes);
        
        return pump();
      };

      pump().catch(err => {
        reader.cancel().catch(() => {});
        this.pending.delete(id);
        reject(err);
      });
    });
  }

  handleMessage(data: string | ArrayBuffer) {
    if (typeof data === 'string') {
      try {
        const msg = JSON.parse(data);
        if (msg.type === 'push') {
          window.dispatchEvent(new CustomEvent('p2p-push', { detail: msg }));
          return;
        }

        const req = this.pending.get(msg.requestId);
        if (!req) return;

        if (msg.type === 'response' || msg.type === 'stream-response') {
          this.pending.delete(msg.requestId);
          const body = msg.bodyBase64 ? Uint8Array.from(atob(msg.bodyBase64), c => c.charCodeAt(0)) : new Uint8Array(0);
          req.resolve(this.createResponse(msg.status || 200, msg.headers || {}, body));
        } else if (msg.type === 'stream-response-start') {
          req.chunks = [];
          req.status = msg.status;
          req.headers = msg.headers;
        } else if (msg.type === 'stream-response-end') {
          this.pending.delete(msg.requestId);
          req.resolve(this.createResponse(req.status || 200, req.headers || {}, this.flattenChunks(req.chunks || [])));
        } else if (msg.type === 'stream-response-error') {
          this.pending.delete(msg.requestId);
          req.reject(new Error(msg.error || 'Streaming error'));
        }
      } catch (e) {
        console.error('[Relay] Failed to parse message', e);
      }
    } else {
      const view = new DataView(data);
      if (view.byteLength < 16) return;

      const idBytes = new Uint8Array(data, 0, 16);
      const requestId = bytesToUuid(idBytes);
      if (view.byteLength < 21) return;
      const type = view.getUint8(16);
      const sequence = view.getUint32(17, false);
      const payload = new Uint8Array(data, 21);

      const req = this.pending.get(requestId);
      if (!req) {
          console.warn(`[Relay] No pending request for binary frame: ${requestId}`);
          return;
      }

      if (type === MSG_TYPE_DATA) {
        if (payload.length > MAX_STREAM_FRAME_BYTES ||
            (req.nextSequence ?? 0) !== sequence ||
            (req.receivedBytes ?? 0) + payload.length > MAX_STREAM_RESPONSE_BYTES) {
          this.pending.delete(requestId);
          if (req.timeoutId) clearTimeout(req.timeoutId);
          req.reject(new Error('Relay stream integrity or size limit failed'));
          return;
        }
        req.nextSequence = sequence + 1;
        req.receivedBytes = (req.receivedBytes ?? 0) + payload.length;
        if (req.onData) {
          req.onData(payload);
        } else {
          if (!req.chunks) req.chunks = [];
          req.chunks.push(payload);
        }
      } else if (type === MSG_TYPE_END || type === MSG_TYPE_ACK) {
        this.pending.delete(requestId);
        if (req.timeoutId) clearTimeout(req.timeoutId);
        if (req.connectionFailedHandler) window.removeEventListener('connection-failed', req.connectionFailedHandler);
        const finalBody = payload.length > 0 ? payload : this.flattenChunks(req.chunks || []);
        req.resolve(this.createResponse(req.status || 200, req.headers || {}, finalBody));
      } else if (type === MSG_TYPE_ERROR) {
        this.pending.delete(requestId);
        if (req.timeoutId) clearTimeout(req.timeoutId);
        if (req.connectionFailedHandler) window.removeEventListener('connection-failed', req.connectionFailedHandler);
        req.reject(new Error(new TextDecoder().decode(payload) || 'Relay binary error'));
      }
    }
  }

  private createResponse(status: number, headers: any, body: Uint8Array): P2PResponse {
    return {
      ok: status >= 200 && status < 300,
      status,
      headers,
      async arrayBuffer() { return body.buffer as ArrayBuffer; },
      async json() { return JSON.parse(new TextDecoder().decode(body)); },
      async text() { return new TextDecoder().decode(body); },
      async blob() {
        const ct = headers?.['Content-Type'] || headers?.['content-type'] || 'application/octet-stream';
        const copy = new Uint8Array(body.length);
        copy.set(body);
        return new Blob([copy.buffer], { type: ct });
      }
    };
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
    if (this.ws) {
      this.ws.close();
      this.ws = null;
    }
    const error = new Error('Transport destroyed');
    this.pending.forEach((req) => {
      if (req.timeoutId) clearTimeout(req.timeoutId);
      if (req.connectionFailedHandler) window.removeEventListener('connection-failed', req.connectionFailedHandler);
      req.reject(error);
    });
    this.pending.clear();
  }
}
