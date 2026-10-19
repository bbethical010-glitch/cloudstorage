import React, { useEffect, useId, useRef, useState } from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface DeleteConfirmModalV2Props {
  items: FileNode[];
  isOpen: boolean;
  onClose: () => void;
  onConfirmDelete: (items: FileNode[]) => Promise<void> | void;
}

export const DeleteConfirmModalV2: React.FC<DeleteConfirmModalV2Props> = props => !props.isOpen || props.items.length === 0 ? null : (
  <DeleteSession key={JSON.stringify(props.items.map(item => [item.id, item.path, item.name]))} {...props} />
);

const DeleteSession: React.FC<DeleteConfirmModalV2Props> = ({
  items,
  onClose,
  onConfirmDelete,
}) => {
  const [isDeleting, setIsDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inFlight = useRef(false);
  const active = useRef(true);
  const id = useId();

  useEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  const totalBytes = items.reduce((acc, it) => acc + (it.size || 0), 0);
  const formattedTotal = totalBytes > 1e9
    ? `${(totalBytes / 1e9).toFixed(2)} GB`
    : `${(totalBytes / (1024 * 1024)).toFixed(1)} MB`;

  const handleConfirm = async () => {
    if (inFlight.current) return;
    inFlight.current = true;
    setError(null);
    setIsDeleting(true);
    try {
      await onConfirmDelete(items);
      if (active.current) onClose();
    } catch (failure) {
      if (active.current) setError(failure instanceof Error && failure.message.trim()
        ? failure.message : 'Could not complete deletion. Review the file list before retrying.');
    } finally {
      inFlight.current = false;
      if (active.current) setIsDeleting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-primary/40 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-describedby={`${id}-warning`} aria-busy={isDeleting} className="relative w-full max-w-lg bg-surface-container-lowest border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-secondary px-4 py-2 border-b-2 border-primary flex items-center justify-between">
          <div className="flex items-center gap-2 text-surface font-headline font-bold text-xs uppercase tracking-wider">
            <span className="material-symbols-outlined text-[18px]">warning</span>
            <span>Permanent Deletion Warning</span>
          </div>
          <button
            onClick={onClose}
            disabled={isDeleting}
            aria-label="Close delete dialog"
            className="w-6 h-6 bg-surface-container-lowest border-2 border-primary text-primary flex items-center justify-center font-headline font-bold text-xs hover:bg-primary hover:text-on-primary transition-colors"
          >
            ✕
          </button>
        </div>

        {/* Modal Content */}
        <div className="p-6 flex flex-col gap-5">
          {error && <div role="alert" className="p-3 border-2 border-error bg-error-container text-error text-xs font-bold">{error}</div>}
          <div className="flex items-start gap-4">
            <div className="w-12 h-12 bg-secondary-container border-2 border-primary flex items-center justify-center shrink-0 shadow-[3px_3px_0px_#1a1a1a]">
              <span className="material-symbols-outlined text-secondary text-[28px]">delete_forever</span>
            </div>
            <div className="flex-1">
              <h3 id={`${id}-title`} className="font-headline font-extrabold text-xl uppercase tracking-tight text-on-surface leading-tight">
                Delete {items.length} {items.length === 1 ? 'item' : 'items'}?
              </h3>
              <p id={`${id}-warning`} className="mt-1 text-xs text-on-surface-variant font-body leading-relaxed">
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
              disabled={isDeleting}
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
