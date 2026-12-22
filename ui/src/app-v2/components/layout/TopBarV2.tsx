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
  /** A phone-sized window: one row with a menu button; what doesn't fit is in the menu. */
  compact?: boolean;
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
  compact = false,
}) => {
  const { canUpload, role } = usePermissions();
  const search = (
    <label className="relative flex min-w-0 flex-1 items-center">
      <span className="sr-only">Search files</span>
      <AppIcon name="search" size={18} className="absolute left-3 text-gs-text" />
      <input
        value={searchQuery}
        onChange={(e) => onSearchChange(e.target.value)}
        className="h-11 w-full rounded-gs-input border-2 border-gs-outline bg-gs-surface pl-10 pr-3 text-base md:text-[15px] text-gs-text placeholder:text-gs-text-2 focus:outline-2 focus:outline-offset-2 focus:outline-gs-focus"
        placeholder="Search your files"
        type="search"
      />
    </label>
  );
  if (compact) {
    return (
      <header className="sticky top-0 z-40 flex h-16 w-full shrink-0 items-center gap-2 border-b-2 border-gs-outline bg-gs-bg px-3">
        <button type="button" onClick={onShowSidebar} aria-label="Open menu" title="Menu"
          className="flex h-11 w-11 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-surface text-gs-text hover:bg-gs-surface-2">
          <AppIcon name="menu" size={20} />
        </button>
        {search}
        {canUpload && (
          <Button variant="primary" icon="upload" aria-label="Upload" title="Upload" onClick={onUploadClick} className="mr-[3px] w-11 shrink-0 px-0!" />
        )}
        {testLogsEnabled && onCopyTestLogs && (
          <button type="button" aria-label="Copy test logs" title="Copy test logs" onClick={onCopyTestLogs}
            className="flex h-11 w-11 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-surface text-gs-text">
            <AppIcon name={testLogsState === 'copied' ? 'check' : testLogsState === 'error' ? 'x' : 'copy'} size={18} />
          </button>
        )}
      </header>
    );
  }
  return (
    <header className="gs-nav-ease relative md:fixed top-0 left-0 md:left-[var(--gs-nav-w,18rem)] right-0 min-h-16 md:h-16 bg-gs-bg border-b-2 border-gs-outline z-40 px-3 md:px-6 py-2 md:py-0 flex flex-wrap items-center justify-between gap-2 md:gap-4">
      <div className="w-full md:flex-1 md:max-w-2xl min-w-0 flex items-center gap-2">
        {onShowSidebar && (
          <button
            type="button"
            onClick={onShowSidebar}
            aria-label="Show sidebar"
            title="Show sidebar"
            className="flex h-10 w-10 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-surface text-gs-text hover:bg-gs-surface-2 transition-colors"
          >
            <AppIcon name="panel-left-open" size={18} />
          </button>
        )}
        {search}
      </div>

      <div className="w-full md:w-auto flex items-center justify-end gap-2 md:gap-3 flex-wrap">
        {phoneName && isOnline !== undefined && (
          <span className="hidden xl:inline-flex items-center gap-1.5 rounded-gs-button bg-gs-surface-2 px-2.5 py-1.5 text-xs font-medium text-gs-text">
            <AppIcon name={isOnline ? 'circle-check' : 'cloud-off'} size={14} className={isOnline ? 'text-gs-success' : 'text-gs-text-2'} />
            {phoneName} · {isOnline ? 'On' : 'Offline'}
          </span>
        )}
        {(batteryPct !== undefined || freeSpace !== undefined) && (
          <span className="hidden lg:inline-flex items-center gap-2 rounded-gs-button bg-gs-surface-2 px-2.5 py-1.5 text-xs tabular-nums text-gs-text-2">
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
        <div className="flex divide-x-2 divide-gs-outline overflow-clip rounded-gs-button border-2 border-gs-outline bg-gs-surface" role="group" aria-label="View">
          {([['grid', 'layout-grid', 'Grid view'], ['list', 'list', 'List view']] as const).map(([mode, icon, label]) => (
            <button
              key={mode}
              type="button"
              aria-label={label}
              aria-pressed={viewMode === mode}
              title={label}
              onClick={() => onToggleViewMode(mode)}
              className={`flex h-8 w-9 items-center justify-center transition-colors focus-visible:outline-3 focus-visible:-outline-offset-3 focus-visible:outline-gs-focus ${
                viewMode === mode ? 'bg-gs-secondary text-gs-on-secondary' : 'text-gs-text hover:bg-gs-surface-2'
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
        <div className="flex items-center gap-2 pl-1">
          <span className="flex h-9 w-9 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-tint-blue text-gs-text">
            <AppIcon name="user" size={16} />
          </span>
          <span className="flex flex-col text-left">
            <span aria-label="Your role" className="font-headline text-sm font-semibold leading-none text-gs-text">{roleLabel(role)}</span>
            {phoneName && <span className="text-xs leading-tight text-gs-text-2">{phoneName}</span>}
          </span>
        </div>
      </div>
    </header>
  );
};
