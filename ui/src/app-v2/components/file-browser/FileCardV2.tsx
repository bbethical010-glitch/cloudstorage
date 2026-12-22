import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { SelectBox } from '../../components/ui/FileTile';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { fileLabel, fileLook } from '../../lib/fileType';
import { formatSize } from '../../lib/formatSize';

/** Short date for a card or row: "14 Dec", with the year when it isn't this one. */
export function shortDate(ms: number | undefined): string {
  if (!ms) return '';
  const date = new Date(ms);
  const thisYear = date.getFullYear() === new Date().getFullYear();
  return date.toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: thisYear ? undefined : 'numeric' });
}

const cardButton = 'flex h-8 w-8 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-surface text-gs-text hover:bg-gs-tint-mustard focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus';

/** A file as a card: a tinted block for its kind, its type label, then name, size and date. Chosen = dark outline, tick and hard shadow. */
export const FileCardV2: React.FC<{
  file: FileNode;
  selected: boolean;
  onToggleSelect: (id: string) => void;
  onOpen: (file: FileNode) => void;
  onDownload?: (file: FileNode) => void;
}> = ({ file, selected, onToggleSelect, onOpen, onDownload }) => {
  const look = fileLook(file.name, file.isDirectory);
  const edge = selected ? 'border-gs-outline' : 'border-gs-border-strong group-hover:border-gs-outline group-focus-within:border-gs-outline';
  return (
    <div
      onClick={() => onOpen(file)}
      className={`group relative flex min-w-0 cursor-pointer flex-col rounded-gs-card border-2 bg-gs-surface ${edge} ${selected ? 'gs-lift-sm' : 'hover:border-gs-outline focus-within:border-gs-outline'}`}
    >
      <div className={`flex h-[104px] items-center justify-center rounded-t-[4px] border-b-2 text-gs-text ${edge} ${look.tint}`}>
        <AppIcon name={look.icon} size={34} />
      </div>
      <SelectBox selected={selected} name={file.name} onToggle={() => onToggleSelect(file.id)}
        className={`absolute top-2 left-2 ${selected ? '' : 'opacity-0 group-hover:opacity-100 focus-visible:opacity-100 [@media(hover:none)]:opacity-100'}`} />
      <span className="absolute top-2 right-2 rounded-[3px] bg-gs-surface px-1.5 py-0.5 font-headline text-xs font-bold text-gs-text">
        {fileLabel(file.name)}
      </span>
      <div className="flex items-center gap-1 pt-2.5 pr-2 pb-3 pl-3">
        <div className="min-w-0 flex-1">
          <span title={file.name} className="block truncate font-headline text-[15px] leading-5 font-semibold text-gs-text">{file.name}</span>
          <span className="block truncate text-[13px] leading-[18px] tabular-nums text-gs-text-2">
            {[file.size ? formatSize(file.size) : '', shortDate(file.lastModified)].filter(Boolean).join(' · ') || '—'}
          </span>
        </div>
        <div className="flex shrink-0 gap-1">
          {onDownload && (
            <button type="button" title="Download" aria-label={`Download ${file.name}`} onClick={(e) => { e.stopPropagation(); onDownload(file); }}
              className={`${cardButton} hidden group-hover:flex group-focus-within:flex`}>
              <AppIcon name="download" size={16} />
            </button>
          )}
          <button type="button" title="Details" aria-label={`Details for ${file.name}`} onClick={(e) => { e.stopPropagation(); onOpen(file); }}
            className="flex h-8 w-7 items-center justify-center rounded-gs-button text-gs-text hover:bg-gs-surface-2 focus-visible:outline-2 focus-visible:outline-gs-focus">
            <AppIcon name="ellipsis-vertical" size={18} />
          </button>
        </div>
      </div>
    </div>
  );
};

/** One card grid for the console, so recent files and the folder's files line up. */
export const cardGrid = 'grid grid-cols-2 gap-3 sm:grid-cols-[repeat(auto-fill,minmax(12rem,1fr))] sm:gap-4';
