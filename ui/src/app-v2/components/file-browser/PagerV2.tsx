import React from 'react';
import { Button, IconButton } from '../../components/ui/controls';
import { pageNumbers, type FilePage } from '../../lib/filePages';

type PagerProps = { shown: FilePage; onPage: (page: number) => void };

/** "1–100 of 3,000" with arrows, next to the folder's tools. */
export const PagerSummaryV2: React.FC<PagerProps> = ({ shown, onPage }) => (
  <nav aria-label="Pages" className="flex items-center gap-1">
    <span aria-live="polite" className="px-1 text-[15px] tabular-nums text-gs-text">
      {shown.from.toLocaleString()}–{shown.to.toLocaleString()} of {shown.total.toLocaleString()}
    </span>
    <IconButton icon="chevron-left" label="Previous page" disabled={shown.page === 1} onClick={() => onPage(shown.page - 1)} />
    <IconButton icon="chevron-right" label="Next page" disabled={shown.page === shown.pages} onClick={() => onPage(shown.page + 1)} />
  </nav>
);

/** The page numbers under the files. */
export const PagerV2: React.FC<PagerProps> = ({ shown, onPage }) => (
  <nav aria-label="Pages, below the files" className="flex flex-wrap items-center justify-center gap-2">
    <Button size="sm" icon="chevron-left" disabled={shown.page === 1} onClick={() => onPage(shown.page - 1)}>Previous</Button>
    {pageNumbers(shown.page, shown.pages).map((n, i) => n === null
      ? <span key={`gap-${i}`} aria-hidden="true" className="px-1 text-gs-text-2">…</span>
      : (
        <Button key={n} size="sm" variant={n === shown.page ? 'signal' : 'secondary'} aria-label={`Page ${n}`} aria-current={n === shown.page ? 'page' : undefined}
          className="min-w-9 tabular-nums" onClick={() => onPage(n)}>{n.toLocaleString()}</Button>
      ))}
    <Button size="sm" disabled={shown.page === shown.pages} onClick={() => onPage(shown.page + 1)}>Next</Button>
  </nav>
);
