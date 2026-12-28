import { useEffect, useState } from 'react';
import { api, ApiError, useApi } from '../api';
import { IconAlert, IconCheck } from '../components/icons';
import { Dialog, ErrorNotice, LoadingRows, PageHead, Panel, Switch } from '../components/ui';
import { fmtAgo } from '../format';
import { Link } from '../router';
import { PlayReleases } from './PlayReleases';

interface ConfigItem {
  key: string;
  label: string;
  description: string;
  public: boolean;
  sensitive: boolean;
  consumedBy: string | null;
  defaultValue: unknown;
  value: unknown;
  updatedAt: number | null;
  updatedBy: string | null;
}

const PROBE_INTERVALS = [5, 10, 15, 30, 60, 180, 360, 720, 1440];

function Row({ item, onSaved }: { item: ConfigItem; onSaved: () => void }) {
  const [draft, setDraft] = useState<unknown>(item.value);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const [confirmOff, setConfirmOff] = useState(false);
  useEffect(() => setDraft(item.value), [item.value]);

  const save = async (value: unknown) => {
    setSaving(true);
    setError(null);
    setSaved(false);
    try {
      await api(`/config/${item.key}`, { method: 'PUT', body: { value } });
      setSaved(true);
      onSaved();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not save.');
      setDraft(item.value);
    } finally {
      setSaving(false);
    }
  };

  const dirty = JSON.stringify(draft) !== JSON.stringify(item.value);
  let control: React.ReactNode;
  if (item.key === 'remote_access_enabled') {
    const on = draft === true;
    control = (
      <div className="inline" style={{ justifyContent: 'space-between' }}>
        <span>{on ? 'Remote access is on' : <strong className="status crit">Paused for everyone</strong>}</span>
        <Switch
          checked={on}
          disabled={saving}
          label="Remote access"
          onChange={(v) => {
            if (!v) setConfirmOff(true);
            else void save(true);
          }}
        />
      </div>
    );
  } else if (typeof item.defaultValue === 'boolean') {
    const on = draft === true;
    control = (
      <div className="inline" style={{ justifyContent: 'space-between' }}>
        <span>{on ? 'On' : 'Off'}</span>
        <Switch checked={on} disabled={saving} label={item.label} onChange={(v) => void save(v)} />
      </div>
    );
  } else if (item.key === 'relay_probe_interval_minutes') {
    control = (
      <select aria-label={item.label} value={String(draft)} disabled={saving} onChange={(e) => void save(Number(e.target.value))}>
        {PROBE_INTERVALS.map((m) => (
          <option key={m} value={m}>
            {m < 60 ? `Every ${m} min` : m === 60 ? 'Every hour' : m === 1440 ? 'Once a day' : `Every ${m / 60} h`}
            {m <= 10 ? ' (keeps relay awake)' : ''}
          </option>
        ))}
      </select>
    );
  } else if (item.key === 'operator_alert_node') {
    const node = String(item.value ?? '');
    control = node ? (
      <div className="inline" style={{ justifyContent: 'space-between' }}>
        <span className="mono" title={node}>
          {node.slice(0, 12)}…
        </span>
        <button type="button" className="btn small" disabled={saving} onClick={() => void save('')}>
          Turn off
        </button>
      </div>
    ) : (
      <Link to="/fleet" className="btn small">
        Choose a phone
      </Link>
    );
  } else if (item.key === 'maintenance_banner') {
    control = (
      <>
        <textarea aria-label={item.label} maxLength={280} value={String(draft ?? '')} onChange={(e) => setDraft(e.target.value)} placeholder="Empty hides the banner" />
        <div className="inline" style={{ justifyContent: 'space-between' }}>
          <span className="faint num">{String(draft ?? '').length}/280</span>
          <button type="button" className="btn small primary" disabled={!dirty || saving} onClick={() => void save(String(draft).trim())}>
            Save
          </button>
        </div>
      </>
    );
  } else if (item.key.startsWith('desktop_')) {
    control = (
      <div className="inline">
        <input type="text" className="mono" aria-label={item.label} maxLength={13} placeholder="1.2.0" value={String(draft ?? '')} onChange={(e) => setDraft(e.target.value)} />
        <button type="button" className="btn primary" disabled={!dirty || saving} onClick={() => void save(String(draft).trim())}>
          Save
        </button>
      </div>
    );
  } else {
    control = (
      <div className="inline">
        <input type="number" aria-label={item.label} min={0} step={1} value={String(draft)} onChange={(e) => setDraft(e.target.value === '' ? '' : Number(e.target.value))} />
        <button type="button" className="btn primary" disabled={!dirty || saving || draft === ''} onClick={() => void save(draft)}>
          Save
        </button>
      </div>
    );
  }

  return (
    <div className="settings-row">
      <div>
        <h3>{item.label}</h3>
        <p className="muted" style={{ marginTop: 4 }}>
          {item.description}
        </p>
        <div className="meta">
          {item.sensitive && <span className="tag">Needs passkey confirmation</span>}
          {item.public ? <span className="tag">Sent to clients</span> : <span className="tag">Backend only</span>}
          {item.public && (item.consumedBy ? <span className="tag">Read by {item.consumedBy}</span> : <span className="tag">Not read by the app yet</span>)}
          <span className="faint" style={{ fontSize: 12 }}>
            {item.updatedAt ? `Changed ${fmtAgo(item.updatedAt)} by ${item.updatedBy}` : 'Default value'}
          </span>
        </div>
      </div>
      <div className="settings-control">
        {control}
        {error && (
          <span className="status crit" role="alert">
            <IconAlert size={14} />
            {error}
          </span>
        )}
        {saved && !error && (
          <span className="status good" role="status">
            <IconCheck size={14} />
            Saved
          </span>
        )}
      </div>
      <Dialog open={confirmOff} onClose={() => setConfirmOff(false)} labelledBy={`confirm-${item.key}`}>
        <div className="dialog-body">
          <h2 id={`confirm-${item.key}`}>Pause remote access for everyone?</h2>
          <p className="muted">Clients that read remote config will stop offering remote access until you turn it back on. Use this only during an incident.</p>
          <div className="dialog-actions">
            <button type="button" className="btn" onClick={() => setConfirmOff(false)}>
              Cancel
            </button>
            <button
              type="button"
              className="btn primary"
              onClick={() => {
                setConfirmOff(false);
                void save(false);
              }}
            >
              Pause remote access
            </button>
          </div>
        </div>
      </Dialog>
    </div>
  );
}

export function Config() {
  const config = useApi<{ items: ConfigItem[] }>('/config');
  return (
    <div className="page">
      <PageHead title="Remote config" description="Settings served to phones, computers, the web console and the website from the control API. Every change is audited." />
      <ErrorNotice error={config.error} onRetry={config.reload} />
      <PlayReleases onMinimumChanged={config.reload} />
      <Panel title="Settings" flush>{config.data ? config.data.items.filter((item) => !item.key.startsWith('signup_')).map((item) => <Row key={item.key} item={item} onSaved={config.reload} />) : <LoadingRows />}</Panel>
      <p className="faint" style={{ fontSize: 12 }}>
        Public values are served at <span className="mono">GET /v1/public/config</span> on the control API and cached for 60 seconds.
      </p>
    </div>
  );
}
