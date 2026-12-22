import React from 'react';
import { useRenderLimit } from '../../lib/useRenderLimit';
import { AppIcon } from '../../components/ui/AppIcon';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { formatSize } from '../../lib/formatSize';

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
  const steps = useRenderLimit(files.length);
  if (files.length === 0) return null;

  return (
    <section className="flex flex-col gap-3">
      {/* Header Info */}
      <div className="flex items-center justify-between border-b border-gs-border pb-2">
        <div className="flex items-center gap-2">
          <span className=" font-semibold text-sm ">
            Files ({files.length})
          </span>
          <span className="text-xs font-body text-gs-text-2">On your drive</span>
        </div>
        <div className="flex items-center gap-4 text-xs font-bold text-gs-text-2">
          <span className="hidden sm:inline">Name</span>
          <span className="hidden md:inline">Changed</span>
          <span className="hidden lg:inline">Size</span>
        </div>
      </div>

      {viewMode === 'grid' ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {files.slice(0, steps.limit).map((file) => {
            const isSelected = selectedIds.has(file.id);
            const ext = file.name.split('.').pop()?.toUpperCase() || 'FILE';

            let typeBg = 'bg-gs-primary-subtle text-gs-primary-text';
            if (['PDF', 'DOC', 'DOCX'].includes(ext)) typeBg = 'bg-gs-error-bg text-gs-error';
            else if (['JPG', 'JPEG', 'PNG', 'WEBP', 'RAW', 'DNG'].includes(ext)) typeBg = 'bg-gs-info-bg text-gs-info';
            else if (['MP4', 'MOV', 'MKV'].includes(ext)) typeBg = 'bg-gs-error-bg text-gs-error';
            else if (['ZIP', 'TAR', 'GZ', 'TGZ'].includes(ext)) typeBg = 'bg-gs-surface-3 text-gs-text';
            else if (['SVG', 'AI', 'PSD'].includes(ext)) typeBg = 'bg-gs-primary-subtle text-gs-text';

            const formattedSize = file.size
              ? formatSize(file.size)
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
                        <AppIcon name="check" size={18} className="text-gs-text font-bold" />
                      )}
                    </div>
                    <div className={`w-10 h-10 border border-gs-border flex items-center justify-center font-bold text-xs ${typeBg}`}>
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
                      title="Download"
                    >
                      <AppIcon name="download" size={16} />
                    </button>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        onOpenInspector(file);
                      }}
                      className="p-1 bg-gs-surface border border-gs-border hover:bg-gs-primary transition-colors"
                      title="Details"
                    >
                      <AppIcon name="ellipsis" size={16} />
                    </button>
                  </div>
                </div>

                {/* Bottom Row: Filename & Specs */}
                <div className="mt-4">
                  <span
                    className=" font-bold text-xs truncate block group-hover:text-gs-info transition-colors"
                    title={file.name}
                  >
                    {file.name}
                  </span>
                  <div className="flex items-center justify-between text-xs font-body text-gs-text-2 mt-1">
                    <span>{modifiedDate}</span>
                    <span className=" font-semibold text-gs-text">{formattedSize}</span>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        /* List Mode Table */
        <div className="border border-gs-border bg-gs-bg overflow-hidden">
          {files.slice(0, steps.limit).map((file) => {
            const isSelected = selectedIds.has(file.id);
            const ext = file.name.split('.').pop()?.toUpperCase() || 'FILE';

            const formattedSize = file.size
              ? formatSize(file.size)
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
                      <AppIcon name="check" size={16} className="text-gs-text font-bold" />
                    )}
                  </div>
                  <span className="px-1.5 py-0.5 text-xs font-bold border border-gs-border bg-gs-surface-3 shrink-0">
                    {ext.slice(0, 4)}
                  </span>
                  <span className=" text-xs truncate max-w-md group-hover:text-gs-info">
                    {file.name}
                  </span>
                </div>

                <div className="flex items-center gap-6 text-xs text-gs-text-2 ">
                  <span className="hidden sm:inline">{modifiedDate}</span>
                  <span className="w-20 text-right font-semibold text-gs-text">{formattedSize}</span>
                  <button
                    type="button"
                    aria-label={`Download ${file.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      onDownloadItem(file);
                    }}
                    className="p-1 border border-gs-border hover:bg-gs-primary transition-colors"
                  >
                    <AppIcon name="download" size={16} />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}
      {steps.hidden > 0 && (
        <div ref={steps.sentinel} className="flex justify-center py-2">
          <button type="button" onClick={steps.more} className="rounded-gs-button border border-gs-control-border bg-gs-surface px-3 py-1.5 text-xs font-semibold text-gs-text hover:bg-gs-surface-2">
            Show more ({steps.hidden.toLocaleString()} more files)
          </button>
        </div>
      )}
    </section>
  );
};
