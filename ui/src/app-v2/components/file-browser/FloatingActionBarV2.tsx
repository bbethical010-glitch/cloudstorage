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
      <div className="pointer-events-auto bg-gs-text text-gs-bg border-2 border-gs-border flex flex-wrap items-center gap-1 p-2 max-w-4xl animate-in slide-in-from-bottom-4 duration-150">
        {/* Count Badge */}
        <div className="flex items-center gap-2 pl-2 pr-3 py-1 bg-gs-primary-subtle text-gs-primary-text border-2 border-gs-border font-headline font-bold text-xs uppercase tracking-wide mr-2">
          <span className="material-symbols-outlined text-[18px]">check_box</span>
          <span>{selectedCount} {selectedCount === 1 ? 'Item' : 'Items'} Selected</span>
        </div>

        {/* Action Buttons */}
        <div className="flex items-center gap-1 flex-wrap">
          {/* Download — always present */}
          <button
            onClick={onDownload}
            className="flex items-center gap-1.5 px-3 py-1.5 bg-gs-surface text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all"
          >
            <span className="material-symbols-outlined text-[16px]">download</span>
            <span>Download</span>
          </button>

          {/* Share Link — RBAC checked */}
          {canCreateShareLink && (
            <button
              onClick={onShare}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-gs-surface text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all"
            >
              <span className="material-symbols-outlined text-[16px]">share</span>
              <span>Share Link</span>
            </button>
          )}

          {/* Move To... — RBAC checked */}
          {canRename && (
            <button
              onClick={onMove}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-gs-surface text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all"
            >
              <span className="material-symbols-outlined text-[16px]">drive_file_move</span>
              <span>Move To...</span>
            </button>
          )}

          {/* Delete — RBAC checked (Strictly Absent for VIEWER/EDITOR) */}
          {canDelete && (
            <button
              onClick={onDelete}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-gs-error-fill text-gs-on-error border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-error-fill transition-all"
            >
              <span className="material-symbols-outlined text-[16px]">delete</span>
              <span>Delete</span>
            </button>
          )}
        </div>

        <div className="h-6 w-px bg-gs-border mx-1 hidden sm:block" />

        {/* Deselect All */}
        <button
          onClick={onClearSelection}
          className="flex items-center gap-1 px-2.5 py-1.5 text-gs-bg hover:underline font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-bg/10 transition-colors ml-auto"
          title="Clear Selection"
        >
          <span className="material-symbols-outlined text-[18px]">close</span>
          <span className="hidden md:inline">Deselect All</span>
        </button>
      </div>
    </div>
  );
};
