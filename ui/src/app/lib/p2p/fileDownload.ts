import { NODE_NOT_FOUND, readUploadErrorCode } from '../upload/uploadErrors';
import { DOWNLOAD_STOPPED, RouteLostError, stoppedError, type ByteSource } from './directStream';

/**
 * A file read as one body, whichever way its bytes come. The direct link is used while there is one. When it breaks or
 * goes quiet, the relay sends the rest from the very next byte, and the direct link takes over again once it is back.
 * The reader sees none of this: no error, no byte twice, none missing.
 *
 * Two answers are joined only if the phone says they are from the same version of the file (`X-File-Version`). An older
 * app doesn't say, so its files keep coming through the relay in one piece, as before.
 */

export type FileRoute = 'direct' | 'relay';
export interface FileRoutes {
  directReady(): boolean;
  /** Both must give the bytes from [offset] on, and stop when [signal] is aborted. */
  openDirect(offset: number, signal: AbortSignal | undefined): Promise<ByteSource>;
  openRelay(offset: number, signal: AbortSignal | undefined): Promise<ByteSource>;
}
export interface FileDownloadOptions {
  signal?: AbortSignal;
  /** False for a folder: its zip is made on the way, so the rest of it can't be asked for. */
  resumable: boolean;
  /** Refuses to start through the relay. A file that started directly may still finish through it. */
  directOnly?: boolean;
  /**
   * How large the file is in the folder's list. The online relay answers without a length (seen 2026-12-26), and without
   * the size the rest can't be asked for. Only a guess: every further answer must name the same size and version.
   */
  size?: number;
  onRoute?(route: FileRoute): void;
  /** The app on the phone is too old to say which version of a file it sends. */
  onNoVersion?(): void;
  onDone?(bytes: Record<FileRoute, number>): void;
}

export const FILE_VERSION = 'X-File-Version';
/** Breaks of the direct link before a download stays with the relay. */
const DIRECT_ATTEMPTS = 3;
/** This much over the direct link shows that it works again. */
const DIRECT_PROVEN_BYTES = 8 * 1024 * 1024;
/** Less than this isn't worth changing back for. */
const WORTH_RETURNING_BYTES = 1024 * 1024;
/** The direct link is asked for a part this far ahead, so that it can answer while the relay is still sending. */
const AHEAD_BYTES = 2 * 1024 * 1024;
/** How long the relay's bytes may be held back for an answer that is almost there. */
const HANDOVER_MS = 1_000;
const TRY_AGAIN_MS = 2_000;
const TRY_AGAIN_MAX_MS = 60_000;
/** Longer than a new relay takes to know the phone again (90 s, OPERATIONS.md). */
const GIVE_UP_MS = 120_000;
/** The relay itself ends a download that is quiet for 120 s; a dropped network is noticed sooner here. */
const RELAY_QUIET_MS = 45_000;

const wait = (ms: number, signal?: AbortSignal) => new Promise<void>((resolve, reject) => {
  if (signal?.aborted) { reject(signal.reason); return; }
  const stop = () => { clearTimeout(timer); reject(signal!.reason); };
  const timer = setTimeout(() => { signal?.removeEventListener('abort', stop); resolve(); }, ms);
  signal?.addEventListener('abort', stop, { once: true });
});

/** A relay (or same-network) response as a source. */
export function responseSource(response: Response): ByteSource {
  const reader = response.body?.getReader();
  const cancel = () => { void reader?.cancel().catch(() => {}); };
  return {
    status: response.status,
    headers: response.headers,
    async read() {
      if (!reader) return null;
      let timer: ReturnType<typeof setTimeout> | undefined;
      try {
        const { done, value } = await Promise.race([reader.read(), new Promise<never>((_, reject) => {
          timer = setTimeout(() => reject(new RouteLostError('The relay went quiet.')), RELAY_QUIET_MS);
        })]);
        return done ? null : value;
      } catch (error) {
        cancel();
        if (error instanceof DOMException && error.name === 'AbortError') throw error;
        throw new RouteLostError(error instanceof Error ? error.message : 'The connection to the relay was lost.');
      } finally { clearTimeout(timer); }
    },
    cancel,
  };
}

