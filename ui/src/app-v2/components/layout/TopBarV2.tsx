import React from 'react';
import { roleLabel, usePermissions } from '../../../../src/app/hooks/usePermissions';

interface TopBarV2Props {
  searchQuery: string;
  onSearchChange: (q: string) => void;
  viewMode: 'grid' | 'list';
  onToggleViewMode: (mode: 'grid' | 'list') => void;
  onUploadClick?: () => void;
  phoneName?: string;
  batteryPct?: number;
  freeSpace?: string;
  isOnline?: boolean;
  testLogsEnabled?: boolean;
  testLogsState?: 'idle' | 'copied' | 'error';
  onCopyTestLogs?: () => void;
}

export const TopBarV2: React.FC<TopBarV2Props> = ({
  searchQuery,
  onSearchChange,
  viewMode,
  onToggleViewMode,
  onUploadClick,
  phoneName,
  batteryPct,
  freeSpace,
  isOnline,
  testLogsEnabled = false,
  testLogsState = 'idle',
  onCopyTestLogs,
}) => {
  const { canUpload, role } = usePermissions();

  return (
    <header className="relative md:fixed top-0 left-0 md:left-72 right-0 min-h-16 md:h-16 bg-surface border-b-2 border-primary z-40 px-3 md:px-6 py-2 md:py-0 flex flex-wrap items-center justify-between gap-2 md:gap-4 select-none">
      {/* Search Input Bar with ⌘K */}
      <div className="w-full md:flex-1 md:max-w-2xl min-w-0">
        <div className="relative flex items-center">
          <span className="material-symbols-outlined absolute left-3 text-on-surface text-[20px]">
            search
          </span>
          <input
            value={searchQuery}
            onChange={(e) => onSearchChange(e.target.value)}
            className="w-full bg-surface-bright border-2 border-primary py-1.5 pl-10 pr-24 font-body text-sm text-on-surface placeholder:text-on-surface-variant focus:outline-none shadow-[2px_2px_0px_#1a1a1a] focus:bg-surface"
            placeholder="Search files, photos, folders in phone storage..."
            type="text"
          />
          <div className="absolute right-2 flex items-center gap-1">
            <span className="px-1.5 py-0.5 border border-primary text-[10px] font-headline font-bold bg-surface-container-high text-on-surface">
              ⌘K
            </span>
          </div>
        </div>
      </div>

      {/* Right Controls */}
      <div className="w-full md:w-auto flex items-center justify-end gap-2 md:gap-3 flex-wrap">
        {/* Node Online Badge */}
        {phoneName && isOnline !== undefined && (
          <div className="hidden xl:flex items-center gap-2 px-2.5 py-1.5 bg-surface-bright border-2 border-primary text-xs font-headline font-bold uppercase shadow-[2px_2px_0px_#1a1a1a]">
            <span className={`material-symbols-outlined text-[16px] ${isOnline ? 'text-secondary' : 'text-error'}`}>
              {isOnline ? 'check_circle' : 'cloud_off'}
            </span>
            <span>{phoneName} {isOnline ? 'Host path active' : 'Offline'}</span>
          </div>
        )}

        {/* Battery & Free Space Telemetry */}
        {(batteryPct !== undefined || freeSpace !== undefined) && (
          <div className="hidden lg:flex items-center gap-2 px-2.5 py-1.5 bg-surface-container-low border-2 border-primary text-xs font-headline font-semibold uppercase">
            {batteryPct !== undefined && <><span className="material-symbols-outlined text-[16px]">battery_unknown</span><span>{batteryPct}%</span></>}
            {batteryPct !== undefined && freeSpace !== undefined && <span className="text-outline">•</span>}
            {freeSpace !== undefined && <span>{freeSpace}</span>}
          </div>
        )}

        {testLogsEnabled && onCopyTestLogs && (
          <button
            type="button"
            aria-label="Copy test logs"
            onClick={onCopyTestLogs}
            className="flex items-center gap-1.5 px-2.5 py-1.5 bg-tertiary text-on-tertiary border-2 border-primary font-headline font-bold text-[10px] uppercase shadow-[2px_2px_0px_#1a1a1a] hover:bg-tertiary-container hover:text-on-tertiary-container transition-colors"
          >
            <span className="material-symbols-outlined text-[16px]">content_copy</span>
            <span>{testLogsState === 'copied' ? 'Logs copied' : testLogsState === 'error' ? 'Copy failed' : 'Copy test logs'}</span>
          </button>
        )}

        {/* Grid vs List View Toggle */}
        <div className="flex border-2 border-primary shadow-[2px_2px_0px_#1a1a1a]">
          <button
            onClick={() => onToggleViewMode('grid')}
            className={`p-1.5 border-r border-primary flex items-center justify-center transition-colors ${
              viewMode === 'grid'
                ? 'bg-primary-container text-on-primary-container'
                : 'bg-surface hover:bg-surface-container-high text-on-surface'
            }`}
            title="Grid View"
          >
            <span className="material-symbols-outlined text-[18px]">grid_view</span>
          </button>
          <button
            onClick={() => onToggleViewMode('list')}
            className={`p-1.5 flex items-center justify-center transition-colors ${
              viewMode === 'list'
                ? 'bg-primary-container text-on-primary-container'
                : 'bg-surface hover:bg-surface-container-high text-on-surface'
            }`}
            title="List View"
          >
            <span className="material-symbols-outlined text-[18px]">view_list</span>
          </button>
        </div>

        {/* Upload Action: Strictly Absent for VIEWER */}
        {canUpload && (
          <button
            onClick={onUploadClick}
            className="flex items-center gap-1.5 px-3 py-1.5 bg-primary text-on-primary border-2 border-primary font-headline font-bold text-xs uppercase shadow-[2px_2px_0px_#ffcc00] hover:bg-primary-container hover:text-on-primary-container transition-colors active:translate-x-0.5 active:translate-y-0.5"
          >
            <span className="material-symbols-outlined text-[16px]">upload_file</span>
            <span>Upload</span>
          </button>
        )}

        {/* Host Node / Profile */}
        <div className="flex items-center gap-2 pl-2 border-l-2 border-primary">
          <div className="w-8 h-8 rounded-full bg-primary flex items-center justify-center shadow-[1px_1px_0px_#1a1a1a]">
            <span className="material-symbols-outlined text-on-primary text-[18px]">person</span>
          </div>
          <div className="flex flex-col text-left">
            <span aria-label="Your role" className="text-xs font-headline font-bold leading-none uppercase">{roleLabel(role)}</span>
            <span className="text-[10px] text-on-surface-variant font-body leading-tight">{phoneName || 'Host name unavailable'}</span>
          </div>
        </div>
      </div>
    </header>
  );
};
