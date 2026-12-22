import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';

interface FloatingActionBarV2Props {
  selectedCount: number;
  onDownload: () => void;
  onShare: () => void;
  onMove: () => void;
  onDelete: () => void;
  onClearSelection: () => void;
}

export const FloatingActionBarV2: React.FC<FloatingActionBarV2Props> = ({ selectedCount, onDownload, onShare, onMove, onDelete, onClearSelection }) => {
  const { canCreateShareLink, canRename, canDelete } = usePermissions();

  if (selectedCount === 0) return null;

  return (
    <div className="gs-nav-ease pointer-events-none fixed right-0 bottom-6 left-0 z-50 flex justify-center px-6 md:left-[var(--gs-nav-w,18rem)]">
      <div className="gs-lift pointer-events-auto flex max-w-4xl flex-wrap items-center gap-2 rounded-gs-dialog border-2 border-gs-outline bg-gs-surface p-2.5">
        <div className="mr-1 flex h-9 items-center gap-2 rounded-gs-button border-2 border-gs-outline bg-gs-secondary px-3 font-headline text-sm font-semibold text-gs-on-secondary">
          <AppIcon name="square-check" size={16} />
          <span>{selectedCount} {selectedCount === 1 ? 'Item' : 'Items'} Selected</span>
        </div>
        <Button size="sm" icon="download" onClick={onDownload}>Download</Button>
        {/* Each action is absent from the DOM for roles that can't use it. */}
        {canCreateShareLink && <Button size="sm" icon="share-2" onClick={onShare}>Share</Button>}
        {canRename && <Button size="sm" icon="folder-input" onClick={onMove}>Move to…</Button>}
        {canDelete && <Button size="sm" variant="quiet-destructive" icon="trash-2" onClick={onDelete}>Delete</Button>}
        <Button size="sm" variant="tertiary" icon="x" title="Clear selection" onClick={onClearSelection}>
          <span className="hidden md:inline">Clear selection</span>
          <span className="sr-only md:hidden">Clear selection</span>
        </Button>
      </div>
    </div>
  );
};
