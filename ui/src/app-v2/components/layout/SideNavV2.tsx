import React, { useEffect, useRef } from 'react';
import { SIDE_NAV_COLLAPSE_AT, SIDE_NAV_MAX_WIDTH, SIDE_NAV_MIN_WIDTH } from '../../lib/sideNavLayout';
import { WeatherElement } from '../ui/Weather';
import { weatherForConsole, type WeatherState } from '../../lib/weather';
import { AppIcon, type IconName } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';

export type NavTabV2 = 'dashboard' | 'my-files' | 'shared-with-me' | 'recent' | 'favorites' | 'transfers-activity' | 'bin-trash' | 'device-settings';

interface SideNavV2Props {
  currentTab: NavTabV2;
  onSelectTab: (tab: NavTabV2) => void;
  onUploadClick?: () => void;
  fileCount?: number;
  transferSpeed?: string;
  storage?: {
    usedBytes: number;
    freeBytes: number;
    totalBytes: number;
  };
  phoneName?: string;
  connectionStatus?: 'direct' | 'relay' | 'connecting' | 'offline' | 'failed' | 'unknown';
  /** The console's weather (G2). Defaults to the state implied by the connection alone. */
  weather?: WeatherState;
  onDisconnect?: () => void;
  /** Current width in px, for the resize handle (the layout itself reads the --gs-nav-w variable). */
  width?: number;
  onResize?: (width: number) => void;
  onResetWidth?: () => void;
  /** Hides the sidebar; the top bar then offers to show it again. */
  onHide?: () => void;
  /** A phone-sized window: the sidebar slides over the page and closes after each choice. */
  drawer?: boolean;
  /** In the drawer: the folder picker, which has no room in the phone's top bar. */
  onUploadFolderClick?: () => void;
}

