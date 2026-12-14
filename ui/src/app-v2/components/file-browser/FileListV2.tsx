import React from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface FileListV2Props {
  files: FileNode[];
  viewMode: 'grid' | 'list';
  selectedIds: Set<string>;
  onToggleSelect: (id: string) => void;
  onDownloadItem: (item: FileNode) => void;
  onOpenInspector: (item: FileNode) => void;
}

export const FileListV2: React.FC<FileListV2Props> = ({
  files,
  viewMode,
  selectedIds,
  onToggleSelect,
  onDownloadItem,
  onOpenInspector,
}) => {
  if (files.length === 0) return null;

  return (
    <section className="flex flex-col gap-3">
      {/* Header Info */}
      <div className="flex items-center justify-between border-b-2 border-gs-border pb-2">
        <div className="flex items-center gap-2">
          <span className="font-headline font-extrabold text-sm uppercase tracking-tight">
            Files ({files.length})
          </span>
          <span className="text-xs font-body text-gs-text-2">Phone Direct Storage</span>
        </div>
        <div className="flex items-center gap-4 text-xs font-headline font-bold uppercase text-gs-text-2">
          <span className="hidden sm:inline">Name</span>
          <span className="hidden md:inline">Last Modified</span>
          <span className="hidden lg:inline">Size</span>
        </div>
      </div>

      {viewMode === 'grid' ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {files.map((file) => {
            const isSelected = selectedIds.has(file.id);
            const ext = file.name.split('.').pop()?.toUpperCase() || 'FILE';

            let typeBg = 'bg-gs-primary-subtle text-gs-primary-text';
            if (['PDF', 'DOC', 'DOCX'].includes(ext)) typeBg = 'bg-gs-error-bg text-gs-error';
            else if (['JPG', 'JPEG', 'PNG', 'WEBP', 'RAW', 'DNG'].includes(ext)) typeBg = 'bg-gs-info-bg text-gs-info';
            else if (['MP4', 'MOV', 'MKV'].includes(ext)) typeBg = 'bg-gs-error-bg text-gs-error';
            else if (['ZIP', 'TAR', 'GZ', 'TGZ'].includes(ext)) typeBg = 'bg-gs-surface-3 text-gs-text';
            else if (['SVG', 'AI', 'PSD'].includes(ext)) typeBg = 'bg-gs-primary-subtle text-gs-text';

            const formattedSize = file.size
              ? file.size > 1e9
                ? `${(file.size / 1e9).toFixed(1)} GB`
                : `${(file.size / (1024 * 1024)).toFixed(1)} MB`
              : '--';

            const modifiedDate = file.lastModified
              ? new Date(file.lastModified).toLocaleDateString(undefined, {
                  month: 'short',
                  day: 'numeric',
                })
              : 'Recent';

            return (
              <div
                key={file.id}
                onClick={() => onOpenInspector(file)}
                className={`border-2 border-gs-border p-3 transition-all flex flex-col justify-between group cursor-pointer relative ${
                  isSelected
                    ? 'bg-gs-surface ring-2 ring-gs-focus '
                    : 'bg-gs-bg '
                }`}
              >
                {/* Top Row: Select Checkbox / Type Badge & Hover Actions */}
                <div className="flex items-start justify-between">
                  <div className="flex items-center gap-2">
                    <div
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleSelect(file.id);
                      }}
                      className={`w-6 h-6 border-2 border-gs-border flex items-center justify-center transition-colors ${
                        isSelected ? 'bg-gs-primary-subtle' : 'bg-gs-surface hover:bg-gs-surface-2'
                      }`}
                    >
                      {isSelected && (
                        <span className="material-symbols-outlined text-[18px] text-gs-text font-bold">
                          check
                        </span>
                      )}
                    </div>
                    <div className={`w-10 h-10 border-2 border-gs-border flex items-center justify-center font-headline font-bold text-xs ${typeBg}`}>
                      {ext.slice(0, 4)}
                    </div>
                  </div>

                  {/* Actions Bar */}
                  <div className="flex items-center opacity-0 group-hover:opacity-100 transition-opacity gap-1">
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        onDownloadItem(file);
                      }}
                      className="p-1 bg-gs-surface border border-gs-border hover:bg-gs-primary transition-colors"
                      title="Download File"
                    >
                      <span className="material-symbols-outlined text-[16px]">download</span>
                    </button>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        onOpenInspector(file);
                      }}
                      className="p-1 bg-gs-surface border border-gs-border hover:bg-gs-primary transition-colors"
                      title="Inspector & Details"
                    >
                      <span className="material-symbols-outlined text-[16px]">more_horiz</span>
                    </button>
                  </div>
                </div>

                {/* Bottom Row: Filename & Specs */}
                <div className="mt-4">
                  <span
                    className="font-headline font-bold text-xs uppercase truncate block group-hover:text-gs-info transition-colors"
                    title={file.name}
                  >
                    {file.name}
                  </span>
                  <div className="flex items-center justify-between text-[11px] font-body text-gs-text-2 mt-1">
                    <span>{modifiedDate}</span>
                    <span className="font-headline font-semibold text-gs-text">{formattedSize}</span>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        /* List Mode Table */
        <div className="border-2 border-gs-border bg-gs-bg overflow-hidden">
          {files.map((file) => {
            const isSelected = selectedIds.has(file.id);
            const ext = file.name.split('.').pop()?.toUpperCase() || 'FILE';

            const formattedSize = file.size
              ? file.size > 1e9
                ? `${(file.size / 1e9).toFixed(1)} GB`
                : `${(file.size / (1024 * 1024)).toFixed(1)} MB`
              : '--';

            const modifiedDate = file.lastModified
              ? new Date(file.lastModified).toLocaleDateString(undefined, {
                  month: 'short',
                  day: 'numeric',
                  year: 'numeric',
                })
              : 'Recent';

            return (
              <div
                key={file.id}
                onClick={() => onOpenInspector(file)}
                className={`flex items-center justify-between p-3 border-b border-gs-border/20 hover:bg-gs-surface cursor-pointer transition-colors ${
                  isSelected ? 'bg-gs-primary-subtle/20 font-bold' : ''
                }`}
              >
                <div className="flex items-center gap-3 min-w-0">
                  <div
                    onClick={(e) => {
                      e.stopPropagation();
                      onToggleSelect(file.id);
                    }}
                    className={`w-5 h-5 border-2 border-gs-border flex items-center justify-center shrink-0 ${
                      isSelected ? 'bg-gs-primary-subtle' : 'bg-gs-surface'
                    }`}
                  >
                    {isSelected && (
                      <span className="material-symbols-outlined text-[16px] text-gs-text font-bold">
                        check
                      </span>
                    )}
                  </div>
                  <span className="px-1.5 py-0.5 text-[10px] font-headline font-bold uppercase border border-gs-border bg-gs-surface-3 shrink-0">
                    {ext.slice(0, 4)}
                  </span>
                  <span className="font-headline text-xs uppercase truncate max-w-md group-hover:text-gs-info">
                    {file.name}
                  </span>
                </div>

                <div className="flex items-center gap-6 text-xs text-gs-text-2 font-headline">
                  <span className="hidden sm:inline">{modifiedDate}</span>
                  <span className="w-20 text-right font-semibold text-gs-text">{formattedSize}</span>
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      onDownloadItem(file);
                    }}
                    className="p-1 border border-gs-border hover:bg-gs-primary transition-colors"
                  >
                    <span className="material-symbols-outlined text-[16px]">download</span>
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </section>
  );
};
