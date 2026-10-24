import React from 'react';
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
    <div className="fixed bottom-12 right-6 z-50 flex flex-col items-end gap-3 pointer-events-none">
      {/* Live Floating Transfer Pill */}
      {activeTransfers.length > 0 && currentTransfer && (
        <div
          onClick={onExpandTransfers}
          className="pointer-events-auto w-96 bg-primary text-on-primary border-2 border-primary shadow-[6px_6px_0px_#ffcc00] p-3 flex flex-col gap-2 cursor-pointer animate-in slide-in-from-bottom-2 duration-200"
        >
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <span className="material-symbols-outlined text-[18px] text-primary-fixed animate-spin">
                sync
              </span>
              <span className="font-headline font-bold text-xs uppercase tracking-wider text-primary-fixed">
                Transferring {activeTransfers.length} {activeTransfers.length === 1 ? 'file' : 'files'}
              </span>
            </div>
            <div className="flex items-center gap-1.5 text-xs font-headline font-bold">
              <span>{transferStatusLabel(currentTransfer.status)}</span>
              <span className="material-symbols-outlined text-[16px]">expand_less</span>
            </div>
          </div>

          {/* Segmented Progress Bar */}
          <div className="w-full h-3 border-2 border-primary-fixed bg-surface-container overflow-hidden p-0.5">
            <div
              className="h-full bg-primary-fixed border-r border-primary transition-all duration-300"
              style={{ width: `${avgProgress}%` }}
            />
          </div>

          <div className="flex items-center justify-between text-[10px] font-headline uppercase font-semibold text-inverse-on-surface opacity-90">
            <span className="truncate max-w-[200px]">{currentTransfer.name}</span>
            <span>{avgProgress}% reported</span>
          </div>
        </div>
      )}
    </div>
  );
};
