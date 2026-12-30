import { P2PTransport } from '../../src/app/hooks/p2pTransport';
import { BrowserTransportController } from '../../src/app/lib/p2p/TransportController';
import { bytesToUuid, uuidToBytes } from '../../src/app/lib/p2p/uuidUtils';

/**
 * A phone for the direct-download tests. The connection is a real one (two RTCPeerConnections in this page); this file
 * only stands in for what WebRTCPeer.kt does on it: at most 64 unacknowledged pieces of 16 348 bytes, `res-start`,
 * frames of 16-byte id + type 0 + 8-byte offset, and `download_complete` with the SHA-256 after the last acknowledgement.
 */
const PIECE = 16_348;
const STOPPED = '{"error":"DOWNLOAD_STOPPED"}';
const hex = (bytes: ArrayBuffer) => [...new Uint8Array(bytes)].map(byte => byte.toString(16).padStart(2, '0')).join('');
export const sha = async (bytes: Uint8Array) => hex(await crypto.subtle.digest('SHA-256', bytes as Uint8Array<ArrayBuffer>));
/** Why reading failed. Read as the console does: `arrayBuffer()` would replace the reason with "Failed to fetch". */
export async function whyItFailed(response: Response): Promise<Error | null> {
  const reader = response.body!.getReader();
  try { while (!(await reader.read()).done); return null; } catch (error) { return error as Error; }
}
const pause = (ms: number) => new Promise(resolve => setTimeout(resolve, ms));

export function fileOf(size: number, seed = 1): Uint8Array {
  const bytes = new Uint8Array(size);
  let value = seed;
  const block = 1024 * 1024;
  for (let index = 0; index < Math.min(size, block); index++) { value = (value * 1103515245 + 12345) & 0x7fffffff; bytes[index] = value >> 16; }
  // Copied for speed, each block with its own number, so that a block in the wrong place changes the hash.
  for (let at = block; at < size; at += block) { bytes.set(bytes.subarray(0, Math.min(block, size - at)), at); bytes[at] = at / block; bytes[at + 1] = seed; }
  return bytes;
}

export interface PhoneOptions {
  files: Record<string, Uint8Array>;
  /** An older app: no X-File-Version. */
  old?: boolean;
  /** Called before each piece; may break or hold the connection. */
  beforePiece?: (offset: number, phone: DirectPhone) => void | Promise<void>;
}

/** What the app keeps of one upload: verified parts, each once (VerifiedUploadStore.kt). */
interface Upload { spec: any; parts: Map<number, Uint8Array>; cancelled: boolean }
interface Arriving { meta: any; next: number; pieces: Uint8Array[]; size: number }

export class DirectPhone {
  uploads = new Map<string, Upload>();
  /** `direct 0` is part 0 over the direct link, `relay init` the beginning over the relay, `dropped 1` a part that ended too early. */
  uploadLog: string[] = [];
  /** Answers a part itself, or holds it (undefined goes on as usual, null says nothing). */
  partAnswer: (index: number, way: 'direct' | 'relay') => { status: number; body: unknown } | null | undefined = () => undefined;
  /** Called for each piece of a part that arrives over the direct link. */
  onPartPiece: (index: number, bytes: number) => void = () => {};
  /** The app hears nothing any more, though the link says that it is open. */
  deaf = false;
  /** Pieces of parts that are waiting for their end. */
  arriving = new Map<string, Arriving>();
  storageId = 'stable-upload-root';
  transport = new P2PTransport();
  controller: BrowserTransportController;
  greetings: any[] = [];
  directRequests: Array<{ path: string; range: string | null }> = [];
  relayRequests: Array<{ path: string; range: string | null }> = [];
  stopped = 0;
  sentDirect = 0;
  version = 'v1';
  silent = false;
  connecting = false;
  mostUnread = 0;
  private refusesRest = false;
  private sending = new Set<string>();
  private control: RTCDataChannel | null = null;
  private acked = new Map<string, number>();
  private dead = new Set<string>();
  private ends: RTCPeerConnection[] = [];

  constructor(private options: PhoneOptions) {
    this.controller = new BrowserTransportController({
      getP2PTransport: () => this.transport,
      isConnecting: () => this.connecting,
      httpFetch: (async (url: string | URL, init?: RequestInit) => this.relay(new URL(String(url), location.href), init)) as typeof fetch,
    });
  }

