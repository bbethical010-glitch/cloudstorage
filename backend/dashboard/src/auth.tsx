import { startAuthentication, startRegistration, browserSupportsWebAuthn, WebAuthnError } from '@simplewebauthn/browser';
import { useEffect, useState } from 'react';
import { api, ApiError, setStepUpHandler } from './api';
import { Dialog } from './components/ui';
import { IconPasskey, IconX } from './components/icons';

export interface AuthState {
  enrolled: boolean;
  setupAvailable: boolean;
  setupBlockedReason: string | null;
  rpId: string;
  accessEnforced: boolean;
  accessEmail: string | null;
  session: { passkeyName: string; createdAt: number; expiresAt: number; idleExpiresAt: number; stepUpValidUntil: number | null } | null;
}

export function passkeyErrorMessage(e: unknown): string {
  if (e instanceof ApiError) return e.message;
  if (e instanceof WebAuthnError || (e instanceof Error && e.name === 'NotAllowedError')) {
    return 'The passkey prompt was closed or timed out. Try again.';
  }
  if (e instanceof Error && e.name === 'InvalidStateError') return 'This device already has a passkey for this dashboard.';
  return 'Something went wrong with the passkey. Try again.';
}

type Options = { challengeId: string; options: Parameters<typeof startAuthentication>[0]['optionsJSON'] };
type RegOptions = { challengeId: string; options: Parameters<typeof startRegistration>[0]['optionsJSON'] };

export async function signInWithPasskey() {
  const { challengeId, options } = await api<Options>('/auth/login/options', { body: {} });
  const response = await startAuthentication({ optionsJSON: options });
  await api('/auth/login/verify', { body: { challengeId, response } });
}

export async function enrollFirstPasskey(setupToken: string, name: string) {
  const { challengeId, options } = await api<RegOptions>('/auth/setup/options', { body: { setupToken, name } });
  const response = await startRegistration({ optionsJSON: options });
  await api('/auth/setup/verify', { body: { challengeId, setupToken, name, response } });
}

export async function addPasskey(name: string) {
  const { challengeId, options } = await api<RegOptions>('/auth/passkeys/options', { body: { name } });
  const response = await startRegistration({ optionsJSON: options });
  await api('/auth/passkeys/verify', { body: { challengeId, name, response } });
}

async function confirmWithPasskey() {
  const { challengeId, options } = await api<Options>('/auth/stepup/options', { body: {} });
  const response = await startAuthentication({ optionsJSON: options });
  await api('/auth/stepup/verify', { body: { challengeId, response } });
}

export const webAuthnSupported = () => browserSupportsWebAuthn();

/** Registers the global step-up handler: a modal that asks for a fresh passkey confirmation. */
export function StepUpDialog() {
  const [pending, setPending] = useState<((ok: boolean) => void) | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setStepUpHandler(
      () =>
        new Promise<boolean>((resolve) => {
          setError(null);
          setPending(() => resolve);
        }),
    );
    return () => setStepUpHandler(null);
  }, []);

  const finish = (ok: boolean) => {
    pending?.(ok);
    setPending(null);
    setBusy(false);
  };

  const confirm = async () => {
    setBusy(true);
    setError(null);
    try {
      await confirmWithPasskey();
      finish(true);
    } catch (e) {
      setError(passkeyErrorMessage(e));
      setBusy(false);
    }
  };

  return (
    <Dialog open={pending !== null} onClose={() => finish(false)} labelledBy="stepup-title">
      <div className="dialog-body">
        <div className="inline">
          <IconPasskey size={18} />
          <h2 id="stepup-title">Confirm it’s you</h2>
        </div>
        <p className="muted">Changes to remote config, the blocklist and passkeys need a fresh passkey confirmation. It stays valid for 5 minutes.</p>
        {error && (
          <div className="notice error" role="alert">
            <IconX size={14} />
            {error}
          </div>
        )}
        <div className="dialog-actions">
          <button type="button" className="btn" onClick={() => finish(false)} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn primary" onClick={confirm} disabled={busy} autoFocus>
            {busy ? 'Waiting for passkey…' : 'Confirm with passkey'}
          </button>
        </div>
      </div>
    </Dialog>
  );
}
