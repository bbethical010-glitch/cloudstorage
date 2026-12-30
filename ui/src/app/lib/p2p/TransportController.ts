import { useWebRTCStore } from '../../stores/useWebRTCStore';
import type { P2PResponse } from './RelayTransport';
import type { P2PTransport } from '../../hooks/p2pTransport';
import { getVaultKey, decryptVaultFile } from '../crypto';
import { RouteLostError } from './directStream';
import { openFileDownload, responseSource } from './fileDownload';
import { UPLOAD_PART_PATH } from '../upload/uploadContract';
import { cloudIsAway, readUploadErrorCode } from '../upload/uploadErrors';

export type BrowserTransportMode = 'p2p' | 'relay' | 'offline' | 'unknown';
export type BrowserTransportListener = (mode: BrowserTransportMode) => void;

export class AmbiguousMutationError extends Error {
  readonly ambiguous = true;

  constructor(message = 'The operation may have reached the node; it was not retried.') {
    super(message);
    this.name = 'AmbiguousMutationError';
  }
}

type P2PTransportLike = Pick<P2PTransport, 'ready' | 'fetch' | 'downloadFile'> & Partial<Pick<P2PTransport, 'openStream' | 'putPart' | 'takesParts' | 'partsWelcome' | 'awaitsGreeting'>>;

export interface BrowserTransportControllerOptions {
  getP2PTransport?: () => P2PTransportLike | null;
  /** Whether the direct link is being set up right now. */
  isConnecting?: () => boolean;
  httpFetch?: typeof fetch;
}

export interface ControllerFetchOptions extends RequestInit {
  /** Used by tests and by callers that have already selected a transport. */
  bypassP2P?: boolean;
  /** For a file too large for the relay: fails instead of starting there. */
  directOnly?: boolean;
  /** For a file: its size in the folder's list, in case the answer doesn't say it. */
  size?: number;
}

/** A whole file, or a folder as a zip. Pictures of files, parts of files and the word that one was cancelled are ordinary requests. */
function isFileRead(url: URL, method: string, options: ControllerFetchOptions): boolean {
  if (method !== 'GET' || options.bypassP2P || new Headers(options.headers).has('Range')) return false;
  return url.pathname === '/api/download-folder' || (url.pathname === '/api/file-content' && !url.searchParams.has('thumb'));
}

/** Shorter than a person waits before they wonder. A folder's zip may need longer to list what is in it. */
const FILE_QUIET_MS = 8_000;
/** Right after sign-in the direct link needs about a second. A file opened then waits for it instead of using the relay. */
const CONNECT_WAIT_MS = 4_000;
const CONNECTING = ['connecting', 'signaling', 'ice-gathering', 'dc-opening'];
const FOLDER_QUIET_MS = 30_000;
/** Losses in a row before parts of uploads leave the direct link alone for a while. */
const PART_LOSSES = 3;
const PART_REST_MS = 60_000;
/** Several parts share the link, and lose it together. That is one loss. */
const ONE_LOSS_MS = 2_000;
/** How long a part is tried again after the direct link broke, as for downloads: a new relay needs up to 90 s to know the cloud. */
const PART_GIVE_UP_MS = 120_000;

const CONTROL_EXCLUSIONS = [
  '/api/file-content',
  '/api/download',
  '/api/stream',
  '/api/upload',
  '/api/uploads/',
  '/api/offline/',
];

function isMutation(method: string): boolean {
  return !['GET', 'HEAD', 'OPTIONS'].includes(method.toUpperCase());
}

function isP2PControlPath(pathname: string): boolean {
  return pathname.startsWith('/api/') && !CONTROL_EXCLUSIONS.some(path => pathname.startsWith(path));
}

function encodeBase64(bytes: Uint8Array): string {
  let binary = '';
  const block = 0x8000;
  for (let index = 0; index < bytes.length; index += block) {
    binary += String.fromCharCode(...bytes.subarray(index, index + block));
  }
  return btoa(binary);
}

