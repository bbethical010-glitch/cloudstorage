import { useState, type FormEvent } from 'react';
import { api, ApiError, useApi } from '../api';
import { addPasskey, KindPicker, passkeyErrorMessage, usePlatformAuthenticator, type AuthState, type PasskeyKind } from '../auth';
import { IconPasskey } from '../components/icons';
import { Empty, ErrorNotice, LoadingRows, PageHead, Panel, Status } from '../components/ui';
import { fmtAgo, fmtDayTime } from '../format';

interface Passkey {
  id: string;
  name: string;
  deviceType: string | null;
  backedUp: boolean;
  createdAt: number;
  lastUsedAt: number | null;
  attachment: string | null;
  current: boolean;
}

interface Session {
  id: string;
  createdAt: number;
  lastSeenAt: number;
  expiresAt: number;
  userAgent: string | null;
  passkeyName: string | null;
  current: boolean;
}

function describeAgent(ua: string | null): string {
  if (!ua) return 'Unknown browser';
  const browser = /Edg\//.test(ua) ? 'Edge' : /Chrome\//.test(ua) ? 'Chrome' : /Firefox\//.test(ua) ? 'Firefox' : /Safari\//.test(ua) ? 'Safari' : 'Browser';
  const os = /Mac OS X/.test(ua) ? 'macOS' : /Windows/.test(ua) ? 'Windows' : /Android/.test(ua) ? 'Android' : /iPhone|iPad/.test(ua) ? 'iOS' : /Linux/.test(ua) ? 'Linux' : '';
  return os ? `${browser} on ${os}` : browser;
}

export function Security({ auth, refreshAuth }: { auth: AuthState; refreshAuth: () => void }) {
  const passkeys = useApi<{ passkeys: Passkey[] }>('/auth/passkeys');
  const sessions = useApi<{ sessions: Session[] }>('/auth/sessions');
  const [name, setName] = useState('');
  const platform = usePlatformAuthenticator();
  const [kind, setKind] = useState<PasskeyKind | null>(null);
  const chosenKind: PasskeyKind = kind ?? (platform === false ? 'phone' : 'device');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const add = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await addPasskey(name.trim(), chosenKind);
      refreshAuth();
      setName('');
      passkeys.reload();
    } catch (err) {
      setError(passkeyErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  const remove = async (p: Passkey) => {
    if (!window.confirm(`Remove the passkey “${p.name}”? Sessions opened with it end immediately.`)) return;
    setError(null);
    try {
      await api(`/auth/passkeys/${encodeURIComponent(p.id)}`, { method: 'DELETE' });
      passkeys.reload();
      sessions.reload();
      if (p.current) refreshAuth();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not remove.');
    }
  };

  const revoke = async (s: Session) => {
    try {
      await api(`/auth/sessions/${s.id}/revoke`, { body: {} });
      if (s.current) refreshAuth();
      else sessions.reload();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not revoke.');
    }
  };

  return (
    <div className="page">
      <PageHead title="Passkeys & sessions" description="Who can get in, and who is in right now." />
      {error && <ErrorNotice error={new Error(error)} />}

      <div className="grid-2">
        <Panel title="This dashboard’s protection" flush>
          <dl className="kv">
            <dt>Cloudflare Access</dt>
            <dd>{auth.accessEnforced ? <Status tone="good">Enforced{auth.accessEmail ? ` · ${auth.accessEmail}` : ''}</Status> : <Status tone="warn">Not enforced</Status>}</dd>
            <dt>Passkey domain</dt>
            <dd className="mono">{auth.rpId}</dd>
            <dt>Session limits</dt>
            <dd>30 min idle · 12 h maximum</dd>
            <dt>Sensitive changes</dt>
            <dd>Fresh passkey within 5 min</dd>
            <dt>This session ends</dt>
            <dd>{auth.session ? fmtDayTime(Math.min(auth.session.expiresAt, auth.session.idleExpiresAt)) : '—'} if idle</dd>
          </dl>
        </Panel>
        <Panel
          title="Add a passkey"
          description={
            auth.devicePasskeys === 0
              ? 'Add this computer’s fingerprint to sign in without your phone. Keep a phone passkey too, as a backup.'
              : 'Keep at least two, on different devices, so losing one doesn’t lock you out.'
          }
        >
          <form className="stack" onSubmit={add}>
            <div className="field">
              <label htmlFor="new-passkey">Name</label>
              <input id="new-passkey" type="text" placeholder={chosenKind === 'device' ? 'e.g. MacBook Touch ID' : 'e.g. Pixel 8'} maxLength={40} value={name} onChange={(e) => setName(e.target.value)} required />
            </div>
            <KindPicker value={chosenKind} onChange={setKind} platformAvailable={platform} />
            <div>
              <button type="submit" className="btn primary" disabled={busy || !name.trim()}>
                <IconPasskey />
                {busy ? 'Waiting for passkey…' : 'Add passkey'}
              </button>
            </div>
          </form>
        </Panel>
      </div>

      <Panel title="Passkeys" flush>
        {!passkeys.data ? (
          <LoadingRows rows={2} />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Type</th>
                  <th className="num">Added</th>
                  <th className="num">Last used</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {passkeys.data.passkeys.map((p) => (
                  <tr key={p.id}>
                    <td>
                      {p.name} {p.current && <span className="tag">This session</span>}
                    </td>
                    <td className="muted">
                      {p.attachment === 'platform' ? 'Computer (fingerprint)' : p.attachment === 'cross-platform' ? 'Phone or security key' : 'Not recorded'}
                      <span className="sub">{p.deviceType === 'multiDevice' ? `Synced${p.backedUp ? ', backed up' : ''}` : 'Single device'}</span>
                    </td>
                    <td className="num">{fmtAgo(p.createdAt)}</td>
                    <td className="num">{fmtAgo(p.lastUsedAt)}</td>
                    <td className="row-actions">
                      <button type="button" className="btn small danger" onClick={() => void remove(p)} disabled={passkeys.data!.passkeys.length <= 1} title={passkeys.data!.passkeys.length <= 1 ? 'Add another passkey before removing this one' : undefined}>
                        Remove
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>

      <Panel title="Active sessions" description="Signed-in browsers active in the last 30 minutes" flush>
        {!sessions.data ? (
          <LoadingRows rows={2} />
        ) : sessions.data.sessions.length === 0 ? (
          <Empty title="No active sessions" />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Browser</th>
                  <th>Passkey</th>
                  <th className="num">Signed in</th>
                  <th className="num">Last active</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {sessions.data.sessions.map((s) => (
                  <tr key={s.id}>
                    <td>
                      {describeAgent(s.userAgent)} {s.current && <span className="tag">This browser</span>}
                    </td>
                    <td className="muted">{s.passkeyName ?? 'removed'}</td>
                    <td className="num">{fmtAgo(s.createdAt)}</td>
                    <td className="num">{fmtAgo(s.lastSeenAt)}</td>
                    <td className="row-actions">
                      <button type="button" className="btn small danger" onClick={() => void revoke(s)}>
                        {s.current ? 'Sign out' : 'Revoke'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
    </div>
  );
}
