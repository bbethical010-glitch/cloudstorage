import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { roleLabel, usePermissions } from '../../../../src/app/hooks/usePermissions';

interface TopBarV2Props {
  searchQuery: string;
  onSearchChange: (q: string) => void;
  viewMode: 'grid' | 'list';
  onToggleViewMode: (mode: 'grid' | 'list') => void;
  onUploadClick?: () => void;
  /** Opens the folder picker: a whole folder, with everything inside it. */
  onUploadFolderClick?: () => void;
  phoneName?: string;
  batteryPct?: number;
  freeSpace?: string;
  isOnline?: boolean;
  testLogsEnabled?: boolean;
  testLogsState?: 'idle' | 'copied' | 'error';
  onCopyTestLogs?: () => void;
  /** Given while the sidebar is hidden: shows a button that brings it back. */
  onShowSidebar?: () => void;
}

export const TopBarV2: React.FC<TopBarV2Props> = ({
  searchQuery,
  onSearchChange,
  viewMode,
  onToggleViewMode,
  onUploadClick,
  onUploadFolderClick,
  phoneName,
  batteryPct,
  freeSpace,
  isOnline,
  testLogsEnabled = false,
  testLogsState = 'idle',
  onCopyTestLogs,
  onShowSidebar,
}) => {
  const { canUpload, role } = usePermissions();
  return (
    <header className="gs-nav-ease relative md:fixed top-0 left-0 md:left-[var(--gs-nav-w,18rem)] right-0 min-h-16 md:h-16 bg-gs-bg border-b border-gs-border z-40 px-3 md:px-6 py-2 md:py-0 flex flex-wrap items-center justify-between gap-2 md:gap-4">
      <div className="w-full md:flex-1 md:max-w-2xl min-w-0 flex items-center gap-2">
        {onShowSidebar && (
          <button
            type="button"
            onClick={onShowSidebar}
            aria-label="Show sidebar"
            title="Show sidebar"
            className="flex h-10 w-10 shrink-0 items-center justify-center rounded-gs-button border border-gs-control-border bg-gs-surface text-gs-text-2 hover:bg-gs-surface-2 hover:text-gs-text transition-colors"
          >
            <AppIcon name="panel-left-open" size={18} />
          </button>
        )}
        <label className="relative flex min-w-0 flex-1 items-center">
          <span className="sr-only">Search files</span>
          <AppIcon name="search" size={18} className="absolute left-3 text-gs-text-2" />
          <input
            value={searchQuery}
            onChange={(e) => onSearchChange(e.target.value)}
            className="h-10 w-full rounded-gs-input border border-gs-control-border bg-gs-surface pl-10 pr-3 text-sm text-gs-text placeholder:text-gs-text-3 focus:border-2 focus:border-gs-primary focus:pl-[39px] focus:outline-none"
            placeholder="Search your files"
            type="search"
          />
        </label>
      </div>

      <div className="w-full md:w-auto flex items-center justify-end gap-2 md:gap-3 flex-wrap">
        {phoneName && isOnline !== undefined && (
          <span className="hidden xl:inline-flex items-center gap-1.5 rounded-gs-button bg-gs-surface-2 px-2.5 py-1.5 text-xs font-medium text-gs-text">
            <AppIcon name={isOnline ? 'circle-check' : 'cloud-off'} size={14} className={isOnline ? 'text-gs-success' : 'text-gs-text-2'} />
            {phoneName} · {isOnline ? 'On' : 'Offline'}
          </span>
        )}
        {(batteryPct !== undefined || freeSpace !== undefined) && (
          <span className="hidden lg:inline-flex items-center gap-2 rounded-gs-button bg-gs-surface-2 px-2.5 py-1.5 font-mono text-xs text-gs-text-2">
            {batteryPct !== undefined && <><AppIcon name="battery-warning" size={14} /><span>{batteryPct}%</span></>}
            {batteryPct !== undefined && freeSpace !== undefined && <span>·</span>}
            {freeSpace !== undefined && <span>{freeSpace}</span>}
          </span>
        )}
        {testLogsEnabled && onCopyTestLogs && (
          <Button size="sm" variant="secondary" icon="copy" aria-label="Copy test logs" onClick={onCopyTestLogs}>
            {testLogsState === 'copied' ? 'Logs copied' : testLogsState === 'error' ? 'Copy failed' : 'Copy test logs'}
          </Button>
        )}
        <div className="flex rounded-gs-button border border-gs-control-border p-0.5" role="group" aria-label="View">
          {([['grid', 'layout-grid', 'Grid view'], ['list', 'list', 'List view']] as const).map(([mode, icon, label]) => (
            <button
              key={mode}
              type="button"
              aria-label={label}
              aria-pressed={viewMode === mode}
              title={label}
              onClick={() => onToggleViewMode(mode)}
              className={`flex h-8 w-8 items-center justify-center rounded-[6px] transition-colors ${
                viewMode === mode ? 'bg-gs-primary-subtle text-gs-primary-text' : 'text-gs-text-2 hover:bg-gs-surface-2'
              }`}
            >
              <AppIcon name={icon} size={16} />
            </button>
          ))}
        </div>
        {/* Upload is absent from the DOM for viewers. */}
        {canUpload && (
          <Button size="sm" variant="secondary" icon="upload" onClick={onUploadClick}>Upload</Button>
        )}
        {canUpload && onUploadFolderClick && (
          <Button size="sm" variant="secondary" icon="folder-input" onClick={onUploadFolderClick}>Upload folder</Button>
        )}
        <div className="flex items-center gap-2 border-l border-gs-border pl-3">
          <span className="flex h-8 w-8 items-center justify-center rounded-full bg-gs-surface-2 text-gs-text">
            <AppIcon name="user" size={16} />
          </span>
          <span className="flex flex-col text-left">
            <span aria-label="Your role" className="text-xs font-semibold leading-none text-gs-text">{roleLabel(role)}</span>
            {phoneName && <span className="text-xs leading-tight text-gs-text-2">{phoneName}</span>}
          </span>
        </div>
      </div>
    </header>
  );
};
