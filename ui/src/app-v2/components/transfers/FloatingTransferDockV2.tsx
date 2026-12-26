import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { ProgressBar } from '../../components/ui/feedback';
import { formatSize } from '../../lib/formatSize';
import { summarizeActiveTransfers, type TransferBatch, type TransferRecord, transferStatusLabel } from '../../lib/transferStore';

interface FloatingTransferDockV2Props {
  transfers: readonly TransferRecord[];
  /** Files picked or dropped together count as one batch, so the bar covers all of them. */
  batches?: readonly TransferBatch[];
  /** How long all of it still takes, once that is known. */
  timeLeft?: string;
  onExpandTransfers?: () => void;
}

export const FloatingTransferDockV2: React.FC<FloatingTransferDockV2Props> = ({
  transfers,
  batches = [],
  timeLeft,
  onExpandTransfers,
}) => {
  const summary = summarizeActiveTransfers(transfers, batches);
  if (!summary) return null;

  const files = `${summary.fileCount} ${summary.fileCount === 1 ? 'file' : 'files'}`;
  const verb = summary.direction === 'upload' ? 'Sending' : summary.direction === 'download' ? 'Downloading' : 'Moving';
  const done = summary.fileCount > 1 ? `${summary.finishedCount} of ${summary.fileCount} done` : null;
  const failed = summary.failedCount > 0 ? `${summary.failedCount} didn’t finish` : null;

  return (
    <div className="gs-rise-in fixed right-3 bottom-4 left-3 z-40 pointer-events-none sm:left-auto sm:right-6 sm:bottom-6">
      <button
        type="button"
        onClick={onExpandTransfers}
        aria-label={`${verb} ${files}, ${summary.progress}% done${timeLeft ? `, ${timeLeft[0].toLowerCase()}${timeLeft.slice(1)}` : ''}. Open transfers`}
        className="gs-lift pointer-events-auto flex w-full sm:w-80 flex-col gap-2.5 rounded-gs-card border-2 border-gs-outline bg-gs-surface px-4 py-3.5 text-left focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-gs-focus"
      >
        <span className="flex items-center justify-between gap-2">
          <span className="text-[17px] leading-6 font-semibold text-gs-text">{verb} {files}</span>
          <span className="flex items-center gap-1 text-xl font-bold tabular-nums text-gs-text">
            {summary.progress}%
            <AppIcon name="chevron-up" size={16} />
          </span>
        </span>
        <ProgressBar value={summary.progress} tone={summary.direction === 'download' ? 'download' : 'upload'} label="Overall progress" size="md" />
        <span className="flex items-center justify-between gap-3 font-body text-[13px] text-gs-text-2">
          <span className="min-w-0 truncate">{summary.current?.name ?? 'Starting the next file…'}</span>
          <span className="shrink-0">{done ?? (summary.current ? transferStatusLabel(summary.current.status) : '')}</span>
        </span>
        {summary.totalBytes > 0 && (
          <span className="flex items-center justify-between gap-3 font-body text-[13px] tabular-nums text-gs-text-2">
            <span>{formatSize(summary.bytesDone)} of {formatSize(summary.totalBytes)}</span>
            {timeLeft && <span className="shrink-0">{timeLeft}</span>}
          </span>
        )}
        {failed && <span className="font-body text-[13px] font-medium text-gs-error">{failed}</span>}
      </button>
    </div>
  );
};
