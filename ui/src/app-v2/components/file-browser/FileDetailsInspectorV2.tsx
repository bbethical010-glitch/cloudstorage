import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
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

  const ext = file.isDirectory ? 'FOLDER' : file.name.split('.').pop()?.toUpperCase() || 'FILE';
  const isVideo = ['MP4', 'MOV', 'WEBM', 'MKV'].includes(ext);
  const isImage = ['JPG', 'JPEG', 'PNG', 'WEBP', 'RAW', 'DNG', 'SVG'].includes(ext);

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
    <div className="gs-fade-in gs-nav-ease fixed inset-0 top-16 left-0 lg:left-[var(--gs-nav-w,18rem)] bg-gs-text/40 backdrop-blur-[2px] z-50 flex justify-end transition-all duration-200">
      <aside className="gs-panel-in relative w-full max-w-xl md:max-w-2xl h-full bg-gs-surface border-l border-gs-border flex flex-col justify-between overflow-hidden">
        {/* Top Title Banner */}
        <header className="bg-gs-primary-subtle px-5 py-3.5 border-b border-gs-border flex items-center justify-between shrink-0">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 bg-gs-text text-gs-bg border border-gs-border flex items-center justify-center">
              <AppIcon name={isVideo ? 'video' : isImage ? 'image' : 'file-text'} size={20} />
            </div>
            <div className="flex flex-col">
              <span className=" font-semibold text-sm md:text-base text-gs-text leading-none">
                File details
              </span>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <span className="px-2 py-0.5 bg-gs-text text-gs-bg text-xs font-bold border border-gs-border">
               From your phone
            </span>
            <button
              onClick={onClose}
              className="w-8 h-8 bg-gs-surface text-gs-text border border-gs-border flex items-center justify-center font-semibold text-sm hover:bg-gs-error-fill hover:text-gs-on-error transition-all"
              title="Close"
              aria-label="Close file details"
            >
              ✕
            </button>
          </div>
        </header>

        {/* Scrollable Content */}
        <div className="p-6 overflow-y-auto flex-1 flex flex-col gap-6">
          {/* Visual Media Preview Stage */}
          <div className="border border-gs-border bg-gs-surface p-2 flex flex-col gap-2">
            {preview ?? (
              <div className="relative w-full aspect-video border border-gs-border bg-gs-text overflow-hidden flex items-center justify-center">
                {isVideo || isImage ? (
                  <div className="w-full h-full flex flex-col items-center justify-center bg-gs-surface-3 relative">
                    <AppIcon name={isVideo ? 'film' : 'images'} size={60} className="text-gs-primary-text" />
                    {isVideo && (
                      <div className="absolute top-2 left-2 flex items-center gap-1.5">
                        <span className="px-2 py-0.5 bg-gs-primary-subtle text-gs-primary-text border border-gs-border text-xs font-semibold ">
                          {ext}
                        </span>
                      </div>
                    )}
                  </div>
                ) : (
                  <div className="w-full h-full flex flex-col items-center justify-center bg-gs-surface-2">
                    <AppIcon name="file-text" size={60} className="text-gs-text" />
                    <span className=" font-bold text-xs mt-2">{file.isDirectory ? 'Folder on phone' : `${ext} file`}</span>
                  </div>
                )}
              </div>
            )}

            <div className="px-2 py-1.5 bg-gs-surface-2 flex flex-wrap items-center justify-between text-xs font-bold text-gs-text">
              <span className="flex items-center gap-1">
                <AppIcon name="database" size={16} className="text-gs-info" />
                {formattedSize}
              </span>
            </div>
          </div>

          {/* Primary Identifier Banner */}
          <div className="bg-gs-surface-2 border border-gs-border p-3 flex items-center justify-between gap-3">
            <div className="min-w-0">
              <span className=" font-bold text-xs text-gs-text-2 block">Name</span>
              <h3 className=" font-semibold text-sm truncate text-gs-text" title={file.name}>
                {file.name}
              </h3>
            </div>
            {canRename && onRename && (
              <button
                onClick={() => onRename(file)}
                className="px-3 py-1 bg-gs-surface text-gs-text border border-gs-border text-xs font-bold hover:bg-gs-primary transition-colors shrink-0"
              >
                Rename
              </button>
            )}
          </div>

          {/* Metadata Specs Table */}
          <div className="border border-gs-border bg-gs-bg flex flex-col divide-y divide-gs-divider/20 text-xs font-body">
            <div className="flex justify-between p-3">
              <span className=" font-bold text-gs-text-2">Where:</span>
              <span className="font-mono text-gs-text font-semibold truncate max-w-[280px]">{file.path}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className=" font-bold text-gs-text-2">Size:</span>
              <span className=" font-bold text-gs-text">{formattedSize}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className=" font-bold text-gs-text-2">Changed:</span>
              <span className="font-body text-gs-text">{modifiedDate}</span>
            </div>
          </div>
        </div>

        {/* Action Bar Footer */}
        <footer className="p-4 bg-gs-surface-2 border-t border-gs-border flex items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2">
            {onToggleFavorite && (
              <button
                onClick={() => onToggleFavorite(file)}
                disabled={favoriteBusy}
                aria-pressed={isFavorite}
                className="flex items-center gap-1.5 px-4 py-2 bg-gs-surface text-gs-text border border-gs-border text-xs font-bold hover:bg-gs-surface-2 transition-all disabled:cursor-not-allowed disabled:text-gs-text-disabled"
              >
                <AppIcon name="star" size={16} className={isFavorite ? 'text-gs-warning fill-gs-secondary' : undefined} />
                <span>{isFavorite ? 'Remove from favorites' : 'Add to favorites'}</span>
              </button>
            )}
            {canDelete && onDelete && (
              <button
                onClick={() => onDelete(file)}
                className="px-4 py-2 bg-gs-error-fill text-gs-on-error border border-gs-border text-xs font-bold hover:bg-gs-error-fill transition-all"
              >
                Delete
              </button>
            )}
            {canCreateShareLink && onShare && (
              <button
                onClick={() => onShare(file)}
                className="px-4 py-2 bg-gs-surface text-gs-text border border-gs-border text-xs font-bold hover:bg-gs-primary transition-all"
              >
                Share
              </button>
            )}
          </div>
          <button
            onClick={() => onDownload(file)}
            className="flex items-center gap-1.5 px-5 py-2 bg-gs-primary text-gs-on-primary border border-gs-border text-xs font-semibold hover:bg-gs-text hover:text-gs-bg transition-all"
          >
            <AppIcon name="download" size={18} />
            <span>{file.isDirectory ? 'Download (.zip)' : 'Download'}</span>
          </button>
        </footer>
      </aside>
    </div>
  );
};
