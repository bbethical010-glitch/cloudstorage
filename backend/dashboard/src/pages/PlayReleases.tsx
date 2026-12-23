import { useState } from 'react';
import { api, ApiError, useApi } from '../api';
import { IconRefresh } from '../components/icons';
import { Dialog, Empty, ErrorNotice, LoadingRows, Panel, Status, Switch, type Tone } from '../components/ui';
import { fmtAgo, fmtPct } from '../format';

type State = 'not_sent' | 'in_review' | 'approved' | 'rejected' | 'queued' | 'published' | 'rolling_out' | 'halted' | 'live' | 'replaced';

interface Release {
  versionCode: number;
  name: string | null;
  state: State;
  rollout: number | null;
  severalVersions: boolean;
  liveSince: number | null;
  announcement: 'sent' | 'baseline' | 'off' | 'no_push' | null;
  requireRequestedAt: number | null;
  requiredAt: number | null;
  olderPhones: number;
}

interface PlayData {
  configured: boolean;
  packageName: string;
  checkedAt: number | null;
  succeededAt: number | null;
  error: string | null;
  minVersion: number;
  announcementsEnabled: boolean;
  pushConfigured: boolean;
  everyoneVersion: number | null;
  releases: Release[];
}

const STATE: Record<State, { tone: Tone; label: string }> = {
  not_sent: { tone: 'neutral', label: 'Not sent for review' },
  in_review: { tone: 'info', label: 'In review' },
  approved: { tone: 'info', label: 'Approved, not published' },
  rejected: { tone: 'crit', label: 'Rejected in review' },
  queued: { tone: 'info', label: 'Queued' },
  published: { tone: 'info', label: 'Published, reading the rollout' },
  rolling_out: { tone: 'info', label: 'Rolling out' },
  halted: { tone: 'warn', label: 'Halted' },
  live: { tone: 'good', label: 'Everyone can get it' },
  replaced: { tone: 'neutral', label: 'Replaced' },
};

function announcementText(r: Release, data: PlayData): string {
  switch (r.announcement) {
    case 'sent':
      return 'Sent to older versions';
    case 'baseline':
      return 'Not sent: out before the sync began';
    case 'off':
      return 'Not sent: announcements were off';
    case 'no_push':
      return 'Not sent: push was not set up';
    default:
      if (r.state === 'replaced' || r.state === 'rejected') return '—';
      if (r.severalVersions) return 'Not automatic: several version codes';
      if (!data.announcementsEnabled) return 'Off';
      return data.pushConfigured ? '3 hours after everyone can get it' : 'Needs push set up first';
  }
}

export function PlayReleases({ onMinimumChanged }: { onMinimumChanged: () => void }) {
  const play = useApi<PlayData>('/play', 60_000);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [confirm, setConfirm] = useState<Release | null>(null);
  const data = play.data;

  const run = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not save.');
    } finally {
      setBusy(false);
      play.reload();
      onMinimumChanged();
    }
  };
  const setRequired = (r: Release, required: boolean) => run(() => api(`/play/releases/${r.versionCode}/required`, { method: 'PUT', body: { required } }));

  const canRequire = (r: Release) => !r.severalVersions && r.requiredAt === null && r.state !== 'replaced' && r.state !== 'rejected' && data !== null && r.versionCode > data.minVersion;

  return (
    <Panel
      title="Google Play releases"
      description={
        data?.configured
          ? data.succeededAt
            ? `Production track, checked every 15 minutes. Last read ${fmtAgo(data.succeededAt)}.`
            : 'Production track, checked every 15 minutes. Not read yet.'
          : 'Notifies phones when a new version is out, and can make it required.'
      }
      actions={
        data?.configured && (
          <button type="button" className="btn small" disabled={busy} onClick={() => void run(() => api('/play/check', { body: {} }))}>
            <IconRefresh />
            Check now
          </button>
        )
      }
      flush
    >
      <ErrorNotice error={play.error} onRetry={play.reload} />
      {(error || (data?.configured && data.error)) && (
        <div className="notice error" role="alert" style={{ margin: 12 }}>
          {error ?? data?.error}
        </div>
      )}
      {!data ? (
        <LoadingRows />
      ) : !data.configured && !data.releases.length ? (
        <Empty title="Not connected to Google Play">
          Publish the app, then add <span className="mono">PLAY_SERVICE_ACCOUNT</span> to the admin Worker. The steps are in docs/production/PLAY_SYNC_SETUP.md.
        </Empty>
      ) : !data.releases.length ? (
        <Empty title="No production release yet">New versions show here once they are sent for review on the production track.</Empty>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Version</th>
                <th>On Google Play</th>
                <th>Notification</th>
                <th>Require this update</th>
              </tr>
            </thead>
            <tbody>
              {data.releases.map((r) => (
                <tr key={r.versionCode}>
                  <td>
                    <span className="mono">{r.versionCode}</span>
                    {r.name && <span className="sub">{r.name}</span>}
                  </td>
                  <td>
                    <Status tone={STATE[r.state].tone}>
                      {STATE[r.state].label}
                      {r.rollout !== null ? ` (${fmtPct(r.rollout, 0)})` : ''}
                    </Status>
                    {r.liveSince && <span className="sub">Since {fmtAgo(r.liveSince)}</span>}
                  </td>
                  <td className="muted">{announcementText(r, data)}</td>
                  <td>
                    {r.requiredAt ? (
                      <span className="muted">Required {fmtAgo(r.requiredAt)}</span>
                    ) : canRequire(r) || r.requireRequestedAt ? (
                      <span className="inline">
                        <Switch
                          checked={r.requireRequestedAt !== null}
                          disabled={busy}
                          label={`Require version ${r.versionCode}`}
                          onChange={(on) => (on ? setConfirm(r) : void setRequired(r, false))}
                        />
                        {r.requireRequestedAt !== null && <span className="muted">Starts a day after everyone can get it</span>}
                      </span>
                    ) : (
                      <span className="faint">—</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <Dialog open={confirm !== null} onClose={() => setConfirm(null)} labelledBy="confirm-require">
        {confirm && (
          <div className="dialog-body">
            <h2 id="confirm-require">Require version {confirm.versionCode}?</h2>
            <p className="muted">
              A day after everyone can get it on Google Play, older versions show only an update screen until they update.{' '}
              {confirm.olderPhones === 0
                ? 'No phone seen in the last 30 days is on an older version.'
                : `${confirm.olderPhones} phone${confirm.olderPhones === 1 ? '' : 's'} seen in the last 30 days ${confirm.olderPhones === 1 ? 'is' : 'are'} on an older version.`}{' '}
              Their clouds keep running. You can take this back until it starts; after that, lower the minimum app version code.
            </p>
            <div className="dialog-actions">
              <button type="button" className="btn" onClick={() => setConfirm(null)}>
                Cancel
              </button>
              <button
                type="button"
                className="btn primary"
                onClick={() => {
                  const release = confirm;
                  setConfirm(null);
                  void setRequired(release, true);
                }}
              >
                Require this update
              </button>
            </div>
          </div>
        )}
      </Dialog>
    </Panel>
  );
}
