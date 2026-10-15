import React, { useState } from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface DeleteConfirmModalV2Props {
  items: FileNode[];
  isOpen: boolean;
  onClose: () => void;
  onConfirmDelete: (items: FileNode[]) => Promise<void> | void;
}

export const DeleteConfirmModalV2: React.FC<DeleteConfirmModalV2Props> = ({
  items,
  isOpen,
  onClose,
  onConfirmDelete,
}) => {
  const [isDeleting, setIsDeleting] = useState(false);

  if (!isOpen || items.length === 0) return null;

  const totalBytes = items.reduce((acc, it) => acc + (it.size || 0), 0);
  const formattedTotal = totalBytes > 1e9
    ? `${(totalBytes / 1e9).toFixed(2)} GB`
    : `${(totalBytes / (1024 * 1024)).toFixed(1)} MB`;

  const handleConfirm = async () => {
    setIsDeleting(true);
    try {
      await onConfirmDelete(items);
      onClose();
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-primary/40 backdrop-blur-sm">
      <div className="relative w-full max-w-lg bg-surface-container-lowest border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-secondary px-4 py-2 border-b-2 border-primary flex items-center justify-between">
          <div className="flex items-center gap-2 text-surface font-headline font-bold text-xs uppercase tracking-wider">
            <span className="material-symbols-outlined text-[18px]">warning</span>
            <span>Permanent Deletion Warning</span>
          </div>
          <button
            onClick={onClose}
            className="w-6 h-6 bg-surface-container-lowest border-2 border-primary text-primary flex items-center justify-center font-headline font-bold text-xs hover:bg-primary hover:text-on-primary transition-colors"
          >
            ✕
          </button>
        </div>

        {/* Modal Content */}
        <div className="p-6 flex flex-col gap-5">
          <div className="flex items-start gap-4">
            <div className="w-12 h-12 bg-secondary-container border-2 border-primary flex items-center justify-center shrink-0 shadow-[3px_3px_0px_#1a1a1a]">
              <span className="material-symbols-outlined text-secondary text-[28px]">delete_forever</span>
            </div>
            <div className="flex-1">
              <h3 className="font-headline font-extrabold text-xl uppercase tracking-tight text-on-surface leading-tight">
                Delete {items.length} {items.length === 1 ? 'item' : 'items'}?
              </h3>
              <p className="mt-1 text-xs text-on-surface-variant font-body leading-relaxed">
                These items will be permanently removed from your phone storage. This action cannot be undone.
              </p>
            </div>
          </div>

          {/* List of Files to Delete */}
          <div className="border-2 border-primary bg-surface-bright flex flex-col shadow-[2px_2px_0px_#1a1a1a] max-h-48 overflow-y-auto">
            <div className="px-3 py-1.5 bg-surface-container border-b-2 border-primary flex items-center justify-between text-[11px] font-headline font-bold uppercase sticky top-0">
              <span className="text-on-surface-variant">Files Selected ({items.length})</span>
              <span className="px-1.5 py-0.5 bg-primary-container text-on-primary-container border border-primary text-[10px]">
                Total: ~{formattedTotal}
              </span>
            </div>
            <div className="p-2 flex flex-col gap-1.5">
              {items.map((item) => (
                <div
                  key={item.id}
                  className="flex items-center justify-between px-2 py-1.5 bg-surface-container-lowest border border-outline-variant hover:border-primary transition-colors"
                >
                  <div className="flex items-center gap-2 min-w-0">
                    <span className="material-symbols-outlined text-[16px] text-secondary shrink-0">
                      {item.isDirectory ? 'folder' : 'description'}
                    </span>
                    <span className="text-xs font-headline font-bold uppercase truncate max-w-[240px]">
                      {item.name}
                    </span>
                  </div>
                  <span className="text-[11px] font-headline font-semibold text-on-surface-variant shrink-0">
                    {item.size ? `${(item.size / (1024 * 1024)).toFixed(1)} MB` : 'Folder'}
                  </span>
                </div>
              ))}
            </div>
          </div>

          {/* Action Buttons */}
          <div className="flex items-center justify-end gap-3 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-surface-container-high transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[3px_3px_0px_#1a1a1a]"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={handleConfirm}
              disabled={isDeleting}
              className="flex items-center gap-1.5 px-4 py-2 bg-secondary text-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-error transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[4px_4px_0px_#1a1a1a] disabled:opacity-50"
            >
              <span className="material-symbols-outlined text-[18px]">delete</span>
              <span>{isDeleting ? 'Deleting...' : 'Delete Permanently'}</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