async function bodyToBase64(body: BodyInit | null | undefined): Promise<string | null | undefined> {
  if (body == null) return null;
  if (typeof body === 'string') return encodeBase64(new TextEncoder().encode(body));
  if (body instanceof URLSearchParams) return encodeBase64(new TextEncoder().encode(body.toString()));
  if (body instanceof ArrayBuffer) return encodeBase64(new Uint8Array(body));
  if (ArrayBuffer.isView(body)) return encodeBase64(new Uint8Array(body.buffer, body.byteOffset, body.byteLength));
  if (body instanceof Blob) return encodeBase64(new Uint8Array(await body.arrayBuffer()));
  // ReadableStream bodies must remain on HTTP/S06's streaming path. Buffering one
  // here would violate the bounded-transfer contract and make fallback ambiguous.
  return undefined;
}

function toP2PPath(url: URL): string {
  const params = new URLSearchParams(url.search);
  // The relay consumes nodeId for routing. The Android local server already has
  // the authenticated node context, so forwarding it over P2P is unnecessary.
  params.delete('nodeId');
  const query = params.toString();
  return `${url.pathname}${query ? `?${query}` : ''}`;
}

async function toResponse(response: P2PResponse): Promise<Response> {
  return new Response(await response.arrayBuffer(), {
    status: response.status,
    headers: new Headers(response.headers),
  });
}

const BUSY_ATTEMPTS = 9;

/**
 * Asks again while the phone answers that all its places for relayed requests are taken (RelayControlRequests:
 * LOCAL_NODE_BUSY), for about 20 s. The phone gives that answer without looking at the request, so asking again cannot
 * do anything twice, changes included. Any other answer is returned as it is.
 */
async function whenPhoneIsFree(send: () => Promise<Response>, options: RequestInit): Promise<Response> {
  for (let attempt = 1; ; attempt++) {
    const response = await send();
    // A stream can only be sent once.
    if (response.status !== 503 || attempt >= BUSY_ATTEMPTS || options.body instanceof ReadableStream) return response;
    const answer = await response.clone().json().catch(() => null) as { error?: unknown } | null;
    if (answer?.error !== 'LOCAL_NODE_BUSY') return response;
    await new Promise<void>(resolve => setTimeout(resolve, Math.min(4_000, 125 * 2 ** attempt)));
    options.signal?.throwIfAborted();
  }
}

export class BrowserTransportController {
  private readonly getP2PTransport: () => P2PTransportLike | null;
  private readonly isConnecting: () => boolean;
  private readonly httpFetch: typeof fetch;
  private currentMode: BrowserTransportMode = 'unknown';
  private readonly listeners = new Set<BrowserTransportListener>();
  private generation = 0;
  /** Set once the phone's app turned out to be too old for files over the direct link. */
  private olderPhone = false;
  /** Uploads that sent something over the direct link. They must not notice when it breaks. */
  private readonly directUploads = new Set<string>();
  private partLosses = 0;
  private partsRestUntil = 0;
  private partLostAt = 0;

  constructor(options: BrowserTransportControllerOptions = {}) {
    this.getP2PTransport = options.getP2PTransport || (() => useWebRTCStore.getState().transport);
    this.isConnecting = options.isConnecting || (() => CONNECTING.includes(useWebRTCStore.getState().connectionState));
    this.httpFetch = options.httpFetch || globalThis.fetch.bind(globalThis);
  }

  get mode(): BrowserTransportMode {
    return this.currentMode;
  }

  subscribe(listener: BrowserTransportListener): () => void {
    this.listeners.add(listener);
    listener(this.currentMode);
    return () => this.listeners.delete(listener);
  }

  /** Clear the last transport result when the authenticated node/session changes. */
  reset(): void {
    this.generation += 1;
    this.olderPhone = false;
    this.partLosses = 0;
    this.partsRestUntil = 0;
    this.publish('unknown');
  }

