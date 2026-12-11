import { startAuthentication, startRegistration, browserSupportsWebAuthn, WebAuthnError } from '@simplewebauthn/browser';
import { useEffect, useState } from 'react';
import { api, ApiError, setStepUpHandler } from './api';
import { Dialog, Segmented } from './components/ui';
import { IconPasskey, IconX } from './components/icons';

export type PasskeyKind = 'device' | 'phone';
export type SignInMode = 'device' | 'phone' | 'any';

export interface AuthState {
  enrolled: boolean;
  devicePasskeys: number;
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

export async function signInWithPasskey(mode: SignInMode = 'any') {
  const { challengeId, options } = await api<Options>('/auth/login/options', { body: { mode } });
  const response = await startAuthentication({ optionsJSON: options });
  await api('/auth/login/verify', { body: { challengeId, response } });
}

export async function enrollFirstPasskey(setupToken: string, name: string, kind: PasskeyKind) {
  const { challengeId, options } = await api<RegOptions>('/auth/setup/options', { body: { setupToken, name, kind } });
  const response = await startRegistration({ optionsJSON: options });
  await api('/auth/setup/verify', { body: { challengeId, setupToken, name, response } });
}

export async function addPasskey(name: string, kind: PasskeyKind) {
  const { challengeId, options } = await api<RegOptions>('/auth/passkeys/options', { body: { name, kind } });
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

/** Whether this computer has a fingerprint reader / Windows Hello the browser can use for passkeys. */
export function usePlatformAuthenticator(): boolean | null {
  const [available, setAvailable] = useState<boolean | null>(null);
  useEffect(() => {
    let cancelled = false;
    const check = typeof PublicKeyCredential !== 'undefined' ? PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable?.() : undefined;
    Promise.resolve(check ?? false)
      .then((v) => !cancelled && setAvailable(Boolean(v)))
      .catch(() => !cancelled && setAvailable(false));
    return () => {
      cancelled = true;
    };
  }, []);
  return available;
}

export const KIND_LABEL: Record<PasskeyKind, string> = {
  device: 'This computer (fingerprint)',
  phone: 'My phone (QR code)',
};

export function KindPicker({ value, onChange, platformAvailable }: { value: PasskeyKind; onChange: (k: PasskeyKind) => void; platformAvailable: boolean | null }) {
  return (
    <div className="field">
      <span className="label">Save the passkey on</span>
      <Segmented<PasskeyKind>
        label="Where to save the passkey"
        value={value}
        onChange={onChange}
        options={[
          { value: 'device', label: KIND_LABEL.device },
          { value: 'phone', label: KIND_LABEL.phone },
        ]}
      />
      <span className="hint">
        {value === 'device'
          ? platformAvailable === false
            ? 'This browser reports no fingerprint reader or Windows Hello here; the browser may fall back to another option.'
            : 'You’ll touch the fingerprint sensor. Sign-ins on this computer then skip the phone and QR code.'
          : 'Your browser shows a QR code; scan it with your phone. Bluetooth must be on for both.'}
      </span>
    </div>
  );
}
