import React from 'react';
import { useRenderLimit } from '../../lib/useRenderLimit';
import { AppIcon } from '../../components/ui/AppIcon';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface FolderGridV2Props {
  folders: FileNode[];
  onOpenFolder: (path: string) => void;
  onCreateFolderClick: () => void;
  onOpenOptions?: (folder: FileNode, e: React.MouseEvent) => void;
  /** Folders without actions (the SecureVault root must not be renamed, moved or deleted from here). */
  hasOptions?: (folder: FileNode) => boolean;
}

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
      <div className="flex items-center justify-between">
        <span className=" font-semibold text-sm ">
          Folders ({folders.length})
        </span>
        {canCreateFolder && (
          <button
            onClick={onCreateFolderClick}
            className="text-xs font-bold text-gs-text hover:text-gs-primary-text flex items-center gap-1 transition-colors"
          >
            <AppIcon name="folder-plus" size={16} />
            <span>New folder</span>
          </button>
        )}
      </div>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        {folders.slice(0, steps.limit).map((folder, idx) => {
          // Color accents based on index
          const bgContainers = [
            'bg-gs-primary-subtle',
            'bg-gs-info-bg',
            'bg-gs-error-bg',
          ];
          const iconColors = ['text-gs-text', 'text-gs-info', 'text-gs-primary-text'];
          const bgClass = bgContainers[idx % bgContainers.length];
          const iconClass = iconColors[idx % iconColors.length];

          return (
            <div
              key={folder.id}
              onClick={() => onOpenFolder(folder.path)}
              className="p-4 bg-gs-bg border border-gs-border transition-all flex items-center justify-between cursor-pointer group"
            >
              <div className="flex items-center gap-3 min-w-0">
                <div
                  className={`w-10 h-10 ${bgClass} border border-gs-border flex items-center justify-center shrink-0`}
                >
                  <AppIcon name="folder" size={24} className={`${iconClass}`} />
                </div>
                <div className="min-w-0">
                  <span className=" font-bold text-sm truncate block group-hover:text-gs-info transition-colors">
                    {folder.name}
                  </span>
                  <span className="text-xs font-body text-gs-text-2">
                    Folder
                  </span>
                </div>
              </div>

              {onOpenOptions && hasOptions(folder) && (
                <button
                  type="button"
                  aria-label={`Folder actions for ${folder.name}`}
                  title="Rename, delete or share"
                  onClick={(e) => {
                    e.stopPropagation();
                    onOpenOptions(folder, e);
                  }}
                  className="p-1.5 hover:bg-gs-surface-2 border border-transparent hover:border-gs-border text-gs-text transition-all"
                >
                  <AppIcon name="ellipsis-vertical" size={18} />
                </button>
              )}
            </div>
          );
        })}
      </div>
      {steps.hidden > 0 && (
        <div ref={steps.sentinel} className="flex justify-center py-2">
          <button type="button" onClick={steps.more} className="rounded-gs-button border border-gs-control-border bg-gs-surface px-3 py-1.5 text-xs font-semibold text-gs-text hover:bg-gs-surface-2">
            Show more ({steps.hidden.toLocaleString()} more folders)
          </button>
        </div>
      )}
    </section>
  );
};
