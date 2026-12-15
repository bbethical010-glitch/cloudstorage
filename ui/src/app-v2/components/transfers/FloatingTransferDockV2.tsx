import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { ProgressBar } from '../../components/ui/feedback';
import { isTransferInFlight, type TransferRecord, transferStatusLabel } from '../../lib/transferStore';

interface FloatingTransferDockV2Props {
  transfers: readonly TransferRecord[];
  onExpandTransfers?: () => void;
}

export const FloatingTransferDockV2: React.FC<FloatingTransferDockV2Props> = ({
  transfers,
  onExpandTransfers,
}) => {
  const activeTransfers = transfers.filter((t) => isTransferInFlight(t.status));
  if (activeTransfers.length === 0) return null;

  const currentTransfer = activeTransfers[0];
  const avgProgress = activeTransfers.length > 0
    ? Math.round(activeTransfers.reduce((acc, t) => acc + t.progress, 0) / activeTransfers.length)
    : 100;

  return (
    <div className="fixed bottom-6 right-6 z-50 pointer-events-none">
      <button
        type="button"
        onClick={onExpandTransfers}
        aria-label={`Moving ${activeTransfers.length} ${activeTransfers.length === 1 ? 'file' : 'files'}. Open transfers`}
        className="pointer-events-auto flex w-80 flex-col gap-2 rounded-gs-card border border-gs-border bg-gs-surface-raised p-3 text-left shadow-gs-float"
      >
        <span className="flex items-center justify-between gap-2">
          <span className="flex items-center gap-2 text-sm font-semibold text-gs-text">
            <AppIcon name="arrow-up-down" size={16} className="text-gs-text-2" />
            Moving {activeTransfers.length} {activeTransfers.length === 1 ? 'file' : 'files'}
          </span>
          <span className="flex items-center gap-1 text-xs text-gs-text-2">
            {transferStatusLabel(currentTransfer.status)}
            <AppIcon name="chevron-up" size={14} />
          </span>
        </span>
        <ProgressBar value={avgProgress} tone="upload" label="Overall progress" />
        <span className="flex items-center justify-between text-xs text-gs-text-2">
          <span className="max-w-[200px] truncate">{currentTransfer.name}</span>
          <span className="font-mono">{avgProgress}%</span>
        </span>
      </button>
    </div>
  );
};
