import React from 'react';
import { useRenderLimit } from '../../lib/useRenderLimit';
import { Button, IconButton } from '../../components/ui/controls';
import { FileTile, SelectBox } from '../../components/ui/FileTile';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { formatSize } from '../../lib/formatSize';
import { cardGrid, FileCardV2, shortDate } from './FileCardV2';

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
      <h2 className="text-xl font-semibold text-gs-text">
        Files <span className="font-medium tabular-nums text-gs-text-2">({files.length})</span>
      </h2>

      {viewMode === 'grid' ? (
        <div className={cardGrid}>
          {files.slice(0, steps.limit).map((file) => (
            <FileCardV2 key={file.id} file={file} selected={selectedIds.has(file.id)} onToggleSelect={onToggleSelect} onOpen={onOpenInspector} onDownload={onDownloadItem} />
          ))}
        </div>
      ) : (
        <div className="overflow-hidden rounded-gs-card border-2 border-gs-outline bg-gs-surface">
          <div aria-hidden="true" className="flex items-center gap-3 border-b-2 border-gs-outline bg-gs-surface-2 py-2 pr-16 pl-[104px] font-headline text-[13px] font-semibold text-gs-text">
            <span className="flex-1">Name</span>
            <span className="hidden w-28 sm:inline">Changed</span>
            <span className="w-20 text-right">Size</span>
          </div>
          {files.slice(0, steps.limit).map((file) => {
            const isSelected = selectedIds.has(file.id);
            return (
              <div
                key={file.id}
                onClick={() => onOpenInspector(file)}
                className={`flex cursor-pointer items-center gap-3 border-b border-gs-border py-2.5 pr-3 pl-4 text-sm last:border-b-0 ${isSelected ? 'bg-gs-tint-mustard' : 'hover:bg-gs-surface-2'}`}
              >
                <SelectBox selected={isSelected} name={file.name} onToggle={() => onToggleSelect(file.id)} />
                <FileTile name={file.name} />
                <span title={file.name} className="min-w-0 flex-1 truncate font-headline text-[15px] font-semibold text-gs-text">{file.name}</span>
                <span className="hidden w-28 tabular-nums text-gs-text-2 sm:inline">{shortDate(file.lastModified) || '—'}</span>
                <span className="w-20 shrink-0 text-right tabular-nums text-gs-text">{file.size ? formatSize(file.size) : '—'}</span>
                <IconButton icon="download" label={`Download ${file.name}`} onClick={(e) => { e.stopPropagation(); onDownloadItem(file); }} />
              </div>
            );
          })}
        </div>
      )}
      {steps.hidden > 0 && (
        <div ref={steps.sentinel} className="flex justify-center py-2">
          <Button size="sm" variant="secondary" onClick={steps.more}>Show more ({steps.hidden.toLocaleString()} more files)</Button>
        </div>
      )}
    </section>
  );
};
