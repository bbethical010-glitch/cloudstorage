import { P2PTransport } from '../../src/app/hooks/p2pTransport';
import { BrowserTransportController } from '../../src/app/lib/p2p/TransportController';
import { uuidToBytes } from '../../src/app/lib/p2p/uuidUtils';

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

export class DirectPhone {
  transport = new P2PTransport();
  controller: BrowserTransportController;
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
      if (channel.label === 'control') channel.onmessage = event => void this.hear(JSON.parse(event.data), channel, () => remote.files);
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
    const range = new Headers(init?.headers).get('Range');
    if (range && this.refusesRest) { this.relayRequests.push({ path: url.pathname + url.search, range }); return new Response(STOPPED, { status: 403, headers: { 'Content-Type': 'application/json' } }); }
    this.relayRequests.push({ path: url.pathname + url.search, range });
    return this.relayAnswer(this.options.files[url.searchParams.get('path')!], range ? Number(/^bytes=(\d+)-$/.exec(range)![1]) : 0);
  }

  get(path: string, options: Parameters<BrowserTransportController['fetch']>[1] = {}): Promise<Response> {
    return this.controller.fetch(`${location.origin}/api/file-content?path=${encodeURIComponent(path)}&nodeId=NODE_A`, { headers: { Authorization: 'Bearer synthetic' }, ...options });
  }
}
