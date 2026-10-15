import React from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface QuickAccessCardsV2Props {
  recentFiles: FileNode[];
  selectedIds: Set<string>;
  onToggleSelect: (id: string) => void;
  onOpenInspector: (file: FileNode) => void;
}

export const QuickAccessCardsV2: React.FC<QuickAccessCardsV2Props> = ({
  recentFiles,
  selectedIds,
  onToggleSelect,
  onOpenInspector,
}) => {
  if (recentFiles.length === 0) return null;

  return (
    <section className="flex flex-col gap-3">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-2">
          <span className="font-headline font-extrabold text-sm uppercase tracking-tight">
            Quick Access &amp; Recent Pins
          </span>
          <span className="text-[10px] font-headline font-bold px-1.5 py-0.5 bg-primary-container text-primary border border-primary">
            Hot Node
          </span>
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {recentFiles.slice(0, 4).map((file) => {
          const isSelected = selectedIds.has(file.id);
          const ext = file.name.split('.').pop()?.toUpperCase() || 'FILE';
          const isMedia = ['JPG', 'JPEG', 'PNG', 'RAW', 'DNG', 'MP4', 'MOV', 'WEBM'].includes(ext);
          const isPdf = ext === 'PDF';
          const isZip = ['ZIP', 'TAR', 'GZ', 'TGZ', '7Z'].includes(ext);

          const formattedSize = file.size
            ? file.size > 1e9
              ? `${(file.size / 1e9).toFixed(1)} GB`
              : `${(file.size / (1024 * 1024)).toFixed(1)} MB`
            : '--';

          return (
            <div
              key={file.id}
              onClick={() => onOpenInspector(file)}
              className={`group bg-surface border-2 border-primary transition-all flex flex-col cursor-pointer relative ${
                isSelected
                  ? 'bg-surface-bright ring-2 ring-primary shadow-[5px_5px_0px_#ffcc00]'
                  : 'shadow-[4px_4px_0px_#1a1a1a] hover:-translate-x-0.5 hover:-translate-y-0.5 hover:shadow-[6px_6px_0px_#1a1a1a]'
              }`}
            >
              {/* Card Preview Banner */}
              <div className="h-32 bg-surface-container relative overflow-hidden border-b-2 border-primary flex items-center justify-center">
                {/* Select Checkbox at Top Left */}
                <div
                  onClick={(e) => {
                    e.stopPropagation();
                    onToggleSelect(file.id);
                  }}
                  className={`absolute top-2 left-2 z-10 w-6 h-6 border-2 border-primary flex items-center justify-center shadow-[1px_1px_0px_#1a1a1a] transition-colors ${
                    isSelected ? 'bg-primary-container' : 'bg-surface-bright'
                  }`}
                >
                  {isSelected && (
                    <span className="material-symbols-outlined text-[18px] text-on-primary-container font-bold">
                      check
                    </span>
                  )}
                </div>

                {isPdf ? (
                  <div className="w-full h-full p-4 flex flex-col justify-between bg-surface-container-low">
                    <span className="material-symbols-outlined text-[36px] text-error pl-8">picture_as_pdf</span>
                    <div className="space-y-1.5">
                      <div className="h-2 w-3/4 bg-primary/20" />
                      <div className="h-2 w-1/2 bg-primary/20" />
                    </div>
                  </div>
                ) : isZip ? (
                  <div className="w-full h-full p-4 flex flex-col justify-between bg-primary-container/30">
                    <div className="flex justify-between items-start">
                      <div className="w-10 h-10 bg-primary-container border-2 border-primary flex items-center justify-center shadow-[2px_2px_0px_#1a1a1a]">
                        <span className="material-symbols-outlined text-[24px] text-on-surface">folder_zip</span>
                      </div>
                      <span className="px-2 py-0.5 bg-surface text-on-surface text-[10px] font-headline font-extrabold uppercase border border-primary">
                        Archive
                      </span>
                    </div>
                    <span className="text-[10px] font-headline font-bold text-on-surface-variant uppercase tracking-wider">
                      {ext} format
                    </span>
                  </div>
                ) : isMedia ? (
                  <div className="w-full h-full flex items-center justify-center bg-surface-container-high relative">
                    <span className="material-symbols-outlined text-4xl text-secondary">
                      {['MP4', 'MOV', 'WEBM'].includes(ext) ? 'movie' : 'photo_camera'}
                    </span>
                    <span className="absolute top-2 right-2 px-1.5 py-0.5 bg-primary text-on-primary text-[10px] font-headline font-bold uppercase">
                      {ext}
                    </span>
                  </div>
                ) : (
                  <div className="w-full h-full flex items-center justify-center bg-surface-container-low">
                    <span className="material-symbols-outlined text-4xl text-primary">description</span>
                  </div>
                )}
              </div>

              {/* Card Footer Info */}
              <div className="p-3 flex items-center justify-between gap-2 bg-surface-bright border-t border-primary/20">
                <div className="min-w-0 flex items-center gap-2">
                  <span className="material-symbols-outlined text-[18px] text-secondary shrink-0">
                    {isPdf ? 'description' : isMedia ? 'movie' : isZip ? 'folder_zip' : 'draft'}
                  </span>
                  <div className="min-w-0">
                    <span
                      className="font-headline font-bold text-xs uppercase truncate block group-hover:text-tertiary transition-colors"
                      title={file.name}
                    >
                      {file.name}
                    </span>
                    <span className="text-[11px] text-on-surface-variant font-body block truncate">
                      {formattedSize}
                    </span>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onOpenInspector(file);
                  }}
                  className="p-1 hover:bg-surface-container text-on-surface transition-all shrink-0"
                >
                  <span className="material-symbols-outlined text-[18px]">more_vert</span>
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
};