  async connect(): Promise<void> {
    const browser = new RTCPeerConnection(); const phone = new RTCPeerConnection();
    this.ends = [browser, phone];
    browser.onicecandidate = event => { if (event.candidate) void phone.addIceCandidate(event.candidate); };
    phone.onicecandidate = event => { if (event.candidate) void browser.addIceCandidate(event.candidate); };
    const files = browser.createDataChannel('files', { ordered: true });
    const control = browser.createDataChannel('control', { ordered: true });
    const remote: Record<string, RTCDataChannel> = {};
    phone.ondatachannel = ({ channel }) => {
      remote[channel.label] = channel;
      if (channel.label === 'control') channel.onmessage = event => { if (!this.deaf) void this.hear(JSON.parse(event.data), channel, () => remote.files); };
      if (channel.label === 'files') { channel.binaryType = 'arraybuffer'; channel.onmessage = event => { if (!this.deaf) void this.piece(event.data, remote.control); }; }
    };
    await browser.setLocalDescription(await browser.createOffer());
    await phone.setRemoteDescription(browser.localDescription!);
    await phone.setLocalDescription(await phone.createAnswer());
    await browser.setRemoteDescription(phone.localDescription!);
    for (let tries = 0; tries < 200 && !(files.readyState === 'open' && control.readyState === 'open' && remote.files && remote.control); tries++) await pause(25);
    if (files.readyState !== 'open') throw new Error('the test connection did not open');
    this.transport = new P2PTransport();
    this.transport.attach(control, files);
  }

  hangUp(): void { this.ends.forEach(end => end.close()); this.transport.destroy(); }

  private headers(bytes: Uint8Array, start: number): Record<string, string> {
    return { 'Content-Type': 'application/octet-stream', 'Content-Length': String(bytes.byteLength - start), ...(this.options.old ? {} : { 'X-File-Version': this.version }),
      ...(start ? { 'Content-Range': `bytes ${start}-${bytes.byteLength - 1}/${bytes.byteLength}` } : {}) };
  }

  private async hear(message: any, control: RTCDataChannel, files: () => RTCDataChannel): Promise<void> {
    if (message.type === 'heartbeat') { control.send(JSON.stringify({ type: 'heartbeat_ack', ts: message.ts })); return; }
    if (message.type === 'handshake') {
      this.greetings.push(message);
      if (message.answer && !this.options.old) control.send(JSON.stringify({ type: 'handshake_ack', parts: true }));
      return;
    }
    if (message.type === 'download_progress') { this.acked.set(message.transferId, message.offset); return; }
    if (message.type === 'download_error') { this.stopped++; this.dead.add(message.transferId); return; }
    if (message.type !== 'req') return;
    const { id } = message;
    this.control = control;
    const range: string | null = message.headers.range ?? null;
    const path = `${message.path}?${message.query}`;
    this.directRequests.push({ path, range });
    if (this.silent) return;
    const folder = message.path === '/api/download-folder';
    const bytes = this.options.files[new URLSearchParams(message.query).get('path')!];
    if (!bytes) { control.send(JSON.stringify({ type: 'res', id, status: 404, headers: { 'Content-Type': 'application/json' }, body: btoa('{"error":"file_not_found"}') })); return; }
    const start = range ? Number(/^bytes=(\d+)-$/.exec(range)![1]) : 0;
    if (start && this.refusesRest) { control.send(JSON.stringify({ type: 'res', id, status: 403, headers: { 'Content-Type': 'application/json' }, body: btoa(STOPPED) })); return; }
    const part = bytes.subarray(start);
    const headers = this.headers(bytes, start);
    if (folder) delete headers['Content-Length'];
    if (!folder && part.byteLength <= PIECE) {
      control.send(JSON.stringify({ type: 'res', id, status: start ? 206 : 200, headers, body: part.byteLength ? btoa(String.fromCharCode(...part)) : null }));
      return;
    }
    control.send(JSON.stringify({ type: 'res-start', id, status: start ? 206 : 200, headers, size: folder ? -1 : part.byteLength }));
    this.acked.set(id, 0); this.sending.add(id);
    for (let at = 0; at < part.byteLength; at += PIECE) {
      while (at - this.acked.get(id)! >= 64 * PIECE && !this.dead.has(id)) await pause(1);
      await this.options.beforePiece?.(start + at, this);
      if (this.dead.has(id) || files().readyState !== 'open') return;
      const piece = part.subarray(at, at + PIECE);
      const frame = new Uint8Array(25 + piece.byteLength);
      frame.set(uuidToBytes(id)); new DataView(frame.buffer).setBigUint64(17, BigInt(at)); frame.set(piece, 25);
      files().send(frame);
      this.sentDirect += piece.byteLength;
      this.mostUnread = Math.max(this.mostUnread, at + piece.byteLength - this.acked.get(id)!);
    }
    while (this.acked.get(id)! < part.byteLength && !this.dead.has(id)) await pause(1);
    if (!this.dead.has(id)) control.send(JSON.stringify({ type: 'download_complete', transferId: id, sha256: await sha(part) }));
  }