  private publish(mode: BrowserTransportMode, generation = this.generation): void {
    if (generation !== this.generation) return;
    if (this.currentMode === mode) return;
    this.currentMode = mode;
    this.listeners.forEach(listener => listener(mode));
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('transport-state', { detail: { mode } }));
    }
  }

  async fetch(url: string | URL, options: ControllerFetchOptions = {}): Promise<Response> {
    const operationGeneration = this.generation;
    const parsed = new URL(url.toString(), globalThis.location?.href || 'http://localhost/');
    const method = (options.method || 'GET').toUpperCase();
    const sameOrigin = !globalThis.location || parsed.origin === globalThis.location.origin;
    if (sameOrigin && isFileRead(parsed, method, options)) return this.openFile(url, parsed, options);
    if (sameOrigin && method === 'PUT' && !options.bypassP2P && options.body instanceof Blob && UPLOAD_PART_PATH.test(parsed.pathname)) {
      return this.sendPart(url, parsed, options, options.body);
    }
    const p2p = this.getP2PTransport();
    const eligible = !options.bypassP2P && sameOrigin && isP2PControlPath(parsed.pathname) && !!p2p?.ready;

    if (eligible) {
      const encodedBody = await bodyToBase64(options.body);
      if (encodedBody !== undefined) {
        try {
          const p2pResponse = await p2p!.fetch(toP2PPath(parsed), {
            method,
            headers: Object.fromEntries(new Headers(options.headers).entries()),
            bodyB64: encodedBody,
          });
          if (!isMutation(method) && [502, 503, 504].includes(p2pResponse.status)) {
            throw new Error(`P2P transport unavailable (${p2pResponse.status})`);
          }
          this.publish('p2p', operationGeneration);
          return toResponse(p2pResponse);
        } catch (error) {
          // A mutation may have been accepted before the channel failed. Retrying
          // it over HTTP could duplicate a delete/mkdir/rename/public-state write.
          if (isMutation(method)) throw new AmbiguousMutationError(String(error));
          // Idempotent reads can safely use the relay fallback.
        }
      }
    }

    try {
      const response = await whenPhoneIsFree(() => this.httpFetch(url, options), options);
      // An upload begins and ends over the relay; the sidebar tells how its bytes go.
      if (!(parsed.pathname.startsWith('/api/uploads/') && this.takesParts)) this.publish('relay', operationGeneration);
      return response;
    } catch (error) {
      // A request the caller aborted (refresh, cancel, session change) says nothing about whether the
      // host is reachable; publishing offline here made a working relay read as offline (device D6).
      const aborted = options.signal?.aborted || (error instanceof DOMException && error.name === 'AbortError');
      if (!aborted) this.publish('offline', operationGeneration);
      throw error;
    }
  }

  /** Whether a file could be read over the direct link now. */
  get directReady(): boolean {
    const p2p = this.getP2PTransport();
    return !!p2p?.ready && !!p2p.openStream;
  }

  /** Waits while the direct link is being set up, at most [ms]. False if there is none by then. */
  async waitForDirect(ms: number, signal?: AbortSignal | null): Promise<boolean> {
    const until = Date.now() + ms;
    while (!this.directReady && this.isConnecting() && Date.now() < until) {
      signal?.throwIfAborted();
      await new Promise(resolve => setTimeout(resolve, 50));
    }
    return this.directReady;
  }

  /** Whether a part of an upload would go over the direct link now. */
  get takesParts(): boolean { return this.linkOpenForParts && Date.now() >= this.partsRestUntil; }

  private get linkOpenForParts(): boolean {
    const p2p = this.getP2PTransport();
    return !!p2p?.putPart && p2p.takesParts === true;
  }

  /** Whether this page has sent files directly: then a missing link is a gap, and it comes back. */
  get hasSentDirectly(): boolean { return this.directUploads.size > 0; }

  /** Whether the app at the other end takes parts at all; false for an app from before 1.0.4. */
  get linkTakesParts(): boolean { return this.getP2PTransport()?.partsWelcome === true; }

  /** As [waitForDirect], and for the app's word that it takes parts of uploads. */
  async waitForParts(ms: number, signal?: AbortSignal | null): Promise<boolean> {
    const until = Date.now() + ms;
    await this.waitForDirect(ms, signal);
    while (!this.takesParts && this.getP2PTransport()?.awaitsGreeting && Date.now() < until) {
      signal?.throwIfAborted();
      await new Promise(resolve => setTimeout(resolve, 50));
    }
    return this.takesParts;
  }

  /**
   * For a large file, which has no other way: waits even if nobody is making a link just now (after a break that begins
   * a second or more later), and doesn't leave the link alone because of earlier losses.
   */
  async insistOnParts(ms: number, signal?: AbortSignal | null): Promise<boolean> {
    const until = Date.now() + ms;
    while (!this.linkOpenForParts && Date.now() < until) {
      signal?.throwIfAborted();
      const p2p = this.getP2PTransport();
      if (p2p?.ready && !p2p.partsWelcome && !p2p.awaitsGreeting) return false; // An older app.
      await new Promise(resolve => setTimeout(resolve, 50));
    }
    if (!this.linkOpenForParts) return false;
    this.partsRestUntil = 0;
    return true;
  }

  /**
   * One part of an upload: over the direct link, and if that fails the same part over the relay. The device keeps each
   * part only once, by its number and hash, so sending it twice does no harm. The next part tries the direct link again.
   */
  private async sendPart(url: string | URL, parsed: URL, options: ControllerFetchOptions, part: Blob): Promise<Response> {
    const generation = this.generation;
    const { signal } = options;
    const upload = parsed.pathname;
    const until = Date.now() + PART_GIVE_UP_MS;
    for (let attempt = 0; ; attempt++) {
      if (this.takesParts) {
        this.directUploads.add(upload);
        try {
          const answer = await this.getP2PTransport()!.putPart!(toP2PPath(parsed), Object.fromEntries(new Headers(options.headers).entries()), part, signal);
          const response = await toResponse(answer);
          // The link's own refusals, not the cloud's: too many parts at once, or the part didn't arrive whole.
          if (response.status !== 502 && !(response.status === 400 && await readUploadErrorCode(response) === 'PART_REFUSED')) {
            this.partLosses = 0;
            this.publish('p2p', generation);
            return response;
          }
          this.partLost(`answered ${response.status}`);
        } catch (error) {
          signal?.throwIfAborted();
          if (!(error instanceof RouteLostError)) throw error;
          this.partLost(error.message);
        }
      }
      const repair = this.directUploads.has(upload) && Date.now() < until;
      try {
        const response = await whenPhoneIsFree(() => this.httpFetch(url, options), options);
        if (!repair || !cloudIsAway(response.status, await readUploadErrorCode(response))) {
          this.publish('relay', generation);
          return response;
        }
        console.warn(`[ROUTE] upload part: the relay answered ${response.status}, trying again`);
      } catch (error) {
        const aborted = signal?.aborted || (error instanceof DOMException && error.name === 'AbortError');
        if (aborted || !repair || !(error instanceof TypeError)) {
          if (!aborted) this.publish('offline', generation);
          throw error;
        }
        console.warn('[ROUTE] upload part: the relay can’t be reached, trying again');
      }
      await new Promise<void>(resolve => {
        const done = () => { clearTimeout(timer); signal?.removeEventListener('abort', done); resolve(); };
        const timer = setTimeout(done, Math.min(5_000, 250 * 2 ** attempt));
        signal?.addEventListener('abort', done, { once: true });
      });
      signal?.throwIfAborted();
    }
  }

  private partLost(why: string): void {
    console.warn(`[ROUTE] upload part: the direct link failed (${why}), the relay takes it`);
    const now = Date.now();
    if (now - this.partLostAt < ONE_LOSS_MS) return;
    this.partLostAt = now;
    if (++this.partLosses >= PART_LOSSES) this.partsRestUntil = Date.now() + PART_REST_MS;
  }

  private async openFile(url: string | URL, parsed: URL, { directOnly, size, bypassP2P: _bypass, ...options }: ControllerFetchOptions): Promise<Response> {
    const generation = this.generation;
    const resumable = parsed.pathname === '/api/file-content';
    const headersFrom = (offset: number) => {
      const headers = new Headers(options.headers);
      if (offset > 0) headers.set('Range', `bytes=${offset}-`);
      return headers;
    };
    if (!(resumable && this.olderPhone)) await this.waitForDirect(CONNECT_WAIT_MS, options.signal);
    return openFileDownload({
      // Asked again for a large file, which can't come any other way, and the app may have been updated since.
      directReady: () => this.directReady && !(resumable && this.olderPhone && !directOnly),
      openDirect: (offset, signal) => this.getP2PTransport()!.openStream!(toP2PPath(parsed), Object.fromEntries(headersFrom(offset).entries()),
        resumable ? FILE_QUIET_MS : FOLDER_QUIET_MS, signal),
      openRelay: async (offset, signal) => {
        const init = { ...options, headers: headersFrom(offset), signal };
        try {
          return responseSource(await whenPhoneIsFree(() => this.httpFetch(url, init), init));
        } catch (error) {
          const aborted = signal?.aborted || (error instanceof DOMException && error.name === 'AbortError');
          if (!aborted && offset === 0) this.publish('offline', generation);
          throw error;
        }
      },
    }, {
      signal: options.signal ?? undefined,
      resumable,
      directOnly,
      size,
      onNoVersion: () => { this.olderPhone = true; },
      // Only how it starts: the sidebar shouldn't flicker because one file changed its way for a moment.
      onRoute: route => this.publish(route === 'direct' ? 'p2p' : 'relay', generation),
      onDone: ({ direct, relay }) => console.info(`[ROUTE] file read: direct link ${direct} bytes, relay ${relay} bytes`),
    });
  }

  async downloadFile(
    url: string | URL,
    fileName: string,
    onProgress: (bytes: number) => void,
    headers: HeadersInit = {},
  ): Promise<Blob> {
    const operationGeneration = this.generation;
    const parsed = new URL(url.toString(), globalThis.location?.href || 'http://localhost/');
    const p2p = this.getP2PTransport();
    const isSecureVault = parsed.pathname.includes('SecureVault') || (parsed.searchParams.get('path') || '').includes('SecureVault');
    const vaultKey = isSecureVault ? await getVaultKey() : null;
    if (isSecureVault && !vaultKey) throw new Error('VAULT_UNAVAILABLE');

    // Vault files are authenticated containers, not plaintext P2P stream
    // chunks. Keep the current bounded v1 container on the authenticated HTTP
    // path until a framed encrypted P2P protocol is available.
    if (isSecureVault) {
      const response = await this.fetch(url, { method: 'GET', headers, bypassP2P: true });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      const encrypted = await response.blob();
      onProgress(encrypted.size);
      return decryptVaultFile(vaultKey!, encrypted);
    }
    if (p2p?.ready && parsed.origin === globalThis.location?.origin) {
      try {
        const blob = await p2p.downloadFile(toP2PPath(parsed), fileName, onProgress, true);
        if (!blob) throw new Error('P2P download completed without a file');
        this.publish('p2p', operationGeneration);
        return blob;
      } catch {
        // Downloads are read-only and the P2P receiver is in-memory here, so a
        // failed direct transfer can safely retry over the authenticated relay.
      }
    }

    const response = await this.fetch(url, { method: 'GET', headers, bypassP2P: true });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const reader = response.body?.getReader();
    if (!reader) return new Blob([await response.arrayBuffer()]);
    const chunks: Uint8Array[] = [];
    let received = 0;
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value) {
        chunks.push(value);
        received += value.length;
        onProgress(received);
      }
    }
    return new Blob(chunks.map(chunk => { const copy = new Uint8Array(chunk.length); copy.set(chunk); return copy.buffer; }), { type: response.headers.get('content-type') || 'application/octet-stream' });
  }
}

export const browserTransportController = new BrowserTransportController();
