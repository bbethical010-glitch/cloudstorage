import React, { useEffect, useId, useRef, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { fieldClass, ModalError, ModalFrame } from '../../components/ui/overlays';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { formatSize } from '../../lib/formatSize';

interface MoveModalV2Props {
  items: FileNode[];
  currentPath: string;
  isOpen: boolean;
  onClose: () => void;
  onMoveItems: (items: FileNode[], targetFolder: string) => Promise<void> | void;
  availableFolders?: MoveFolder[];
  /** Lists the folders inside one, as they arrive; with it, every folder can be opened here. */
  loadFolders?: (path: string, onFolders: (folders: MoveFolder[]) => void, wanted: () => boolean) => Promise<void>;
}

export interface MoveFolder { path: string; name: string; count?: number }

const trimmed = (path: string) => path.replace(/\/+$/, '') || '/';
const parentPath = (path: string) => trimmed(path.split('/').slice(0, -1).join('/'));
const nameOf = (path: string) => trimmed(path) === '/' ? 'Your files' : trimmed(path).split('/').pop()!;

export const MoveModalV2: React.FC<MoveModalV2Props> = props => !props.isOpen || props.items.length === 0 ? null : (
  <MoveSession key={JSON.stringify([props.currentPath, props.items.map(item => [item.id, item.path, item.name])])} {...props} />
);

const MoveSession: React.FC<MoveModalV2Props> = ({
  items,
  currentPath,
  onClose,
  onMoveItems,
  availableFolders = [],
  loadFolders,
}) => {
  // The folder looked into here; null shows the list the page gave.
  const [inside, setInside] = useState<string | null>(null);
  const [opened, setOpened] = useState<{ folders: MoveFolder[]; loading: boolean; problem: string | null }>({ folders: [], loading: false, problem: null });
  const shown = inside === null ? availableFolders : [{ path: inside, name: nameOf(inside) }, ...opened.folders];
  const [selectedTarget, setSelectedTarget] = useState<string>('');
  const [search, setSearch] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inFlight = useRef(false);
  const active = useRef(true);
  const id = useId();
  const isCurrentFolder = (path: string) => trimmed(path) === trimmed(currentPath);
  const validTarget = shown.some(folder => folder.path === selectedTarget && !isCurrentFolder(folder.path));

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

  const look = (path: string) => {
    setInside(path);
    setSearch('');
    setError(null);
    setSelectedTarget(isCurrentFolder(path) ? '' : path);
  };
  useEffect(() => {
    if (inside === null || !loadFolders) return undefined;
    let wanted = true;
    setOpened({ folders: [], loading: true, problem: null });
    loadFolders(inside, folders => { if (wanted) setOpened(current => ({ ...current, folders })); }, () => wanted)
      .then(() => { if (wanted) setOpened(current => ({ ...current, loading: false })); })
      .catch(failure => { if (wanted) setOpened(current => ({ ...current, loading: false, problem: failure instanceof Error ? failure.message : 'Couldn’t open that folder. Try again.' })); });
    return () => { wanted = false; };
    // Asked once per folder opened, whatever else the page redraws meanwhile.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [inside]);

  const totalBytes = items.reduce((acc, it) => acc + (it.size || 0), 0);
  const formattedTotal = formatSize(totalBytes);

  const filtered = shown.filter((f) =>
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
    <ModalFrame title={`Move ${items.length} ${items.length === 1 ? 'item' : 'items'}`} titleId={`${id}-title`} icon="folder-input" closeLabel="Close move dialog" onClose={onClose} busy={isSubmitting}>
      <div className="flex flex-col gap-4 px-6 pt-4 pb-6">
        {error && <ModalError>{error}</ModalError>}
        <div className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text">
          <div className="flex items-center justify-between gap-3">
            <span className="truncate font-headline font-semibold">{items.map((i) => i.name).join(', ')}</span>
            <span className="shrink-0 text-xs tabular-nums text-gs-text-2">~{formattedTotal}</span>
          </div>
          <div className="mt-1 flex min-w-0 items-center gap-1.5 text-xs text-gs-text-2">
            Now in <AppIcon name="folder-open" size={14} className="shrink-0" /><span className="truncate">{currentPath || '/'}</span>
          </div>
        </div>

        <div className="flex flex-col gap-2">
          <span className="font-headline text-sm font-semibold text-gs-text">Move to which folder?</span>
          <div className="relative flex items-center">
            <label htmlFor={`${id}-search`} className="sr-only">Search folders</label>
            <AppIcon name="search" size={18} className="absolute left-3 text-gs-text" />
            <input id={`${id}-search`} disabled={isSubmitting} value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search folders" className={`${fieldClass} pl-10`} type="text" />
          </div>

          {inside !== null && (
            <div className="flex min-w-0 items-center gap-2">
              <Button size="sm" icon="arrow-left" disabled={isSubmitting}
                onClick={() => { if (inside === '/') { setInside(null); setSelectedTarget(''); } else look(parentPath(inside)); }}>Back</Button>
              <span className="min-w-0 truncate text-sm text-gs-text-2">Looking in <span className="font-semibold text-gs-text">{nameOf(inside)}</span></span>
            </div>
          )}

          <div className="flex max-h-56 flex-col overflow-y-auto rounded-gs-card border-2 border-gs-outline bg-gs-surface">
            {inside !== null && opened.problem && <p role="alert" className="p-3 text-sm text-gs-error">{opened.problem}</p>}
            {filtered.length === 0 && <p className="p-3 text-sm text-gs-text-2">
              {shown.length === 0
                ? 'No folders to move to yet. Open a folder first so Enablit can list them.'
                : 'No folders match.'}
            </p>}
            {filtered.map((folder) => {
              const isSelected = folder.path === selectedTarget;
              if (isCurrentFolder(folder.path)) {
                return (
                  <div key={folder.path} className="flex shrink-0 cursor-not-allowed items-center justify-between gap-3 border-b border-gs-border bg-gs-surface-2 px-3 py-2.5 text-gs-text-2 last:border-b-0">
                    <span className="flex min-w-0 items-center gap-2.5">
                      <AppIcon name="folder" size={18} className="shrink-0" />
                      <span className="truncate font-headline text-[15px] font-semibold">{folder.name}</span>
                    </span>
                    <span className="shrink-0 text-xs">Here now</span>
                  </div>
                );
              }
              return (
                <div key={folder.path} className={`flex shrink-0 items-stretch border-b border-gs-border last:border-b-0 ${isSelected ? 'bg-gs-secondary text-gs-on-secondary' : 'text-gs-text'}`}>
                  <button
                    type="button"
                    disabled={isSubmitting}
                    aria-pressed={isSelected}
                    onClick={() => { setSelectedTarget(folder.path); setError(null); }}
                    onDoubleClick={() => { if (loadFolders && folder.path !== inside) look(folder.path); }}
                    className={`flex min-h-11 min-w-0 flex-1 items-center justify-between gap-3 px-3 py-2.5 text-left transition-colors focus-visible:outline-3 focus-visible:-outline-offset-3 focus-visible:outline-gs-focus ${isSelected ? '' : 'hover:bg-gs-surface-2'}`}
                  >
                    <span className="flex min-w-0 items-center gap-2.5">
                      <AppIcon name={folder.path === inside ? 'folder-open' : 'folder'} size={18} className="shrink-0" />
                      <span className="truncate text-[15px] font-semibold">{folder.name}</span>
                    </span>
                    <span className="flex shrink-0 items-center gap-1.5 text-xs">
                      {folder.count !== undefined && <span className="font-body">{folder.count} items</span>}
                      {isSelected && <AppIcon name="check" size={18} strokeWidth={3} />}
                    </span>
                  </button>
                  {loadFolders && folder.path !== inside && (
                    <button type="button" disabled={isSubmitting} aria-label={`Look inside ${folder.name}`} title="Look inside" onClick={() => look(folder.path)}
                      className="flex w-11 shrink-0 items-center justify-center border-l border-gs-border hover:bg-gs-surface-2 hover:text-gs-text focus-visible:outline-3 focus-visible:-outline-offset-3 focus-visible:outline-gs-focus">
                      <AppIcon name="chevron-right" size={18} />
                    </button>
                  )}
                </div>
              );
            })}
            {inside !== null && opened.loading && <p role="status" className="flex items-center gap-2 p-3 text-sm text-gs-text-2"><AppIcon name="loader-circle" size={14} className="animate-spin" />Looking for folders…</p>}
            {inside !== null && !opened.loading && !opened.problem && opened.folders.length === 0 && <p className="p-3 text-sm text-gs-text-2">No folders in here.</p>}
          </div>
        </div>

        <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div className="min-w-0 truncate text-sm text-gs-text-2">
            Move to: <span className="font-semibold text-gs-text">{validTarget ? (trimmed(selectedTarget) === '/' ? 'Your files' : selectedTarget) : 'Choose a folder'}</span>
          </div>
          <div className="flex shrink-0 items-center justify-end gap-3 pr-[3px]">
            <Button onClick={onClose} disabled={isSubmitting}>Cancel</Button>
            <Button variant="primary" icon="folder-input" onClick={handleMove} disabled={!selectedTarget || !validTarget || isSubmitting}>{isSubmitting ? 'Moving…' : 'Move here'}</Button>
          </div>
        </div>
      </div>
    </ModalFrame>
  );
};
