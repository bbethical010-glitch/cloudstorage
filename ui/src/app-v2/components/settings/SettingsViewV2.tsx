import React, { useEffect, useState } from 'react';
import { roleLabel, usePermissions } from '../../../../src/app/hooks/usePermissions';
import { Button, TextField } from '../ui/controls';
import { Card } from '../ui/feedback';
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
  const { canTogglePublic, role, canViewSharedLinks: canManageShares } = usePermissions();
  const displayPhoneName = phoneName?.trim() || 'Not shared';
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
        setVaultMessage(data.error || "The vault's settings are damaged.");
        return;
      }
      if (!response.ok) throw new Error(data?.error || `Couldn't read the vault's settings (HTTP ${response.status}).`);
      if (!['UNCONFIGURED', 'CONFIGURED', 'LEGACY_DATA_PRESENT', 'CORRUPT'].includes(data.status)) throw new Error("Your phone sent back a vault state we couldn't read.");
      setVaultStatus(data.status);
      setVaultMetadata(data.status === 'CONFIGURED' ? data.metadata as VaultMetadata : null);
    } catch (error) {
      setVaultStatus('error');
      setVaultMetadata(null);
      setVaultMessage(error instanceof Error ? error.message : "Couldn't read the vault's settings.");
    }
  };

  useEffect(() => { void loadVaultMetadata(); }, [request]);

  const configureVault = async () => {
    if (!request) return;
    if (vaultPassphrase !== vaultConfirmation) { setVaultMessage("The passphrases don't match."); return; }
    setVaultBusy(true); setVaultMessage(null); lockVault();
    try {
      const created = await createVaultMetadata(vaultPassphrase);
      const response = await request('/api/vault/metadata', {
        method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(created.metadata),
      });
      if (!response.ok) { lockVault(); throw new Error(`The vault wasn't set up (HTTP ${response.status}).`); }
      setVaultMetadata(created.metadata);
      setVaultStatus('CONFIGURED');
      setVaultPassphrase(''); setVaultConfirmation('');
      setVaultMessage('SecureVault is set up. Its key stays in this browser tab only.');
      onVaultChanged?.();
    } catch (error) {
      lockVault();
      setVaultMessage(error instanceof Error ? error.message : "The vault wasn't set up.");
    } finally { setVaultBusy(false); }
  };

  const unlockConfiguredVault = async () => {
    if (!vaultMetadata) return;
    setVaultBusy(true); setVaultMessage(null); lockVault();
    try {
      await unlockVault(vaultPassphrase, vaultMetadata);
      setVaultPassphrase('');
      setVaultMessage('SecureVault is unlocked in this browser tab.');
      onVaultChanged?.();
    } catch { lockVault(); setVaultMessage("That passphrase didn't unlock the vault, or its settings were changed."); }
    finally { setVaultBusy(false); }
  };

  const rowLabel = 'text-sm font-medium text-gs-text';
  const rowHint = 'text-xs text-gs-text-2';
  const failed = (status?: string) => Boolean(status && ['error', 'offline', 'expired', 'disconnected'].includes(status));

  return (
    <div className="p-6 md:p-8 flex flex-col gap-6 max-w-3xl mx-auto w-full">
      <div className="flex flex-col gap-1">
        <h1 className="text-2xl font-semibold text-gs-text">Settings</h1>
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
              <h2 id="active-shares-title" className="text-base font-semibold text-gs-text">Share links</h2>
              <p className={rowHint}>Stop a link before it runs out on its own.</p>
            </div>
            {onRefreshShares && <Button size="sm" variant="tertiary" icon="refresh-cw" onClick={onRefreshShares}>Refresh</Button>}
          </div>
          {sharesState?.status === 'loading' && <div role="status" className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text-2">Loading share links…</div>}
          {sharesState && failed(sharesState.status) && <ErrorStateV2 compact kind={sharesState.errorKind} message={sharesState.message || 'Couldn’t load your share links. None were changed.'} onRetry={onRefreshShares} />}
          {sharesState?.status !== 'loading' && !failed(sharesState?.status) && shares.length === 0 && (
            <p className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text-2">No share links right now.</p>
          )}
          {shares.map(share => <ShareRow key={share.token} share={share} onRevoke={onRevokeShare} />)}
        </section>
      )}

      <section className="flex flex-col gap-3" aria-labelledby="vault-access-title">
        <div>
          <h2 id="vault-access-title" className="text-base font-semibold text-gs-text">SecureVault</h2>
          <p className={rowHint}>A locked folder. Its passphrase never leaves this browser; your phone only keeps a locked copy.</p>
        </div>
        {vaultStatus === 'loading' && <div aria-live="polite" className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text-2">Checking the vault…</div>}
        {vaultStatus === 'error' && <ErrorStateV2 compact message={vaultMessage || 'Couldn’t read the vault’s settings. Nothing was changed.'} onRetry={() => { void loadVaultMetadata(); }} />}
        {vaultStatus === 'LEGACY_DATA_PRESENT' && <p role="alert" className="rounded-gs-input border border-gs-warning bg-gs-warning-bg p-3 text-sm text-gs-text">This vault has older data that needs moving first. Nothing was changed.</p>}
        {vaultStatus === 'CORRUPT' && <p role="alert" className="rounded-gs-input border border-gs-error bg-gs-error-bg p-3 text-sm text-gs-text">The vault’s settings are damaged, so it can’t be unlocked here. Nothing was changed.</p>}
        {vaultStatus === 'UNCONFIGURED' && role === 'OWNER' && <VaultPassphraseForm busy={vaultBusy} passphrase={vaultPassphrase} confirmation={vaultConfirmation} setPassphrase={setVaultPassphrase} setConfirmation={setVaultConfirmation} onSubmit={() => { void configureVault(); }} submitLabel="Set up vault" />}
        {vaultStatus === 'UNCONFIGURED' && role !== 'OWNER' && <p className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text-2">The owner needs to set up the vault first.</p>}
        {vaultStatus === 'CONFIGURED' && <VaultPassphraseForm busy={vaultBusy} passphrase={vaultPassphrase} setPassphrase={setVaultPassphrase} onSubmit={() => { void unlockConfiguredVault(); }} submitLabel="Unlock vault" />}
        {vaultMessage && vaultStatus !== 'error' && <p role="status" className="text-sm text-gs-text-2">{vaultMessage}</p>}
      </section>
    </div>
  );
};