  // ---- Uploads ----

  /** One frame of a part, as DirectPeers.kt and StreamingUploadProxySession take it: numbered without a gap, and as long as announced. */
  private async piece(data: ArrayBuffer, control: RTCDataChannel): Promise<void> {
    const view = new DataView(data); const id = bytesToUuid(new Uint8Array(data, 0, 16));
    const type = view.getUint8(16); const number = view.getUint32(17); const body = new Uint8Array(data.slice(21));
    const answer = (status: number, value: unknown) => control.send(JSON.stringify({ type: 'res', id, status, headers: {}, body: value === null ? '' : btoa(JSON.stringify(value)) }));
    if (data.byteLength > 65_536) throw new Error('a frame is too large');
    if (type === 1) {
      const meta = JSON.parse(new TextDecoder().decode(body));
      if (meta.method !== 'PUT' || !/^\/api\/uploads\/v1\/[a-f0-9]{64}\/chunk$/.test(meta.path) || meta.contentLength > 5 * 1024 * 1024 || this.arriving.size >= 8) { answer(400, { error: 'PART_REFUSED' }); return; }
      this.arriving.set(id, { meta, next: 1, pieces: [], size: 0 });
      return;
    }
    const part = this.arriving.get(id);
    if (!part) return;
    const index = Number(new URLSearchParams(part.meta.query).get('chunkIndex'));
    if (number !== part.next++) { this.arriving.delete(id); answer(502, null); return; }
    if (type === 0) { part.pieces.push(body); part.size += body.byteLength; this.onPartPiece(index, part.size); return; }
    this.arriving.delete(id);
    if (part.size !== part.meta.contentLength) { this.uploadLog.push(`dropped ${index}`); answer(502, null); return; }
    const bytes = new Uint8Array(part.size); let at = 0;
    for (const one of part.pieces) { bytes.set(one, at); at += one.byteLength; }
    const reply = await this.takePart(part.meta.path, index, new Headers(part.meta.headers), bytes, 'direct');
    if (reply) answer(reply.status, reply.body);
  }

  private async takePart(path: string, index: number, headers: Headers, bytes: Uint8Array, way: 'direct' | 'relay') {
    this.uploadLog.push(`${way} ${index}`);
    const own = this.partAnswer(index, way);
    if (own !== undefined) return own;
    const upload = this.uploads.get(path.split('/')[4]);
    if (!upload) return { status: 404, body: { error: 'UPLOAD_UNKNOWN' } };
    if (upload.cancelled) return { status: 409, body: { error: 'UPLOAD_STOPPED' } };
    if (headers.get('X-Storage-Context') !== this.storageId || headers.get('Authorization') !== 'Bearer synthetic' || headers.get('X-Chunk-Sha256') !== await sha(bytes)) return { status: 400, body: { error: 'INVALID_UPLOAD_REQUEST' } };
    upload.parts.set(index, bytes);
    return { status: 200, body: { ...upload.spec, chunkIndex: index } };
  }

