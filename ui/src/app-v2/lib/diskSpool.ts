/**
 * Room on the disk for a download that is too large for memory: a file in the browser's own private storage for this
 * site. When it is whole and checked, the browser saves it to Downloads like any other. Nothing is asked of the person,
 * and it works in every current browser, on a secure page (https).
 */
const PREFIX = 'enablit-download-';
/** The browser needs the file until it has copied it to Downloads. That can't be seen from here, so it is given time. */
const KEEP_MS = 10 * 60_000;
const COPY_BYTES_PER_MS = 20_000; // 20 MB/s, a slow external disk
/** Left over for everything else. */
const SPARE_BYTES = 64 * 1024 * 1024;
/** Written at once. Each write costs time, however small. */
const BLOCK_BYTES = 1024 * 1024;

export interface DiskSpool {
  write(bytes: Uint8Array): Promise<void>;
  /** The whole file, readable until some time after it was saved. */
  finish(): Promise<File>;
  discard(): Promise<void>;
}

export const canSpool = () => typeof navigator !== 'undefined' && typeof navigator.storage?.getDirectory === 'function'
  && typeof FileSystemFileHandle !== 'undefined' && 'createWritable' in FileSystemFileHandle.prototype;

/** False only when the browser says that [bytes] don't fit. */
export async function hasRoomFor(bytes: number): Promise<boolean> {
  const { quota, usage } = await navigator.storage.estimate().catch(() => ({ quota: undefined, usage: undefined }));
  return quota === undefined || quota - (usage ?? 0) >= bytes + SPARE_BYTES;
}

export async function openDiskSpool(): Promise<DiskSpool> {
  const folder = await navigator.storage.getDirectory();
  await removeLeftovers(folder);
  const name = `${PREFIX}${crypto.randomUUID()}`;
  // Held as long as this page needs the file. Without it, another tab could take the file for a leftover.
  let release = () => {};
  await new Promise<void>(held => {
    void navigator.locks.request(name, () => { held(); return new Promise<void>(resolve => { release = resolve; }); });
  });
  const remove = async () => { await folder.removeEntry(name).catch(() => {}); release(); };
  try {
    const handle = await folder.getFileHandle(name, { create: true });
    const writer = await handle.createWritable();
    const block = new Uint8Array(BLOCK_BYTES);
    let filled = 0;
    const flush = async () => { if (filled) await writer.write(block.slice(0, filled)); filled = 0; };
    return {
      async write(bytes) {
        for (let at = 0; at < bytes.byteLength;) {
          const part = bytes.subarray(at, at + BLOCK_BYTES - filled);
          block.set(part, filled);
          filled += part.byteLength;
          at += part.byteLength;
          if (filled === BLOCK_BYTES) await flush();
        }
      },
      async finish() {
        await flush();
        await writer.close();
        const file = await handle.getFile();
        setTimeout(() => void remove(), KEEP_MS + file.size / COPY_BYTES_PER_MS);
        return file;
      },
      async discard() { await writer.abort().catch(() => {}); await remove(); },
    };
  } catch (error) { await remove(); throw error; }
}

/** Files of pages that were closed or crashed before they could clean up. */
export async function removeLeftovers(folder?: FileSystemDirectoryHandle): Promise<void> {
  try {
    folder ??= await navigator.storage.getDirectory();
    const inUse = new Set((await navigator.locks.query()).held?.map(lock => lock.name));
    for await (const name of (folder as unknown as { keys(): AsyncIterable<string> }).keys()) {
      if (name.startsWith(PREFIX) && !inUse.has(name)) await folder.removeEntry(name).catch(() => {});
    }
  } catch { /* No private storage here, so nothing was left in it. */ }
}
