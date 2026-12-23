import { useEffect, useState } from 'react';
import { api, ApiError, useApi } from '../api';
import { ChartFrame, HBars, LineChart } from '../components/charts';
import { Empty, ErrorNotice, LoadingRows, PageHead, Panel, Status } from '../components/ui';
import { fmtAgo, fmtDay, fmtInt } from '../format';

interface NodeRow {
  node_id: string;
  first_seen_at: number;
  last_seen_at: number;
  app_version_name: string | null;
  app_version_code: number | null;
  android_sdk: number | null;
  manufacturer: string | null;
  model: string | null;
  notifications_enabled: number;
  relay_online: number | null;
  relay_state_at: number | null;
  push_enabled: number;
}

interface FleetData {
  nodes: NodeRow[];
  distributions: { appVersion: { label: string; n: number }[]; androidSdk: { label: string; n: number }[]; manufacturer: { label: string; n: number }[] };
  dailyActive: { day: number; n: number }[];
  /** The operator's own phone, which gets service alerts. Empty when none is chosen. */
  alertNode: string;
}

function PushCell({ node, alerts, onChanged }: { node: NodeRow; alerts: boolean; onChanged: () => void }) {
  const [state, setState] = useState<'idle' | 'sending' | 'sent' | string>('idle');
  if (!node.push_enabled) return <span className="faint">{node.notifications_enabled ? 'No token yet' : 'Off'}</span>;
  const send = async () => {
    setState('sending');
    try {
      await api(`/fleet/${node.node_id}/test-push`, { body: {} });
      setState('sent');
    } catch (e) {
      setState(e instanceof ApiError ? e.message : 'Failed');
    }
  };
  const useForAlerts = async (on: boolean) => {
    setState('sending');
    try {
      await api('/config/operator_alert_node', { method: 'PUT', body: { value: on ? node.node_id : '' } });
      setState('idle');
      onChanged();
    } catch (e) {
      setState(e instanceof ApiError ? e.message : 'Failed');
    }
  };
  return (
    <div className="stack" style={{ gap: 4 }}>
      <div className="inline">
        <Status tone="good">On</Status>
        <button type="button" className="btn small" disabled={state === 'sending'} onClick={() => void send()}>
          {state === 'sending' ? 'Sending…' : 'Send test'}
        </button>
        <button type="button" className="btn small" disabled={state === 'sending'} aria-pressed={alerts} onClick={() => void useForAlerts(!alerts)}>
          {alerts ? 'Stop service alerts' : 'Send service alerts here'}
        </button>
      </div>
      {alerts && <span className="sub">Gets service alerts</span>}
      {state === 'sent' && <span className="sub">Sent. Check the phone.</span>}
      {state !== 'idle' && state !== 'sending' && state !== 'sent' && (
        <span className="sub" role="alert">
          {state}
        </span>
      )}
    </div>
  );
}

export function Fleet() {
  const [query, setQuery] = useState('');
  const [debounced, setDebounced] = useState('');
  useEffect(() => {
    const id = window.setTimeout(() => setDebounced(query.trim()), 250);
    return () => window.clearTimeout(id);
  }, [query]);
  const fleet = useApi<FleetData>(`/fleet?q=${encodeURIComponent(debounced)}`);
  const f = fleet.data;
  const empty = f && f.nodes.length === 0 && !debounced;

  return (
    <div className="page">
      <PageHead title="Phones" description="Storage nodes that check in with the control API. Identified only by node ID (a hash of the phone’s key)." />
      <ErrorNotice error={fleet.error} onRetry={fleet.reload} />
      {fleet.loading && !f ? (
        <Panel title="Phones" flush>
          <LoadingRows />
        </Panel>
      ) : empty ? (
        <Panel title="No phones have checked in yet" flush>
          <Empty title="Waiting for the first phone">
            <span>
              Phones running the new app build check in at <span className="mono">POST /v1/node/checkin</span> when the node starts and every 6 hours, once local
              owner setup is done. They then appear here with:
            </span>
            <ul>
              <li>their node ID, app version, Android version and last check-in (model and maker only if the owner allows it in Settings);</li>
              <li>whether the relay sees them online (after the relay → control API events are wired);</li>
              <li>version, Android release and maker mix, and daily active phones.</li>
            </ul>
          </Empty>
        </Panel>
      ) : (
        f && (
          <>
            <div className="grid-3">
              <Panel title="App version · 30 d">
                {f.distributions.appVersion.length ? <HBars rows={f.distributions.appVersion.map((r) => ({ label: r.label, value: r.n }))} format={fmtInt} /> : <span className="muted">No data</span>}
              </Panel>
              <Panel title="Android API level · 30 d">
                {f.distributions.androidSdk.length ? <HBars rows={f.distributions.androidSdk.map((r) => ({ label: `API ${r.label}`, value: r.n }))} format={fmtInt} /> : <span className="muted">No data</span>}
              </Panel>
              <Panel title="Manufacturer · 30 d">
                {f.distributions.manufacturer.length ? <HBars rows={f.distributions.manufacturer.map((r) => ({ label: r.label, value: r.n }))} format={fmtInt} /> : <span className="muted">No data</span>}
              </Panel>
            </div>
            <ChartFrame title="Active phones per day" subtitle="Distinct phones with any check-in or relay event" table={{ columns: ['Day', 'Phones'], rows: f.dailyActive.map((d) => [fmtDay(d.day), fmtInt(d.n)]) }}>
              <LineChart label="Active phones per day" xs={f.dailyActive.map((d) => d.day)} series={[{ name: 'Active phones', color: 'var(--series-1)', values: f.dailyActive.map((d) => d.n) }]} yFormat={fmtInt} xFormat={fmtDay} area counts />
            </ChartFrame>
            <Panel
              title="Registry"
              description={`${f.nodes.length} shown${f.nodes.length === 200 ? ' (first 200)' : ''}`}
              actions={
                <input type="search" aria-label="Search phones" placeholder="Node ID, model or maker" value={query} onChange={(e) => setQuery(e.target.value)} style={{ width: 240, height: 30 }} />
              }
              flush
            >
              {f.nodes.length === 0 ? (
                <Empty title="No phones match that search" />
              ) : (
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Node</th>
                        <th>Device</th>
                        <th>App</th>
                        <th>Relay</th>
                        <th>Push</th>
                        <th className="num">Last check-in</th>
                      </tr>
                    </thead>
                    <tbody>
                      {f.nodes.map((n) => (
                        <tr key={n.node_id}>
                          <td className="mono" title={n.node_id}>
                            {n.node_id.slice(0, 12)}…
                          </td>
                          <td>
                            {[n.manufacturer, n.model].filter(Boolean).join(' ') || <span className="faint">unknown</span>}
                            <span className="sub">{n.android_sdk ? `API ${n.android_sdk}` : ''}</span>
                          </td>
                          <td>
                            {n.app_version_name ?? '—'}
                            <span className="sub">{n.app_version_code !== null ? `code ${n.app_version_code}` : ''}</span>
                          </td>
                          <td>
                            {n.relay_online === null ? (
                              <Status tone="neutral">No events</Status>
                            ) : n.relay_online ? (
                              <Status tone="good">Online</Status>
                            ) : (
                              <Status tone="neutral">Offline</Status>
                            )}
                          </td>
                          <td>
                            <PushCell node={n} alerts={f.alertNode === n.node_id} onChanged={fleet.reload} />
                          </td>
                          <td className="num" title={new Date(n.last_seen_at).toString()}>
                            {fmtAgo(n.last_seen_at)}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </Panel>
          </>
        )
      )}
    </div>
  );
}
