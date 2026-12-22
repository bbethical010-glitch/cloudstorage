import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';

interface FloatingActionBarV2Props {
  selectedCount: number;
  /** Choosing is on, even with nothing chosen yet. */
  selecting: boolean;
  /** Lifts it above the transfer dock on a phone, where both use the full width. */
  raised?: boolean;
  onDownload: () => void;
  onShare: () => void;
  onMove: () => void;
  onDelete: () => void;
  onClearSelection: () => void;
}

/** On a phone the actions are icons on one row, so the bar never covers more than a row of files. */
const action = 'max-sm:h-11 max-sm:w-11 max-sm:px-0';

export const FloatingActionBarV2: React.FC<FloatingActionBarV2Props> = ({ selectedCount, selecting, raised = false, onDownload, onShare, onMove, onDelete, onClearSelection }) => {
  const { canCreateShareLink, canRename, canDelete } = usePermissions();

  if (selectedCount === 0 && !selecting) return null;
  const label = (text: string) => <span className="max-sm:sr-only">{text}</span>;

  return (
    <div className={`gs-nav-ease pointer-events-none fixed right-0 left-0 z-40 flex justify-center px-3 sm:px-6 md:left-[var(--gs-nav-w,18rem)] ${raised ? 'bottom-44 sm:bottom-6' : 'bottom-4 sm:bottom-6'}`}>
      <div role="toolbar" aria-label="Chosen items" className="gs-lift pointer-events-auto flex max-w-4xl items-center gap-1.5 rounded-gs-dialog border-2 border-gs-outline bg-gs-surface p-2 max-sm:w-full sm:flex-wrap sm:gap-2 sm:p-2.5">
        <div className="mr-auto flex h-9 min-w-0 items-center gap-2 rounded-gs-button border-2 border-gs-outline bg-gs-secondary px-2.5 font-headline text-sm font-semibold text-gs-on-secondary sm:mr-1 sm:px-3">
          <AppIcon name="square-check" size={16} className="shrink-0 max-sm:hidden" />
          {selectedCount === 0 ? <span className="truncate"><span className="[@media(hover:hover)]:hidden">Tap what you want to choose</span><span className="[@media(hover:none)]:hidden">Click or drag across what you want</span></span>
            : <span className="truncate"><span className="tabular-nums">{selectedCount}</span><span className="max-sm:hidden"> {selectedCount === 1 ? 'Item' : 'Items'}</span> Selected</span>}
        </div>
        {selectedCount > 0 && <>
          <Button size="sm" icon="download" title="Download" onClick={onDownload} className={action}>{label('Download')}</Button>
          {/* Each action is absent from the DOM for roles that can't use it. A link opens one item, so it needs exactly one. */}
          {canCreateShareLink && selectedCount === 1 && <Button size="sm" icon="share-2" title="Share" onClick={onShare} className={action}>{label('Share')}</Button>}
          {canRename && <Button size="sm" icon="folder-input" title="Move to…" onClick={onMove} className={action}>{label('Move to…')}</Button>}
          {canDelete && <Button size="sm" variant="quiet-destructive" icon="trash-2" title="Delete" onClick={onDelete} className={action}>{label('Delete')}</Button>}
        </>}
        <Button size="sm" variant="tertiary" icon="x" title="Clear selection" onClick={onClearSelection} className={action}>
          <span className="hidden md:inline">Clear selection</span>
          <span className="sr-only md:hidden">Clear selection</span>
        </Button>
      </div>
    </div>
  );
};
