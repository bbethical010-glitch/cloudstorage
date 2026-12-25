import { sha256 } from '@noble/hashes/sha2.js';

/** The route failed, not the request: the same bytes can be asked for another way. */
export class RouteLostError extends Error {
  constructor(message: string) { super(message); this.name = 'RouteLostError'; }
}

/** What the phone says, on either route, when the person there pressed Stop. */
export const DOWNLOAD_STOPPED = 'DOWNLOAD_STOPPED';
/** Not a lost route: asking for the rest another way would undo the stop. */
export const stoppedError = () => new Error('This download was stopped on the device it came from. Nothing was saved.');

/** One body being read, whichever way it comes. */
export interface ByteSource {
  status: number;
  headers: Headers;
  /** The next bytes, or null at the end. Throws [RouteLostError] when the route broke. */
  read(): Promise<Uint8Array | null>;
  cancel(): void;
}

/** Header values a browser refuses (a file name outside Latin-1) are left out instead of failing the download. */
export function safeHeaders(values: Record<string, unknown>): Headers {
  const headers = new Headers();
  for (const [name, value] of Object.entries(values)) {
    try { headers.set(name, String(value)); } catch { /* not allowed in a header */ }
  }
  return headers;
}

/** Bytes handed over at once. The phone has at most about 1 MB on its way, so this is also all that ever waits here. */
const JOIN_BYTES = 1024 * 1024;
/** The longest one file waits while others keep the link busy. */
const TURN_WAIT_MS = 30_000;

/**
 * A reply the phone streams over the direct link: `res-start`, data frames, then `download_complete` with the SHA-256.
 * The phone sends only a little ahead of what is acknowledged, and bytes are acknowledged when they are read. So a slow
 * disk slows the phone down instead of filling the browser's memory.
 */
export class DirectStream implements ByteSource {
  status = 0;
  headers = new Headers();
  private size = -1;
  private started = false;
  private queue: Uint8Array[] = [];
  private received = 0;
  private read_ = 0;
  private ended = false;
  private failure: Error | null = null;
  private readonly digest = sha256.create();
  private wake: (() => void) | null = null;

  constructor(
    private readonly tell: (message: Record<string, unknown>) => void,
    private readonly forget: () => void,
    /** How long nothing may arrive before the route counts as lost. */
    private readonly quietMs: number,
    /** When anything last came over the link, for any file. Several files share it, and one may have to wait its turn. */
    private readonly linkHeardAt: () => number = () => 0,
  ) {}

  // ---- What the phone sends ----

  start(status: number, headers: Record<string, unknown>, size: unknown): void {
    this.status = status;
    this.headers = safeHeaders(headers);
    this.size = typeof size === 'number' && Number.isSafeInteger(size) ? size : -1;
    this.started = true;
    this.notify();
  }

  /** A small reply comes whole, in one message. */
  whole(status: number, headers: Record<string, unknown>, body: Uint8Array): void {
    this.start(status, headers, body.byteLength);
    if (body.byteLength) this.queue.push(body);
    this.received = body.byteLength;
    this.ended = true;
    this.forget();
    this.notify();
  }

  data(offset: number, bytes: Uint8Array): void {
    if (this.ended || this.failure) return;
    if (offset !== this.received || (this.size >= 0 && offset + bytes.byteLength > this.size)) {
      this.fail(new RouteLostError('The data arrived out of order.'), true);
      return;
    }
    this.received += bytes.byteLength;
    this.digest.update(bytes);
    this.queue.push(bytes);
    this.notify();
  }

  complete(expected: string): void {
    if (this.ended || this.failure) return;
    const actual = [...this.digest.digest()].map(byte => byte.toString(16).padStart(2, '0')).join('');
    if ((this.size >= 0 && this.received !== this.size) || actual !== expected.toLowerCase()) {
      // Bytes were already handed on, so another route can't repair this.
      this.fail(new Error('The file was damaged on the way. Nothing was saved. Try again.'), false);
      return;
    }
    this.ended = true;
    this.forget();
    this.notify();
  }

  fail(error: Error, tellPhone: boolean): void {
    if (this.ended || this.failure) return;
    this.failure = error;
    this.queue = [];
    if (tellPhone) this.tell({ type: 'download_error', error: 'REPLY_REJECTED' });
    this.forget();
    this.notify();
  }

  // ---- What the reader does ----

  /** Resolves once the phone has answered. */
  async answered(): Promise<void> {
    while (!this.started) {
      if (this.failure) throw this.failure;
      await this.news();
    }
  }

  async read(): Promise<Uint8Array | null> {
    for (;;) {
      if (this.failure) throw this.failure;
      if (this.queue.length) {
        const parts: Uint8Array[] = [];
        let length = 0;
        while (this.queue.length && length < JOIN_BYTES) { const part = this.queue.shift()!; parts.push(part); length += part.byteLength; }
        this.read_ += length;
        if (!this.ended) this.tell({ type: 'download_progress', offset: this.read_ });
        if (parts.length === 1) return parts[0];
        const joined = new Uint8Array(length);
        let at = 0;
        for (const part of parts) { joined.set(part, at); at += part.byteLength; }
        return joined;
      }
      if (this.ended) return null;
      await this.news();
    }
  }

  cancel(): void { this.fail(new DOMException('Cancelled', 'AbortError'), true); }

  private notify(): void { const wake = this.wake; this.wake = null; wake?.(); }

  /** Waits for the next thing to happen. Silence is a lost route: a dead connection can take half a minute to say so. */
  private news(): Promise<void> {
    return new Promise(resolve => {
      const since = Date.now();
      let timer: ReturnType<typeof setTimeout>;
      const check = () => {
        const linkQuiet = Date.now() - Math.max(since, this.linkHeardAt());
        if (linkQuiet >= this.quietMs || Date.now() - since >= Math.max(TURN_WAIT_MS, this.quietMs)) {
          this.fail(new RouteLostError('The direct connection went quiet.'), true);
        } else timer = setTimeout(check, this.quietMs - linkQuiet);
      };
      timer = setTimeout(check, this.quietMs);
      this.wake = () => { clearTimeout(timer); resolve(); };
    });
  }
}
