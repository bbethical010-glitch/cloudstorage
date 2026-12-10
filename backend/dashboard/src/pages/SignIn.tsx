import { useState, type FormEvent } from 'react';
import { enrollFirstPasskey, KindPicker, passkeyErrorMessage, signInWithPasskey, usePlatformAuthenticator, webAuthnSupported, type AuthState, type PasskeyKind } from '../auth';
import { IconAlert, IconFingerprint, IconPasskey, IconPhone, IconShield, IconX } from '../components/icons';

const BLOCKED: Record<string, string> = {
  setup_token_not_configured: 'No setup token is configured. Set ADMIN_SETUP_TOKEN as a Worker secret to enroll the first passkey.',
  setup_token_too_short: 'ADMIN_SETUP_TOKEN is set but shorter than 24 characters, so it is refused. Set a longer one (openssl rand -base64 32 gives 44 characters).',
  setup_token_already_used: 'The setup token was already used. To recover access, set a new ADMIN_SETUP_TOKEN (see the setup guide).',
};

export function SignIn({ auth, onSignedIn }: { auth: AuthState; onSignedIn: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [token, setToken] = useState('');
  const [name, setName] = useState('');
  const supported = webAuthnSupported();
  const platform = usePlatformAuthenticator();
  const [kind, setKind] = useState<PasskeyKind | null>(null);
  const chosenKind: PasskeyKind = kind ?? (platform === false ? 'phone' : 'device');
  const hasFingerprint = auth.devicePasskeys > 0;

  const run = async (fn: () => Promise<void>, deviceAttempt = false) => {
    setBusy(true);
    setError(null);
    try {
      await fn();
      onSignedIn();
    } catch (e) {
      const cancelled = e instanceof Error && (e.name === 'NotAllowedError' || e.name === 'WebAuthnError' || e.constructor.name === 'WebAuthnError');
      setError(
        deviceAttempt && cancelled
          ? 'The fingerprint prompt was closed, or this computer has no fingerprint passkey for this dashboard. Try again, or use your phone.'
          : passkeyErrorMessage(e),
      );
    } finally {
      setBusy(false);
    }
  };

  const submitSetup = (e: FormEvent) => {
    e.preventDefault();
    void run(() => enrollFirstPasskey(token.trim(), name.trim(), chosenKind));
  };

  const setupMode = !auth.enrolled;

  return (
    <main className="auth">
      <div className="auth-card">
        <div className="brand" style={{ padding: 0 }}>
          <img className="brand-mark" src="/favicon.svg" alt="" />
          <div>
            <div className="brand-name">Easy Storage Cloud</div>
            <div className="brand-sub">Control dashboard</div>
          </div>
        </div>

        <div className="stack" style={{ gap: 6 }}>
          <h1>{setupMode ? 'Set up your admin passkey' : 'Sign in'}</h1>
          <p className="muted">
            {setupMode
              ? 'Passkeys are the only way into this dashboard. There are no passwords to leak or guess.'
              : 'Use the passkey you enrolled for this dashboard.'}
          </p>
        </div>

        {!supported && (
          <div className="notice warn" role="alert">
            <IconAlert size={14} />
            This browser does not support passkeys. Use a current version of Chrome, Safari, Edge or Firefox.
          </div>
        )}

        {error && (
          <div className="notice error" role="alert">
            <IconX size={14} />
            {error}
          </div>
        )}

        {setupMode ? (
          auth.setupAvailable ? (
            <form className="stack" onSubmit={submitSetup}>
              <div className="field">
                <label htmlFor="setup-token">Setup token</label>
                <input id="setup-token" type="password" autoComplete="off" spellCheck={false} value={token} onChange={(e) => setToken(e.target.value)} required minLength={24} />
                <span className="hint">The ADMIN_SETUP_TOKEN secret you set on the Worker. It works once.</span>
              </div>
              <div className="field">
                <label htmlFor="passkey-name">Name this passkey</label>
                <input id="passkey-name" type="text" placeholder="e.g. MacBook Touch ID" value={name} onChange={(e) => setName(e.target.value)} required maxLength={40} />
              </div>
              <KindPicker value={chosenKind} onChange={setKind} platformAvailable={platform} />
              <button type="submit" className="btn primary block" disabled={busy || !supported}>
                <IconPasskey />
                {busy ? 'Waiting for passkey…' : 'Create passkey'}
              </button>
            </form>
          ) : (
            <div className="notice warn" role="status">
              <IconAlert size={14} />
              {BLOCKED[auth.setupBlockedReason ?? ''] ?? 'Setup is not available.'}
            </div>
          )
        ) : (
          <div className="stack" style={{ gap: 10 }}>
            {hasFingerprint ? (
              <>
                <button type="button" className="btn primary block" onClick={() => void run(() => signInWithPasskey('device'), true)} disabled={busy || !supported} autoFocus>
                  <IconFingerprint />
                  {busy ? 'Touch the fingerprint sensor…' : 'Sign in with fingerprint'}
                </button>
                <button type="button" className="btn block" onClick={() => void run(() => signInWithPasskey('phone'))} disabled={busy || !supported}>
                  <IconPhone />
                  Use my phone instead
                </button>
              </>
            ) : (
              <>
                <button type="button" className="btn primary block" onClick={() => void run(() => signInWithPasskey('any'))} disabled={busy || !supported} autoFocus>
                  <IconPasskey />
                  {busy ? 'Waiting for passkey…' : 'Sign in with passkey'}
                </button>
                <p className="hint faint" style={{ fontSize: 12 }}>
                  After you sign in, add this computer’s fingerprint under Passkeys &amp; sessions. Next time you can sign in with Touch ID or Windows Hello, with no phone or
                  QR code.
                </p>
              </>
            )}
          </div>
        )}

        <div className="auth-foot">
          <span className="inline">
            <IconShield size={13} />
            {auth.accessEnforced ? `Cloudflare Access verified${auth.accessEmail ? ` · ${auth.accessEmail}` : ''}` : 'Cloudflare Access is not enforced on this deployment'}
          </span>
          <span>Every sign-in attempt is recorded in the audit log.</span>
        </div>
      </div>
    </main>
  );
}
