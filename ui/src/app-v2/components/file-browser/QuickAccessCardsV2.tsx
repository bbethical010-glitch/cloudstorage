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
          <span className="text-[10px] font-headline font-bold px-1.5 py-0.5 bg-gs-primary-subtle text-gs-text border border-gs-border">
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
              className={`group bg-gs-bg border-2 border-gs-border transition-all flex flex-col cursor-pointer relative ${
                isSelected
                  ? 'bg-gs-surface ring-2 ring-gs-focus '
                  : ' '
              }`}
            >
              {/* Card Preview Banner */}
              <div className="h-32 bg-gs-surface-2 relative overflow-hidden border-b-2 border-gs-border flex items-center justify-center">
                {/* Select Checkbox at Top Left */}
                <div
                  onClick={(e) => {
                    e.stopPropagation();
                    onToggleSelect(file.id);
                  }}
                  className={`absolute top-2 left-2 z-10 w-6 h-6 border-2 border-gs-border flex items-center justify-center transition-colors ${
                    isSelected ? 'bg-gs-primary-subtle' : 'bg-gs-surface'
                  }`}
                >
                  {isSelected && (
                    <span className="material-symbols-outlined text-[18px] text-gs-text font-bold">
                      check
                    </span>
                  )}
                </div>

                {isPdf ? (
                  <div className="w-full h-full p-4 flex flex-col justify-between bg-gs-surface-2">
                    <span className="material-symbols-outlined text-[36px] text-gs-error pl-8">picture_as_pdf</span>
                    <div className="space-y-1.5">
                      <div className="h-2 w-3/4 bg-gs-text/20" />
                      <div className="h-2 w-1/2 bg-gs-text/20" />
                    </div>
                  </div>
                ) : isZip ? (
                  <div className="w-full h-full p-4 flex flex-col justify-between bg-gs-primary-subtle/30">
                    <div className="flex justify-between items-start">
                      <div className="w-10 h-10 bg-gs-primary-subtle border-2 border-gs-border flex items-center justify-center">
                        <span className="material-symbols-outlined text-[24px] text-gs-text">folder_zip</span>
                      </div>
                      <span className="px-2 py-0.5 bg-gs-bg text-gs-text text-[10px] font-headline font-extrabold uppercase border border-gs-border">
                        Archive
                      </span>
                    </div>
                    <span className="text-[10px] font-headline font-bold text-gs-text-2 uppercase tracking-wider">
                      {ext} format
                    </span>
                  </div>
                ) : isMedia ? (
                  <div className="w-full h-full flex items-center justify-center bg-gs-surface-3 relative">
                    <span className="material-symbols-outlined text-4xl text-gs-primary-text">
                      {['MP4', 'MOV', 'WEBM'].includes(ext) ? 'movie' : 'photo_camera'}
                    </span>
                    <span className="absolute top-2 right-2 px-1.5 py-0.5 bg-gs-text text-gs-bg text-[10px] font-headline font-bold uppercase">
                      {ext}
                    </span>
                  </div>
                ) : (
                  <div className="w-full h-full flex items-center justify-center bg-gs-surface-2">
                    <span className="material-symbols-outlined text-4xl text-gs-text">description</span>
                  </div>
                )}
              </div>

              {/* Card Footer Info */}
              <div className="p-3 flex items-center justify-between gap-2 bg-gs-surface border-t border-gs-border/20">
                <div className="min-w-0 flex items-center gap-2">
                  <span className="material-symbols-outlined text-[18px] text-gs-primary-text shrink-0">
                    {isPdf ? 'description' : isMedia ? 'movie' : isZip ? 'folder_zip' : 'draft'}
                  </span>
                  <div className="min-w-0">
                    <span
                      className="font-headline font-bold text-xs uppercase truncate block group-hover:text-gs-info transition-colors"
                      title={file.name}
                    >
                      {file.name}
                    </span>
                    <span className="text-[11px] text-gs-text-2 font-body block truncate">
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
                  className="p-1 hover:bg-gs-surface-2 text-gs-text transition-all shrink-0"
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
