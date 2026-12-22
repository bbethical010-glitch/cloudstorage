import React from 'react';
import { folderTint } from '../../lib/fileType';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { SelectBox } from '../../components/ui/FileTile';
import { useHold, type PickKeys } from '../../lib/pick';
import { cardGrid, type PickProps } from './FileCardV2';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface FolderGridV2Props extends PickProps {
  /** The folders on this page. */
  folders: FileNode[];
  /** How many folders there are on all pages. */
  total: number;
  selectedIds: Set<string>;
  selecting?: boolean;
  /** Opens it, or chooses it while choosing. */
  onActivate: (folder: FileNode, keys: PickKeys) => void;
  onCreateFolderClick: () => void;
  onOpenOptions?: (folder: FileNode, e: React.MouseEvent) => void;
  /** Folders without actions (the SecureVault root must not be renamed, moved or deleted from here). */
  hasOptions?: (folder: FileNode) => boolean;
}

/** Folders drawn as folders: a tab on top, a flat tint and a 2 px outline. */
export const FolderGridV2: React.FC<FolderGridV2Props> = ({
  folders,
  total,
  selectedIds,
  selecting,
  onToggleSelect,
  onHold,
  onActivate,
  onCreateFolderClick,
  onOpenOptions,
  hasOptions = () => true,
}) => {
  const { canCreateFolder } = usePermissions();

  if (folders.length === 0 && !canCreateFolder) return null;

  return (
    <section className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-xl font-semibold text-gs-text">
          Folders <span className="font-medium tabular-nums text-gs-text-2">({total})</span>
        </h2>
        {canCreateFolder && (
          <Button size="sm" variant="secondary" icon="folder-plus" onClick={onCreateFolderClick}>New folder</Button>
        )}
      </div>

      <div className={cardGrid}>
        {folders.map((folder, index) => (
          <FolderCard key={folder.id} folder={folder} tint={folderTint(index)} selected={selectedIds.has(folder.id)} selecting={selecting}
            onToggleSelect={onToggleSelect} onHold={onHold} onActivate={onActivate} onOptions={hasOptions(folder) ? onOpenOptions : undefined} />
        ))}
      </div>
    </section>
  );
};

const FolderCard: React.FC<PickProps & {
  folder: FileNode; tint: string; selected: boolean; selecting?: boolean;
  onActivate: (folder: FileNode, keys: PickKeys) => void; onOptions?: (folder: FileNode, e: React.MouseEvent) => void;
}> = ({ folder, tint, selected, selecting, onToggleSelect, onHold, onActivate, onOptions }) => {
  const hold = useHold(keys => onActivate(folder, keys), () => { if (onOptions) onHold(folder.id); });
  return (
    <div className="group flex min-w-0 flex-col">
      <span aria-hidden="true" className={`relative z-[1] -mb-0.5 ml-3 h-3 w-[72px] rounded-t-[5px] border-2 border-b-0 border-gs-outline ${tint}`} />
      <div
        {...hold}
        data-pick-id={onOptions ? folder.id : undefined}
        className={`relative flex h-[84px] min-w-0 cursor-pointer items-center justify-between gap-2 rounded-gs-card border-2 border-gs-outline pl-3.5 text-gs-text [-webkit-touch-callout:none] ${selecting ? 'select-none' : 'hover:underline hover:decoration-2 hover:underline-offset-4'} ${selected ? 'gs-lift-sm outline-2 -outline-offset-4 outline-gs-outline' : ''} ${onOptions ? 'pr-1.5' : 'pr-3.5'} ${tint}`}
      >
        {/* A folder that can't be moved or deleted has no tick either. */}
        {onOptions && (
          <SelectBox selected={selected} name={folder.name} onToggle={(keys) => onToggleSelect(folder.id, keys)}
            className={selected || selecting ? '' : 'absolute! top-1.5 left-1.5 opacity-0 group-hover:opacity-100 focus-visible:opacity-100 [@media(hover:none)]:hidden'} />
        )}
        <span className="min-w-0 flex-1">
          <span title={folder.name} className="block truncate font-headline text-[17px] leading-[22px] font-semibold">
            {folder.name}
          </span>
          <span className="block text-[13px] leading-[18px] text-gs-text">Folder</span>
        </span>
        {onOptions ? (
          <button
            type="button"
            aria-label={`Folder actions for ${folder.name}`}
            title="Rename, delete or share"
            onClick={(e) => { e.stopPropagation(); onOptions(folder, e); }}
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-gs-button border-2 border-transparent hover:border-gs-outline hover:bg-gs-surface focus-visible:outline-2 focus-visible:outline-gs-focus"
          >
            <AppIcon name="ellipsis-vertical" size={18} />
          </button>
        ) : <AppIcon name="chevron-right" size={18} />}
      </div>
    </div>
  );
};