export const SideNavV2: React.FC<SideNavV2Props> = ({
  currentTab,
  onSelectTab,
  onUploadClick,
  fileCount,
  transferSpeed,
  storage,
  phoneName,
  connectionStatus = 'unknown',
  weather,
  onDisconnect,
  width,
  onResize,
  onResetWidth,
  onHide,
  drawer = false,
  onUploadFolderClick,
}) => {
  const drawerPanel = useRef<HTMLElement>(null);
  const closeDrawer = useRef(onHide);
  closeDrawer.current = onHide;
  useEffect(() => {
    if (!drawer) return undefined;
    const opener = document.activeElement;
    const { overflow } = document.body.style;
    document.body.style.overflow = 'hidden';
    drawerPanel.current?.focus();
    const onKey = (event: KeyboardEvent) => { if (event.key === 'Escape') closeDrawer.current?.(); };
    window.addEventListener('keydown', onKey);
    return () => {
      document.body.style.overflow = overflow;
      window.removeEventListener('keydown', onKey);
      if (opener instanceof HTMLElement) opener.focus();
    };
  }, [drawer]);
  const dragging = useRef(false);
  const widthBeforeDrag = useRef<number | undefined>(undefined);
  const onHandlePointerDown = (event: React.PointerEvent<HTMLDivElement>) => {
    if (!onResize || event.button !== 0) return;
    event.preventDefault();
    dragging.current = true;
    widthBeforeDrag.current = width;
    event.currentTarget.setPointerCapture(event.pointerId);
    document.body.style.userSelect = 'none';
    document.body.dataset.gsResizing = '1';
  };
  const onHandlePointerMove = (event: React.PointerEvent<HTMLDivElement>) => {
    if (dragging.current) onResize?.(event.clientX);
  };
  const onHandlePointerUp = (event: React.PointerEvent<HTMLDivElement>) => {
    if (!dragging.current) return;
    dragging.current = false;
    document.body.style.userSelect = '';
    delete document.body.dataset.gsResizing;
    if (event.currentTarget.hasPointerCapture(event.pointerId)) event.currentTarget.releasePointerCapture(event.pointerId);
    // Dragged well past the narrowest width: hide it. It comes back at the width it had before this drag.
    if (event.clientX < SIDE_NAV_COLLAPSE_AT && onHide) {
      if (widthBeforeDrag.current !== undefined) onResize?.(widthBeforeDrag.current);
      onHide();
    }
  };
  const onHandleKeyDown = (event: React.KeyboardEvent<HTMLDivElement>) => {
    if (!onResize || width === undefined) return;
    const step = event.shiftKey ? 64 : 16;
    if (event.key === 'ArrowLeft') onResize(width - step);
    else if (event.key === 'ArrowRight') onResize(width + step);
    else if (event.key === 'Home') onResize(SIDE_NAV_MIN_WIDTH);
    else if (event.key === 'End') onResize(SIDE_NAV_MAX_WIDTH);
    else return;
    event.preventDefault();
  };
  const weatherState = weather ?? weatherForConsole({ connection: connectionStatus, browserOnline: typeof navigator === 'undefined' || navigator.onLine, movingFiles: false });
  const { canUpload } = usePermissions();

  const measuredStorage = Boolean(storage && storage.totalBytes > 0 && storage.usedBytes >= 0 && storage.usedBytes <= storage.totalBytes);
  const totalGb = measuredStorage ? (storage!.totalBytes / 1e9).toFixed(1) : null;
  const usedGb = measuredStorage ? (storage!.usedBytes / 1e9).toFixed(1) : null;
  const usedPct = measuredStorage ? Math.min(100, Math.round((storage!.usedBytes / storage!.totalBytes) * 100)) : null;
  const connectionLabel = connectionStatus === 'direct' ? 'Connected directly'
    : connectionStatus === 'relay' ? 'Connected through Enablit online'
      : connectionStatus === 'connecting' ? 'Connecting to your phone…'
        : connectionStatus === 'offline' ? 'Your phone is offline'
          : connectionStatus === 'failed' ? 'Couldn’t connect' : 'Checking your phone…';
  const connectionDescription = connectionStatus === 'direct' ? 'Files go straight between this computer and your phone.'
    : connectionStatus === 'relay' ? 'You’re signed in and your phone is answering.'
      : connectionStatus === 'connecting' ? 'Waiting for your phone to answer.'
        : connectionStatus === 'offline' ? 'Turn your phone’s cloud on, or check its internet.'
          : connectionStatus === 'failed' ? 'Try again in a moment.'
            : 'Waiting to hear from your phone.';

  const tabs: Array<{ id: NavTabV2; label: string; icon: IconName; aria?: string }> = [
    { id: 'my-files', label: 'All files', icon: 'folder' },
    { id: 'recent', label: 'Recent', icon: 'clock' },
    { id: 'shared-with-me', label: 'Shared links', icon: 'link' },
    { id: 'favorites', label: 'Favorites', icon: 'star' },
    { id: 'transfers-activity', label: 'Transfers', icon: 'arrow-up-down' },
    { id: 'bin-trash', label: 'Bin', icon: 'trash-2' },
  ];

  return (
    <>
    {drawer && <div aria-hidden="true" onClick={onHide} className="gs-fade-in fixed inset-0 z-50 bg-gs-overlay" />}
    <aside
      ref={drawerPanel}
      tabIndex={drawer ? -1 : undefined}
      aria-label="Sidebar"
      {...(drawer ? { role: 'dialog', 'aria-modal': true } : {})}
      className={`gs-side-in fixed left-0 top-0 h-dvh bg-gs-surface border-r-2 border-gs-outline z-50 flex flex-col justify-between overflow-y-auto overflow-x-hidden outline-none ${drawer ? 'w-[min(20rem,86vw)] overscroll-contain' : 'w-[var(--gs-nav-w,18rem)]'}`}
    >
      <div className="p-4 flex flex-col gap-5">
        <div className="flex items-center justify-between gap-2">
          <button
            type="button"
            aria-label="Dashboard"
            onClick={() => onSelectTab('dashboard')}
            className="flex min-w-0 items-center gap-2.5 rounded-gs-button px-1 py-1.5 text-left hover:bg-gs-surface-2 transition-colors"
          >
            <WeatherElement state={weatherState} size={36} decorative still />
            <span className="truncate text-2xl font-bold tracking-[-0.02em] text-gs-text">Enablit</span>
          </button>
          {onHide && (
            <button
              type="button"
              onClick={onHide}
              aria-label={drawer ? 'Close menu' : 'Hide sidebar'}
              title={drawer ? 'Close menu' : 'Hide sidebar'}
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-gs-button text-gs-text hover:bg-gs-surface-2 transition-colors"
            >
              <AppIcon name={drawer ? 'x' : 'panel-left-close'} size={18} />
            </button>
          )}
        </div>

        {/* Upload is absent from the DOM for viewers. */}
        {canUpload && (
          <Button variant="primary" icon="upload" onClick={onUploadClick} className="h-12 w-[calc(100%-3px)] text-base">Upload</Button>
        )}
        {canUpload && drawer && onUploadFolderClick && (
          <Button icon="folder-input" onClick={onUploadFolderClick} className="-mt-2 w-full">Upload folder</Button>
        )}

        <nav className="flex flex-col gap-1" aria-label="Sections">
          {tabs.map((tab) => {
            const active = currentTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                aria-label={tab.label}
                aria-current={active ? 'page' : undefined}
                onClick={() => onSelectTab(tab.id)}
                className={`flex min-h-11 w-full items-center justify-between rounded-gs-button border-2 px-3 text-left text-base transition-colors ${
                  active ? 'border-gs-outline bg-gs-secondary font-semibold text-gs-on-secondary' : 'border-transparent font-medium text-gs-text hover:bg-gs-surface-2'
                }`}
              >
                <span className="flex items-center gap-3">
                  <AppIcon name={tab.icon} size={20} />
                  {tab.label}
                </span>
                {tab.id === 'my-files' && (
                  <span className="text-sm tabular-nums">
                    {fileCount === undefined ? '—' : fileCount > 1000 ? `${(fileCount / 1000).toFixed(1)}K` : fileCount}
                  </span>
                )}
                {tab.id === 'transfers-activity' && transferSpeed && (
                  <span className="text-sm tabular-nums">{transferSpeed}</span>
                )}
              </button>
            );
          })}
        </nav>
      </div>

      <div className="p-4 flex flex-col gap-4">
        <div className="flex flex-col gap-2">
          <div className="flex items-center justify-between font-headline text-sm font-semibold text-gs-text">
            <span className="flex items-center gap-2">
              <AppIcon name="hard-drive" size={18} />
              Phone storage
            </span>
            <span className="tabular-nums">{usedPct === null ? '—' : `${usedPct}%`}</span>
          </div>
          {usedPct === null ? (
            <div className="h-3 w-full rounded-[4px] border-2 border-gs-outline bg-gs-surface" />
          ) : (
            <div className="h-3 w-full overflow-hidden rounded-[4px] border-2 border-gs-outline bg-gs-surface" role="progressbar" aria-valuenow={usedPct} aria-valuemin={0} aria-valuemax={100} aria-label="Phone storage used">
              <div className={`h-full bg-gs-info transition-all duration-300 ${usedPct > 0 && usedPct < 100 ? 'border-r-2 border-gs-outline' : ''}`} style={{ width: `${usedPct}%` }} />
            </div>
          )}
          <div className="text-[13px] tabular-nums text-gs-text-2">
            {usedGb === null || totalGb === null ? 'Not measured yet' : `${usedGb} GB of ${totalGb} GB used`}
          </div>
        </div>

        <div className="flex items-center gap-3 rounded-gs-card bg-gs-surface-2 p-3" data-testid="console-weather">
          <WeatherElement state={weatherState} size={48} decorative />
          <div className="min-w-0">
            <span className="block font-headline text-[15px] leading-5 font-semibold text-gs-text">{connectionLabel}</span>
            <p className="text-[13px] leading-[18px] text-gs-text-2">
              {connectionDescription}{phoneName ? ` Phone: ${phoneName}.` : ''}
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={onDisconnect}
          className="flex min-h-11 w-full items-center justify-between rounded-gs-button px-2 text-[15px] font-medium text-gs-text hover:bg-gs-surface-2 transition-colors"
        >
          <span className="flex items-center gap-2">
            <AppIcon name="power" size={18} />
            Sign out
          </span>
          <AppIcon name="chevron-right" size={16} />
        </button>
      </div>

      {onResize && width !== undefined && (
        <div
          role="separator"
          aria-orientation="vertical"
          aria-label="Resize sidebar"
          aria-valuemin={SIDE_NAV_MIN_WIDTH}
          aria-valuemax={SIDE_NAV_MAX_WIDTH}
          aria-valuenow={width}
          tabIndex={0}
          title="Drag to resize. Double-click to reset."
          onPointerDown={onHandlePointerDown}
          onPointerMove={onHandlePointerMove}
          onPointerUp={onHandlePointerUp}
          onPointerCancel={onHandlePointerUp}
          onKeyDown={onHandleKeyDown}
          onDoubleClick={onResetWidth}
          className="group fixed top-0 z-[60] hidden h-screen w-3 -translate-x-1/2 cursor-col-resize touch-none md:block focus-visible:outline-none"
          style={{ left: 'var(--gs-nav-w,18rem)' }}
        >
          <span className="mx-auto block h-full w-0.5 bg-transparent transition-colors group-hover:bg-gs-primary group-focus-visible:bg-gs-primary group-active:bg-gs-primary" />
        </div>
      )}
    </aside>
    </>
  );
};
