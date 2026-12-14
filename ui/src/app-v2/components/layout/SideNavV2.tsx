import React from 'react';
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
}) => {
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
    { id: 'shared-with-me', label: 'Shared with me', icon: 'users' },
    { id: 'favorites', label: 'Favorites', icon: 'star' },
    { id: 'transfers-activity', label: 'Transfers', icon: 'arrow-up-down' },
    { id: 'bin-trash', label: 'Bin', icon: 'trash-2' },
  ];

  return (
    <aside className="relative md:fixed left-0 top-0 h-auto md:h-screen w-full md:w-72 bg-gs-surface border-b md:border-b-0 md:border-r border-gs-border z-50 flex flex-col justify-between">
      <div className="p-4 flex flex-col gap-5">
        <button
          type="button"
          aria-label="Dashboard"
          onClick={() => onSelectTab('dashboard')}
          className="flex items-center gap-2.5 rounded-gs-button px-1 py-1.5 text-left hover:bg-gs-surface-2 transition-colors"
        >
          <WeatherElement state={weatherState} size={32} decorative still />
          <span className="text-lg font-semibold text-gs-text">Enablit</span>
        </button>

        {/* Upload is absent from the DOM for viewers. */}
        {canUpload && (
          <Button variant="primary" icon="upload" onClick={onUploadClick} className="w-full">Upload</Button>
        )}

        <nav className="flex flex-col gap-0.5" aria-label="Sections">
          {tabs.map((tab) => {
            const active = currentTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                aria-label={tab.label}
                aria-current={active ? 'page' : undefined}
                onClick={() => onSelectTab(tab.id)}
                className={`flex min-h-10 w-full items-center justify-between rounded-gs-button px-3 text-left text-sm transition-colors ${
                  active ? 'bg-gs-primary-subtle font-semibold text-gs-primary-text' : 'text-gs-text-2 hover:bg-gs-surface-2 hover:text-gs-text'
                }`}
              >
                <span className="flex items-center gap-3">
                  <AppIcon name={tab.icon} size={18} />
                  {tab.label}
                </span>
                {tab.id === 'my-files' && (
                  <span className="font-mono text-xs text-gs-text-2">
                    {fileCount === undefined ? '—' : fileCount > 1000 ? `${(fileCount / 1000).toFixed(1)}K` : fileCount}
                  </span>
                )}
                {tab.id === 'transfers-activity' && transferSpeed && (
                  <span className="font-mono text-xs text-gs-text-2">{transferSpeed}</span>
                )}
              </button>
            );
          })}
        </nav>
      </div>

      <div className="p-4 flex flex-col gap-4 border-t border-gs-border">
        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between text-xs font-medium text-gs-text">
            <span className="flex items-center gap-1.5">
              <AppIcon name="hard-drive" size={16} />
              Phone storage
            </span>
            <span className="font-mono text-gs-text-2">{usedPct === null ? '—' : `${usedPct}%`}</span>
          </div>
          {usedPct === null ? (
            <div className="h-2 w-full rounded-full bg-gs-surface-2" />
          ) : (
            <div className="h-2 w-full overflow-hidden rounded-full bg-gs-surface-2" role="progressbar" aria-valuenow={usedPct} aria-valuemin={0} aria-valuemax={100} aria-label="Phone storage used">
              <div className="h-full rounded-full bg-gs-text-2 transition-all duration-300" style={{ width: `${usedPct}%` }} />
            </div>
          )}
          <div className="text-xs text-gs-text-2">
            {usedGb === null || totalGb === null ? 'Not measured yet' : `${usedGb} GB of ${totalGb} GB used`}
          </div>
        </div>

        <div className="flex items-center gap-3 rounded-gs-card border border-gs-border bg-gs-surface-2 p-3" data-testid="console-weather">
          <WeatherElement state={weatherState} size={44} decorative />
          <div className="min-w-0">
            <span className="block text-[13px] font-semibold text-gs-text">{connectionLabel}</span>
            <p className="text-xs leading-tight text-gs-text-2">
              {connectionDescription}{phoneName ? ` Phone: ${phoneName}.` : ''}
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={onDisconnect}
          className="flex min-h-10 w-full items-center justify-between rounded-gs-button px-1 text-sm text-gs-text-2 hover:text-gs-text transition-colors"
        >
          <span className="flex items-center gap-2">
            <AppIcon name="power" size={16} />
            Sign out
          </span>
          <AppIcon name="chevron-right" size={16} />
        </button>
      </div>
    </aside>
  );
};
