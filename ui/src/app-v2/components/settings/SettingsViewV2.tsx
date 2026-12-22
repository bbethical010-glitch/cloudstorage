import React from 'react';
import { roleLabel, usePermissions } from '../../../../src/app/hooks/usePermissions';
import { Button } from '../ui/controls';
import { Card } from '../ui/feedback';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import { AppearanceSettingV2 } from './AppearanceSettingV2';
import type { RequestState } from '../../lib/requestState';
import type { ShareRecord } from '../../lib/shareApi';
import { ShareLinksListV2 } from '../shared/ShareLinksListV2';

interface SettingsViewV2Props {
  phoneName?: string;
  transportMode?: string;
  isNodePublic?: boolean;
  onTogglePublic?: () => void;
  onResetPassword?: () => void;
  onLogout?: () => void;
  requestState?: RequestState<unknown>;
  onRetry?: () => void;
  shares?: readonly ShareRecord[];
  sharesState?: RequestState<readonly ShareRecord[]>;
  onRefreshShares?: () => void;
  onRevokeShare?: (token: string) => Promise<void>;
}

export const SettingsViewV2: React.FC<SettingsViewV2Props> = ({
  phoneName,
  transportMode,
  isNodePublic,
  onTogglePublic,
  onResetPassword,
  onLogout,
  requestState,
  onRetry,
  shares = [],
  sharesState,
  onRefreshShares,
  onRevokeShare,
}) => {
  const { canTogglePublic, role, canViewSharedLinks: canManageShares } = usePermissions();
  const displayPhoneName = phoneName?.trim() || 'Not shared';
  const displayTransportMode = transportMode?.trim() || 'Unknown';
  const publicAccessStatus = typeof isNodePublic === 'boolean'
    ? (isNodePublic ? 'Enabled' : 'Disabled')
    : 'Unknown';
  const canChangePublicAccess = canTogglePublic && Boolean(onTogglePublic);

  const rowLabel = 'font-headline text-base font-semibold text-gs-text';
  const rowHint = 'text-xs text-gs-text-2';
  const failed = (status?: string) => Boolean(status && ['error', 'offline', 'expired', 'disconnected'].includes(status));

  return (
    <div className="p-7 flex flex-col gap-6 max-w-3xl w-full">
      <div className="flex flex-col gap-1">
        <h1 className="text-[40px] leading-[44px] font-bold text-gs-text">Settings</h1>
        <p className="text-sm text-gs-text-2">What this browser can do with your cloud.</p>
      </div>

      {requestState?.status === 'loading' && (
        <div role="status" aria-live="polite" className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text-2">Loading settings…</div>
      )}
      {requestState && failed(requestState.status) && (
        <ErrorStateV2 compact kind={requestState.errorKind} message={requestState.message || 'Couldn’t load settings. Nothing was changed.'} onRetry={onRetry} />
      )}

      <AppearanceSettingV2 />

      <Card className="flex flex-col divide-y divide-gs-border">
        <div className="flex items-center justify-between gap-4 pb-3">
          <div><div className={rowLabel}>Phone</div><div className={rowHint}>The phone this cloud lives on</div></div>
          <span className="text-sm text-gs-text">{displayPhoneName}</span>
        </div>
        {transportMode && (
          <div className="flex items-center justify-between gap-4 py-3">
            <div><div className={rowLabel}>Connection</div><div className={rowHint}>How this browser reaches your phone</div></div>
            <span className="text-sm text-gs-text">{displayTransportMode}</span>
          </div>
        )}
        <div className="flex items-center justify-between gap-4 py-3">
          <div><div className={rowLabel}>Your role</div><div className={rowHint}>What you can do here</div></div>
          <span className="text-sm font-medium text-gs-text">{roleLabel(role)}</span>
        </div>
        {canChangePublicAccess && (
          <div className="flex items-center justify-between gap-4 py-3">
            <div><div className={rowLabel}>Guest access</div><div className={rowHint}>{publicAccessStatus}</div></div>
            <Button size="sm" onClick={onTogglePublic}>
              {typeof isNodePublic === 'boolean' ? (isNodePublic ? 'Turn off' : 'Turn on') : 'Change'}
            </Button>
          </div>
        )}
        {onResetPassword && (
          <div className="flex items-center justify-between gap-4 py-3">
            <div><div className={rowLabel}>Password</div><div className={rowHint}>Signs everyone out and asks for a new one on the phone</div></div>
            <Button size="sm" variant="quiet-destructive" onClick={onResetPassword}>Reset password</Button>
          </div>
        )}
        {onLogout && (
          <div className="pt-3">
            <Button variant="secondary" icon="power" onClick={onLogout}>Sign out of this browser</Button>
          </div>
        )}
      </Card>

      {canManageShares && (
        <section className="flex flex-col gap-3" aria-labelledby="active-shares-title">
          <div className="flex items-center justify-between gap-3">
            <div>
              <h2 id="active-shares-title" className="text-xl font-semibold text-gs-text">Share links</h2>
              <p className={rowHint}>Stop a link before it runs out on its own.</p>
            </div>
            {onRefreshShares && <Button size="sm" variant="tertiary" icon="refresh-cw" onClick={onRefreshShares}>Refresh</Button>}
          </div>
          <ShareLinksListV2 shares={shares} sharesState={sharesState} onRefresh={onRefreshShares} onRevoke={onRevokeShare} />
        </section>
      )}

    </div>
  );
};
