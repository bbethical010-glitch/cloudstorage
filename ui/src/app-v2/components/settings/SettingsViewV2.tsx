import React, { useState } from 'react';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';

interface SettingsViewV2Props {
  phoneName?: string;
  transportMode?: string;
  isNodePublic?: boolean;
  onTogglePublic?: () => void;
  onResetPassword?: () => void;
  onLogout?: () => void;
}

export const SettingsViewV2: React.FC<SettingsViewV2Props> = ({
  phoneName = 'Pixel 7 Pro',
  transportMode = 'Direct Local Wi-Fi (P2P)',
  isNodePublic = false,
  onTogglePublic,
  onResetPassword,
  onLogout,
}) => {
  const [activeTab, setActiveTab] = useState<'General' | 'Security'>('General');
  const { canTogglePublic, role } = usePermissions();

  return (
    <div className="p-6 md:p-8 flex flex-col gap-6 max-w-4xl mx-auto w-full">
      {/* Title */}
      <div className="flex flex-col gap-1 pb-4 border-b-2 border-primary">
        <h1 className="text-3xl font-headline font-extrabold uppercase tracking-tight text-on-surface">
          Node Settings &amp; Security
        </h1>
        <p className="font-body text-xs text-on-surface-variant">
          Manage direct node connection, security policy, and guest credentials.
        </p>
      </div>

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
              <div className="font-body text-xs text-on-surface-variant">Connected Android smartphone</div>
            </div>
            <span className="font-headline font-extrabold text-sm text-primary uppercase">{phoneName}</span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Transport Mode</div>
              <div className="font-body text-xs text-on-surface-variant">Active data transport channel</div>
            </div>
            <span className="px-2 py-0.5 bg-primary-container text-on-primary-container border border-primary font-headline text-xs font-bold uppercase">
              {transportMode}
            </span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Active Session Role</div>
              <div className="font-body text-xs text-on-surface-variant">Role permissions for this browser</div>
            </div>
            <span className="font-headline font-bold text-sm text-secondary uppercase">{role}</span>
          </div>

          {canTogglePublic && onTogglePublic && (
            <div className="flex justify-between items-center py-2 border-b border-primary/10">
              <div>
                <div className="font-headline font-bold text-sm text-on-surface uppercase">Public LAN Guest Access</div>
                <div className="font-body text-xs text-on-surface-variant">Allow unauthenticated guests on local Wi-Fi</div>
              </div>
              <button
                onClick={onTogglePublic}
                className="px-3 py-1.5 bg-surface border-2 border-primary font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a] hover:bg-primary-container transition-all"
              >
                {isNodePublic ? 'Disable' : 'Enable'}
              </button>
            </div>
          )}

          {onResetPassword && (
            <div className="flex justify-between items-center py-2">
              <div>
                <div className="font-headline font-bold text-sm text-on-surface uppercase">Reset Node Password</div>
                <div className="font-body text-xs text-on-surface-variant">Request password reset on your Android phone</div>
              </div>
              <button
                onClick={onResetPassword}
                className="px-3 py-1.5 bg-surface border-2 border-primary font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a] hover:bg-primary-container transition-all"
              >
                Reset Password
              </button>
            </div>
          )}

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
            Security &amp; Encryption Guarantees
          </h3>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Zero Cloud Storage</div>
              <div className="font-body text-xs text-on-surface-variant">No intermediary server stores file bytes</div>
            </div>
            <span className="font-headline font-bold text-xs text-primary uppercase bg-primary-container px-2 py-0.5 border border-primary">
              Enforced
            </span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-primary/10">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Transport Layer Encryption</div>
              <div className="font-body text-xs text-on-surface-variant">P2P TLSv1.3 end-to-end encrypted</div>
            </div>
            <span className="font-headline font-bold text-xs text-primary uppercase bg-primary-container px-2 py-0.5 border border-primary">
              Active
            </span>
          </div>

          <div className="flex justify-between items-center py-2">
            <div>
              <div className="font-headline font-bold text-sm text-on-surface uppercase">Session Timeout</div>
              <div className="font-body text-xs text-on-surface-variant">Max session duration before re-authentication</div>
            </div>
            <span className="font-headline font-bold text-xs text-on-surface">24 Hours Absolute</span>
          </div>
        </div>
      )}
    </div>
  );
};