  /** What the relay passes on of an upload. */
  private async relayUpload(url: URL, init: RequestInit = {}): Promise<Response> {
    const [, , , , id, what] = url.pathname.split('/'); const method = init.method ?? 'GET';
    if (what === 'chunk') {
      const bytes = new Uint8Array(await (init.body as Blob).arrayBuffer());
      const reply = (await this.takePart(url.pathname, Number(url.searchParams.get('chunkIndex')), new Headers(init.headers), bytes, 'relay'))!;
      if (reply.status === 0) throw new TypeError('Failed to fetch');
      return Response.json(reply.body, { status: reply.status });
    }
    this.uploadLog.push(`relay ${method === 'DELETE' ? 'cancel' : what ?? id}`);
    if (id === 'context') return Response.json({ version: 1, nodeId: 'NODE_A', sessionHash: await this.sessionHash(), storageId: this.storageId, expiresAt: Date.now() + 3_600_000, permissions: ['BROWSE', 'UPLOAD'] });
    if (id === 'init') {
      const spec = JSON.parse(init.body as string); const uploadId = await sha(new TextEncoder().encode(crypto.randomUUID()));
      const upload = { spec: { ...spec, uploadId, state: 'UPLOADING', path: [spec.targetPath, spec.filename].filter(Boolean).join('/') }, parts: new Map(), cancelled: false };
      this.uploads.set(uploadId, upload);
      return Response.json(upload.spec);
    }
    const upload = this.uploads.get(id)!;
    if (method === 'DELETE') { upload.cancelled = true; return Response.json({ success: true }); }
    const bytes = new Uint8Array(await new Blob([...Array(upload.spec.totalChunks).keys()].map(index => upload.parts.get(index)! as Uint8Array<ArrayBuffer>)).arrayBuffer());
    if (await sha(bytes) !== upload.spec.sha256) return Response.json({ error: 'UPLOAD_CONFLICT' }, { status: 409 });
    return Response.json({ ...upload.spec, state: 'COMPLETED', bytesWritten: bytes.byteLength });
  }

  private async sessionHash(): Promise<string> {
    return btoa(String.fromCharCode(...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode('synthetic')))));
  }

  /** Sends files as the console does, all in one go; how each ended. The console's own controller gets this phone's link. */
  async send(files: File[], signal?: AbortSignal): Promise<string[]> {
    const { uploadManager } = await import('../../src/app/lib/upload/UploadManager');
    const { browserTransportController } = await import('../../src/app/lib/p2p/TransportController');
    Object.assign(browserTransportController, { getP2PTransport: () => this.transport, isConnecting: () => this.connecting,
      httpFetch: async (url: string | URL, init?: RequestInit) => this.relay(new URL(String(url), location.href), init) });
    this.controller = browserTransportController;
    const shared = {};
    return Promise.all(files.map(async file => {
      let end = 'nothing';
      await uploadManager.enqueue([file], 'Common', 'synthetic', location.origin, { signal, onComplete: () => { end = 'sent'; }, onError: error => { end = error.message; } },
        { 'X-Node-Id': 'NODE_A' }, undefined, shared).catch(error => { end = `refused: ${error.message}`; });
      return end;
    }));
  }

  /** Stop is pressed on the phone. An app that doesn't [tell] the browser just stops sending. */
  pressStop(tell: boolean): void {
    this.refusesRest = true;
    for (const id of this.sending) { this.dead.add(id); if (tell) this.control!.send(JSON.stringify({ type: 'download_error', transferId: id, error: 'DOWNLOAD_STOPPED' })); }
    this.sending.clear();
  }

  /** What the relay answers; tests replace it to make it fail too. */
  relayAnswer: (bytes: Uint8Array, start: number) => Response | Promise<Response> = (bytes, start) =>
    new Response(bytes.slice(start) as Uint8Array<ArrayBuffer>, { status: start ? 206 : 200, headers: this.headers(bytes, start) });

  private async relay(url: URL, init?: RequestInit): Promise<Response> {
    init?.signal?.throwIfAborted();
    if (url.pathname.startsWith('/api/uploads/')) return this.relayUpload(url, init);
    const range = new Headers(init?.headers).get('Range');
    if (range && this.refusesRest) { this.relayRequests.push({ path: url.pathname + url.search, range }); return new Response(STOPPED, { status: 403, headers: { 'Content-Type': 'application/json' } }); }
    this.relayRequests.push({ path: url.pathname + url.search, range });
    return this.relayAnswer(this.options.files[url.searchParams.get('path')!], range ? Number(/^bytes=(\d+)-$/.exec(range)![1]) : 0);
  }

  get(path: string, options: Parameters<BrowserTransportController['fetch']>[1] = {}): Promise<Response> {
    return this.controller.fetch(`${location.origin}/api/file-content?path=${encodeURIComponent(path)}&nodeId=NODE_A`, { headers: { Authorization: 'Bearer synthetic' }, ...options });
  }
}
