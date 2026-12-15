import React from 'react';
import { AppIcon, Button, IconButton } from '../ui';
import { EmptyStateV2 } from '../states/EmptyStateV2';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import { LoadingSkeletonV2 } from '../states/LoadingSkeletonV2';
import type { LibraryItem } from '../../lib/libraryApi';

export type LibraryState =
  | { status: 'loading' }
  | { status: 'error'; message: string }
  | { status: 'ready'; items: LibraryItem[] };

interface LibraryViewV2Props {
  kind: 'recent' | 'favorites';
  state: LibraryState;
  /** Paths currently starred, to draw each row's star. */
  favoritePaths: ReadonlySet<string>;
  /** Paths whose star is being changed right now. */
  pendingPaths: ReadonlySet<string>;
  onRefresh: () => void;
  onOpen: (item: LibraryItem) => void;
  onToggleFavorite: (item: LibraryItem) => void;
}

const COPY = {
  recent: {
    title: 'Recent',
    description: 'The newest files on your phone, wherever they are. Your phone checks for new files every few seconds when you open this page.',
    emptyTitle: 'No files yet',
    emptyText: 'Files you send to your phone, or add on the phone, show up here newest first.',
    emptyIcon: 'clock' as const,
  },
  favorites: {
    title: 'Favorites',
    description: 'Files and folders you starred. They follow you to any browser where you sign in.',
    emptyTitle: 'Nothing starred yet',
    emptyText: 'Open a file or folder’s details and choose “Add to favorites” to keep it here.',
    emptyIcon: 'star' as const,
  },
};

function folderLabel(path: string): string {
  const parent = path.includes('/') ? path.slice(0, path.lastIndexOf('/')) : '';
  return parent ? `In ${parent}` : 'In your main folder';
}

function sizeLabel(bytes: number): string {
  if (bytes >= 1e9) return `${(bytes / 1e9).toFixed(1)} GB`;
  if (bytes >= 1e6) return `${(bytes / 1e6).toFixed(1)} MB`;
  if (bytes >= 1e3) return `${(bytes / 1e3).toFixed(1)} KB`;
  return `${bytes} bytes`;
}

function whenLabel(ms: number): string {
  if (!ms) return '';
  const date = new Date(ms);
  const sameDay = date.toDateString() === new Date().toDateString();
  return sameDay
    ? `Today, ${date.toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })}`
    : date.toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: date.getFullYear() === new Date().getFullYear() ? undefined : 'numeric' });
}

/** Recent and Favorites: one list of items that open where they live, each with a star. */
export const LibraryViewV2: React.FC<LibraryViewV2Props> = ({ kind, state, favoritePaths, pendingPaths, onRefresh, onOpen, onToggleFavorite }) => {
  const copy = COPY[kind];
  return (
    <section className="flex w-full flex-col gap-6 px-8 py-8" aria-labelledby={`${kind}-title`}>
      <header className="flex flex-col gap-3 md:flex-row md:items-start md:justify-between">
        <div className="max-w-2xl">
          <h1 id={`${kind}-title`} className="text-2xl font-bold text-gs-text">{copy.title}</h1>
          <p className="mt-1 text-sm text-gs-text-2">{copy.description}</p>
        </div>
        <Button size="sm" variant="secondary" icon="refresh-cw" onClick={onRefresh}>Refresh</Button>
      </header>

      {state.status === 'loading' && <div role="status" aria-label={`Loading ${copy.title.toLowerCase()}`}><LoadingSkeletonV2 /></div>}
      {state.status === 'error' && <ErrorStateV2 message={state.message} onRetry={onRefresh} />}
      {state.status === 'ready' && state.items.length === 0 && (
        <EmptyStateV2 title={copy.emptyTitle} description={copy.emptyText} icon={copy.emptyIcon} showActions={false} />
      )}
      {state.status === 'ready' && state.items.length > 0 && (
        <ul className="flex flex-col divide-y divide-gs-divider overflow-hidden rounded-gs-card border border-gs-border bg-gs-surface" aria-label={copy.title}>
          {state.items.map(item => {
            const starred = favoritePaths.has(item.path);
            const missing = item.exists === false;
            return (
              <li key={item.path} className="flex items-center gap-3 px-4 py-3">
                <button
                  type="button"
                  onClick={() => onOpen(item)}
                  disabled={missing}
                  className="flex min-w-0 flex-1 items-center gap-3 rounded-gs-button text-left focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus disabled:cursor-not-allowed"
                  aria-label={missing ? `${item.name} (not on your phone any more)` : `Open ${item.name}`}
                >
                  <span className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-gs-card border border-gs-border ${item.isDirectory ? 'bg-gs-warning-bg text-gs-warning' : 'bg-gs-surface-2 text-gs-text-2'}`}>
                    <AppIcon name={item.isDirectory ? 'folder' : 'file-text'} size={20} />
                  </span>
                  <span className="min-w-0">
                    <span className={`block truncate text-sm font-medium ${missing ? 'text-gs-text-2 line-through' : 'text-gs-text'}`}>{item.name}</span>
                    <span className="block truncate text-xs text-gs-text-2">
                      {missing ? 'Not on your phone any more' : [folderLabel(item.path), item.isDirectory ? 'Folder' : sizeLabel(item.size), whenLabel(item.modifiedAt)].filter(Boolean).join(' · ')}
                    </span>
                  </span>
                </button>
                <IconButton
                  icon="star"
                  label={starred ? `Remove ${item.name} from favorites` : `Add ${item.name} to favorites`}
                  aria-pressed={starred}
                  disabled={pendingPaths.has(item.path)}
                  onClick={() => onToggleFavorite(item)}
                  className={starred ? 'text-gs-warning [&_svg]:fill-gs-secondary' : undefined}
                />
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
};
