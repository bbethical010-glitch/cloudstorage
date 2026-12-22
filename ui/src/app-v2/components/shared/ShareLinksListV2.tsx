import React, { useState } from 'react';
import { Button } from '../ui/controls';
import { ConfirmDialog } from '../ui/overlays';
import { ErrorStateV2 } from '../states/ErrorStateV2';
import type { RequestState } from '../../lib/requestState';
import type { ShareRecord } from '../../lib/shareApi';

const failed = (status?: string) => Boolean(status && ['error', 'offline', 'expired', 'disconnected'].includes(status));

interface ShareLinksListV2Props {
  shares: readonly ShareRecord[];
  sharesState?: RequestState<readonly ShareRecord[]>;
  onRefresh?: () => void;
  onRevoke?: (token: string) => Promise<void>;
  /** Copies a link; rows show a "Copy link" button when given. */
  onCopy?: (share: ShareRecord) => Promise<void>;
}

/** The active share links with their scope, permission and expiry, each with "Stop sharing". Used by Settings and Shared links. */
export const ShareLinksListV2: React.FC<ShareLinksListV2Props> = ({ shares, sharesState, onRefresh, onRevoke, onCopy }) => (
  <>
    {sharesState?.status === 'loading' && <div role="status" className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text-2">Loading share links…</div>}
    {sharesState && failed(sharesState.status) && <ErrorStateV2 compact kind={sharesState.errorKind} message={sharesState.message || 'Couldn’t load your share links. None were changed.'} onRetry={onRefresh} />}
    {sharesState?.status !== 'loading' && !failed(sharesState?.status) && shares.length === 0 && (
      <p className="rounded-gs-input bg-gs-surface-2 p-3 text-sm text-gs-text-2">No share links right now.</p>
    )}
    {shares.map(share => <ShareRow key={share.token} share={share} onRevoke={onRevoke} onCopy={onCopy} />)}
  </>
);

const ShareRow: React.FC<{ share: ShareRecord; onRevoke?: (token: string) => Promise<void>; onCopy?: (share: ShareRecord) => Promise<void> }> = ({ share, onRevoke, onCopy }) => {
  const [busy, setBusy] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  // The console's own dialog, not window.confirm: it matches the design and works in embedded browsers too.
  const handleRevoke = async () => {
    if (!onRevoke || busy) return;
    setBusy(true); setMessage(null);
    try { await onRevoke(share.token); setConfirming(false); }
    catch (error) { setConfirming(false); setMessage(error instanceof Error ? error.message : "Couldn't stop that link."); }
    finally { setBusy(false); }
  };
  const handleCopy = async () => {
    if (!onCopy) return;
    setMessage(null);
    try { await onCopy(share); setMessage('Link copied.'); }
    catch { setMessage('Couldn’t copy the link. Select it and copy it yourself.'); }
  };
  const label = share.path || 'Your main folder';
  return (
    <div className="flex flex-col gap-2 rounded-gs-card border-2 border-gs-outline bg-gs-surface p-4">
      <div className="flex flex-col gap-2 md:flex-row md:items-center md:justify-between">
        <div className="min-w-0">
          <div className="truncate font-headline text-base font-semibold text-gs-text">{label}</div>
          <div className="text-[13px] text-gs-text-2">
            {share.isDirectory ? 'Folder' : 'File'} · {share.permission === 'READ_WRITE' ? 'Look and add' : 'Look only'}
            {share.passwordProtected ? ' · Needs a password' : ''} · works until {new Date(share.expiresAt).toLocaleString()}
          </div>
        </div>
        <div className="flex shrink-0 gap-2">
          {onCopy && <Button size="sm" variant="secondary" icon="copy" onClick={() => { void handleCopy(); }}>Copy link</Button>}
          <Button size="sm" variant="quiet-destructive" disabled={busy} onClick={() => { setMessage(null); setConfirming(true); }}>{busy ? 'Stopping…' : 'Stop sharing'}</Button>
        </div>
      </div>
      <ConfirmDialog
        open={confirming}
        title="Stop this share link?"
        description={`Anyone using the link to ${label} loses access straight away. You can make a new link later.`}
        confirmLabel="Stop sharing"
        destructive
        busy={busy}
        onCancel={() => { if (!busy) setConfirming(false); }}
        onConfirm={() => { void handleRevoke(); }}
      />
      {message && <div role={message === 'Link copied.' ? 'status' : 'alert'} className={`text-xs ${message === 'Link copied.' ? 'text-gs-success' : 'text-gs-error'}`}>{message}</div>}
    </div>
  );
};
