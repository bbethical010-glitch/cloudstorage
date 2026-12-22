import React from 'react';
import { useRenderLimit } from '../../lib/useRenderLimit';
import { folderTint } from '../../lib/fileType';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { cardGrid } from './FileCardV2';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface FolderGridV2Props {
  folders: FileNode[];
  onOpenFolder: (path: string) => void;
  onCreateFolderClick: () => void;
  onOpenOptions?: (folder: FileNode, e: React.MouseEvent) => void;
  /** Folders without actions (the SecureVault root must not be renamed, moved or deleted from here). */
  hasOptions?: (folder: FileNode) => boolean;
}

/** Folders drawn as folders: a tab on top, a flat tint and a 2 px outline. */
export const FolderGridV2: React.FC<FolderGridV2Props> = ({
  folders,
  onOpenFolder,
  onCreateFolderClick,
  onOpenOptions,
  hasOptions = () => true,
}) => {
  const { canCreateFolder } = usePermissions();

  const steps = useRenderLimit(folders.length);
  if (folders.length === 0 && !canCreateFolder) return null;

  return (
    <section className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-xl font-semibold text-gs-text">
          Folders <span className="font-medium tabular-nums text-gs-text-2">({folders.length})</span>
        </h2>
        {canCreateFolder && (
          <Button size="sm" variant="secondary" icon="folder-plus" onClick={onCreateFolderClick}>New folder</Button>
        )}
      </div>

      <div className={cardGrid}>
        {folders.slice(0, steps.limit).map((folder, index) => {
          const tint = folderTint(index);
          const options = onOpenOptions && hasOptions(folder);
          return (
            <div key={folder.id} className="flex min-w-0 flex-col">
              <span aria-hidden="true" className={`relative z-[1] -mb-0.5 ml-3 h-3 w-[72px] rounded-t-[5px] border-2 border-b-0 border-gs-outline ${tint}`} />
              <div
                onClick={() => onOpenFolder(folder.path)}
                className={`flex h-[84px] min-w-0 cursor-pointer items-center justify-between gap-2 rounded-gs-card border-2 border-gs-outline pl-3.5 text-gs-text hover:underline hover:decoration-2 hover:underline-offset-4 ${options ? 'pr-1.5' : 'pr-3.5'} ${tint}`}
              >
                <span className="min-w-0">
                  <span title={folder.name} className="block truncate font-headline text-[17px] leading-[22px] font-semibold">
                    {folder.name}
                  </span>
                  <span className="block text-[13px] leading-[18px] text-gs-text">Folder</span>
                </span>
                {options ? (
                  <button
                    type="button"
                    aria-label={`Folder actions for ${folder.name}`}
                    title="Rename, delete or share"
                    onClick={(e) => {
                      e.stopPropagation();
                      onOpenOptions(folder, e);
                    }}
                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-gs-button border-2 border-transparent hover:border-gs-outline hover:bg-gs-surface focus-visible:outline-2 focus-visible:outline-gs-focus"
                  >
                    <AppIcon name="ellipsis-vertical" size={18} />
                  </button>
                ) : <AppIcon name="chevron-right" size={18} />}
              </div>
            </div>
          );
        })}
      </div>
      {steps.hidden > 0 && (
        <div ref={steps.sentinel} className="flex justify-center py-2">
          <Button size="sm" variant="secondary" onClick={steps.more}>Show more ({steps.hidden.toLocaleString()} more folders)</Button>
        </div>
      )}
    </section>
  );
};
