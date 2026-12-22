import type { FileNode } from '../../app/components/web/console/types';

/** How many folders and files one page shows. The whole list is still loaded; only one page of it is drawn. */
export const ITEMS_PER_PAGE = 100;

export interface FilePage {
  /** The page shown: the one asked for, or the last one when the list became shorter. */
  page: number;
  pages: number;
  folders: FileNode[];
  files: FileNode[];
  /** 1-based positions of the first and last item, for "101–200 of 3,000". */
  from: number;
  to: number;
  total: number;
  /** The list hasn't reached this page yet: the phone is still sending it. */
  waiting: boolean;
}

/** Cuts one page out of folders-then-files. [total] is the full count, which the phone tells before the whole list arrives. */
export function cutPage(folders: readonly FileNode[], files: readonly FileNode[], total: number, wanted: number, size = ITEMS_PER_PAGE): FilePage {
  const count = Math.max(total, folders.length + files.length);
  const pages = Math.max(1, Math.ceil(count / size));
  const page = Math.min(Math.max(1, wanted), pages);
  const start = (page - 1) * size, end = Math.min(start + size, count);
  return {
    page, pages, total: count, from: count === 0 ? 0 : start + 1, to: end,
    folders: folders.slice(start, end),
    files: files.slice(Math.max(0, start - folders.length), Math.max(0, end - folders.length)),
    waiting: folders.length + files.length < end,
  };
}

/** The page numbers to offer: the first, the last and those around the current one; null is a gap. */
export function pageNumbers(page: number, pages: number): (number | null)[] {
  const shown = [...new Set([1, page - 1, page, page + 1, pages])].filter(n => n >= 1 && n <= pages).sort((a, b) => a - b);
  return shown.flatMap((n, i) => {
    const gap = i === 0 ? 1 : n - shown[i - 1];
    return gap === 1 ? [n] : gap === 2 ? [n - 1, n] : [null, n];
  });
}
