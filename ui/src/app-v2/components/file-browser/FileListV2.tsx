import React from 'react';
import { Button, IconButton } from '../../components/ui/controls';
import { FilePictureTile, SelectBox } from '../../components/ui/FileTile';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { formatSize } from '../../lib/formatSize';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { useHold, type PickKeys } from '../../lib/pick';
import { cardGrid, FileCardV2, shortDate, type PickProps } from './FileCardV2';

interface FileListV2Props extends PickProps {
  /** The files on this page. */
  files: FileNode[];
  /** How many files there are on all pages. */
  total: number;
  /** Given on pages without the folder section, which otherwise holds "New folder". */
  onCreateFolderClick?: () => void;
  viewMode: 'grid' | 'list';
  selectedIds: Set<string>;
  selecting?: boolean;
  onActivate: (file: FileNode, keys: PickKeys) => void;
  onDownloadItem: (item: FileNode) => void;
  onOpenInspector: (item: FileNode) => void;
}

export const FileListV2: React.FC<FileListV2Props> = ({
  files,
  total,
  onCreateFolderClick,
  viewMode,
  selectedIds,
  selecting,
  onToggleSelect,
  onHold,
  onActivate,
  onDownloadItem,
  onOpenInspector,
}) => {
  const { canCreateFolder } = usePermissions();
  if (files.length === 0) return null;

  return (
    <section className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-xl font-semibold text-gs-text">
          Files <span className="font-medium tabular-nums text-gs-text-2">({total})</span>
        </h2>
        {canCreateFolder && onCreateFolderClick && (
          <Button size="sm" variant="secondary" icon="folder-plus" onClick={onCreateFolderClick}>New folder</Button>
        )}
      </div>

      {viewMode === 'grid' ? (
        <div className={cardGrid}>
          {files.map((file) => (
            <FileCardV2 key={file.id} file={file} selected={selectedIds.has(file.id)} selecting={selecting}
              onToggleSelect={onToggleSelect} onHold={onHold} onActivate={onActivate} onDetails={onOpenInspector} onDownload={onDownloadItem} />
          ))}
        </div>
      ) : (
        <div className="overflow-hidden rounded-gs-card border-2 border-gs-outline bg-gs-surface">
          <div aria-hidden="true" className="flex items-center gap-3 border-b-2 border-gs-outline bg-gs-surface-2 py-2 pr-24 pl-[104px] font-headline text-[13px] font-semibold text-gs-text">
            <span className="flex-1">Name</span>
            <span className="hidden w-28 sm:inline">Changed</span>
            <span className="hidden w-20 text-right sm:inline">Size</span>
          </div>
          {files.map((file) => (
            <FileRow key={file.id} file={file} selected={selectedIds.has(file.id)} selecting={selecting} onToggleSelect={onToggleSelect} onHold={onHold}
              onActivate={onActivate} onDetails={onOpenInspector} onDownload={onDownloadItem} />
          ))}
        </div>
      )}
    </section>
  );
};

const FileRow: React.FC<PickProps & {
  file: FileNode; selected: boolean; selecting?: boolean;
  onActivate: (file: FileNode, keys: PickKeys) => void; onDetails: (file: FileNode) => void; onDownload: (file: FileNode) => void;
}> = ({ file, selected, selecting, onToggleSelect, onHold, onActivate, onDetails, onDownload }) => {
  const hold = useHold(keys => onActivate(file, keys), () => onHold(file.id));
  const size = file.size ? formatSize(file.size) : '—';
  return (
    <div
      {...hold}
      data-pick-id={file.id}
      className={`flex cursor-pointer items-center gap-3 border-b border-gs-border py-2.5 pr-2 pl-4 text-sm last:border-b-0 [-webkit-touch-callout:none] ${selecting ? 'select-none' : ''} ${selected ? 'bg-gs-tint-mustard' : 'hover:bg-gs-surface-2'}`}
    >
      <SelectBox selected={selected} name={file.name} onToggle={(keys) => onToggleSelect(file.id, keys)} />
      <FilePictureTile file={file} />
      <span className="min-w-0 flex-1">
        <span title={file.name} className="block truncate font-headline text-[15px] font-semibold text-gs-text">{file.name}</span>
        {/* On a phone the size and date sit under the name, which keeps the row's width. */}
        <span className="block truncate text-[13px] tabular-nums text-gs-text-2 sm:hidden">{[size, shortDate(file.lastModified)].filter(Boolean).join(' · ')}</span>
      </span>
      <span className="hidden w-28 tabular-nums text-gs-text-2 sm:inline">{shortDate(file.lastModified) || '—'}</span>
      <span className="hidden w-20 shrink-0 text-right tabular-nums text-gs-text sm:inline">{size}</span>
      <IconButton icon="download" label={`Download ${file.name}`} onClick={(e) => { e.stopPropagation(); onDownload(file); }} className="hidden! sm:inline-flex!" />
      <IconButton icon="ellipsis-vertical" label={`Details for ${file.name}`} onClick={(e) => { e.stopPropagation(); onDetails(file); }} />
    </div>
  );
};
