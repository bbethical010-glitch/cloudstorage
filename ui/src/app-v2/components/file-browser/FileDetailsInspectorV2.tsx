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
    <div className="fixed inset-0 top-16 left-0 lg:left-72 bg-primary/40 backdrop-blur-[2px] z-50 flex justify-end transition-all duration-200">
      <aside className="relative w-full max-w-xl md:max-w-2xl h-full bg-surface-bright border-l-2 border-primary shadow-[-8px_0px_0px_#1a1a1a] flex flex-col justify-between overflow-hidden animate-in slide-in-from-right duration-200">
        {/* Top Title Banner */}
        <header className="bg-primary-container px-5 py-3.5 border-b-2 border-primary flex items-center justify-between shrink-0 shadow-[0_2px_0_#1a1a1a]">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 bg-primary text-primary-container border-2 border-primary flex items-center justify-center shadow-[2px_2px_0px_#1a1a1a]">
              <span className="material-symbols-outlined text-[20px]">
                {isVideo ? 'videocam' : isImage ? 'image' : 'description'}
              </span>
            </div>
            <div className="flex flex-col">
              <span className="font-headline font-extrabold text-sm md:text-base uppercase tracking-tight text-on-primary-container leading-none">
                File Inspector &amp; Metadata
              </span>
              <span className="font-headline text-[10px] font-bold text-on-primary-container/80 tracking-widest uppercase">
                 Host metadata
              </span>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <span className="px-2 py-0.5 bg-primary text-on-primary font-headline text-[10px] font-bold uppercase tracking-wider border border-primary">
               Metadata reported
            </span>
            <button
              onClick={onClose}
              className="w-8 h-8 bg-surface-bright text-primary border-2 border-primary flex items-center justify-center font-headline font-black text-sm uppercase hover:bg-secondary hover:text-surface transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a]"
              title="Close"
            >
              ✕
            </button>
          </div>
        </header>

        {/* Scrollable Content */}
        <div className="p-6 overflow-y-auto flex-1 flex flex-col gap-6">
          {/* Visual Media Preview Stage */}
          <div className="border-2 border-primary bg-surface-container-lowest p-2 shadow-[4px_4px_0px_#1a1a1a] flex flex-col gap-2">
            <div className="relative w-full aspect-video border-2 border-primary bg-primary overflow-hidden flex items-center justify-center">
              {isVideo || isImage ? (
                <div className="w-full h-full flex flex-col items-center justify-center bg-surface-container-high relative">
                  <span className="material-symbols-outlined text-6xl text-secondary">
                    {isVideo ? 'movie' : 'photo_library'}
                  </span>
                  {isVideo && (
                    <div className="absolute top-2 left-2 flex items-center gap-1.5">
                      <span className="px-2 py-0.5 bg-secondary text-surface border-2 border-primary font-headline text-[10px] font-extrabold tracking-wider uppercase shadow-[2px_2px_0px_#1a1a1a]">
                        HD Stream
                      </span>
                      <span className="px-2 py-0.5 bg-primary-container text-on-primary-container border-2 border-primary font-headline text-[10px] font-extrabold uppercase shadow-[2px_2px_0px_#1a1a1a]">
                        {ext}
                      </span>
                    </div>
                  )}
                </div>
              ) : (
                <div className="w-full h-full flex flex-col items-center justify-center bg-surface-container-low">
                  <span className="material-symbols-outlined text-6xl text-primary">description</span>
                  <span className="font-headline font-bold text-xs uppercase mt-2">{file.isDirectory ? 'Folder on phone' : `${ext} Document`}</span>
                </div>
              )}
            </div>

            <div className="px-2 py-1.5 bg-surface-container flex flex-wrap items-center justify-between text-[11px] font-headline font-bold uppercase text-on-surface">
              <span className="flex items-center gap-1">
                <span className="material-symbols-outlined text-[16px] text-tertiary">storage</span>
                {formattedSize}
              </span>
              <span className="flex items-center gap-1">
                <span className="material-symbols-outlined text-[16px] text-secondary">verified</span>
                 Transport not reported
              </span>
            </div>
          </div>

          {/* Primary Identifier Banner */}
          <div className="bg-surface-container-low border-2 border-primary p-3 shadow-[4px_4px_0px_#1a1a1a] flex items-center justify-between gap-3">
            <div className="min-w-0">
              <span className="font-headline font-bold text-[10px] uppercase text-on-surface-variant block">Filename</span>
              <h3 className="font-headline font-extrabold text-sm uppercase truncate text-on-surface" title={file.name}>
                {file.name}
              </h3>
            </div>
            {canRename && onRename && (
              <button
                onClick={() => onRename(file)}
                className="px-3 py-1 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase hover:bg-primary-container transition-colors shadow-[2px_2px_0px_#1a1a1a] shrink-0"
              >
                Rename
              </button>
            )}
          </div>

          {/* Metadata Specs Table */}
          <div className="border-2 border-primary bg-surface shadow-[3px_3px_0px_#1a1a1a] flex flex-col divide-y divide-primary/20 text-xs font-body">
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-on-surface-variant">Full Phone Path:</span>
              <span className="font-mono text-primary font-semibold truncate max-w-[280px]">{file.path}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-on-surface-variant">File Size:</span>
              <span className="font-headline font-bold text-on-surface">{formattedSize}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-on-surface-variant">Last Modified:</span>
              <span className="font-body text-on-surface">{modifiedDate}</span>
            </div>
            <div className="flex justify-between p-3">
              <span className="font-headline font-bold uppercase text-on-surface-variant">Direct Channel:</span>
               <span className="font-headline font-bold text-on-surface-variant uppercase">Not reported</span>
            </div>
          </div>
        </div>

        {/* Action Bar Footer */}
        <footer className="p-4 bg-surface-container border-t-2 border-primary flex items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            {canDelete && onDelete && (
              <button
                onClick={() => onDelete(file)}
                className="px-4 py-2 bg-secondary text-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-error transition-all shadow-[2px_2px_0px_#1a1a1a]"
              >
                Delete
              </button>
            )}
            {canCreateShareLink && onShare && (
              <button
                onClick={() => onShare(file)}
                className="px-4 py-2 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary-container transition-all shadow-[2px_2px_0px_#1a1a1a]"
              >
                Share
              </button>
            )}
          </div>
          <button
            onClick={() => onDownload(file)}
            className="flex items-center gap-1.5 px-5 py-2 bg-primary-container text-on-primary-container border-2 border-primary font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-primary hover:text-on-primary transition-all shadow-[4px_4px_0px_#1a1a1a]"
          >
            <span className="material-symbols-outlined text-[18px]">download</span>
            <span>{file.isDirectory ? 'Download (.zip)' : 'Download'}</span>
          </button>
        </footer>
      </aside>
    </div>
  );
};
