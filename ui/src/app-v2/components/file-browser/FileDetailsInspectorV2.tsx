import React from 'react';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface FileDetailsInspectorV2Props {
  file: FileNode | null;
  isOpen: boolean;
  onClose: () => void;
  onDownload: (file: FileNode) => void;
  onRename?: (file: FileNode) => void;
  onDelete?: (file: FileNode) => void;
  onShare?: (file: FileNode) => void;
}

export const FileDetailsInspectorV2: React.FC<FileDetailsInspectorV2Props> = ({
  file,
  isOpen,
  onClose,
  onDownload,
  onRename,
  onDelete,
  onShare,
}) => {
  const { canRename, canDelete, canCreateShareLink } = usePermissions();

  if (!isOpen || !file) return null;

  const ext = file.isDirectory ? 'FOLDER' : file.name.split('.').pop()?.toUpperCase() || 'FILE';
  const isVideo = ['MP4', 'MOV', 'WEBM', 'MKV'].includes(ext);
  const isImage = ['JPG', 'JPEG', 'PNG', 'WEBP', 'RAW', 'DNG', 'SVG'].includes(ext);

  const formattedSize = file.isDirectory ? 'Folder' : file.size
    ? file.size > 1e9
      ? `${(file.size / 1e9).toFixed(2)} GB`
      : `${(file.size / (1024 * 1024)).toFixed(1)} MB`
    : '0 MB';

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
    <div className="fixed inset-0 top-16 left-0 lg:left-72 bg-gs-text/40 backdrop-blur-[2px] z-50 flex justify-end transition-all duration-200">
      <aside className="relative w-full max-w-xl md:max-w-2xl h-full bg-gs-surface border-l-2 border-gs-border flex flex-col justify-between overflow-hidden animate-in slide-in-from-right duration-200">
        {/* Top Title Banner */}
        <header className="bg-gs-primary-subtle px-5 py-3.5 border-b-2 border-gs-border flex items-center justify-between shrink-0">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 bg-gs-text text-gs-bg border-2 border-gs-border flex items-center justify-center">
              <span className="material-symbols-outlined text-[20px]">
                {isVideo ? 'videocam' : isImage ? 'image' : 'description'}
              </span>
            </div>
            <div className="flex flex-col">
              <span className="font-headline font-extrabold text-sm md:text-base uppercase tracking-tight text-gs-text leading-none">
                File Inspector &amp; Metadata
              </span>
              <span className="font-headline text-[10px] font-bold text-gs-text/80 tracking-widest uppercase">
                 Host metadata
              </span>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <span className="px-2 py-0.5 bg-gs-text text-gs-bg font-headline text-[10px] font-bold uppercase tracking-wider border border-gs-border">
               Metadata reported
            </span>
            <button
              onClick={onClose}
              className="w-8 h-8 bg-gs-surface text-gs-text border-2 border-gs-border flex items-center justify-center font-headline font-black text-sm uppercase hover:bg-gs-error-fill hover:text-gs-on-error transition-all"
              title="Close"
            >
              ✕
            </button>
          </div>
        </header>

        {/* Scrollable Content */}
        <div className="p-6 overflow-y-auto flex-1 flex flex-col gap-6">
          {/* Visual Media Preview Stage */}
          <div className="border-2 border-gs-border bg-gs-surface p-2 flex flex-col gap-2">
            <div className="relative w-full aspect-video border-2 border-gs-border bg-gs-text overflow-hidden flex items-center justify-center">
              {isVideo || isImage ? (
                <div className="w-full h-full flex flex-col items-center justify-center bg-gs-surface-3 relative">
                  <span className="material-symbols-outlined text-6xl text-gs-primary-text">
                    {isVideo ? 'movie' : 'photo_library'}
                  </span>
                  {isVideo && (
                    <div className="absolute top-2 left-2 flex items-center gap-1.5">
                      <span className="px-2 py-0.5 bg-gs-error-bg text-gs-error border-2 border-gs-border font-headline text-[10px] font-extrabold tracking-wider uppercase">
                        HD Stream
                      </span>
                      <span className="px-2 py-0.5 bg-gs-primary-subtle text-gs-primary-text border-2 border-gs-border font-headline text-[10px] font-extrabold uppercase">
                        {ext}
                      </span>
                    </div>
                  )}
                </div>
              ) : (
                <div className="w-full h-full flex flex-col items-center justify-center bg-gs-surface-2">
                  <span className="material-symbols-outlined text-6xl text-gs-text">description</span>
                  <span className="font-headline font-bold text-xs uppercase mt-2">{file.isDirectory ? 'Folder on phone' : `${ext} Document`}</span>
                </div>
              )}
            </div>

            <div className="px-2 py-1.5 bg-gs-surface-2 flex flex-wrap items-center justify-between text-[11px] font-headline font-bold uppercase text-gs-text">
              <span className="flex items-center gap-1">
                <span className="material-symbols-outlined text-[16px] text-gs-info">storage</span>
                {formattedSize}
              </span>
              <span className="flex items-center gap-1">
                <span className="material-symbols-outlined text-[16px] text-gs-primary-text">verified</span>
                 Transport not reported
              </span>
            </div>
          </div>

          {/* Primary Identifier Banner */}
          <div className="bg-gs-surface-2 border-2 border-gs-border p-3 flex items-center justify-between gap-3">
            <div className="min-w-0">
              <span className="font-headline font-bold text-[10px] uppercase text-gs-text-2 block">Filename</span>
              <h3 className="font-headline font-extrabold text-sm uppercase truncate text-gs-text" title={file.name}>
                {file.name}
              </h3>
            </div>
            {canRename && onRename && (
              <button
                onClick={() => onRename(file)}
                className="px-3 py-1 bg-gs-surface text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase hover:bg-gs-primary transition-colors shrink-0"
              >
                Rename
              </button>
            )}
          </div>

          {/* Metadata Specs Table */}
          <div className="border-2 border-gs-border bg-gs-bg flex flex-col divide-y divide-gs-divider/20 text-xs font-body">
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-gs-text-2">Full Phone Path:</span>
              <span className="font-mono text-gs-text font-semibold truncate max-w-[280px]">{file.path}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-gs-text-2">File Size:</span>
              <span className="font-headline font-bold text-gs-text">{formattedSize}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-gs-text-2">Last Modified:</span>
              <span className="font-body text-gs-text">{modifiedDate}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-gs-text-2">Direct Channel:</span>
               <span className="font-headline font-bold text-gs-text-2 uppercase">Not reported</span>
            </div>
          </div>
        </div>

        {/* Action Bar Footer */}
        <footer className="p-4 bg-gs-surface-2 border-t-2 border-gs-border flex items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            {canDelete && onDelete && (
              <button
                onClick={() => onDelete(file)}
                className="px-4 py-2 bg-gs-error-fill text-gs-on-error border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-error-fill transition-all"
              >
                Delete
              </button>
            )}
            {canCreateShareLink && onShare && (
              <button
                onClick={() => onShare(file)}
                className="px-4 py-2 bg-gs-surface text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-primary transition-all"
              >
                Share
              </button>
            )}
          </div>
          <button
            onClick={() => onDownload(file)}
            className="flex items-center gap-1.5 px-5 py-2 bg-gs-primary text-gs-on-primary border-2 border-gs-border font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-gs-text hover:text-gs-bg transition-all"
          >
            <span className="material-symbols-outlined text-[18px]">download</span>
            <span>{file.isDirectory ? 'Download (.zip)' : 'Download'}</span>
          </button>
        </footer>
      </aside>
    </div>
  );
};
