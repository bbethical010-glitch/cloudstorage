import React, { useState } from 'react';
import { FileTile } from '../../components/ui/FileTile';
import { Button } from '../ui';
import { ConfirmDialog } from '../ui/overlays';
import { EmptyStateV2 } from '../states/EmptyStateV2';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import { LoadingSkeletonV2 } from '../states/LoadingSkeletonV2';
import { formatSize } from '../../lib/formatSize';
import type { BinItem } from '../../lib/binApi';

export type BinState =
  | { status: 'loading' }
  | { status: 'error'; message: string; kind: 'unsupported' | 'not-allowed' | 'gone' | 'failed' }
  | { status: 'ready'; items: BinItem[]; retentionDays: number };

interface BinViewV2Props {
  state: BinState;
  /** Ids being restored or erased right now. */
  busyIds: ReadonlySet<string>;
  emptying: boolean;
  /** A plain result line after an action ("Put back in Photos."). */
  notice: string | null;
  onRefresh: () => void;
  onRestore: (item: BinItem) => void;
  onErase: (item: BinItem) => Promise<void>;
  onEmpty: () => Promise<void>;
}

const DAY = 86_400_000;

function daysLeft(expiresAt: number, now = Date.now()): string {
  const days = Math.ceil((expiresAt - now) / DAY);
  if (days <= 0) return 'Erased soon';
  return days === 1 ? '1 day left' : `${days} days left`;
}

function whereLabel(path: string): string {
  const parent = path.includes('/') ? path.slice(0, path.lastIndexOf('/')) : '';
  return parent ? `From ${parent}` : 'From your main folder';
}

/** A dialog waits this long for the phone, then closes: a large folder can take a minute, and the list shows the rest. */
const DIALOG_MS = 1_500;
const orSoon = (work: Promise<unknown>) => Promise.race([work, new Promise(resolve => setTimeout(resolve, DIALOG_MS))]);

/** The Bin: what was deleted, from where, how long it stays, with Put back and Erase. */
export const BinViewV2: React.FC<BinViewV2Props> = ({ state, busyIds, emptying, notice, onRefresh, onRestore, onErase, onEmpty }) => {
  const [eraseTarget, setEraseTarget] = useState<BinItem | null>(null);
  const [confirmEmpty, setConfirmEmpty] = useState(false);
  const ready = state.status === 'ready';
  const totalBytes = ready ? state.items.reduce((sum, item) => sum + item.size, 0) : 0;

  return (
    <section className="flex w-full flex-col gap-6 p-7" aria-labelledby="bin-title">
      <header className="flex flex-col gap-3 md:flex-row md:items-start md:justify-between">
        <div className="max-w-2xl">
          <h1 id="bin-title" className="text-[40px] leading-[44px] font-bold text-gs-text">Bin</h1>
          <p className="mt-1.5 text-[15px] leading-[22px] text-gs-text-2">
            Deleted files and folders wait here for {ready ? state.retentionDays : 30} days, then your phone erases them.
            They still use space on your phone until then.
          </p>
        </div>
        <div className="flex shrink-0 gap-2">
          <Button size="sm" variant="secondary" icon="refresh-cw" onClick={onRefresh}>Refresh</Button>
          {ready && state.items.length > 0 && (
            <Button size="sm" variant="quiet-destructive" icon="trash-2" loading={emptying} onClick={() => setConfirmEmpty(true)}>Empty Bin</Button>
          )}
        </div>
      </header>

      {notice && <div role="status" className="rounded-gs-input border-2 border-gs-outline bg-gs-tint-blue p-3 text-sm text-gs-text">{notice}</div>}

      {state.status === 'loading' && <div role="status" aria-label="Loading the Bin"><LoadingSkeletonV2 /></div>}
      {state.status === 'error' && state.kind === 'not-allowed' && (
        <EmptyStateV2 icon="trash-2" title="No Bin for you" description="Only people who can delete files have a Bin. Ask the owner if something you need was deleted." showActions={false} />
      )}
      {state.status === 'error' && state.kind !== 'not-allowed' && <ErrorStateV2 message={state.message} onRetry={onRefresh} />}
      {ready && state.items.length === 0 && (
        <EmptyStateV2 icon="trash-2" title="The Bin is empty" description="When you delete something, it waits here for 30 days so you can put it back." showActions={false} />
      )}
      {ready && state.items.length > 0 && (
        <>
          <p className="text-xs text-gs-text-2">{state.items.length} {state.items.length === 1 ? 'item' : 'items'} · {formatSize(totalBytes)} of files</p>
          <ul className="flex flex-col divide-y divide-gs-border overflow-hidden rounded-gs-card border-2 border-gs-outline bg-gs-surface" aria-label="Bin">
            {state.items.map(item => {
              const busy = busyIds.has(item.id) || emptying;
              return (
                <li key={item.id} className="flex flex-col gap-3 px-4 py-3 md:flex-row md:items-center">
                  <div className="flex min-w-0 flex-1 items-center gap-3">
                    <FileTile name={item.name} isDirectory={item.isDirectory} />
                    <span className="min-w-0">
                      <span className="block truncate font-headline text-base font-semibold text-gs-text">{item.name}</span>
                      <span className="block truncate font-body text-[13px] tabular-nums text-gs-text-2">
                        {[whereLabel(item.originalPath), item.isDirectory ? 'Folder' : formatSize(item.size),
                          `Deleted ${new Date(item.deletedAt).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}${item.deletedBy ? ` by ${item.deletedBy}` : ''}`,
                          daysLeft(item.expiresAt)].join(' · ')}
                      </span>
                      {busy && <span role="status" className="block font-body text-[13px] text-gs-text">Your phone is working on this…</span>}
                    </span>
                  </div>
                  <div className="flex shrink-0 gap-2">
                    <Button size="sm" variant="secondary" icon="rotate-ccw" disabled={busy} onClick={() => onRestore(item)} aria-label={`Put back ${item.name}`}>Put back</Button>
                    <Button size="sm" variant="quiet-destructive" disabled={busy} onClick={() => setEraseTarget(item)} aria-label={`Erase ${item.name}`}>Erase</Button>
                  </div>
                </li>
              );
            })}
          </ul>
        </>
      )}

      <ConfirmDialog
        open={eraseTarget !== null}
        title="Erase for good?"
        description={eraseTarget ? `${eraseTarget.name} will be erased from your drive. This can’t be undone.` : ''}
        confirmLabel="Erase"
        destructive
        busy={eraseTarget !== null && busyIds.has(eraseTarget.id)}
        onCancel={() => setEraseTarget(null)}
        onConfirm={() => { if (eraseTarget) void orSoon(onErase(eraseTarget)).finally(() => setEraseTarget(null)); }}
      />
      <ConfirmDialog
        open={confirmEmpty}
        title="Empty the Bin?"
        description={ready ? `${state.items.length} ${state.items.length === 1 ? 'item' : 'items'} will be erased from your drive. This can’t be undone.` : ''}
        confirmLabel="Empty Bin"
        destructive
        busy={emptying}
        onCancel={() => setConfirmEmpty(false)}
        onConfirm={() => { void orSoon(onEmpty()).finally(() => setConfirmEmpty(false)); }}
      />
    </section>
  );
};
