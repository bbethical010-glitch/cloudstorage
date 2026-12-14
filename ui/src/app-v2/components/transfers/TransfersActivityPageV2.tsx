import React, { useRef } from 'react';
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
    if (canUpload && e.dataTransfer.files && e.dataTransfer.files.length > 0 && onUploadFiles) {
      onUploadFiles(e.dataTransfer.files);
    }
  };

  return (
    <div className="p-6 md:p-8 flex flex-col gap-8 max-w-7xl mx-auto w-full">
      {/* Hidden File Input */}
      {canUpload && (
        <input
          ref={fileInputRef}
          type="file"
          multiple
          className="hidden"
          onChange={handleFileChange}
        />
      )}

      {/* Header Banner */}
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4 pb-6 border-b-4 border-gs-border">
        <div className="flex flex-col gap-2">
          <div className="flex items-center gap-2">
            <span className="px-2 py-0.5 bg-gs-text text-gs-bg font-headline text-xs font-bold uppercase tracking-wider">
               Host transfer path
            </span>
            <span className="px-2 py-0.5 bg-gs-primary-subtle text-gs-primary-text font-headline text-xs font-bold uppercase tracking-wider flex items-center gap-1 border border-gs-border">
               <span className="w-2 h-2 rounded-full bg-gs-border" />
               Transfer state reported by host
            </span>
          </div>
          <h1 className="text-4xl md:text-5xl font-headline font-extrabold uppercase tracking-tight text-gs-text leading-none">
            Transfers &amp; Activity
          </h1>
          <p className="font-body text-sm md:text-base text-gs-text-2 max-w-xl">
            Transfers are shown only after the host accepts a request and reports progress. Transport, speed and intermediary details are not inferred here.
          </p>
        </div>

        {/* Send Files Button — STRICTLY ABSENT for VIEWER */}
        {canUpload && (
          <button
            onClick={() => fileInputRef.current?.click()}
            className="px-5 py-2.5 bg-gs-primary text-gs-on-primary border-2 border-gs-border hover:bg-gs-text hover:text-gs-bg font-headline text-xs font-bold uppercase tracking-wider flex items-center gap-2 transition-all"
          >
            <span className="material-symbols-outlined text-[18px]">add_photo_alternate</span>
            <span>Send Files Now</span>
          </button>
        )}
      </div>

      {transferLoading && (
        <div role="status" aria-live="polite" className="p-4 border-2 border-gs-border bg-gs-surface-2 font-headline text-xs font-bold uppercase">
          Loading transfer state from this browser session…
        </div>
      )}
      {transferUnavailable && (
        <ErrorStateV2
          compact
          kind={requestState?.errorKind}
          message={requestState?.message || 'Transfer state is unavailable. No transfer was marked successful.'}
          onRetry={onRetry}
        />
      )}

      {/* Telemetry Bar */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Card 1: Speed */}
        <div className="p-4 bg-gs-surface border-2 border-gs-border flex flex-col justify-between">
          <div className="flex items-center justify-between text-gs-text-2 font-headline text-xs font-bold uppercase">
            <span>Active Pipe Speed</span>
            <span className="material-symbols-outlined text-gs-primary-text text-[20px] animate-pulse">bolt</span>
          </div>
          <div className="my-2">
            <div className="text-3xl font-headline font-extrabold text-gs-text tracking-tight">
              {activeSpeed || 'Not measured'}
            </div>
            <p className="text-xs font-headline font-semibold text-gs-primary-text uppercase mt-0.5">
              Host-reported throughput only
            </p>
          </div>
          <div className="w-full bg-gs-surface-3 h-2 border border-gs-border overflow-hidden">
             <div className="h-full bg-gs-error-bg" style={{ width: `${activeTransfers.length > 0 ? Math.round(activeTransfers.reduce((sum, item) => sum + item.progress, 0) / activeTransfers.length) : 0}%` }} />
          </div>
        </div>

        {/* Card 2: Completed */}
        <div className="p-4 bg-gs-surface border-2 border-gs-border flex flex-col justify-between">
          <div className="flex items-center justify-between text-gs-text-2 font-headline text-xs font-bold uppercase">
            <span>Session Transfers</span>
            <span className="material-symbols-outlined text-gs-info text-[20px]">task_alt</span>
          </div>
          <div className="my-2">
               <div className="text-3xl font-headline font-extrabold text-gs-text tracking-tight">
               {transferSnapshotReady ? completedTransfers.length : '—'} <span className="text-base text-gs-text-2 font-semibold">{transferSnapshotReady ? 'completed' : 'not reported'}</span>
            </div>
            <p className="text-xs font-headline font-semibold text-gs-text-2 uppercase mt-0.5">
               {transferSnapshotReady ? activeTransfers.length : 'Queue not reported'}
            </p>
          </div>
             <div className="w-full bg-gs-surface-3 h-2 border border-gs-border overflow-hidden">
              <div className="h-full bg-gs-info-bg" style={{ width: `${transferSnapshotReady && completedTransfers.length > 0 ? 100 : 0}%` }} />
          </div>
        </div>

        {/* Card 3: Destination */}
        <div className="p-4 bg-gs-surface border-2 border-gs-border flex flex-col justify-between">
          <div className="flex items-center justify-between text-gs-text-2 font-headline text-xs font-bold uppercase">
            <span>Phone Destination</span>
            <span className="material-symbols-outlined text-gs-text text-[20px]">phone_android</span>
          </div>
          <div className="my-2">
            <div className="text-2xl font-headline font-bold text-gs-text tracking-tight uppercase truncate">
              {phoneName || 'Host name unavailable'}
            </div>
            <p className="text-xs font-headline font-semibold text-gs-text-2 uppercase mt-0.5">
               Destination path not reported
            </p>
          </div>
          <div className="flex items-center justify-between text-[11px] font-headline font-bold text-gs-text-2 uppercase">
             <span>{freeSpace || 'Storage capacity unavailable'}</span>
             <span className="text-gs-text font-extrabold">{activeTransfers.length > 0 ? 'Host active' : 'State unknown'}</span>
          </div>
        </div>

        {/* Card 4: Security */}
        <div className="p-4 bg-gs-text text-gs-bg border-2 border-gs-border flex flex-col justify-between">
          <div className="flex items-center justify-between font-headline text-xs font-bold uppercase tracking-wider text-gs-bg">
            <span>Security Protocol</span>
            <span className="material-symbols-outlined text-[20px] text-gs-bg">shield_lock</span>
          </div>
          <div className="my-2">
            <div className="text-2xl font-headline font-bold text-gs-bg tracking-tight uppercase">
              Status unavailable
            </div>
            <p className="text-xs font-body text-gs-text-3 mt-0.5">
              The active transport and encryption protocol are not reported by this view.
            </p>
          </div>
          <div className="text-[11px] font-headline font-bold uppercase text-gs-bg flex items-center gap-1.5">
             <span className="w-2 h-2 rounded-full bg-gs-primary-subtle" /> Transport security not reported
          </div>
        </div>
      </div>

      {/* Drag & Drop Zone — Only rendered when user has upload rights */}
      {canUpload && (
        <div
          onDragOver={(e) => e.preventDefault()}
          onDrop={handleDrop}
          onClick={() => fileInputRef.current?.click()}
          className="relative group cursor-pointer border-2 border-dashed border-gs-border bg-gs-surface-2 hover:bg-gs-surface p-8 md:p-12 transition-all duration-200 text-center flex flex-col items-center justify-center gap-4"
        >
          <div className="w-16 h-16 bg-gs-primary-subtle text-gs-primary-text border-2 border-gs-border flex items-center justify-center transition-transform">
            <span className="material-symbols-outlined text-[36px]">cloud_upload</span>
          </div>
          <div className="max-w-xl">
            <h3 className="text-xl md:text-2xl font-headline font-extrabold uppercase tracking-tight text-gs-text">
              Drag and Drop any files or folders here
            </h3>
            <p className="font-body text-sm text-gs-text-2 mt-1.5 font-medium">
              Instantly pushed straight to your phone's memory. No uploads to big-tech servers.
            </p>
          </div>
          <div className="flex flex-wrap items-center justify-center gap-2 pt-2">
            <span className="px-3 py-1 bg-gs-bg border border-gs-border text-[11px] font-headline font-bold uppercase tracking-wider text-gs-text">
              Host path required
            </span>
            <span className="px-3 py-1 bg-gs-bg border border-gs-border text-[11px] font-headline font-bold uppercase tracking-wider text-gs-text">
              Size limits not reported
            </span>
            <span className="px-3 py-1 bg-gs-bg border border-gs-border text-[11px] font-headline font-bold uppercase tracking-wider text-gs-text">
              Host response determines metadata
            </span>
          </div>
        </div>
      )}

      {/* Active Pipeline Queue */}
      <div className="flex flex-col gap-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b-2 border-gs-border pb-3">
          <div className="flex items-center gap-3">
            <h2 className="text-xl font-headline font-extrabold uppercase tracking-tight text-gs-text">
              Live Pipeline Queue
            </h2>
            <span className="px-2 py-0.5 bg-gs-text text-gs-bg font-headline text-xs font-bold uppercase">
               {activeTransfers.length} In Flight
            </span>
          </div>
        </div>

        {transferLoading ? (
          <div role="status" className="p-8 bg-gs-bg border-2 border-gs-border text-center font-headline text-sm uppercase text-gs-text-2">
            Waiting for the transfer store to report its first snapshot.
          </div>
        ) : transferUnavailable ? null : activeTransfers.length === 0 ? (
          <div className="p-8 bg-gs-bg border-2 border-gs-border text-center font-headline text-sm uppercase text-gs-text-2">
            No transfers currently in flight.
          </div>
        ) : (
          <div className="grid grid-cols-1 gap-4">
            {activeTransfers.map((item) => (
              <div
                key={item.id}
                className="p-5 bg-gs-surface border-2 border-gs-border flex flex-col gap-4 relative overflow-hidden"
              >
                <div className="absolute top-0 right-0 bg-gs-primary-subtle border-l-2 border-b-2 border-gs-border px-3 py-1 font-headline text-[11px] font-extrabold uppercase tracking-wider flex items-center gap-1">
                  <span className="w-2 h-2 rounded-full bg-gs-error-bg animate-ping" />
                   {transferStatusLabel(item.status)}
                </div>
                <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 pt-1">
                  <div className="flex items-start gap-3.5">
                    <div className="w-12 h-12 bg-gs-error-bg border-2 border-gs-border flex items-center justify-center text-gs-error flex-shrink-0">
                      <span className="material-symbols-outlined text-[26px]">
                        {item.direction === 'upload' ? 'upload_file' : 'download'}
                      </span>
                    </div>
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="font-headline font-extrabold text-lg text-gs-text tracking-tight uppercase">
                          {item.name}
                        </span>
                      </div>
                      <div className="text-xs font-body text-gs-text-2 mt-0.5">
                         {item.bytesTransferred.toLocaleString()} bytes reported{item.totalBytes === undefined ? '' : ` / ${item.totalBytes.toLocaleString()}`} • {item.progress}% progress reported
                      </div>
                    </div>
                  </div>

                  {onCancelTransfer && (
                    <button
                      onClick={() => onCancelTransfer(item.id)}
                      className="px-3 py-1 bg-gs-error-bg text-gs-error border border-gs-border font-headline text-xs font-bold uppercase hover:bg-gs-error-fill hover:text-gs-on-error transition-colors self-start md:self-center"
                    >
                      Cancel
                    </button>
                  )}
                </div>

                {/* Progress bar */}
                <div className="w-full h-3 border-2 border-gs-border bg-gs-surface-2 overflow-hidden p-0.5">
                  <div
                    className="h-full bg-gs-text transition-all duration-300"
                    style={{ width: `${item.progress}%` }}
                  />
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Completed Transfers History */}
      {!transferLoading && !transferUnavailable && transfers.some((item) => !isTransferInFlight(item.status)) && (
        <div className="flex flex-col gap-4 pt-4 border-t-2 border-gs-border">
          <div className="flex items-center justify-between">
            <h2 className="text-xl font-headline font-extrabold uppercase tracking-tight text-gs-text">
               {completedTransfers.length > 0 ? `Completed History (${completedTransfers.length})` : `Transfer History (${transfers.filter((item) => !isTransferInFlight(item.status)).length})`}
            </h2>
            {onClearHistory && (
              <button
                onClick={onClearHistory}
                className="text-xs font-headline font-bold uppercase text-gs-text hover:text-gs-primary-text underline"
              >
                Clear History
              </button>
            )}
          </div>

          <div className="border-2 border-gs-border bg-gs-bg divide-y divide-gs-divider/20">
             {transfers.filter((item) => !isTransferInFlight(item.status)).map((item) => (
               <div key={item.id} className="p-3 flex items-center justify-between text-xs font-headline">
                 <div className="flex items-center gap-2">
                   <span className="material-symbols-outlined text-[18px] text-gs-text">{item.status === 'completed' ? 'check_circle' : item.status === 'ambiguous' ? 'help' : item.status === 'cancelled' ? 'cancel' : 'error'}</span>
                   <span className="font-bold uppercase truncate max-w-md">{item.name}</span>
                 </div>
                 <span className="text-gs-text-2 uppercase">
                   {transferStatusLabel(item.status)}
                 </span>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
