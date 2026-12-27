import React, { useRef } from 'react';
import { filesFromDrop } from '../../lib/folderUpload';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { ProgressBar, StatusBadge } from '../../components/ui/feedback';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { formatSize } from '../../lib/formatSize';
import { isTransferInFlight, type TransferRecord, transferStatusLabel } from '../../lib/transferStore';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import type { RequestState } from '../../lib/requestState';

interface TransfersActivityPageV2Props {
  transfers: readonly TransferRecord[];
  onUploadFiles?: (files: FileList | File[]) => void;
  onCancelTransfer?: (id: string) => void;
  /** Stops every download that is moving or waiting. */
  onCancelDownloads?: () => void;
  /** Given when downloads that didn't finish can be tried again. */
  onRetryDownloads?: () => void;
  onClearHistory?: () => void;
  driveName?: string;
  deviceName?: string;
  activeSpeed?: string;
  /** How long everything under way still takes, and each file by the id of its transfer. */
  timeLeft?: string;
  timeLeftOf?: Readonly<Record<string, string>>;
  /** Files were picked or dropped and more of them are still to start. */
  hasOpenBatch?: boolean;
  freeSpace?: string;
  canUpload?: boolean;
  requestState?: RequestState<readonly TransferRecord[]>;
  onRetry?: () => void;
}

const WAITING_SHOWN = 5;

