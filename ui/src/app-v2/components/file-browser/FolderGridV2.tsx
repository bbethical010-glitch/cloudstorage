import React from 'react';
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

  if (folders.length === 0 && !canCreateFolder) return null;

  return (
    <section className="flex flex-col gap-3">
      <div className="flex items-center justify-between">
        <span className="font-headline font-extrabold text-sm uppercase tracking-tight">
          Folders ({folders.length})
        </span>
        {canCreateFolder && (
          <button
            onClick={onCreateFolderClick}
            className="text-xs font-headline font-bold uppercase text-on-surface hover:text-secondary flex items-center gap-1 transition-colors"
          >
            <span className="material-symbols-outlined text-[16px]">create_new_folder</span>
            <span>New Folder</span>
          </button>
        )}
      </div>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        {folders.map((folder, idx) => {
          // Color accents based on index
          const bgContainers = [
            'bg-primary-container',
            'bg-tertiary-container',
            'bg-secondary-container',
          ];
          const iconColors = ['text-on-primary-container', 'text-tertiary', 'text-secondary'];
          const bgClass = bgContainers[idx % bgContainers.length];
          const iconClass = iconColors[idx % iconColors.length];

          return (
            <div
              key={folder.id}
              onClick={() => onOpenFolder(folder.path)}
              className="p-4 bg-surface border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] hover:-translate-x-0.5 hover:-translate-y-0.5 hover:shadow-[6px_6px_0px_#1a1a1a] transition-all flex items-center justify-between cursor-pointer group"
            >
              <div className="flex items-center gap-3 min-w-0">
                <div
                  className={`w-10 h-10 ${bgClass} border-2 border-primary flex items-center justify-center shrink-0 shadow-[2px_2px_0px_#1a1a1a] group-hover:scale-105 transition-transform`}
                >
                  <span className={`material-symbols-outlined text-[24px] ${iconClass}`}>folder</span>
                </div>
                <div className="min-w-0">
                  <span className="font-headline font-bold text-sm uppercase truncate block group-hover:text-tertiary transition-colors">
                    {folder.name}
                  </span>
                  <span className="text-[11px] font-body text-on-surface-variant">
                    Folder on Phone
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
                  className="p-1.5 hover:bg-surface-container border border-transparent hover:border-primary text-on-surface transition-all"
                >
                  <span className="material-symbols-outlined text-[18px]">more_vert</span>
                </button>
              )}
            </div>
          );
        })}
      </div>
    </section>
  );
};
