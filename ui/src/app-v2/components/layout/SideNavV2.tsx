import React from 'react';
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
  onDisconnect?: () => void;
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
  onDisconnect,
}) => {
  const { canUpload } = usePermissions();

  const measuredStorage = Boolean(storage && storage.totalBytes > 0 && storage.usedBytes >= 0 && storage.usedBytes <= storage.totalBytes);
  const totalGb = measuredStorage ? (storage!.totalBytes / 1e9).toFixed(1) : null;
  const usedGb = measuredStorage ? (storage!.usedBytes / 1e9).toFixed(1) : null;
  const usedPct = measuredStorage ? Math.min(100, Math.round((storage!.usedBytes / storage!.totalBytes) * 100)) : null;
  const connectionLabel = connectionStatus === 'direct' ? 'Direct transport reported'
    : connectionStatus === 'relay' ? 'Host request path active'
      : connectionStatus === 'connecting' ? 'Connecting to host'
        : connectionStatus === 'offline' ? 'Host offline'
          : connectionStatus === 'failed' ? 'Connection failed' : 'Connection state unknown';
  const connectionDescription = connectionStatus === 'direct' ? 'The active controller reported a direct transport.'
    : connectionStatus === 'relay' ? 'Authenticated host requests are available; transport details are not reported.'
      : connectionStatus === 'connecting' ? 'Waiting for the host connection to become usable.'
        : connectionStatus === 'offline' ? 'Reconnect to continue using host operations.'
          : connectionStatus === 'failed' ? 'The connection attempt failed. Retry to try again.'
            : 'Waiting for a verified connection state.';

  return (
    <aside className="relative md:fixed left-0 top-0 h-auto md:h-screen w-full md:w-72 bg-gs-surface-2 border-b-2 md:border-b-0 md:border-r-2 border-gs-border z-50 flex flex-col justify-between select-none">
      <div className="p-4 flex flex-col gap-6">
        {/* Brand Header */}
        <button
          type="button"
          aria-label="Dashboard"
          onClick={() => onSelectTab('dashboard')}
          className="flex items-center justify-between pb-3 border-b-2 border-gs-border text-left w-full hover:bg-gs-surface-3 transition-colors cursor-pointer"
        >
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 bg-gs-error-bg border-2 border-gs-border flex items-center justify-center">
              <span className="material-symbols-outlined text-gs-bg text-[18px] animate-flame">
                local_fire_department
              </span>
            </div>
            <div>
              <span className="font-headline font-extrabold text-lg tracking-tight uppercase leading-none block">
                ENABLIT
              </span>
              <span className="font-headline text-[9px] font-bold text-gs-text-2 tracking-wider uppercase">
                 Host storage access
              </span>
            </div>
          </div>
          <span className="text-[10px] font-headline font-bold uppercase px-1.5 py-0.5 border border-gs-border bg-gs-primary-subtle text-gs-primary-text">
             HOST
          </span>
        </button>

        {/* Upload Trigger: STRICTLY ABSENT from DOM for VIEWER */}
        {canUpload && (
          <button
            onClick={onUploadClick}
            className="w-full flex items-center justify-center gap-2 py-3 px-4 bg-gs-primary text-gs-on-primary border-2 border-gs-border hover:bg-gs-text hover:text-gs-bg transition-all duration-150 font-headline font-bold text-sm uppercase tracking-wider"
          >
            <span className="material-symbols-outlined text-[20px]">add_circle</span>
            <span>+ New / Upload</span>
          </button>
        )}

        {/* Navigation Links */}
        <nav className="flex flex-col gap-1.5">
          {/* My Files */}
          <button
            type="button"
            aria-label="My Files"
            onClick={() => onSelectTab('my-files')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'my-files'
                ? 'bg-gs-primary-subtle text-gs-primary-text font-bold border-2 border-gs-border '
                : 'text-gs-text-2 hover:text-gs-text hover:bg-gs-surface-3'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">folder</span>
              My Files
            </span>
            <span className="text-[11px] font-headline font-bold px-1.5 py-0.5 border border-gs-control-border bg-gs-surface">
              {fileCount === undefined ? '—' : fileCount > 1000 ? `${(fileCount / 1000).toFixed(1)}K` : fileCount}
            </span>
          </button>

          {/* Shared with Me */}
          <button
            onClick={() => onSelectTab('shared-with-me')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'shared-with-me'
                ? 'bg-gs-primary-subtle text-gs-primary-text font-bold border-2 border-gs-border '
                : 'text-gs-text-2 hover:text-gs-text hover:bg-gs-surface-3'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">group</span>
              Shared with Me
            </span>
          </button>

          {/* Recent */}
          <button
            onClick={() => onSelectTab('recent')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'recent'
                ? 'bg-gs-primary-subtle text-gs-primary-text font-bold border-2 border-gs-border '
                : 'text-gs-text-2 hover:text-gs-text hover:bg-gs-surface-3'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">schedule</span>
              Recent
            </span>
          </button>

          {/* Favorites */}
          <button
            onClick={() => onSelectTab('favorites')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'favorites'
                ? 'bg-gs-primary-subtle text-gs-primary-text font-bold border-2 border-gs-border '
                : 'text-gs-text-2 hover:text-gs-text hover:bg-gs-surface-3'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">star</span>
              Favorites
            </span>
          </button>

          {/* Transfers */}
          <button
            onClick={() => onSelectTab('transfers-activity')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'transfers-activity'
                ? 'bg-gs-primary-subtle text-gs-primary-text font-bold border-2 border-gs-border '
                : 'text-gs-text-2 hover:text-gs-text hover:bg-gs-surface-3'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">sync_alt</span>
              Transfers
            </span>
            <span className="text-[10px] font-headline font-bold px-1.5 py-0.5 bg-gs-error-bg text-gs-error border border-gs-border animate-pulse">
              {transferSpeed || '—'}
            </span>
          </button>

          {/* Bin / Trash */}
          <button
            onClick={() => onSelectTab('bin-trash')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'bin-trash'
                ? 'bg-gs-primary-subtle text-gs-primary-text font-bold border-2 border-gs-border '
                : 'text-gs-text-2 hover:text-gs-text hover:bg-gs-surface-3'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">delete</span>
              Bin / Trash
            </span>
          </button>
        </nav>
      </div>

      {/* Bottom Telemetry & Disconnect */}
      <div className="p-4 flex flex-col gap-4 border-t-2 border-gs-border bg-gs-bg">
        {/* Storage Bar */}
        <div className="flex flex-col gap-1.5">
          <div className="flex justify-between items-center text-xs font-headline font-bold uppercase">
            <span className="flex items-center gap-1.5">
              <span className="material-symbols-outlined text-[16px]">smartphone</span>
              Phone Storage
            </span>
            <span className="text-gs-text-2">{usedPct === null ? '—' : `${usedPct}%`}</span>
          </div>
          {usedPct === null ? (
            <div className="w-full h-3 border-2 border-gs-border bg-gs-surface flex items-center justify-center">
              <span className="text-[8px] font-headline font-bold uppercase text-gs-text-2">Not measured</span>
            </div>
          ) : (
            <div className="w-full h-3 border-2 border-gs-border bg-gs-surface overflow-hidden p-0.5">
              <div className="h-full bg-gs-error-bg border-r border-gs-border transition-all duration-300" style={{ width: `${usedPct}%` }} />
            </div>
          )}
          <div className="text-[11px] font-headline font-semibold text-gs-text-2 uppercase">
            {usedGb === null || totalGb === null ? 'Storage capacity unavailable' : `${usedGb} GB of ${totalGb} GB Used`}
          </div>
        </div>

        {/* Bonfire Status Badge */}
        <div className="p-3 bg-gs-text text-gs-bg border-2 border-gs-border animate-bonfire">
          <div className="flex items-center justify-between mb-1">
            <span className="text-xs font-headline font-bold text-gs-bg uppercase tracking-wider flex items-center gap-1.5">
              <span className="material-symbols-outlined text-[14px] text-gs-bg animate-flame">flare</span>
              {connectionLabel}
            </span>
            <span className="w-2 h-2 rounded-full bg-gs-primary-subtle animate-ping" />
          </div>
          <p className="text-[11px] text-inverse-on-surface font-body opacity-90 leading-tight">
            {connectionDescription}{phoneName ? ` Host: ${phoneName}.` : ''}
          </p>
        </div>

        {/* Disconnect Action */}
        <button
          onClick={onDisconnect}
          className="w-full flex items-center justify-between text-xs font-headline font-bold uppercase text-gs-text-2 hover:text-gs-primary-text py-1 tracking-wider transition-colors"
        >
          <span className="flex items-center gap-2">
            <span className="material-symbols-outlined text-[16px]">power_settings_new</span>
            Disconnect Node
          </span>
          <span className="material-symbols-outlined text-[16px]">chevron_right</span>
        </button>
      </div>
    </aside>
  );
};
