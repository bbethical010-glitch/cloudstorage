import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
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
    <header className="relative md:fixed top-0 left-0 md:left-72 right-0 min-h-16 md:h-16 bg-gs-bg border-b-2 border-gs-border z-40 px-3 md:px-6 py-2 md:py-0 flex flex-wrap items-center justify-between gap-2 md:gap-4 select-none">
      {/* Search Input Bar with ⌘K */}
      <div className="w-full md:flex-1 md:max-w-2xl min-w-0">
        <div className="relative flex items-center">
          <AppIcon name="search" size={20} className="absolute left-3 text-gs-text" />
          <input
            value={searchQuery}
            onChange={(e) => onSearchChange(e.target.value)}
            className="w-full bg-gs-surface border-2 border-gs-border py-1.5 pl-10 pr-24 font-body text-sm text-gs-text placeholder:text-gs-text-2 focus:outline-none focus:bg-gs-bg"
            placeholder="Search files, photos, folders in phone storage..."
            type="text"
          />
          <div className="absolute right-2 flex items-center gap-1">
            <span className="px-1.5 py-0.5 border border-gs-border text-[10px] font-headline font-bold bg-gs-surface-3 text-gs-text">
              ⌘K
            </span>
          </div>
        </div>
      </div>

      {/* Right Controls */}
      <div className="w-full md:w-auto flex items-center justify-end gap-2 md:gap-3 flex-wrap">
        {/* Node Online Badge */}
        {phoneName && isOnline !== undefined && (
          <div className="hidden xl:flex items-center gap-2 px-2.5 py-1.5 bg-gs-surface border-2 border-gs-border text-xs font-headline font-bold uppercase">
            <AppIcon name={isOnline ? 'circle-check' : 'cloud-off'} size={16} className={`${isOnline ? 'text-gs-primary-text': 'text-gs-error'}`} />
            <span>{phoneName} {isOnline ? 'Host path active' : 'Offline'}</span>
          </div>
        )}

        {/* Battery & Free Space Telemetry */}
        {(batteryPct !== undefined || freeSpace !== undefined) && (
          <div className="hidden lg:flex items-center gap-2 px-2.5 py-1.5 bg-gs-surface-2 border-2 border-gs-border text-xs font-headline font-semibold uppercase">
            {batteryPct !== undefined && <><AppIcon name="battery-warning" size={16} /><span>{batteryPct}%</span></>}
            {batteryPct !== undefined && freeSpace !== undefined && <span className="text-gs-text-3">•</span>}
            {freeSpace !== undefined && <span>{freeSpace}</span>}
          </div>
        )}

        {testLogsEnabled && onCopyTestLogs && (
          <button
            type="button"
            aria-label="Copy test logs"
            onClick={onCopyTestLogs}
            className="flex items-center gap-1.5 px-2.5 py-1.5 bg-gs-info-bg text-gs-info border-2 border-gs-border font-headline font-bold text-[10px] uppercase hover:bg-gs-info-bg hover:text-gs-info transition-colors"
          >
            <AppIcon name="copy" size={16} />
            <span>{testLogsState === 'copied' ? 'Logs copied' : testLogsState === 'error' ? 'Copy failed' : 'Copy test logs'}</span>
          </button>
        )}

        {/* Grid vs List View Toggle */}
        <div className="flex border-2 border-gs-border">
          <button
            onClick={() => onToggleViewMode('grid')}
            className={`p-1.5 border-r border-gs-border flex items-center justify-center transition-colors ${
              viewMode === 'grid'
                ? 'bg-gs-primary-subtle text-gs-primary-text'
                : 'bg-gs-bg hover:bg-gs-surface-3 text-gs-text'
            }`}
            title="Grid View"
          >
            <AppIcon name="layout-grid" size={18} />
          </button>
          <button
            onClick={() => onToggleViewMode('list')}
            className={`p-1.5 flex items-center justify-center transition-colors ${
              viewMode === 'list'
                ? 'bg-gs-primary-subtle text-gs-primary-text'
                : 'bg-gs-bg hover:bg-gs-surface-3 text-gs-text'
            }`}
            title="List View"
          >
            <AppIcon name="list" size={18} />
          </button>
        </div>

        {/* Upload Action: Strictly Absent for VIEWER */}
        {canUpload && (
          <button
            onClick={onUploadClick}
            className="flex items-center gap-1.5 px-3 py-1.5 bg-gs-text text-gs-bg border-2 border-gs-border font-headline font-bold text-xs uppercase hover:bg-gs-primary hover:text-gs-on-primary transition-colors"
          >
            <AppIcon name="file-up" size={16} />
            <span>Upload</span>
          </button>
        )}

        {/* Host Node / Profile */}
        <div className="flex items-center gap-2 pl-2 border-l-2 border-gs-border">
          <div className="w-8 h-8 rounded-full bg-gs-text flex items-center justify-center">
            <AppIcon name="user" size={18} className="text-gs-bg" />
          </div>
          <div className="flex flex-col text-left">
            <span aria-label="Your role" className="text-xs font-headline font-bold leading-none uppercase">{roleLabel(role)}</span>
            <span className="text-[10px] text-gs-text-2 font-body leading-tight">{phoneName || 'Host name unavailable'}</span>
          </div>
        </div>
      </div>
    </header>
  );
};
