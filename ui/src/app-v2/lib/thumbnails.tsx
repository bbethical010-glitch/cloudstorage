import React, { createContext, useContext, useEffect, useRef, useState } from 'react';
import type { FileNode } from '../../app/components/web/console/types';
import { canonicalPath } from '../../app/lib/offline/OfflineContext';
import { fileKind } from './fileType';

type ConsoleRequest = (path: string, init?: RequestInit) => Promise<Response>;

/** Longest side asked for: sharp on a card, about 20 KB each. */
const PIXELS = 320;
const MAX_BYTES = 1024 * 1024;
const KEPT = 600;
/** The relay carries four requests to a phone at a time, so pictures take two, and one while files are moving. */
const AT_ONCE = 2;
const PICTURED = new Set(['image', 'video', 'pdf', 'audio']);

/** [done] hears the picture, or null for a file that has none. After a failure it hears nothing, so the file may be asked for again. */
interface Waiting { key: string; path: string; done: (url: string | null) => void }

/**
 * Small pictures of files for the cards and rows, made by the phone. Asked for only when a card is on screen, a couple
 * at a time, and kept until the person signs out. Never for SecureVault, whose files the phone cannot read.
 */
export class ThumbnailLoader {
  private kept = new Map<string, string | null>();
  private queue: Waiting[] = [];
  /** Being fetched now, with everyone waiting: a file can be on screen twice (Recent files and its folder). */
  private inFlight = new Map<string, Waiting[]>();
  private closed = false;
  busy = false;

  constructor(private readonly request: ConsoleRequest) {}

  static key(file: FileNode): string { return `${file.path}|${file.lastModified}|${file.size}`; }

  static canShow(file: FileNode): boolean {
    if (file.isDirectory || !PICTURED.has(fileKind(file.name)) || /\.svg$/i.test(file.name)) return false;
    try { return !canonicalPath(file.path).split('/').includes('SecureVault'); } catch { return false; }
  }

  /** The picture if it is already here; null when the file has none; undefined when nobody has asked yet. */
  peek(file: FileNode): string | null | undefined { return this.kept.get(ThumbnailLoader.key(file)); }

  /** Asks for the picture. The returned function forgets the wish, if the phone wasn't asked yet. */
  load(file: FileNode, done: (url: string | null) => void): () => void {
    const wish: Waiting = { key: ThumbnailLoader.key(file), path: file.path, done };
    const already = this.inFlight.get(wish.key);
    if (already) already.push(wish); else this.queue.push(wish);
    this.next();
    return () => { this.queue = this.queue.filter(item => item !== wish); };
  }

  close(): void {
    this.closed = true;
    this.queue = [];
    for (const url of this.kept.values()) if (url) URL.revokeObjectURL(url);
    this.kept.clear();
  }

  private next(): void {
    while (!this.closed && this.inFlight.size < (this.busy ? 1 : AT_ONCE) && this.queue.length > 0) {
      const { key, path } = this.queue[0];
      const wishes = this.queue.filter(item => item.key === key);
      this.queue = this.queue.filter(item => item.key !== key);
      this.inFlight.set(key, wishes);
      void this.fetch(key, path).then(url => { if (!this.closed && url !== undefined) wishes.forEach(wish => wish.done(url)); })
        .finally(() => { this.inFlight.delete(key); this.next(); });
    }
  }

  /** The picture, null when the file has none, undefined when the phone couldn't be asked. */
  private async fetch(key: string, path: string): Promise<string | null | undefined> {
    const known = this.kept.get(key);
    if (known !== undefined) return known;
    for (let attempt = 0; attempt < 3 && !this.closed; attempt++) {
      try {
        const response = await this.request(`/api/file-content?path=${encodeURIComponent(path)}&thumb=${PIXELS}`);
        if (response.ok && response.headers.get('Content-Type')?.split(';')[0] === 'image/jpeg') {
          const bytes = await response.arrayBuffer();
          if (this.closed) return undefined;
          if (bytes.byteLength === 0 || bytes.byteLength > MAX_BYTES) return null;
          return this.keep(key, URL.createObjectURL(new Blob([bytes], { type: 'image/jpeg' })));
        }
        await response.body?.cancel();
        // 404: this file has no picture. Remembered, so it isn't asked again on every look.
        if (response.status === 404) return this.keep(key, null);
        if (response.status < 500 && response.status !== 429) return undefined;
      } catch { /* The connection dropped: worth another try. */ }
      await new Promise(resolve => setTimeout(resolve, 1_500 * (attempt + 1)));
    }
    return undefined;
  }

  private keep(key: string, url: string | null): string | null {
    this.kept.set(key, url);
    // ponytail: the oldest go first even if on screen; 600 is six full pages, so it takes a page nobody can have open.
    while (this.kept.size > KEPT) {
      const [oldest, old] = this.kept.entries().next().value as [string, string | null];
      this.kept.delete(oldest);
      if (old) URL.revokeObjectURL(old);
    }
    return url;
  }
}

/** Null where the phone can't make pictures (an older app): cards show the file's icon, as before. */
export const ThumbnailContext = createContext<ThumbnailLoader | null>(null);

/** The file's picture once the element in [ref] has been on screen, else null. */
export function useThumbnail<T extends Element>(file: FileNode): { ref: React.RefObject<T | null>; url: string | null; onError: () => void } {
  const loader = useContext(ThumbnailContext);
  const ref = useRef<T>(null);
  const key = ThumbnailLoader.key(file);
  const usable = loader && ThumbnailLoader.canShow(file) ? loader : null;
  const [loaded, setLoaded] = useState<{ key: string; url: string | null } | null>(null);
  const known = loaded?.key === key ? loaded.url : usable?.peek(file);
  useEffect(() => {
    const element = ref.current;
    if (!usable || !element || known !== undefined) return undefined;
    let forget: (() => void) | undefined;
    const observer = new IntersectionObserver(([entry]) => {
      if (entry.isIntersecting && !forget) forget = usable.load(file, url => setLoaded({ key, url }));
      else if (!entry.isIntersecting) { forget?.(); forget = undefined; }
    }, { rootMargin: '150px' });
    observer.observe(element);
    return () => { observer.disconnect(); forget?.(); };
    // `file` is new on every refresh of the folder; its key says whether it is a different picture.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [usable, key, known]);
  return { ref, url: known ?? null, onError: () => setLoaded({ key, url: null }) };
}
