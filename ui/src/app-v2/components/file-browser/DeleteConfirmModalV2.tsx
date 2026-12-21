import React, { useEffect, useId, useRef, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { formatSize } from '../../lib/formatSize';

interface DeleteConfirmModalV2Props {
  items: FileNode[];
  isOpen: boolean;
  onClose: () => void;
  onConfirmDelete: (items: FileNode[]) => Promise<void> | void;
  /**
   * True when the phone keeps deleted items in its Bin (it answered /api/bin). Older phone apps erase straight away,
   * so the dialog only promises the Bin when it is really there.
   */
  toBin?: boolean;
}

export const DeleteConfirmModalV2: React.FC<DeleteConfirmModalV2Props> = props => !props.isOpen || props.items.length === 0 ? null : (
  <DeleteSession key={JSON.stringify(props.items.map(item => [item.id, item.path, item.name]))} {...props} />
);

const DeleteSession: React.FC<DeleteConfirmModalV2Props> = ({
  items,
  onClose,
  onConfirmDelete,
  toBin = false,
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
  const formattedTotal = formatSize(totalBytes);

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
        ? failure.message : "Couldn't delete everything. Check the list before trying again.");
    } finally {
      inFlight.current = false;
      if (active.current) setIsDeleting(false);
    }
  };

  return (
    <div className="gs-fade-in fixed inset-0 z-50 flex items-center justify-center p-4 bg-gs-text/40 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-describedby={`${id}-warning`} aria-busy={isDeleting} className="gs-pop-in relative w-full max-w-lg bg-gs-surface border border-gs-border flex flex-col overflow-hidden">
        {/* Modal Header */}
        <div className="bg-gs-error-bg px-4 py-2 border-b border-gs-border flex items-center justify-between">
          <div className="flex items-center gap-2 text-gs-bg font-bold text-xs ">
            <AppIcon name="triangle-alert" size={18} />
            <span>{toBin ? 'Move to the Bin?' : 'Delete for good?'}</span>
          </div>
          <button
            onClick={onClose}
            disabled={isDeleting}
            aria-label="Close delete dialog"
            className="w-6 h-6 bg-gs-surface border border-gs-border text-gs-text flex items-center justify-center font-bold text-xs hover:bg-gs-text hover:text-gs-bg transition-colors"
          >
            ✕
          </button>
        </div>

        {/* Modal Content */}
        <div className="p-6 flex flex-col gap-5">
          {error && <div role="alert" className="p-3 border border-gs-error bg-gs-error-bg text-gs-error text-xs font-bold">{error}</div>}
          <div className="flex items-start gap-4">
            <div className="w-12 h-12 bg-gs-error-bg border border-gs-border flex items-center justify-center shrink-0">
              <AppIcon name="trash-2" size={28} className="text-gs-primary-text" />
            </div>
            <div className="flex-1">
              <h3 id={`${id}-title`} className=" font-semibold text-xl text-gs-text leading-tight">
                {toBin ? 'Move' : 'Delete'} {items.length} {items.length === 1 ? 'item' : 'items'}{toBin ? ' to the Bin' : ''}?
              </h3>
              <p id={`${id}-warning`} className="mt-1 text-xs text-gs-text-2 font-body leading-relaxed">
                {toBin
                  ? 'You can put them back from the Bin for 30 days. After that they’re erased from your drive.'
                  : 'They’ll be deleted from your drive. This can’t be undone.'}
              </p>
            </div>
          </div>

          {/* List of Files to Delete */}
          <div className="border border-gs-border bg-gs-surface flex flex-col max-h-48 overflow-y-auto">
            <div className="px-3 py-1.5 bg-gs-surface-2 border-b border-gs-border flex items-center justify-between text-xs font-bold sticky top-0">
              <span className="text-gs-text-2">Files Selected ({items.length})</span>
              <span className="px-1.5 py-0.5 bg-gs-primary-subtle text-gs-primary-text border border-gs-border text-xs">
                Total: ~{formattedTotal}
              </span>
            </div>
            <div className="p-2 flex flex-col gap-1.5">
              {items.map((item) => (
                <div
                  key={item.id}
                  className="flex items-center justify-between px-2 py-1.5 bg-gs-surface border border-gs-border hover:border-gs-border transition-colors"
                >
                  <div className="flex items-center gap-2 min-w-0">
                    <AppIcon name={item.isDirectory ? 'folder' : 'file-text'} size={16} className="text-gs-primary-text shrink-0" />
                    <span className="text-xs font-bold truncate max-w-[240px]">
                      {item.name}
                    </span>
                  </div>
                  <span className="text-xs font-semibold text-gs-text-2 shrink-0">
                    {item.size ? formatSize(item.size) : 'Folder'}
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
              className="px-4 py-2 bg-gs-surface text-gs-text border border-gs-border text-xs font-bold hover:bg-gs-surface-3 transition-all"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={handleConfirm}
              disabled={isDeleting}
              className="flex items-center gap-1.5 px-4 py-2 bg-gs-error-fill text-gs-on-error border border-gs-border text-xs font-bold hover:bg-gs-error-fill transition-all disabled:opacity-50"
            >
              <AppIcon name="trash-2" size={18} />
              <span>{isDeleting ? (toBin ? 'Moving…' : 'Deleting…') : (toBin ? 'Move to Bin' : 'Delete permanently')}</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
