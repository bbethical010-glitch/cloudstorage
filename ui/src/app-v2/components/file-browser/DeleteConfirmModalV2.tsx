import React, { useEffect, useId, useRef, useState } from 'react';
import { Button } from '../../components/ui/controls';
import { FileTile } from '../../components/ui/FileTile';
import { ModalError, ModalFrame } from '../../components/ui/overlays';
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
    <ModalFrame
      title={`${toBin ? 'Move' : 'Delete'} ${items.length} ${items.length === 1 ? 'item' : 'items'}${toBin ? ' to the Bin' : ''}?`}
      titleId={`${id}-title`} describedBy={`${id}-warning`} icon="trash-2" tint="bg-gs-tint-red" size="md"
      closeLabel="Close delete dialog" onClose={onClose} busy={isDeleting}
    >
      <div className="flex flex-col gap-4 px-6 pt-3 pb-6">
        <p id={`${id}-warning`} className="text-[15px] leading-[22px] text-gs-text">
          {toBin
            ? 'You can put them back from the Bin for 30 days. After that they’re erased from your drive.'
            : 'They’ll be deleted from your drive. This can’t be undone.'}
        </p>
        {error && <ModalError>{error}</ModalError>}
        <div className="flex max-h-56 flex-col overflow-y-auto rounded-gs-card border-2 border-gs-outline bg-gs-surface">
          <div className="sticky top-0 flex items-center justify-between border-b-2 border-gs-outline bg-gs-surface-2 px-3 py-1.5 font-headline text-[13px] font-semibold text-gs-text">
            <span>Files Selected ({items.length})</span>
            <span className="tabular-nums">Total: ~{formattedTotal}</span>
          </div>
          {items.map((item) => (
            <div key={item.id} className="flex items-center gap-3 border-b border-gs-border px-3 py-2 last:border-b-0">
              <FileTile name={item.name} isDirectory={item.isDirectory} size="sm" />
              <span className="min-w-0 flex-1 truncate font-headline text-sm font-semibold text-gs-text">{item.name}</span>
              <span className="shrink-0 text-xs tabular-nums text-gs-text-2">{item.size ? formatSize(item.size) : 'Folder'}</span>
            </div>
          ))}
        </div>
        <div className="flex items-center justify-end gap-3 pt-1 pr-[3px]">
          <Button onClick={onClose} disabled={isDeleting}>Cancel</Button>
          <Button variant="destructive" icon="trash-2" onClick={handleConfirm} disabled={isDeleting}>
            {isDeleting ? (toBin ? 'Moving…' : 'Deleting…') : (toBin ? 'Move to Bin' : 'Delete permanently')}
          </Button>
        </div>
      </div>
    </ModalFrame>
  );
};
