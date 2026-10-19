import React, { useEffect, useId, useRef, useState } from 'react';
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
        ? failure.message : 'Could not move these items. Review the file list before retrying.');
    } finally {
      inFlight.current = false;
      if (active.current) setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-primary/40 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-busy={isSubmitting} className="relative w-full max-w-xl bg-surface-container-lowest border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-primary-container px-4 py-2.5 border-b-2 border-primary flex items-center justify-between">
          <div className="flex items-center gap-2 text-on-primary-container font-headline font-bold text-xs uppercase tracking-wider">
            <span className="material-symbols-outlined text-[18px]">drive_file_move</span>
            <span id={`${id}-title`}>Move {items.length} {items.length === 1 ? 'Item' : 'Items'}</span>
          </div>
          <button
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close move dialog"
            className="w-6 h-6 bg-surface-container-lowest border-2 border-primary text-primary flex items-center justify-center font-headline font-bold text-xs hover:bg-primary hover:text-on-primary transition-colors shadow-[1px_1px_0px_#1a1a1a]"
          >
            ✕
          </button>
        </div>

        {/* Modal Content */}
        <div className="p-5 flex flex-col gap-4">
          {error && <div role="alert" className="p-3 border-2 border-error bg-error-container text-error text-xs font-bold">{error}</div>}
          {/* Selected Summary */}
          <div className="bg-surface-container-low border-2 border-primary p-2.5 flex items-center justify-between gap-3 text-xs shadow-[2px_2px_0px_#1a1a1a]">
            <div className="flex items-center gap-2 min-w-0">
              <span className="px-1.5 py-0.5 bg-primary text-on-primary font-headline font-bold text-[10px] uppercase shrink-0">
                Selected
              </span>
              <span className="font-headline font-bold truncate text-on-surface">
                {items.map((i) => i.name).join(', ')}
              </span>
            </div>
            <span className="text-[11px] font-headline font-semibold text-on-surface-variant shrink-0">
              ~{formattedTotal}
            </span>
          </div>

          {/* Current Location */}
          <div className="flex flex-col gap-1 text-xs">
            <span className="font-headline font-bold uppercase text-[11px] text-on-surface-variant tracking-wider">
              Current Location
            </span>
            <div className="flex items-center gap-1.5 font-headline font-semibold text-on-surface bg-surface-container-high px-2.5 py-1.5 border border-primary truncate">
              <span className="material-symbols-outlined text-[16px] text-primary">folder_open</span>
              <span>{currentPath || '/'}</span>
            </div>
          </div>

          {/* Choose Destination Folder */}
          <div className="flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <span className="font-headline font-bold uppercase text-[11px] text-on-surface-variant tracking-wider">
                Choose Destination Folder
              </span>
            </div>

            <div className="relative flex items-center">
              <label htmlFor={`${id}-search`} className="sr-only">Search destination folders</label>
              <span className="material-symbols-outlined absolute left-2.5 text-on-surface-variant text-[18px]">
                search
              </span>
              <input
                id={`${id}-search`}
                disabled={isSubmitting}
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search destination folders..."
                className="w-full bg-surface-bright border-2 border-primary py-1.5 pl-8 pr-3 font-body text-xs text-on-surface placeholder:text-on-surface-variant focus:outline-none shadow-[2px_2px_0px_#1a1a1a]"
                type="text"
              />
            </div>

            <div className="border-2 border-primary bg-surface-bright flex flex-col max-h-56 overflow-y-auto shadow-[2px_2px_0px_#1a1a1a]">
              {filtered.length === 0 && <p className="p-3 text-xs text-on-surface-variant">
                {availableFolders.length === 0
                  ? 'No destination folders are available. The console must load folders from the phone before moving items.'
                  : 'No destination folders match your search.'}
              </p>}
              {filtered.map((folder) => {
                const isCurrent = isCurrentFolder(folder.path);
                const isSelected = folder.path === selectedTarget;

                if (isCurrent) {
                  return (
                    <div
                      key={folder.path}
                      className="flex items-center justify-between px-3 py-2 border-b border-outline-variant bg-surface-dim/40 cursor-not-allowed opacity-60"
                    >
                      <div className="flex items-center gap-2.5">
                        <span className="material-symbols-outlined text-[18px] text-on-surface-variant">folder</span>
                        <span className="font-headline font-bold text-xs uppercase text-on-surface-variant">
                          {folder.name}
                        </span>
                      </div>
                      <span className="px-1.5 py-0.2 bg-surface-container border border-outline text-[9px] font-headline font-bold uppercase text-on-surface-variant">
                        Current Folder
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
                    className={`flex items-center justify-between px-3 py-2 border-b border-outline-variant cursor-pointer text-left transition-colors ${
                      isSelected
                        ? 'bg-primary-container/30 border-2 border-primary shadow-[1px_1px_0px_#1a1a1a]'
                        : 'hover:bg-surface-container'
                    }`}
                  >
                    <span className="flex items-center gap-2.5">
                      <span className={`material-symbols-outlined text-[18px] ${isSelected ? 'text-secondary font-bold' : 'text-primary'}`}>
                        folder
                      </span>
                      <span className="font-headline font-bold text-xs uppercase text-on-surface">
                        {folder.name}
                      </span>
                      {isSelected && (
                        <span className="px-1.5 py-0.2 bg-primary text-on-primary text-[9px] font-headline font-bold uppercase">
                          Selected
                        </span>
                      )}
                    </span>
                    <span className="flex items-center gap-1.5">
                      {folder.count !== undefined && (
                        <span className="text-[10px] font-headline font-semibold text-on-surface-variant">
                          {folder.count} items
                        </span>
                      )}
                      {isSelected && (
                        <span className="material-symbols-outlined text-[18px] text-secondary font-bold">
                          check_circle
                        </span>
                      )}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Action Footer */}
          <div className="pt-2 border-t-2 border-primary flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="flex items-center gap-1.5 text-xs font-headline min-w-0">
              <span className="text-on-surface-variant uppercase font-bold shrink-0">Move To:</span>
              <span className="font-bold text-primary truncate bg-primary-container px-2 py-0.5 border border-primary">
                {validTarget ? selectedTarget : 'Choose a folder'}
              </span>
            </div>
            <div className="flex items-center justify-end gap-2 shrink-0">
              <button
                type="button"
                onClick={onClose}
                disabled={isSubmitting}
                className="px-3.5 py-2 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-surface-container-high transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a]"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleMove}
                disabled={!selectedTarget || !validTarget || isSubmitting}
                className="flex items-center gap-1.5 px-4 py-2 bg-primary-container text-on-primary-container border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[4px_4px_0px_#1a1a1a] disabled:opacity-50"
              >
                <span className="material-symbols-outlined text-[18px]">drive_file_move</span>
                <span>{isSubmitting ? 'Moving...' : 'Move Here'}</span>
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