/** Why the rest can't be had, for good. Anything else is worth another try. */
async function refusal(source: ByteSource, asked: { offset: number; total: number; version: string }): Promise<Error | null> {
  const { status, headers } = source;
  if (status === 206) {
    const range = headers.get('Content-Range')?.match(/^bytes (\d+)-\d+\/(\d+)$/);
    if (range && Number(range[1]) === asked.offset && Number(range[2]) === asked.total && headers.get(FILE_VERSION) === asked.version) return null;
    return new Error('The file changed while it was downloading. Nothing was saved. Try again.');
  }
  if (status === 401 || status === 410) return new Error('Your sign-in ended. Please sign in again.');
  if (status === 403 && await sourceErrorCode(source) === DOWNLOAD_STOPPED) return stoppedError();
  if (status === 403) return new Error('You may no longer open this file. Nothing was saved.');
  if (status === 404) return new Error('The file is no longer there. Nothing was saved.');
  if (status === 200 || status === 400 || status === 416) return new Error('The file changed while it was downloading. Nothing was saved. Try again.');
  return null;
}

export async function openFileDownload(routes: FileRoutes, options: FileDownloadOptions): Promise<Response> {
  const { signal, resumable } = options;
  const bytes: Record<FileRoute, number> = { direct: 0, relay: 0 };
  let route: FileRoute = 'relay';
  let source: ByteSource | null = null;
  let version: string | null = null;
  let total: number | null = null;
  let directFailures = 0;
  let directRun = 0;
  let oldPhone = false;

  const mayGoDirect = () => directFailures < DIRECT_ATTEMPTS && routes.directReady();

  if (mayGoDirect()) {
    try {
      const direct = await routes.openDirect(0, signal);
      if (direct.status >= 500) { direct.cancel(); throw new RouteLostError(`The direct connection answered ${direct.status}.`); }
      // Without a version a break couldn't be repaired, so such a file doesn't start here.
      if (resumable && direct.status === 200 && !direct.headers.get(FILE_VERSION)) { direct.cancel(); oldPhone = true; options.onNoVersion?.(); }
      else { source = direct; route = 'direct'; }
    } catch (error) {
      signal?.throwIfAborted();
      if (!(error instanceof RouteLostError)) throw error;
      directFailures++;
    }
  }
  if (!source) {
    if (options.directOnly) throw new RouteLostError(oldPhone
      ? 'Update Enablit on the device that has this file to download files larger than 64 MB. Nothing was downloaded.'
      : 'The direct connection to your cloud was lost before the download began. Nothing was downloaded. Try again.');
    source = await routes.openRelay(0, signal);
  }
  options.onRoute?.(route);

  const answer = { status: source.status, headers: source.headers };
  const length = answer.headers.get('Content-Length');
  if (answer.status === 200) {
    version = answer.headers.get(FILE_VERSION);
    total = length !== null && /^\d+$/.test(length) ? Number(length) : options.size ?? null;
  }
  let delivered = 0;

  /** After a lost network a request can hang for minutes without an error. */
  const openRelayInTime = async (offset: number): Promise<ByteSource> => {
    const attempt = new AbortController();
    const timer = setTimeout(() => attempt.abort(new RouteLostError('The relay did not answer.')), RELAY_QUIET_MS);
    try { return await routes.openRelay(offset, signal ? AbortSignal.any([signal, attempt.signal]) : attempt.signal); }
    finally { clearTimeout(timer); }
  };

  /** The rest of the file, over whichever route can send it. */
  const resume = async (cause: unknown): Promise<ByteSource> => {
    if (!resumable || version === null || total === null) throw cause;
    const asked = { offset: delivered, total, version };
    const deadline = Date.now() + GIVE_UP_MS;
    let last = route;
    for (let attempt = 0; ; attempt++) {
      signal?.throwIfAborted();
      if (over) throw cause;
      // The other way than the one that just failed: trying a dead link again would be a pause someone notices.
      const next: FileRoute = last === 'relay' && routes.directReady() ? 'direct' : 'relay';
      last = next;
      try {
        const opened = next === 'direct' ? await routes.openDirect(delivered, signal) : await openRelayInTime(delivered);
        // The relay doesn't know this phone right now: the phone itself hasn't answered.
        const unknown = opened.status === 404 && next === 'relay' && opened.headers.get('Content-Type')?.includes('json') &&
          await sourceErrorCode(opened) === NODE_NOT_FOUND;
        const refused = unknown ? null : await refusal(opened, asked);
        if (refused) { opened.cancel(); throw refused; }
        if (opened.status === 206) { route = next; directRun = 0; return opened; }
        opened.cancel();
        if (next === 'direct') continue; // The relay is asked at once.
      } catch (error) {
        signal?.throwIfAborted();
        if (!(error instanceof RouteLostError) && !(error instanceof TypeError)) throw error;
        if (next === 'direct') continue;
      }
      if (Date.now() > deadline) throw cause;
      await wait(Math.min(5_000, 250 * 2 ** attempt), signal);
    }
  };

  /**
   * Back to the direct link while the relay helps out. It is asked for a part a little ahead, and takes over when the
   * relay gets there. If it doesn't answer, the relay simply goes on and nobody waits.
   */
  let probe: { from: number; stop: AbortController; answer: Promise<ByteSource | null> } | null = null;
  let probes = 0;
  let nextProbeAt = 0;
  const dropProbe = () => {
    const dropped = probe;
    probe = null;
    dropped?.stop.abort();
    void dropped?.answer.then(late => late?.cancel());
  };
  const probeDirect = () => {
    if (probe || !resumable || version === null || total === null || Date.now() < nextProbeAt) return;
    if (total - delivered < AHEAD_BYTES + WORTH_RETURNING_BYTES || !mayGoDirect()) return;
    const asked = { offset: delivered + AHEAD_BYTES, total, version };
    const stop = new AbortController();
    nextProbeAt = Date.now() + Math.min(TRY_AGAIN_MAX_MS, TRY_AGAIN_MS * 2 ** probes++);
    const answer = routes.openDirect(asked.offset, stop.signal).then(async direct => {
      if (direct.status === 206 && !await refusal(direct, asked)) return direct;
      direct.cancel();
      return null;
    }).catch(() => null);
    probe = { from: asked.offset, stop, answer };
  };
  /** Called with the relay's bytes; gives back what is still needed of them. */
  const handOver = async (chunk: Uint8Array): Promise<Uint8Array> => {
    if (!probe || delivered + chunk.byteLength < probe.from) return chunk;
    const direct = await Promise.race([probe.answer, wait(HANDOVER_MS).then(() => null)]);
    if (!direct || over || !probe) { dropProbe(); return chunk; }
    const needed = chunk.subarray(0, probe.from - delivered);
    probe = null;
    source!.cancel();
    source = direct;
    bytes.relay += needed.byteLength;
    route = 'direct';
    directRun = 0;
    return needed;
  };

  let over = false;
  const finish = () => { dropProbe(); signal?.removeEventListener('abort', stop); options.onDone?.({ ...bytes }); };
  let fail: (reason: unknown) => void = () => {};
  const stop = () => { source?.cancel(); fail(signal!.reason); };

  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      fail = reason => { if (!over) { over = true; finish(); controller.error(reason); } };
      if (signal?.aborted) stop(); else signal?.addEventListener('abort', stop, { once: true });
    },
    async pull(controller) {
      try {
        for (;;) {
          if (route === 'relay') probeDirect();
          let chunk: Uint8Array | null;
          try {
            chunk = await source!.read();
            if (chunk === null && total !== null && delivered < total) throw new RouteLostError('The connection was lost halfway. Try again.');
          } catch (error) {
            signal?.throwIfAborted();
            if (!(error instanceof RouteLostError)) throw error;
            if (route === 'direct') directFailures++;
            source!.cancel();
            dropProbe();
            source = await resume(error);
            if (over) { source.cancel(); return; }
            continue;
          }
          if (over) return;
          if (chunk === null) { over = true; finish(); controller.close(); return; }
          if (chunk.byteLength === 0) continue;
          if (route === 'relay') {
            chunk = await handOver(chunk);
            if (over) return;
            if (route === 'relay') bytes.relay += chunk.byteLength; // Otherwise counted at the handover.
          } else {
            bytes.direct += chunk.byteLength;
            if ((directRun += chunk.byteLength) >= DIRECT_PROVEN_BYTES) { directFailures = 0; probes = 0; }
          }
          delivered += chunk.byteLength;
          controller.enqueue(chunk);
          return;
        }
      } catch (error) { source?.cancel(); fail(error); }
    },
    cancel() { over = true; finish(); source?.cancel(); },
  });
  // A status that may not have a body (204, 304) is never given for a file.
  return new Response(body, answer);
}

async function sourceErrorCode(source: ByteSource): Promise<string | null> {
  const chunk = await source.read().catch(() => null);
  return chunk ? await readUploadErrorCode(new Response(chunk as Uint8Array<ArrayBuffer>, { status: source.status, headers: { 'Content-Type': 'application/json' } })) ?? null : null;
}