export const TransfersActivityPageV2: React.FC<TransfersActivityPageV2Props> = ({
  transfers,
  onUploadFiles,
  onCancelTransfer,
  onCancelDownloads,
  onRetryDownloads,
  onClearHistory,
  driveName,
  deviceName,
  activeSpeed,
  timeLeft,
  timeLeftOf = {},
  hasOpenBatch = false,
  freeSpace,
  canUpload: canUploadProp,
  requestState,
  onRetry,
}) => {
  const { canUpload: localCanUpload } = usePermissions();
  const canUpload = canUploadProp ?? localCanUpload;
  const fileInputRef = useRef<HTMLInputElement>(null);

  const waiting = transfers.filter((t) => t.status === 'waiting');
  const activeTransfers = transfers.filter((t) => isTransferInFlight(t.status) && t.status !== 'waiting');
  // The moving ones first, then the next few whose turn is coming: hundreds of rows would tell nobody more.
  const shownTransfers = [...activeTransfers, ...waiting.slice(0, WAITING_SHOWN)];
  const downloadsGoing = transfers.filter((t) => t.direction === 'download' && isTransferInFlight(t.status)).length;
  const completedTransfers = transfers.filter((t) => t.status === 'completed');
  const transferUnavailable = Boolean(requestState && ['error', 'offline', 'expired', 'disconnected'].includes(requestState.status));
  const transferLoading = requestState?.status === 'loading';
  const transferSnapshotReady = !transferLoading && !transferUnavailable;

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files.length > 0 && onUploadFiles) {
      onUploadFiles(e.target.files);
    }
  };

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    if (!canUpload || !onUploadFiles) return;
    // Folders are walked to every file inside them (read now: the drop's data is gone once this handler returns).
    void filesFromDrop(e.dataTransfer).then(files => { if (files.length > 0) onUploadFiles(files); }).catch(() => undefined);
  };

  const finished = transfers.filter((item) => !isTransferInFlight(item.status));

  return (
    <div className="flex w-full flex-col gap-7 p-7 pb-40">
      {canUpload && (
        <input ref={fileInputRef} type="file" multiple className="hidden" onChange={handleFileChange} />
      )}

      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div className="flex flex-col gap-1">
          <h1 className="text-[40px] leading-[44px] font-bold text-gs-text">Transfers</h1>
          <p className="text-[15px] leading-[22px] text-gs-text-2 max-w-xl">
            Files moving between this computer and your drive. A file only counts as sent once it’s safely saved there.
          </p>
        </div>
        {/* Absent for viewers. */}
        {canUpload && (
          <Button variant="primary" icon="upload" onClick={() => fileInputRef.current?.click()}>Send files</Button>
        )}
      </div>

      {transferLoading && (
        <div role="status" aria-live="polite" className="rounded-gs-input bg-gs-surface-2 p-4 text-sm text-gs-text-2">
          Loading transfers…
        </div>
      )}
      {transferUnavailable && (
        <ErrorStateV2
          compact
          kind={requestState?.errorKind}
          message={requestState?.message || 'Couldn’t load your transfers. Nothing was marked as sent.'}
          onRetry={onRetry}
        />
      )}

      <dl className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="rounded-gs-card border-2 border-gs-outline bg-gs-tint-blue px-[18px] py-4 text-gs-text">
          <dt className="font-headline text-[15px] font-medium">Speed</dt>
          <dd className="font-headline text-[34px] leading-[42px] font-bold tracking-[-0.02em] tabular-nums">{activeSpeed || '—'}</dd>
          {activeSpeed && timeLeft && <dd className="text-sm tabular-nums">{timeLeft}</dd>}
          {!activeSpeed && <dd className="text-sm">{hasOpenBatch || activeTransfers.length > 0 ? 'Measuring…' : 'Not measured yet'}</dd>}
        </div>
        <div className="rounded-gs-card border-2 border-gs-outline bg-gs-tint-mustard px-[18px] py-4 text-gs-text">
          <dt className="font-headline text-[15px] font-medium">Sent this visit</dt>
          <dd className="font-headline text-[34px] leading-[42px] font-bold tracking-[-0.02em] tabular-nums">{transferSnapshotReady ? completedTransfers.length : '—'}</dd>
          <dd className="text-sm">{transferSnapshotReady ? `${activeTransfers.length} moving now` : 'Not known yet'}</dd>
        </div>
        <div className="rounded-gs-card border-2 border-gs-outline bg-gs-surface px-[18px] py-4 text-gs-text">
          <dt className="font-headline text-[15px] font-medium">Your drive</dt>
          {/* A name, not a number: smaller, and on two lines when it needs them. */}
          <dd title={driveName} className="line-clamp-2 break-words font-headline text-[22px] leading-[28px] font-bold tracking-[-0.01em] sm:min-h-[42px] sm:pt-1.5">{driveName || '—'}</dd>
          <dd className="break-words text-sm">{freeSpace || 'Free space not measured yet'}{deviceName ? ` · ${deviceName}` : ''}</dd>
        </div>
      </dl>

      {/* Drop zone, only for people allowed to upload. */}
      {canUpload && (
        <div
          role="button"
          tabIndex={0}
          aria-label="Choose files to send to your drive"
          onDragOver={(e) => e.preventDefault()}
          onDrop={handleDrop}
          onClick={() => fileInputRef.current?.click()}
          onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); fileInputRef.current?.click(); } }}
          className="flex cursor-pointer flex-col items-center gap-3 rounded-gs-card border-2 border-dashed border-gs-outline bg-gs-surface p-8 text-center transition-colors hover:bg-gs-tint-mustard focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus"
        >
          <span className="flex h-12 w-12 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-secondary text-gs-on-secondary">
            <AppIcon name="cloud-upload" size={24} />
          </span>
          <span className="text-[17px] font-semibold text-gs-text">Drop files or folders here</span>
          <span className="font-body text-sm text-gs-text">They go to your drive through your private link.</span>
        </div>
      )}

      <section className="flex flex-col gap-3" aria-labelledby="moving-now-title">
        <div className="flex items-center gap-2">
          <h2 id="moving-now-title" className="text-xl font-semibold text-gs-text">Moving now</h2>
          <span className="font-headline text-xl font-medium tabular-nums text-gs-text-2">{activeTransfers.length}</span>
          {onCancelDownloads && downloadsGoing > 1 && (
            <Button size="sm" variant="tertiary" className="ml-auto" onClick={onCancelDownloads}>Cancel all downloads</Button>
          )}
        </div>
        {transferLoading ? (
          <div role="status" className="rounded-gs-card border-2 border-gs-outline bg-gs-surface p-6 text-center text-sm text-gs-text-2">
            Waiting for the first update…
          </div>
        ) : transferUnavailable ? null : shownTransfers.length === 0 ? (
          <div className="rounded-gs-card border-2 border-gs-outline bg-gs-surface p-6 text-center text-sm text-gs-text-2">
            {hasOpenBatch ? 'Getting your files ready…' : 'Nothing moving right now.'}
          </div>
        ) : (
          <div className="flex flex-col gap-3">
            {shownTransfers.map((item) => (
              <div key={item.id} className="gs-lift mr-1 flex flex-col gap-3.5 rounded-gs-card border-2 border-gs-outline bg-gs-surface p-[18px]">
                <div className="flex flex-wrap items-center gap-x-3.5 gap-y-3">
                  <span aria-hidden="true" className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline ${item.direction === 'upload' ? 'bg-gs-primary text-gs-on-primary' : 'bg-gs-tint-blue text-gs-text'}`}>
                    <AppIcon name={item.direction === 'upload' ? 'arrow-up' : 'arrow-down'} size={22} strokeWidth={2.5} />
                  </span>
                  <div className="min-w-0 flex-[1_1_200px]">
                    <div title={item.name} className="truncate font-headline text-[19px] leading-6 font-semibold text-gs-text">{item.name}</div>
                    <div className="text-[15px] tabular-nums text-gs-text-2">
                      {formatSize(item.bytesTransferred)}{item.totalBytes === undefined ? '' : ` of ${formatSize(item.totalBytes)}`}{timeLeftOf[item.id] && <> · <span className="whitespace-nowrap">{timeLeftOf[item.id]}</span></>}
                    </div>
                  </div>
                  <StatusBadge kind={item.direction === 'upload' ? 'uploading' : 'downloading'} label={transferStatusLabel(item.status)} />
                  <span className="font-headline text-[30px] leading-9 font-bold tracking-[-0.02em] tabular-nums text-gs-text">{item.progress}%</span>
                  {onCancelTransfer && (
                    <Button variant="secondary" onClick={() => onCancelTransfer(item.id)}>Cancel</Button>
                  )}
                </div>
                <ProgressBar value={item.progress} tone={item.direction === 'upload' ? 'upload' : 'download'} label={`${item.name} progress`} size="lg" />
              </div>
            ))}
            {waiting.length > WAITING_SHOWN && (
              <p className="px-1 text-[15px] tabular-nums text-gs-text-2">{(waiting.length - WAITING_SHOWN).toLocaleString()} more waiting for their turn</p>
            )}
          </div>
        )}
      </section>

      {!transferLoading && !transferUnavailable && finished.length > 0 && (
        <section className="flex flex-col gap-3" aria-labelledby="finished-title">
          <div className="flex items-center justify-between">
            <h2 id="finished-title" className="text-xl font-semibold text-gs-text">Finished <span className="font-medium tabular-nums text-gs-text-2">({finished.length})</span></h2>
            <div className="flex items-center gap-2">
              {onRetryDownloads && <Button size="sm" onClick={onRetryDownloads}>Try the failed downloads again</Button>}
              {onClearHistory && <Button size="sm" variant="tertiary" onClick={onClearHistory}>Clear list</Button>}
            </div>
          </div>
          <ul className="divide-y divide-gs-border overflow-hidden rounded-gs-card border-2 border-gs-outline bg-gs-surface">
            {finished.map((item) => (
              <li key={item.id} className="flex items-center gap-3.5 px-4 py-3">
                <AppIcon name={item.direction === 'upload' ? 'arrow-up' : 'arrow-down'} size={20} className="shrink-0 text-gs-text" />
                <div className="min-w-0 flex-1">
                  <div title={item.name} className="truncate font-headline text-base font-semibold text-gs-text">{item.name}</div>
                  {item.totalBytes !== undefined && <div className="text-sm tabular-nums text-gs-text-2">{formatSize(item.totalBytes)}</div>}
                  {item.status === 'failed' && item.error && <div className="text-sm text-gs-error">{item.error}</div>}
                </div>
                <StatusBadge
                  kind={item.status === 'completed' ? 'completed' : item.status === 'cancelled' ? 'neutral' : item.status === 'ambiguous' ? 'warning' : 'failed'}
                  label={transferStatusLabel(item.status)}
                />
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
};
