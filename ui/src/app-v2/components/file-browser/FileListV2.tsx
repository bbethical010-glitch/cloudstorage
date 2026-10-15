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
      <div className="flex items-center justify-between border-b-2 border-primary pb-2">
        <div className="flex items-center gap-2">
          <span className="font-headline font-extrabold text-sm uppercase tracking-tight">
            Files ({files.length})
          </span>
          <span className="text-xs font-body text-on-surface-variant">Phone Direct Storage</span>
        </div>
        <div className="flex items-center gap-4 text-xs font-headline font-bold uppercase text-on-surface-variant">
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

            let typeBg = 'bg-primary-container text-on-primary-container';
            if (['PDF', 'DOC', 'DOCX'].includes(ext)) typeBg = 'bg-error-container text-error';
            else if (['JPG', 'JPEG', 'PNG', 'WEBP', 'RAW', 'DNG'].includes(ext)) typeBg = 'bg-tertiary-container text-tertiary';
            else if (['MP4', 'MOV', 'MKV'].includes(ext)) typeBg = 'bg-secondary text-surface';
            else if (['ZIP', 'TAR', 'GZ', 'TGZ'].includes(ext)) typeBg = 'bg-surface-container-high text-on-surface';
            else if (['SVG', 'AI', 'PSD'].includes(ext)) typeBg = 'bg-primary-fixed text-primary';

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
                className={`border-2 border-primary p-3 transition-all flex flex-col justify-between group cursor-pointer relative ${
                  isSelected
                    ? 'bg-surface-bright ring-2 ring-primary shadow-[5px_5px_0px_#ffcc00]'
                    : 'bg-surface shadow-[3px_3px_0px_#1a1a1a] hover:-translate-x-0.5 hover:-translate-y-0.5 hover:shadow-[5px_5px_0px_#1a1a1a]'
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
                      className={`w-6 h-6 border-2 border-primary flex items-center justify-center shadow-[1px_1px_0px_#1a1a1a] transition-colors ${
                        isSelected ? 'bg-primary-container' : 'bg-surface-bright hover:bg-surface-container'
                      }`}
                    >
                      {isSelected && (
                        <span className="material-symbols-outlined text-[18px] text-on-primary-container font-bold">
                          check
                        </span>
                      )}
                    </div>
                    <div className={`w-10 h-10 border-2 border-primary flex items-center justify-center font-headline font-bold text-xs shadow-[2px_2px_0px_#1a1a1a] ${typeBg}`}>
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
                      className="p-1 bg-surface-bright border border-primary hover:bg-primary-container transition-colors"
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
                      className="p-1 bg-surface-bright border border-primary hover:bg-primary-container transition-colors"
                      title="Inspector & Details"
                    >
                      <span className="material-symbols-outlined text-[16px]">more_horiz</span>
                    </button>
                  </div>
                </div>

                {/* Bottom Row: Filename & Specs */}
                <div className="mt-4">
                  <span
                    className="font-headline font-bold text-xs uppercase truncate block group-hover:text-tertiary transition-colors"
                    title={file.name}
                  >
                    {file.name}
                  </span>
                  <div className="flex items-center justify-between text-[11px] font-body text-on-surface-variant mt-1">
                    <span>{modifiedDate}</span>
                    <span className="font-headline font-semibold text-on-surface">{formattedSize}</span>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        /* List Mode Table */
        <div className="border-2 border-primary bg-surface shadow-[4px_4px_0px_#1a1a1a] overflow-hidden">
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
                className={`flex items-center justify-between p-3 border-b border-primary/20 hover:bg-surface-bright cursor-pointer transition-colors ${
                  isSelected ? 'bg-primary-container/20 font-bold' : ''
                }`}
              >
                <div className="flex items-center gap-3 min-w-0">
                  <div
                    onClick={(e) => {
                      e.stopPropagation();
                      onToggleSelect(file.id);
                    }}
                    className={`w-5 h-5 border-2 border-primary flex items-center justify-center shrink-0 ${
                      isSelected ? 'bg-primary-container' : 'bg-surface-bright'
                    }`}
                  >
                    {isSelected && (
                      <span className="material-symbols-outlined text-[16px] text-on-primary-container font-bold">
                        check
                      </span>
                    )}
                  </div>
                  <span className="px-1.5 py-0.5 text-[10px] font-headline font-bold uppercase border border-primary bg-surface-container-high shrink-0">
                    {ext.slice(0, 4)}
                  </span>
                  <span className="font-headline text-xs uppercase truncate max-w-md group-hover:text-tertiary">
                    {file.name}
                  </span>
                </div>

                <div className="flex items-center gap-6 text-xs text-on-surface-variant font-headline">
                  <span className="hidden sm:inline">{modifiedDate}</span>
                  <span className="w-20 text-right font-semibold text-on-surface">{formattedSize}</span>
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      onDownloadItem(file);
                    }}
                    className="p-1 border border-primary hover:bg-primary-container transition-colors"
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
