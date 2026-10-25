import React, { useState } from 'react';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import type { RequestState } from '../../lib/requestState';

interface SettingsViewV2Props {
  phoneName?: string;
  transportMode?: string;
  isNodePublic?: boolean;
  onTogglePublic?: () => void;
  onResetPassword?: () => void;
  onLogout?: () => void;
  requestState?: RequestState<unknown>;
  onRetry?: () => void;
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
}) => {
  const [activeTab, setActiveTab] = useState<'General' | 'Security'>('General');
  const { canTogglePublic, role } = usePermissions();
  const displayPhoneName = phoneName?.trim() || 'Host name unavailable';
  const displayTransportMode = transportMode?.trim() || 'Unknown';
  const publicAccessStatus = typeof isNodePublic === 'boolean'
    ? (isNodePublic ? 'Enabled' : 'Disabled')
    : 'Unknown';
  const canChangePublicAccess = canTogglePublic && Boolean(onTogglePublic);

  return (
    <div className="p-6 md:p-8 flex flex-col gap-6 max-w-4xl mx-auto w-full">
      {/* Title */}
      <div className="flex flex-col gap-1 pb-4 border-b-2 border-primary">
        <h1 className="text-3xl font-headline font-extrabold uppercase tracking-tight text-on-surface">
          Node Settings &amp; Security
        </h1>
        <p className="font-body text-xs text-on-surface-variant">
          Review host session information and the controls available to this session.
        </p>
      </div>

      {requestState?.status === 'loading' && (
        <div role="status" aria-live="polite" className="p-3 border-2 border-primary bg-surface-container-low font-headline text-xs font-bold uppercase">
          Loading host settings…
        </div>
      )}
      {requestState && ['error', 'offline', 'expired', 'disconnected'].includes(requestState.status) && (
        <ErrorStateV2
          compact
          kind={requestState.errorKind}
          message={requestState.message || 'Host settings are unavailable. No setting was changed.'}
          onRetry={onRetry}
        />
      )}

      {/* Tabs */}
      <div className="flex gap-2">
        <button
          onClick={() => setActiveTab('General')}
          className={`px-4 py-2 font-headline text-xs font-bold uppercase tracking-wider border-2 border-primary transition-all shadow-[2px_2px_0px_#1a1a1a] ${
            activeTab === 'General'
              ? 'bg-primary-container text-on-primary-container'
              : 'bg-surface-bright text-on-surface hover:bg-surface-container'
          }`}
        >
          General
        </button>
        <button
          onClick={() => setActiveTab('Security')}
          className={`px-4 py-2 font-headline text-xs font-bold uppercase tracking-wider border-2 border-primary transition-all shadow-[2px_2px_0px_#1a1a1a] ${
            activeTab === 'Security'
              ? 'bg-primary-container text-on-primary-container'
              : 'bg-surface-bright text-on-surface hover:bg-surface-container'
          }`}
        >
          Security &amp; Policy
        </button>
      </div>

      {activeTab === 'General' ? (
        <div className="bg-surface-bright border-2 border-primary p-6 shadow-[4px_4px_0px_#1a1a1a] flex flex-col gap-5">
          <h3 className="font-headline font-bold text-base uppercase text-on-surface border-b border-primary/20 pb-2">
            Node Information
          </h3>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Host Device</div>
              <div className="font-body text-xs text-on-surface-variant">
                {phoneName ? 'Name supplied by the active session' : 'Name unavailable from the active session'}
              </div>
            </div>
            <span className="font-headline font-extrabold text-sm text-primary uppercase">{displayPhoneName}</span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Transport Mode</div>
              <div className="font-body text-xs text-on-surface-variant">
                {transportMode ? 'Reported by the active connection state' : 'Transport state is not reported here'}
              </div>
            </div>
            <span className="px-2 py-0.5 bg-primary-container text-on-primary-container border border-primary font-headline text-xs font-bold uppercase">
              {displayTransportMode}
            </span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Active Session Role</div>
              <div className="font-body text-xs text-on-surface-variant">Role permissions for this browser</div>
            </div>
            <span className="font-headline font-bold text-sm text-secondary uppercase">{role}</span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Guest Access</div>
              <div className="font-body text-xs text-on-surface-variant">
                {canChangePublicAccess
                  ? 'Change is available through the configured host callback'
                  : 'Unavailable: no host control is configured for this session'}
              </div>
            </div>
            {canChangePublicAccess ? (
              <div className="flex items-center gap-2">
                <span className="font-headline font-bold text-xs text-primary uppercase">{publicAccessStatus}</span>
                <button
                  onClick={onTogglePublic}
                  className="px-3 py-1.5 bg-surface border-2 border-primary font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a] hover:bg-primary-container transition-all"
                >
                  {typeof isNodePublic === 'boolean' ? (isNodePublic ? 'Disable' : 'Enable') : 'Toggle'}
                </button>
              </div>
            ) : (
              <span className="font-headline font-bold text-xs text-on-surface-variant uppercase">Unavailable</span>
            )}
          </div>

          <div className="flex justify-between items-center py-2">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Reset Node Password</div>
              <div className="font-body text-xs text-on-surface-variant">
                {onResetPassword
                  ? 'Action is provided through the configured host callback'
                  : 'Unavailable: no password-reset action is configured for this session'}
              </div>
            </div>
            {onResetPassword ? (
              <button
                onClick={onResetPassword}
                className="px-3 py-1.5 bg-surface border-2 border-primary font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a] hover:bg-primary-container transition-all"
              >
                Reset Password
              </button>
            ) : (
              <span className="font-headline font-bold text-xs text-on-surface-variant uppercase">Unavailable</span>
            )}
          </div>

          {onLogout && (
            <div className="pt-4 border-t-2 border-primary">
              <button
                onClick={onLogout}
                className="px-4 py-2 bg-secondary text-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider shadow-[3px_3px_0px_#1a1a1a] hover:bg-error transition-all"
              >
                Disconnect Session
              </button>
            </div>
          )}
        </div>
      ) : (
        <div className="bg-surface-bright border-2 border-primary p-6 shadow-[4px_4px_0px_#1a1a1a] flex flex-col gap-5">
          <h3 className="font-headline font-bold text-base uppercase text-on-surface border-b border-primary/20 pb-2">
            Security &amp; Transport Status
          </h3>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Storage Handling</div>
              <div className="font-body text-xs text-on-surface-variant">Storage location and intermediary retention are not reported by this view</div>
            </div>
            <span className="font-headline font-bold text-xs text-on-surface-variant uppercase bg-surface-container px-2 py-0.5 border border-primary">
              Unknown
            </span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Transport Encryption</div>
              <div className="font-body text-xs text-on-surface-variant">Encryption status and protocol are not reported by this view</div>
            </div>
            <span className="font-headline font-bold text-xs text-on-surface-variant uppercase bg-surface-container px-2 py-0.5 border border-primary">
              Unknown
            </span>
          </div>

          <div className="flex justify-between items-center py-2">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Session Timeout</div>
              <div className="font-body text-xs text-on-surface-variant">Timeout value is not supplied to this view</div>
            </div>
            <span className="font-headline font-bold text-xs text-on-surface-variant uppercase">Unknown</span>
          </div>
        </div>
      )}
    </div>
  );
};
