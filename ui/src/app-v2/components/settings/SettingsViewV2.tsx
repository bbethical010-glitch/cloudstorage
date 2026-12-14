import React, { useEffect, useState } from 'react';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import { AppearanceSettingV2 } from './AppearanceSettingV2';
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
      <div className="flex flex-col gap-1 pb-4 border-b-2 border-gs-border">
        <h1 className="text-3xl font-headline font-extrabold uppercase tracking-tight text-gs-text">
          Node Settings &amp; Security
        </h1>
        <p className="font-body text-xs text-gs-text-2">
          Review host session information and the controls available to this session.
        </p>
      </div>

      {requestState?.status === 'loading' && (
        <div role="status" aria-live="polite" className="p-3 border-2 border-gs-border bg-gs-surface-2 font-headline text-xs font-bold uppercase">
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
          className={`px-4 py-2 font-headline text-xs font-bold uppercase tracking-wider border-2 border-gs-border transition-all ${
            activeTab === 'General'
              ? 'bg-gs-primary-subtle text-gs-primary-text'
              : 'bg-gs-surface text-gs-text hover:bg-gs-surface-2'
          }`}
        >
          General
        </button>
        <button
          onClick={() => setActiveTab('Security')}
          className={`px-4 py-2 font-headline text-xs font-bold uppercase tracking-wider border-2 border-gs-border transition-all ${
            activeTab === 'Security'
              ? 'bg-gs-primary-subtle text-gs-primary-text'
              : 'bg-gs-surface text-gs-text hover:bg-gs-surface-2'
          }`}
        >
          Security &amp; Policy
        </button>
      </div>

      {activeTab === 'General' && <AppearanceSettingV2 />}

      {activeTab === 'General' ? (
        <div className="bg-gs-surface border-2 border-gs-border p-6 flex flex-col gap-5">
          <h3 className="font-headline font-bold text-base uppercase text-gs-text border-b border-gs-border/20 pb-2">
            Node Information
          </h3>

          <div className="flex justify-between items-center py-2 border-b border-gs-border/10">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Host Device</div>
              <div className="font-body text-xs text-gs-text-2">
                {phoneName ? 'Name supplied by the active session' : 'Name unavailable from the active session'}
              </div>
            </div>
            <span className="font-headline font-extrabold text-sm text-gs-text uppercase">{displayPhoneName}</span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-gs-border/10">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Transport Mode</div>
              <div className="font-body text-xs text-gs-text-2">
                {transportMode ? 'Reported by the active connection state' : 'Transport state is not reported here'}
              </div>
            </div>
            <span className="px-2 py-0.5 bg-gs-primary-subtle text-gs-primary-text border border-gs-border font-headline text-xs font-bold uppercase">
              {displayTransportMode}
            </span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-gs-border/10">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Active Session Role</div>
              <div className="font-body text-xs text-gs-text-2">Role permissions for this browser</div>
            </div>
            <span className="font-headline font-bold text-sm text-gs-primary-text uppercase">{role}</span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-gs-border/10">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Guest Access</div>
              <div className="font-body text-xs text-gs-text-2">
                {canChangePublicAccess
                  ? 'Change is available through the configured host callback'
                  : 'Unavailable: no host control is configured for this session'}
              </div>
            </div>
            {canChangePublicAccess ? (
              <div className="flex items-center gap-2">
                <span className="font-headline font-bold text-xs text-gs-text uppercase">{publicAccessStatus}</span>
                <button
                  onClick={onTogglePublic}
                  className="px-3 py-1.5 bg-gs-bg border-2 border-gs-border font-headline text-xs font-bold uppercase hover:bg-gs-primary transition-all"
                >
                  {typeof isNodePublic === 'boolean' ? (isNodePublic ? 'Disable' : 'Enable') : 'Toggle'}
                </button>
              </div>
            ) : (
              <span className="font-headline font-bold text-xs text-gs-text-2 uppercase">Unavailable</span>
            )}
          </div>

          <div className="flex justify-between items-center py-2">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Reset Node Password</div>
              <div className="font-body text-xs text-gs-text-2">
                {onResetPassword
                  ? 'Action is provided through the configured host callback'
                  : 'Unavailable: no password-reset action is configured for this session'}
              </div>
            </div>
            {onResetPassword ? (
              <button
                onClick={onResetPassword}
                className="px-3 py-1.5 bg-gs-bg border-2 border-gs-border font-headline text-xs font-bold uppercase hover:bg-gs-primary transition-all"
              >
                Reset Password
              </button>
            ) : (
              <span className="font-headline font-bold text-xs text-gs-text-2 uppercase">Unavailable</span>
            )}
          </div>

          {onLogout && (
            <div className="pt-4 border-t-2 border-gs-border">
              <button
                onClick={onLogout}
                className="px-4 py-2 bg-gs-error-fill text-gs-on-error border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-error-fill transition-all"
              >
                Disconnect Session
              </button>
            </div>
          )}

          {canManageShares && (
            <section className="pt-4 border-t-2 border-gs-border flex flex-col gap-3" aria-labelledby="active-shares-title">
              <div className="flex items-center justify-between gap-3">
                <div>
                  <h3 id="active-shares-title" className="font-headline font-bold text-base uppercase text-gs-text">Active Public Shares</h3>
                  <p className="font-body text-xs text-gs-text-2">Revoke a confirmed host link before its expiry.</p>
                </div>
                {onRefreshShares && <button type="button" onClick={onRefreshShares} className="px-3 py-1.5 border-2 border-gs-border font-headline text-xs font-bold uppercase">Refresh</button>}
              </div>
              {sharesState?.status === 'loading' && <div role="status" className="p-3 border-2 border-gs-border font-headline text-xs font-bold uppercase">Loading active shares…</div>}
              {sharesState && ['error', 'offline', 'expired', 'disconnected'].includes(sharesState.status) && <ErrorStateV2 compact kind={sharesState.errorKind} message={sharesState.message || 'Active shares are unavailable. No link was changed.'} onRetry={onRefreshShares} />}
              {sharesState?.status !== 'loading' && !['error', 'offline', 'expired', 'disconnected'].includes(sharesState?.status || '') && shares.length === 0 && <p className="p-3 border border-gs-border text-xs text-gs-text-2">No active public shares confirmed by the host.</p>}
              {shares.map(share => <ShareRow key={share.token} share={share} onRevoke={onRevokeShare} />)}
            </section>
          )}

          <section className="pt-4 border-t-2 border-gs-border flex flex-col gap-3" aria-labelledby="vault-access-title">
            <div>
              <h3 id="vault-access-title" className="font-headline font-bold text-base uppercase text-gs-text">Encrypted Vault</h3>
              <p className="font-body text-xs text-gs-text-2">The passphrase is never sent to the host. Only versioned public metadata is stored there; the active key is memory-only.</p>
            </div>
            {vaultStatus === 'loading' && <div aria-live="polite" className="p-3 border-2 border-gs-border font-headline text-xs font-bold uppercase">Checking vault metadata…</div>}
            {vaultStatus === 'error' && <ErrorStateV2 compact message={vaultMessage || 'Vault metadata unavailable. No vault action was performed.'} onRetry={() => { void loadVaultMetadata(); }} />}
            {vaultStatus === 'LEGACY_DATA_PRESENT' && <p role="alert" className="p-3 border-2 border-gs-error text-gs-error text-xs">Existing SecureVault data needs an explicit migration before this vault can be configured. No data was changed.</p>}
            {vaultStatus === 'CORRUPT' && <p role="alert" className="p-3 border-2 border-gs-error text-gs-error text-xs">Vault metadata is corrupt. Unlocking is disabled; recover or replace the vault only through a reviewed migration.</p>}
            {vaultStatus === 'UNCONFIGURED' && role === 'OWNER' && <VaultPassphraseForm busy={vaultBusy} passphrase={vaultPassphrase} confirmation={vaultConfirmation} setPassphrase={setVaultPassphrase} setConfirmation={setVaultConfirmation} onSubmit={() => { void configureVault(); }} submitLabel="Configure vault" />}
            {vaultStatus === 'UNCONFIGURED' && role !== 'OWNER' && <p className="p-3 border border-gs-border text-xs text-gs-text-2">The owner must configure this vault before it can be unlocked.</p>}
            {vaultStatus === 'CONFIGURED' && <VaultPassphraseForm busy={vaultBusy} passphrase={vaultPassphrase} setPassphrase={setVaultPassphrase} onSubmit={() => { void unlockConfiguredVault(); }} submitLabel="Unlock vault" />}
            {vaultMessage && <p role="status" className="p-3 border border-gs-border text-xs text-gs-text-2">{vaultMessage}</p>}
          </section>
        </div>
      ) : (
        <div className="bg-gs-surface border-2 border-gs-border p-6 flex flex-col gap-5">
          <h3 className="font-headline font-bold text-base uppercase text-gs-text border-b border-gs-border/20 pb-2">
            Security &amp; Transport Status
          </h3>

          <div className="flex justify-between items-center py-2 border-b border-gs-border/10">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Storage Handling</div>
              <div className="font-body text-xs text-gs-text-2">Storage location and intermediary retention are not reported by this view</div>
            </div>
            <span className="font-headline font-bold text-xs text-gs-text-2 uppercase bg-gs-surface-2 px-2 py-0.5 border border-gs-border">
              Unknown
            </span>
          </div>

          <div className="flex justify-between items-center py-2 border-b border-gs-border/10">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Transport Encryption</div>
              <div className="font-body text-xs text-gs-text-2">Encryption status and protocol are not reported by this view</div>
            </div>
            <span className="font-headline font-bold text-xs text-gs-text-2 uppercase bg-gs-surface-2 px-2 py-0.5 border border-gs-border">
              Unknown
            </span>
          </div>

          <div className="flex justify-between items-center py-2">
            <div>
              <div className="font-headline font-bold text-sm text-gs-text uppercase">Session Timeout</div>
              <div className="font-body text-xs text-gs-text-2">Timeout value is not supplied to this view</div>
            </div>
            <span className="font-headline font-bold text-xs text-gs-text-2 uppercase">Unknown</span>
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
    <div className="p-3 border-2 border-gs-border bg-gs-bg flex flex-col gap-2">
      <div className="flex flex-col md:flex-row md:items-center md:justify-between gap-2">
        <div className="min-w-0">
          <div className="font-headline font-bold text-sm text-gs-text truncate">{share.path}</div>
          <div className="font-body text-xs text-gs-text-2">{share.permission === 'READ_WRITE' ? 'Read and upload' : 'Read only'} · expires {new Date(share.expiresAt).toLocaleString()}</div>
        </div>
        <button type="button" disabled={busy} onClick={() => { void handleRevoke(); }} className="px-3 py-1.5 border-2 border-gs-error text-gs-error font-headline text-xs font-bold uppercase disabled:opacity-50">
          {busy ? 'Revoking…' : 'Revoke link'}
        </button>
      </div>
      {message && <div role="alert" className="text-xs text-gs-error">{message}</div>}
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
      <input type="password" minLength={8} maxLength={1024} required value={passphrase} onChange={event => setPassphrase(event.target.value)} autoComplete="new-password" className="bg-gs-bg border-2 border-gs-border p-2 font-body text-sm" />
    </label>
    {setConfirmation && <label className="flex flex-col gap-1 text-xs font-headline font-bold uppercase">
      Confirm passphrase
      <input type="password" minLength={8} maxLength={1024} required value={confirmation || ''} onChange={event => setConfirmation(event.target.value)} autoComplete="new-password" className="bg-gs-bg border-2 border-gs-border p-2 font-body text-sm" />
    </label>}
    <button type="submit" disabled={busy} className="self-start px-4 py-2 bg-gs-text text-gs-bg border-2 border-gs-border font-headline text-xs font-bold uppercase disabled:opacity-50">
      {busy ? 'Working…' : submitLabel}
    </button>
  </form>
);