const ShareRow: React.FC<{ share: ShareRecord; onRevoke?: (token: string) => Promise<void> }> = ({ share, onRevoke }) => {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const handleRevoke = async () => {
    if (!onRevoke || busy || !window.confirm(`Stop the share link for ${share.path}? Anyone using it loses access.`)) return;
    setBusy(true); setMessage(null);
    try { await onRevoke(share.token); }
    catch (error) { setMessage(error instanceof Error ? error.message : "Couldn't stop that link."); }
    finally { setBusy(false); }
  };
  return (
    <div className="flex flex-col gap-2 rounded-gs-card border border-gs-border bg-gs-surface p-3">
      <div className="flex flex-col gap-2 md:flex-row md:items-center md:justify-between">
        <div className="min-w-0">
          <div className="truncate text-sm font-medium text-gs-text">{share.path}</div>
          <div className="text-xs text-gs-text-2">{share.permission === 'READ_WRITE' ? 'Look and add' : 'Look only'} · works until {new Date(share.expiresAt).toLocaleString()}</div>
        </div>
        <Button size="sm" variant="quiet-destructive" disabled={busy} onClick={() => { void handleRevoke(); }}>{busy ? 'Stopping…' : 'Stop sharing'}</Button>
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
    <TextField label="Vault passphrase" type="password" minLength={8} maxLength={1024} required value={passphrase} onChange={event => setPassphrase(event.target.value)} autoComplete="new-password" helper="At least 8 characters." />
    {setConfirmation && (
      <TextField label="Confirm passphrase" type="password" minLength={8} maxLength={1024} required value={confirmation || ''} onChange={event => setConfirmation(event.target.value)} autoComplete="new-password" />
    )}
    <Button type="submit" variant="primary" loading={busy} className="self-start">{busy ? 'Working…' : submitLabel}</Button>
  </form>
);
