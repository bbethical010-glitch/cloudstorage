import React, { useEffect, useId, useRef, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface MoveModalV2Props {
  items: FileNode[];
  currentPath: string;
  isOpen: boolean;
  onClose: () => void;
  onMoveItems: (items: FileNode[], targetFolder: string) => Promise<void> | void;
  availableFolders?: { path: string; name: string; count?: number }[];
}

export const MoveModalV2: React.FC<MoveModalV2Props> = props => !props.isOpen || props.items.length === 0 ? null : (
  <MoveSession key={JSON.stringify([props.currentPath, props.items.map(item => [item.id, item.path, item.name])])} {...props} />
);

const MoveSession: React.FC<MoveModalV2Props> = ({
  items,
  currentPath,
  onClose,
  onMoveItems,
  availableFolders = [],
}) => {
  const [selectedTarget, setSelectedTarget] = useState<string>('');
  const [search, setSearch] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inFlight = useRef(false);
  const active = useRef(true);
  const id = useId();
  const isCurrentFolder = (path: string) => (path.replace(/\/+$/, '') || '/') === (currentPath.replace(/\/+$/, '') || '/');
  const validTarget = availableFolders.some(folder => folder.path === selectedTarget && !isCurrentFolder(folder.path));

  useEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  useEffect(() => {
    if (!validTarget) {
      setSelectedTarget('');
      setError(null);
    }
  }, [validTarget]);

  const totalBytes = items.reduce((acc, it) => acc + (it.size || 0), 0);
  const formattedTotal = totalBytes > 1e9
    ? `${(totalBytes / 1e9).toFixed(2)} GB`
    : `${(totalBytes / (1024 * 1024)).toFixed(1)} MB`;

  const filtered = availableFolders.filter((f) =>
    f.name.toLowerCase().includes(search.toLowerCase()) || f.path.toLowerCase().includes(search.toLowerCase())
  );

  const handleMove = async () => {
    if (!selectedTarget || !validTarget || inFlight.current) return;
    inFlight.current = true;
    setError(null);
    setIsSubmitting(true);
    try {
      await onMoveItems(items, selectedTarget);
      if (active.current) onClose();
    } catch (failure) {
      if (active.current) setError(failure instanceof Error && failure.message.trim()
        ? failure.message : "Couldn't move these. Check the list before trying again.");
    } finally {
      inFlight.current = false;
      if (active.current) setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-gs-text/40 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-busy={isSubmitting} className="relative w-full max-w-xl bg-gs-surface border border-gs-border flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-gs-primary-subtle px-4 py-2.5 border-b border-gs-border flex items-center justify-between">
          <div className="flex items-center gap-2 text-gs-text font-bold text-xs ">
            <AppIcon name="folder-input" size={18} />
            <span id={`${id}-title`}>Move {items.length} {items.length === 1 ? 'item' : 'items'}</span>
          </div>
          <button
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close move dialog"
            className="w-6 h-6 bg-gs-surface border border-gs-border text-gs-text flex items-center justify-center font-bold text-xs hover:bg-gs-text hover:text-gs-bg transition-colors"
          >
            ✕
          </button>
        </div>

        {/* Modal Content */}
        <div className="p-5 flex flex-col gap-4">
          {error && <div role="alert" className="p-3 border border-gs-error bg-gs-error-bg text-gs-error text-xs font-bold">{error}</div>}
          {/* Selected Summary */}
          <div className="bg-gs-surface-2 border border-gs-border p-2.5 flex items-center justify-between gap-3 text-xs">
            <div className="flex items-center gap-2 min-w-0">
              <span className="px-1.5 py-0.5 bg-gs-text text-gs-bg font-bold text-[10px] shrink-0">
                Selected
              </span>
              <span className=" font-bold truncate text-gs-text">
                {items.map((i) => i.name).join(', ')}
              </span>
            </div>
            <span className="text-[11px] font-semibold text-gs-text-2 shrink-0">
              ~{formattedTotal}
            </span>
          </div>

          {/* Current Location */}
          <div className="flex flex-col gap-1 text-xs">
            <span className=" font-bold text-[11px] text-gs-text-2 ">
              Now in
            </span>
            <div className="flex items-center gap-1.5 font-semibold text-gs-text bg-gs-surface-3 px-2.5 py-1.5 border border-gs-border truncate">
              <AppIcon name="folder-open" size={16} className="text-gs-text" />
              <span>{currentPath || '/'}</span>
            </div>
          </div>

          {/* Choose Destination Folder */}
          <div className="flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <span className=" font-bold text-[11px] text-gs-text-2 ">
                Move to which folder?
              </span>
            </div>

            <div className="relative flex items-center">
              <label htmlFor={`${id}-search`} className="sr-only">Search folders</label>
              <AppIcon name="search" size={18} className="absolute left-2.5 text-gs-text-2" />
              <input
                id={`${id}-search`}
                disabled={isSubmitting}
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search folders"
                className="w-full bg-gs-surface border border-gs-border py-1.5 pl-8 pr-3 font-body text-xs text-gs-text placeholder:text-gs-text-2 focus:outline-none"
                type="text"
              />
            </div>

            <div className="border border-gs-border bg-gs-surface flex flex-col max-h-56 overflow-y-auto">
              {filtered.length === 0 && <p className="p-3 text-xs text-gs-text-2">
                {availableFolders.length === 0
                  ? 'No folders to move to yet. Open a folder first so Enablit can list them.'
                  : 'No folders match.'}
              </p>}
              {filtered.map((folder) => {
                const isCurrent = isCurrentFolder(folder.path);
                const isSelected = folder.path === selectedTarget;

                if (isCurrent) {
                  return (
                    <div
                      key={folder.path}
                      className="flex items-center justify-between px-3 py-2 border-b border-gs-border bg-gs-surface-3/40 cursor-not-allowed opacity-60"
                    >
                      <div className="flex items-center gap-2.5">
                        <AppIcon name="folder" size={18} className="text-gs-text-2" />
                        <span className=" font-bold text-xs text-gs-text-2">
                          {folder.name}
                        </span>
                      </div>
                      <span className="px-1.5 py-0.2 bg-gs-surface-2 border border-gs-control-border text-[9px] font-bold text-gs-text-2">
                        Here now
                      </span>
                    </div>
                  );
                }

                return (
                  <button
                    key={folder.path}
                    type="button"
                    disabled={isSubmitting}
                    aria-pressed={isSelected}
                    onClick={() => { setSelectedTarget(folder.path); setError(null); }}
                    className={`flex items-center justify-between px-3 py-2 border-b border-gs-border cursor-pointer text-left transition-colors ${
                      isSelected
                        ? 'bg-gs-primary-subtle border border-gs-border '
                        : 'hover:bg-gs-surface-2'
                    }`}
                  >
                    <span className="flex items-center gap-2.5">
                      <AppIcon name="folder" size={18} className={`${isSelected ? 'text-gs-primary-text font-bold': 'text-gs-text'}`} />
                      <span className=" font-bold text-xs text-gs-text">
                        {folder.name}
                      </span>
                      {isSelected && (
                        <span className="px-1.5 py-0.2 bg-gs-text text-gs-bg text-[9px] font-bold ">
                          Selected
                        </span>
                      )}
                    </span>
                    <span className="flex items-center gap-1.5">
                      {folder.count !== undefined && (
                        <span className="text-[10px] font-semibold text-gs-text-2">
                          {folder.count} items
                        </span>
                      )}
                      {isSelected && (
                        <AppIcon name="circle-check" size={18} className="text-gs-primary-text font-bold" />
                      )}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Action Footer */}
          <div className="pt-2 border-t border-gs-border flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="flex items-center gap-1.5 text-xs min-w-0">
              <span className="text-gs-text-2 font-bold shrink-0">Move to:</span>
              <span className="font-bold text-gs-text truncate bg-gs-primary-subtle px-2 py-0.5 border border-gs-border">
                {validTarget ? selectedTarget : 'Choose a folder'}
              </span>
            </div>
            <div className="flex items-center justify-end gap-2 shrink-0">
              <button
                type="button"
                onClick={onClose}
                disabled={isSubmitting}
                className="px-3.5 py-2 bg-gs-surface text-gs-text border border-gs-border text-xs font-bold hover:bg-gs-surface-3 transition-all"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleMove}
                disabled={!selectedTarget || !validTarget || isSubmitting}
                className="flex items-center gap-1.5 px-4 py-2 bg-gs-primary text-gs-on-primary border border-gs-border text-xs font-bold hover:bg-gs-text hover:text-gs-bg transition-all disabled:opacity-50"
              >
                <AppIcon name="folder-input" size={18} />
                <span>{isSubmitting ? 'Moving…' : 'Move here'}</span>
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
