import React, { useEffect, useState } from 'react';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import type { RequestState } from '../../lib/requestState';
import { createVaultMetadata, lockVault, unlockVault, type VaultMetadata } from '../../../app/lib/crypto';
import type { ShareRecord } from '../../lib/shareApi';

interface SettingsViewV2Props {
  phoneName?: string;
  transportMode?: string;
  isNodePublic?: boolean;
  onTogglePublic?: () => void;
  onResetPassword?: () => void;
  onLogout?: () => void;
  requestState?: RequestState<unknown>;
  onRetry?: () => void;
  request?: (path: string, init?: RequestInit) => Promise<Response>;
  shares?: readonly ShareRecord[];
  sharesState?: RequestState<readonly ShareRecord[]>;
  onRefreshShares?: () => void;
  onRevokeShare?: (token: string) => Promise<void>;
  onVaultChanged?: () => void;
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
  request,
  shares = [],
  sharesState,
  onRefreshShares,
  onRevokeShare,
  onVaultChanged,
}) => {
  const [activeTab, setActiveTab] = useState<'General' | 'Security'>('General');
  const { canTogglePublic, role, canViewSharedLinks: canManageShares } = usePermissions();
  const displayPhoneName = phoneName?.trim() || 'Host name unavailable';
  const displayTransportMode = transportMode?.trim() || 'Unknown';
  const publicAccessStatus = typeof isNodePublic === 'boolean'
    ? (isNodePublic ? 'Enabled' : 'Disabled')
    : 'Unknown';
  const canChangePublicAccess = canTogglePublic && Boolean(onTogglePublic);
  const [vaultStatus, setVaultStatus] = useState<'loading' | 'UNCONFIGURED' | 'CONFIGURED' | 'LEGACY_DATA_PRESENT' | 'CORRUPT' | 'error'>('loading');
  const [vaultMetadata, setVaultMetadata] = useState<VaultMetadata | null>(null);
  const [vaultPassphrase, setVaultPassphrase] = useState('');
  const [vaultConfirmation, setVaultConfirmation] = useState('');
  const [vaultBusy, setVaultBusy] = useState(false);
  const [vaultMessage, setVaultMessage] = useState<string | null>(null);

  const loadVaultMetadata = async () => {
    if (!request) return;
    setVaultStatus('loading');
    setVaultMessage(null);
    try {
      const response = await request('/api/vault/metadata');
      const data = await response.json().catch(() => ({}));
      if (data.status === 'CORRUPT') {
        setVaultStatus('CORRUPT');
        setVaultMetadata(null);
        setVaultMessage(data.error || 'Vault metadata is corrupt.');
        return;
      }
      if (!response.ok) throw new Error(data?.error || `Vault metadata unavailable (HTTP ${response.status}).`);
      if (!['UNCONFIGURED', 'CONFIGURED', 'LEGACY_DATA_PRESENT', 'CORRUPT'].includes(data.status)) throw new Error('The host returned an invalid vault state.');
      setVaultStatus(data.status);
      setVaultMetadata(data.status === 'CONFIGURED' ? data.metadata as VaultMetadata : null);
    } catch (error) {
      setVaultStatus('error');
      setVaultMetadata(null);
      setVaultMessage(error instanceof Error ? error.message : 'Vault metadata unavailable.');
    }
  };

  useEffect(() => { void loadVaultMetadata(); }, [request]);

  const configureVault = async () => {
    if (!request) return;
    if (vaultPassphrase !== vaultConfirmation) { setVaultMessage('Vault passphrases do not match.'); return; }
    setVaultBusy(true); setVaultMessage(null); lockVault();
    try {
      const created = await createVaultMetadata(vaultPassphrase);
      const response = await request('/api/vault/metadata', {
        method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(created.metadata),
      });
      if (!response.ok) { lockVault(); throw new Error(`Vault setup was not saved (HTTP ${response.status}).`); }
      setVaultMetadata(created.metadata);
      setVaultStatus('CONFIGURED');
      setVaultPassphrase(''); setVaultConfirmation('');
      setVaultMessage('Vault configured on the host. The key remains in this browser session only.');
      onVaultChanged?.();
    } catch (error) {
      lockVault();
      setVaultMessage(error instanceof Error ? error.message : 'Vault setup failed.');
    } finally { setVaultBusy(false); }
  };

  const unlockConfiguredVault = async () => {
    if (!vaultMetadata) return;
    setVaultBusy(true); setVaultMessage(null); lockVault();
    try {
      await unlockVault(vaultPassphrase, vaultMetadata);
      setVaultPassphrase('');
      setVaultMessage('Vault unlocked for this browser session.');
      onVaultChanged?.();
    } catch { lockVault(); setVaultMessage('Incorrect vault passphrase or tampered vault metadata.'); }
    finally { setVaultBusy(false); }
  };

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

          {canManageShares && (
            <section className="pt-4 border-t-2 border-primary flex flex-col gap-3" aria-labelledby="active-shares-title">
              <div className="flex items-center justify-between gap-3">
                <div>
                  <h3 id="active-shares-title" className="font-headline font-bold text-base uppercase text-on-surface">Active Public Shares</h3>
                  <p className="font-body text-xs text-on-surface-variant">Revoke a confirmed host link before its expiry.</p>
                </div>
                {onRefreshShares && <button type="button" onClick={onRefreshShares} className="px-3 py-1.5 border-2 border-primary font-headline text-xs font-bold uppercase">Refresh</button>}
              </div>
              {sharesState?.status === 'loading' && <div role="status" className="p-3 border-2 border-primary font-headline text-xs font-bold uppercase">Loading active shares…</div>}
              {sharesState && ['error', 'offline', 'expired', 'disconnected'].includes(sharesState.status) && <ErrorStateV2 compact kind={sharesState.errorKind} message={sharesState.message || 'Active shares are unavailable. No link was changed.'} onRetry={onRefreshShares} />}
              {sharesState?.status !== 'loading' && !['error', 'offline', 'expired', 'disconnected'].includes(sharesState?.status || '') && shares.length === 0 && <p className="p-3 border border-primary text-xs text-on-surface-variant">No active public shares confirmed by the host.</p>}
              {shares.map(share => <ShareRow key={share.token} share={share} onRevoke={onRevokeShare} />)}
            </section>
          )}

          <section className="pt-4 border-t-2 border-primary flex flex-col gap-3" aria-labelledby="vault-access-title">
            <div>
              <h3 id="vault-access-title" className="font-headline font-bold text-base uppercase text-on-surface">Encrypted Vault</h3>
              <p className="font-body text-xs text-on-surface-variant">The passphrase is never sent to the host. Only versioned public metadata is stored there; the active key is memory-only.</p>
            </div>
            {vaultStatus === 'loading' && <div aria-live="polite" className="p-3 border-2 border-primary font-headline text-xs font-bold uppercase">Checking vault metadata…</div>}
            {vaultStatus === 'error' && <ErrorStateV2 compact message={vaultMessage || 'Vault metadata unavailable. No vault action was performed.'} onRetry={() => { void loadVaultMetadata(); }} />}
            {vaultStatus === 'LEGACY_DATA_PRESENT' && <p role="alert" className="p-3 border-2 border-error text-error text-xs">Existing SecureVault data needs an explicit migration before this vault can be configured. No data was changed.</p>}
            {vaultStatus === 'CORRUPT' && <p role="alert" className="p-3 border-2 border-error text-error text-xs">Vault metadata is corrupt. Unlocking is disabled; recover or replace the vault only through a reviewed migration.</p>}
            {vaultStatus === 'UNCONFIGURED' && role === 'OWNER' && <VaultPassphraseForm busy={vaultBusy} passphrase={vaultPassphrase} confirmation={vaultConfirmation} setPassphrase={setVaultPassphrase} setConfirmation={setVaultConfirmation} onSubmit={() => { void configureVault(); }} submitLabel="Configure vault" />}
            {vaultStatus === 'UNCONFIGURED' && role !== 'OWNER' && <p className="p-3 border border-primary text-xs text-on-surface-variant">The owner must configure this vault before it can be unlocked.</p>}
            {vaultStatus === 'CONFIGURED' && <VaultPassphraseForm busy={vaultBusy} passphrase={vaultPassphrase} setPassphrase={setVaultPassphrase} onSubmit={() => { void unlockConfiguredVault(); }} submitLabel="Unlock vault" />}
            {vaultMessage && <p role="status" className="p-3 border border-primary text-xs text-on-surface-variant">{vaultMessage}</p>}
          </section>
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

const ShareRow: React.FC<{ share: ShareRecord; onRevoke?: (token: string) => Promise<void> }> = ({ share, onRevoke }) => {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const handleRevoke = async () => {
    if (!onRevoke || busy || !window.confirm(`Revoke the public share for ${share.path}?`)) return;
    setBusy(true); setMessage(null);
    try { await onRevoke(share.token); }
    catch (error) { setMessage(error instanceof Error ? error.message : 'Share revocation failed.'); }
    finally { setBusy(false); }
  };
  return (
    <div className="p-3 border-2 border-primary bg-surface flex flex-col gap-2">
      <div className="flex flex-col md:flex-row md:items-center md:justify-between gap-2">
        <div className="min-w-0">
          <div className="font-headline font-bold text-sm text-on-surface truncate">{share.path}</div>
          <div className="font-body text-xs text-on-surface-variant">{share.permission === 'READ_WRITE' ? 'Read and upload' : 'Read only'} · expires {new Date(share.expiresAt).toLocaleString()}</div>
        </div>
        <button type="button" disabled={busy} onClick={() => { void handleRevoke(); }} className="px-3 py-1.5 border-2 border-error text-error font-headline text-xs font-bold uppercase disabled:opacity-50">
          {busy ? 'Revoking…' : 'Revoke link'}
        </button>
      </div>
      {message && <div role="alert" className="text-xs text-error">{message}</div>}
    </div>
  );
};

const VaultPassphraseForm: React.FC<{
  busy: boolean;
  passphrase: string;
  confirmation?: string;
  setPassphrase: (value: string) => void;
  setConfirmation?: (value: string) => void;
  onSubmit: () => void;
  submitLabel: string;
}> = ({ busy, passphrase, confirmation, setPassphrase, setConfirmation, onSubmit, submitLabel }) => (
  <form onSubmit={event => { event.preventDefault(); onSubmit(); }} className="flex flex-col gap-3">
    <label className="flex flex-col gap-1 text-xs font-headline font-bold uppercase">
      Vault passphrase
      <input type="password" minLength={8} maxLength={1024} required value={passphrase} onChange={event => setPassphrase(event.target.value)} autoComplete="new-password" className="bg-surface border-2 border-primary p-2 font-body text-sm" />
    </label>
    {setConfirmation && <label className="flex flex-col gap-1 text-xs font-headline font-bold uppercase">
      Confirm passphrase
      <input type="password" minLength={8} maxLength={1024} required value={confirmation || ''} onChange={event => setConfirmation(event.target.value)} autoComplete="new-password" className="bg-surface border-2 border-primary p-2 font-body text-sm" />
    </label>}
    <button type="submit" disabled={busy} className="self-start px-4 py-2 bg-primary text-on-primary border-2 border-primary font-headline text-xs font-bold uppercase disabled:opacity-50">
      {busy ? 'Working…' : submitLabel}
    </button>
  </form>
);
