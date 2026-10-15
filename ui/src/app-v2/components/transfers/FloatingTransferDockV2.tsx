import React, { useState } from 'react';
import type { TransferItem } from '../../../../src/app/screens/TransfersScreen';

interface FloatingTransferDockV2Props {
  transfers: TransferItem[];
  onExpandTransfers?: () => void;
}

export const FloatingTransferDockV2: React.FC<FloatingTransferDockV2Props> = ({
  transfers,
  onExpandTransfers,
}) => {
  const [showToast, setShowToast] = useState(true);

  const activeTransfers = transfers.filter((t) => t.status === 'active');
  if (activeTransfers.length === 0 && !showToast) return null;

  const currentTransfer = activeTransfers[0];
  const avgProgress = activeTransfers.length > 0
    ? Math.round(activeTransfers.reduce((acc, t) => acc + t.progress, 0) / activeTransfers.length)
    : 100;

  return (
    <div className="fixed bottom-12 right-6 z-50 flex flex-col items-end gap-3 pointer-events-none">
      {/* Toast: Peer Sync Status */}
      {showToast && (
        <div className="pointer-events-auto bg-surface-bright border-2 border-primary px-3.5 py-2 shadow-[4px_4px_0px_#1a1a1a] flex items-center gap-2.5 text-xs font-headline font-bold uppercase animate-in fade-in slide-in-from-bottom duration-300">
          <span className="w-2.5 h-2.5 bg-tertiary border border-primary" />
          <span>Direct tunnel via local Wi-Fi active</span>
          <button
            onClick={() => setShowToast(false)}
            className="ml-1 text-on-surface-variant hover:text-primary transition-colors"
          >
            ✕
          </button>
        </div>
      )}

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
              <span>{currentTransfer.speed || '18.4 MB/s'}</span>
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
            <span>{avgProgress}% in progress</span>
          </div>
        </div>
      )}
    </div>
  );
};
