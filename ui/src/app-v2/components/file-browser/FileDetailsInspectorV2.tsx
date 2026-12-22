import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button, IconButton } from '../../components/ui/controls';
import { FileTile } from '../../components/ui/FileTile';
import { fileLabel, fileLook } from '../../lib/fileType';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { formatSize } from '../../lib/formatSize';

interface FileDetailsInspectorV2Props {
  file: FileNode | null;
  isOpen: boolean;
  onClose: () => void;
  onDownload: (file: FileNode) => void;
  onRename?: (file: FileNode) => void;
  onDelete?: (file: FileNode) => void;
  onShare?: (file: FileNode) => void;
  /** Favorites (kept on the phone, per person). Hidden when not given. */
  isFavorite?: boolean;
  favoriteBusy?: boolean;
  onToggleFavorite?: (file: FileNode) => void;
  /** The file's preview (see FilePreviewV2). Without it the panel shows the kind of file only. */
  preview?: React.ReactNode;
}

export const FileDetailsInspectorV2: React.FC<FileDetailsInspectorV2Props> = ({
  file,
  isOpen,
  onClose,
  onDownload,
  onRename,
  onDelete,
  onShare,
  isFavorite = false,
  favoriteBusy = false,
  onToggleFavorite,
  preview,
}) => {
  const { canRename, canDelete, canCreateShareLink } = usePermissions();

  if (!isOpen || !file) return null;

  const look = fileLook(file.name, file.isDirectory);

  const formattedSize = file.isDirectory ? 'Folder' : file.size
    ? formatSize(file.size)
    : '0 bytes';

  const modifiedDate = file.lastModified
    ? new Date(file.lastModified).toLocaleString(undefined, {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      })
    : 'Unknown';

  return (
    <div className="gs-fade-in gs-nav-ease fixed inset-0 top-16 left-0 z-50 flex justify-end bg-gs-overlay transition-all duration-200 lg:left-[var(--gs-nav-w,18rem)]">
      <aside className="gs-panel-in relative flex h-full w-full max-w-xl flex-col justify-between overflow-hidden border-l-2 border-gs-outline bg-gs-bg md:max-w-2xl">
        <header className="flex shrink-0 items-center gap-3 border-b-2 border-gs-outline bg-gs-surface px-5 py-3">
          <FileTile name={file.name} isDirectory={file.isDirectory} />
          <div className="min-w-0 flex-1">
            <h2 className="text-xl leading-6 font-bold text-gs-text">File details</h2>
            <span className="text-[13px] text-gs-text-2">From your phone</span>
          </div>
          <IconButton icon="x" label="Close file details" onClick={onClose} />
        </header>

        <div className="flex flex-1 flex-col gap-5 overflow-y-auto p-6">
          {preview ?? (
            <div className={`flex aspect-video w-full flex-col items-center justify-center gap-2 rounded-gs-card border-2 border-gs-outline text-gs-text ${look.tint}`}>
              <AppIcon name={look.icon} size={60} />
              <span className="font-headline text-sm font-semibold">{file.isDirectory ? 'Folder on phone' : `${fileLabel(file.name)} file`}</span>
            </div>
          )}

          <div className="flex items-center justify-between gap-3">
            <div className="min-w-0">
              <span className="block text-[13px] text-gs-text-2">Name</span>
              <h3 className="truncate text-lg font-semibold text-gs-text" title={file.name}>{file.name}</h3>
            </div>
            {canRename && onRename && <Button size="sm" icon="pencil" onClick={() => onRename(file)}>Rename</Button>}
          </div>

          <dl className="flex flex-col divide-y divide-gs-border rounded-gs-card border-2 border-gs-outline bg-gs-surface text-sm">
            {[['Where:', file.path], ['Size:', formattedSize], ['Changed:', modifiedDate]].map(([term, value]) => (
              <div key={term} className="flex justify-between gap-4 px-4 py-3">
                <dt className="shrink-0 text-gs-text-2">{term}</dt>
                <dd className="truncate font-medium tabular-nums text-gs-text" title={value}>{value}</dd>
              </div>
            ))}
          </dl>
        </div>

        <footer className="flex flex-wrap items-center justify-between gap-3 border-t-2 border-gs-outline bg-gs-surface p-4">
          <div className="flex flex-wrap items-center gap-2">
            {onToggleFavorite && (
              <button
                type="button"
                onClick={() => onToggleFavorite(file)}
                disabled={favoriteBusy}
                aria-pressed={isFavorite}
                className={`inline-flex h-11 items-center gap-2 rounded-gs-button border-2 border-gs-outline px-4 text-[15px] font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus disabled:cursor-not-allowed disabled:border-dashed disabled:border-gs-border-strong disabled:bg-gs-surface-3 disabled:text-gs-text-disabled ${
                  isFavorite ? 'bg-gs-tint-mustard text-gs-text' : 'bg-gs-surface text-gs-text hover:bg-gs-surface-2'}`}
              >
                <AppIcon name="star" size={18} className={isFavorite ? 'fill-gs-secondary' : undefined} />
                <span>{isFavorite ? 'Remove from favorites' : 'Add to favorites'}</span>
              </button>
            )}
            {canDelete && onDelete && <Button variant="quiet-destructive" onClick={() => onDelete(file)}>Delete</Button>}
            {canCreateShareLink && onShare && <Button onClick={() => onShare(file)}>Share</Button>}
          </div>
          <Button variant="primary" icon="download" onClick={() => onDownload(file)} className="mr-[3px]">{file.isDirectory ? 'Download (.zip)' : 'Download'}</Button>
        </footer>
      </aside>
    </div>
  );
};
