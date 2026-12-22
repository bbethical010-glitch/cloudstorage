import React, { useRef } from 'react';
import { filesFromDrop } from '../../lib/folderUpload';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { ProgressBar, StatusBadge } from '../../components/ui/feedback';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { isTransferInFlight, type TransferRecord, transferStatusLabel } from '../../lib/transferStore';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import type { RequestState } from '../../lib/requestState';

interface TransfersActivityPageV2Props {
  transfers: readonly TransferRecord[];
  onUploadFiles?: (files: FileList | File[]) => void;
  onCancelTransfer?: (id: string) => void;
  onClearHistory?: () => void;
  phoneName?: string;
  activeSpeed?: string;
  freeSpace?: string;
  canUpload?: boolean;
  requestState?: RequestState<readonly TransferRecord[]>;
  onRetry?: () => void;
}

export const TransfersActivityPageV2: React.FC<TransfersActivityPageV2Props> = ({
  transfers,
  onUploadFiles,
  onCancelTransfer,
  onClearHistory,
  phoneName,
  activeSpeed,
  freeSpace,
  canUpload: canUploadProp,
  requestState,
  onRetry,
}) => {
  const { canUpload: localCanUpload } = usePermissions();
  const canUpload = canUploadProp ?? localCanUpload;
  const fileInputRef = useRef<HTMLInputElement>(null);

  const activeTransfers = transfers.filter((t) => isTransferInFlight(t.status));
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
    <div className="p-6 md:p-8 flex flex-col gap-6 max-w-5xl mx-auto w-full">
      {canUpload && (
        <input ref={fileInputRef} type="file" multiple className="hidden" onChange={handleFileChange} />
      )}

      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div className="flex flex-col gap-1">
          <h1 className="text-2xl font-semibold text-gs-text">Transfers</h1>
          <p className="text-sm text-gs-text-2 max-w-xl">
            Files moving between this computer and your phone. A file only counts as sent once your phone confirms it’s saved.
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

      <dl className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <div className="rounded-gs-card border border-gs-border bg-gs-surface p-4">
          <dt className="text-xs text-gs-text-2">Speed</dt>
          <dd className="mt-1 font-mono text-lg text-gs-text">{activeSpeed || '—'}</dd>
          {!activeSpeed && <dd className="text-xs text-gs-text-2">Not measured yet</dd>}
        </div>
        <div className="rounded-gs-card border border-gs-border bg-gs-surface p-4">
          <dt className="text-xs text-gs-text-2">Sent this visit</dt>
          <dd className="mt-1 font-mono text-lg text-gs-text">{transferSnapshotReady ? completedTransfers.length : '—'}</dd>
          <dd className="text-xs text-gs-text-2">{transferSnapshotReady ? `${activeTransfers.length} moving now` : 'Not known yet'}</dd>
        </div>
        <div className="rounded-gs-card border border-gs-border bg-gs-surface p-4">
          <dt className="text-xs text-gs-text-2">Your phone</dt>
          <dd className="mt-1 truncate text-lg text-gs-text">{phoneName || 'Your phone'}</dd>
          <dd className="text-xs text-gs-text-2">{freeSpace || 'Free space not measured yet'}</dd>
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
          className="flex cursor-pointer flex-col items-center gap-3 rounded-gs-card border border-dashed border-gs-control-border bg-gs-surface-2 p-8 text-center transition-colors hover:bg-gs-surface"
        >
          <span className="flex h-12 w-12 items-center justify-center rounded-full bg-gs-surface text-gs-text-2">
            <AppIcon name="cloud-upload" size={24} />
          </span>
          <span className="text-base font-semibold text-gs-text">Drop files or folders here</span>
          <span className="text-sm text-gs-text-2">They go to your drive through your private link.</span>
        </div>
      )}

      <section className="flex flex-col gap-3" aria-labelledby="moving-now-title">
        <div className="flex items-center gap-2">
          <h2 id="moving-now-title" className="text-lg font-semibold text-gs-text">Moving now</h2>
          <span className="rounded-full bg-gs-surface-2 px-2 py-0.5 font-mono text-xs text-gs-text-2">{activeTransfers.length}</span>
        </div>
        {transferLoading ? (
          <div role="status" className="rounded-gs-card border border-gs-border bg-gs-surface p-6 text-center text-sm text-gs-text-2">
            Waiting for the first update…
          </div>
        ) : transferUnavailable ? null : activeTransfers.length === 0 ? (
          <div className="rounded-gs-card border border-gs-border bg-gs-surface p-6 text-center text-sm text-gs-text-2">
            Nothing moving right now.
          </div>
        ) : (
          <div className="flex flex-col gap-3">
            {activeTransfers.map((item) => (
              <div key={item.id} className="flex flex-col gap-3 rounded-gs-card border border-gs-border bg-gs-surface p-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="flex min-w-0 items-start gap-3">
                    <AppIcon name={item.direction === 'upload' ? 'arrow-up' : 'arrow-down'} size={20} className="mt-0.5 shrink-0 text-gs-text-2" />
                    <div className="min-w-0">
                      <div className="truncate text-sm font-semibold text-gs-text">{item.name}</div>
                      <div className="font-mono text-xs text-gs-text-2">
                        {item.bytesTransferred.toLocaleString()} bytes{item.totalBytes === undefined ? '' : ` of ${item.totalBytes.toLocaleString()}`} · {item.progress}%
                      </div>
                    </div>
                  </div>
                  <div className="flex shrink-0 items-center gap-2">
                    <StatusBadge kind={item.direction === 'upload' ? 'uploading' : 'downloading'} label={transferStatusLabel(item.status)} />
                    {onCancelTransfer && (
                      <Button size="sm" variant="tertiary" onClick={() => onCancelTransfer(item.id)}>Cancel</Button>
                    )}
                  </div>
                </div>
                <ProgressBar value={item.progress} tone={item.direction === 'upload' ? 'upload' : 'download'} label={`${item.name} progress`} />
              </div>
            ))}
          </div>
        )}
      </section>

      {!transferLoading && !transferUnavailable && finished.length > 0 && (
        <section className="flex flex-col gap-3" aria-labelledby="finished-title">
          <div className="flex items-center justify-between">
            <h2 id="finished-title" className="text-lg font-semibold text-gs-text">Finished ({finished.length})</h2>
            {onClearHistory && <Button size="sm" variant="tertiary" onClick={onClearHistory}>Clear list</Button>}
          </div>
          <ul className="divide-y divide-gs-border rounded-gs-card border border-gs-border bg-gs-surface">
            {finished.map((item) => (
              <li key={item.id} className="flex items-center justify-between gap-3 p-3 text-sm">
                <span className="flex min-w-0 items-center gap-2">
                  <AppIcon
                    name={item.status === 'completed' ? 'circle-check' : item.status === 'ambiguous' ? 'circle-help' : item.status === 'cancelled' ? 'circle-x' : 'circle-alert'}
                    size={18}
                    className={item.status === 'completed' ? 'text-gs-success' : item.status === 'cancelled' ? 'text-gs-text-2' : 'text-gs-warning'}
                  />
                  <span className="truncate text-gs-text">{item.name}</span>
                </span>
                <span className="shrink-0 text-xs text-gs-text-2">{transferStatusLabel(item.status)}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
};
