import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { ProgressBar } from '../../components/ui/feedback';
import { formatSize } from '../../lib/formatSize';
import { summarizeActiveTransfers, type TransferBatch, type TransferRecord, transferStatusLabel } from '../../lib/transferStore';

interface FloatingTransferDockV2Props {
  transfers: readonly TransferRecord[];
  /** Files picked or dropped together count as one batch, so the bar covers all of them. */
  batches?: readonly TransferBatch[];
  onExpandTransfers?: () => void;
}

export const FloatingTransferDockV2: React.FC<FloatingTransferDockV2Props> = ({
  transfers,
  batches = [],
  onExpandTransfers,
}) => {
  const summary = summarizeActiveTransfers(transfers, batches);
  if (!summary) return null;

  const files = `${summary.fileCount} ${summary.fileCount === 1 ? 'file' : 'files'}`;
  const verb = summary.direction === 'upload' ? 'Sending' : summary.direction === 'download' ? 'Downloading' : 'Moving';
  const done = summary.fileCount > 1 ? `${summary.finishedCount} of ${summary.fileCount} done` : null;
  const failed = summary.failedCount > 0 ? `${summary.failedCount} didn’t finish` : null;

  return (
    <div className="gs-rise-in fixed bottom-6 right-6 z-50 pointer-events-none">
      <button
        type="button"
        onClick={onExpandTransfers}
        aria-label={`${verb} ${files}, ${summary.progress}% done. Open transfers`}
        className="pointer-events-auto flex w-80 flex-col gap-2 rounded-gs-card border border-gs-border bg-gs-surface-raised p-3 text-left shadow-gs-float"
      >
        <span className="flex items-center justify-between gap-2">
          <span className="flex items-center gap-2 text-sm font-semibold text-gs-text">
            <AppIcon name="arrow-up-down" size={16} className="text-gs-text-2" />
            {verb} {files}
          </span>
          <span className="flex items-center gap-1 text-xs text-gs-text-2">
            {done ?? (summary.current ? transferStatusLabel(summary.current.status) : '')}
            <AppIcon name="chevron-up" size={14} />
          </span>
        </span>
        <ProgressBar value={summary.progress} tone={summary.direction === 'download' ? 'download' : 'upload'} label="Overall progress" />
        <span className="flex items-center justify-between gap-3 text-xs text-gs-text-2">
          <span className="min-w-0 truncate">{summary.current?.name ?? 'Starting the next file…'}</span>
          <span className="shrink-0 font-mono">
            {summary.totalBytes > 0 ? `${formatSize(summary.bytesDone)} of ${formatSize(summary.totalBytes)} · ` : ''}{summary.progress}%
          </span>
        </span>
        {failed && <span className="text-xs font-medium text-gs-error">{failed}</span>}
      </button>
    </div>
  );
};
