import React from 'react';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';

interface FloatingActionBarV2Props {
  selectedCount: number;
  onDownload: () => void;
  onShare: () => void;
  onMove: () => void;
  onDelete: () => void;
  onClearSelection: () => void;
}

export const FloatingActionBarV2: React.FC<FloatingActionBarV2Props> = ({
  selectedCount,
  onDownload,
  onShare,
  onMove,
  onDelete,
  onClearSelection,
}) => {
  const { canCreateShareLink, canRename, canDelete } = usePermissions();

  if (selectedCount === 0) return null;

  return (
    <div className="fixed bottom-6 left-72 right-0 flex justify-center z-50 pointer-events-none px-6">
      <div className="pointer-events-auto bg-primary text-on-primary border-2 border-primary shadow-[6px_6px_0px_#1a1a1a] flex flex-wrap items-center gap-1 p-2 max-w-4xl animate-in slide-in-from-bottom-4 duration-150">
        {/* Count Badge */}
        <div className="flex items-center gap-2 pl-2 pr-3 py-1 bg-primary-container text-on-primary-container border-2 border-primary font-headline font-bold text-xs uppercase tracking-wide mr-2 shadow-[2px_2px_0px_#1a1a1a]">
          <span className="material-symbols-outlined text-[18px]">check_box</span>
          <span>{selectedCount} {selectedCount === 1 ? 'Item' : 'Items'} Selected</span>
        </div>

        {/* Action Buttons */}
        <div className="flex items-center gap-1 flex-wrap">
          {/* Download — always present */}
          <button
            onClick={onDownload}
            className="flex items-center gap-1.5 px-3 py-1.5 bg-surface-container-lowest text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a]"
          >
            <span className="material-symbols-outlined text-[16px]">download</span>
            <span>Download</span>
          </button>

          {/* Share Link — RBAC checked */}
          {canCreateShareLink && (
            <button
              onClick={onShare}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-surface-container-lowest text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a]"
            >
              <span className="material-symbols-outlined text-[16px]">share</span>
              <span>Share Link</span>
            </button>
          )}

          {/* Move To... — RBAC checked */}
          {canRename && (
            <button
              onClick={onMove}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-surface-container-lowest text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a]"
            >
              <span className="material-symbols-outlined text-[16px]">drive_file_move</span>
              <span>Move To...</span>
            </button>
          )}

          {/* Delete — RBAC checked (Strictly Absent for VIEWER/EDITOR) */}
          {canDelete && (
            <button
              onClick={onDelete}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-secondary text-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-error transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a]"
            >
              <span className="material-symbols-outlined text-[16px]">delete</span>
              <span>Delete</span>
            </button>
          )}
        </div>

        <div className="h-6 w-px bg-outline-variant mx-1 hidden sm:block" />

        {/* Deselect All */}
        <button
          onClick={onClearSelection}
          className="flex items-center gap-1 px-2.5 py-1.5 text-on-primary hover:text-secondary font-headline text-xs font-bold uppercase tracking-wider hover:bg-surface/10 transition-colors ml-auto"
          title="Clear Selection"
        >
          <span className="material-symbols-outlined text-[18px]">close</span>
          <span className="hidden md:inline">Deselect All</span>
        </button>
      </div>
    </div>
  );
};
