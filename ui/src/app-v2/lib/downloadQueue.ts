import { driveProblemOf } from '../../app/lib/driveProblems';
import { readUploadErrorCode } from '../../app/lib/upload/uploadErrors';

/**
 * Many files downloaded at once take turns. The service in between lets 32 downloads through per cloud, for everybody
 * who uses that cloud and with the pictures on the cards, and refuses the rest: 61 files asked for together lost 29 of
 * them (owner's log, 2026-12-25). More at once wouldn't be faster either: they share one connection.
 */
export const DOWNLOADS_AT_ONCE = 3;

/** How long a download waits for a cloud that can't answer. A new relay needs up to 90 s to know a cloud again. */
export const DOWNLOAD_PATIENCE_MS = 120_000;

export class Turns {
  private taken = 0;
  private readonly waiting: (() => void)[] = [];

  constructor(private readonly places: number) {}

  /** Resolves when it is this one's turn, first come first served. The answer gives the place back. */
  async take(signal: AbortSignal): Promise<() => void> {
    signal.throwIfAborted();
    if (this.taken >= this.places) {
      await new Promise<void>((resolve, reject) => {
        const go = () => { signal.removeEventListener('abort', leave); resolve(); };
        const leave = () => { this.waiting.splice(this.waiting.indexOf(go), 1); reject(signal.reason); };
        this.waiting.push(go);
        signal.addEventListener('abort', leave, { once: true });
      });
    } else this.taken++;
    let given = false;
    return () => {
      if (given) return;
      given = true;
      const next = this.waiting.shift();
      if (next) next(); else this.taken--; // The place goes straight to the next one.
    };
  }
}

/** Refusals that say nothing about the file: no place free, or the cloud can't be reached right now. */
const PASSING = new Set(['RELAY_CAPACITY', 'LOCAL_NODE_BUSY', 'NODE_NOT_FOUND', 'NODE_UNREACHABLE', 'NODE_DISCONNECTED', 'node_disconnected', 'STREAM_REGISTRATION_LOST']);

/** Why a download didn't start, in plain words, and whether asking again later can help. */
export async function downloadRefusal(response: Response): Promise<{ message: string; passing: boolean }> {
  const drive = await driveProblemOf(response);
  if (drive) return { message: drive.message, passing: false };
  const code = await readUploadErrorCode(response);
  const passing = code !== undefined && PASSING.has(code);
  if (passing && response.status === 429) return { passing, message: `Too many files are on their way at once. No file was saved. Try again in a moment. (HTTP 429 · ${code})` };
  if (passing) return { passing, message: `Your cloud went offline before the download began. No file was saved. Try again. (HTTP ${response.status} · ${code})` };
  return { passing, message: `Download failed (HTTP ${response.status}). No file was saved.` };
}

export const pause = (ms: number, signal: AbortSignal) => new Promise<void>((resolve, reject) => {
  if (signal.aborted) { reject(signal.reason); return; }
  const stop = () => { clearTimeout(timer); reject(signal.reason); };
  const timer = setTimeout(() => { signal.removeEventListener('abort', stop); resolve(); }, ms);
  signal.addEventListener('abort', stop, { once: true });
});

/**
 * Chrome drops files that a page hands over faster than about ten a second, without a word to the page or the person:
 * of 61 at once it saved 10, with 50 ms between them 32, with 100 ms or more all (measured 2026-12-25).
 */
export const BETWEEN_SAVES_MS = 150;
let lastSave: Promise<void> = Promise.resolve();

/** Gives a finished file to the browser, which puts it in Downloads. */
export function saveToDevice(blob: Blob, name: string, signal: AbortSignal): Promise<void> {
  const turn = lastSave.then(() => {
    signal.throwIfAborted();
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = name;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 30_000);
  });
  lastSave = turn.then(() => new Promise<void>(resolve => { setTimeout(resolve, BETWEEN_SAVES_MS); }), () => {});
  return turn;
}
