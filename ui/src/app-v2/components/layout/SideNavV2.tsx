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
    <aside className="relative md:fixed left-0 top-0 h-auto md:h-screen w-full md:w-72 bg-surface-container-low border-b-2 md:border-b-0 md:border-r-2 border-primary z-50 flex flex-col justify-between select-none">
      <div className="p-4 flex flex-col gap-6">
        {/* Brand Header */}
        <button
          type="button"
          aria-label="Dashboard"
          onClick={() => onSelectTab('dashboard')}
          className="flex items-center justify-between pb-3 border-b-2 border-primary text-left w-full hover:bg-surface-container-high transition-colors cursor-pointer"
        >
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 bg-secondary border-2 border-primary flex items-center justify-center shadow-[2px_2px_0px_#1a1a1a]">
              <span className="material-symbols-outlined text-surface text-[18px] animate-flame">
                local_fire_department
              </span>
            </div>
            <div>
              <span className="font-headline font-extrabold text-lg tracking-tight uppercase leading-none block">
                ENABLIT
              </span>
              <span className="font-headline text-[9px] font-bold text-on-surface-variant tracking-wider uppercase">
                 Host storage access
              </span>
            </div>
          </div>
          <span className="text-[10px] font-headline font-bold uppercase px-1.5 py-0.5 border border-primary bg-primary-container text-on-primary-container">
             HOST
          </span>
        </button>

        {/* Upload Trigger: STRICTLY ABSENT from DOM for VIEWER */}
        {canUpload && (
          <button
            onClick={onUploadClick}
            className="w-full flex items-center justify-center gap-2 py-3 px-4 bg-primary-container text-on-primary-container border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] hover:bg-primary hover:text-on-primary transition-all duration-150 font-headline font-bold text-sm uppercase tracking-wider active:translate-x-0.5 active:translate-y-0.5 active:shadow-[2px_2px_0px_#1a1a1a]"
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
                ? 'bg-primary-container text-on-primary-container font-bold border-2 border-primary shadow-[3px_3px_0px_#1a1a1a]'
                : 'text-on-surface-variant hover:text-on-surface hover:bg-surface-container-high'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">folder</span>
              My Files
            </span>
            <span className="text-[11px] font-headline font-bold px-1.5 py-0.5 border border-outline bg-surface-bright">
              {fileCount === undefined ? '—' : fileCount > 1000 ? `${(fileCount / 1000).toFixed(1)}K` : fileCount}
            </span>
          </button>

          {/* Shared with Me */}
          <button
            onClick={() => onSelectTab('shared-with-me')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'shared-with-me'
                ? 'bg-primary-container text-on-primary-container font-bold border-2 border-primary shadow-[3px_3px_0px_#1a1a1a]'
                : 'text-on-surface-variant hover:text-on-surface hover:bg-surface-container-high'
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
                ? 'bg-primary-container text-on-primary-container font-bold border-2 border-primary shadow-[3px_3px_0px_#1a1a1a]'
                : 'text-on-surface-variant hover:text-on-surface hover:bg-surface-container-high'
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
                ? 'bg-primary-container text-on-primary-container font-bold border-2 border-primary shadow-[3px_3px_0px_#1a1a1a]'
                : 'text-on-surface-variant hover:text-on-surface hover:bg-surface-container-high'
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
                ? 'bg-primary-container text-on-primary-container font-bold border-2 border-primary shadow-[3px_3px_0px_#1a1a1a]'
                : 'text-on-surface-variant hover:text-on-surface hover:bg-surface-container-high'
            }`}
          >
            <span className="flex items-center gap-3">
              <span className="material-symbols-outlined text-[20px]">sync_alt</span>
              Transfers
            </span>
            <span className="text-[10px] font-headline font-bold px-1.5 py-0.5 bg-secondary text-surface border border-primary animate-pulse">
              {transferSpeed || '—'}
            </span>
          </button>

          {/* Bin / Trash */}
          <button
            onClick={() => onSelectTab('bin-trash')}
            className={`w-full flex items-center justify-between px-3 py-2 uppercase tracking-tight transition-all font-headline text-sm font-semibold text-left ${
              currentTab === 'bin-trash'
                ? 'bg-primary-container text-on-primary-container font-bold border-2 border-primary shadow-[3px_3px_0px_#1a1a1a]'
                : 'text-on-surface-variant hover:text-on-surface hover:bg-surface-container-high'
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
      <div className="p-4 flex flex-col gap-4 border-t-2 border-primary bg-surface">
        {/* Storage Bar */}
        <div className="flex flex-col gap-1.5">
          <div className="flex justify-between items-center text-xs font-headline font-bold uppercase">
            <span className="flex items-center gap-1.5">
              <span className="material-symbols-outlined text-[16px]">smartphone</span>
              Phone Storage
            </span>
            <span className="text-on-surface-variant">{usedPct === null ? '—' : `${usedPct}%`}</span>
          </div>
          {usedPct === null ? (
            <div className="w-full h-3 border-2 border-primary bg-surface-bright flex items-center justify-center">
              <span className="text-[8px] font-headline font-bold uppercase text-on-surface-variant">Not measured</span>
            </div>
          ) : (
            <div className="w-full h-3 border-2 border-primary bg-surface-bright overflow-hidden p-0.5">
              <div className="h-full bg-secondary border-r border-primary transition-all duration-300" style={{ width: `${usedPct}%` }} />
            </div>
          )}
          <div className="text-[11px] font-headline font-semibold text-on-surface-variant uppercase">
            {usedGb === null || totalGb === null ? 'Storage capacity unavailable' : `${usedGb} GB of ${totalGb} GB Used`}
          </div>
        </div>

        {/* Bonfire Status Badge */}
        <div className="p-3 bg-primary text-on-primary border-2 border-primary shadow-[3px_3px_0px_#e63b2e] animate-bonfire">
          <div className="flex items-center justify-between mb-1">
            <span className="text-xs font-headline font-bold text-primary-fixed uppercase tracking-wider flex items-center gap-1.5">
              <span className="material-symbols-outlined text-[14px] text-primary-fixed animate-flame">flare</span>
              {connectionLabel}
            </span>
            <span className="w-2 h-2 rounded-full bg-primary-fixed animate-ping" />
          </div>
          <p className="text-[11px] text-inverse-on-surface font-body opacity-90 leading-tight">
            {connectionDescription}{phoneName ? ` Host: ${phoneName}.` : ''}
          </p>
        </div>

        {/* Disconnect Action */}
        <button
          onClick={onDisconnect}
          className="w-full flex items-center justify-between text-xs font-headline font-bold uppercase text-on-surface-variant hover:text-secondary py-1 tracking-wider transition-colors"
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
