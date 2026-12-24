import { useState } from 'react';
import { api, ApiError, useApi } from '../api';
import { BarChart, ChartFrame, LineChart } from '../components/charts';
import { IconExternal, IconRefresh } from '../components/icons';
import { RELAY_LABEL, relayTone } from '../components/shared';
import { Empty, ErrorNotice, PageHead, Panel, Segmented, Stat, Status } from '../components/ui';
import { fmtBytes, fmtCompact, fmtDayTime, fmtInt, fmtMs, fmtPct, fmtTime, timeZoneLabel } from '../format';
import { Link } from '../router';
import type { Overview, RelaySeries } from '../types';
import { railFor } from './Overview';

type Range = '24h' | '7d' | '30d';
const EVENT_LABEL = { down: 'No answer', restart: 'Unexpected restart', cold_start: 'Woke from sleep', degraded: 'Degraded' } as const;
const EVENT_TONE = { down: 'crit', restart: 'info', cold_start: 'warn', degraded: 'warn' } as const;

/** The share that stays off the relay is what the direct connections are for. */
function Routes({ traffic }: { traffic: Overview['traffic'] }) {
  const total = traffic.direct + traffic.turn + traffic.relay;
  const share = (bytes: number) => fmtPct(total ? bytes / total : null);
  return (
    <Panel title="How data travels · 30 days" description={total ? `Reported by ${fmtInt(traffic.devices)} phones and computers. Amounts only, up to 6 hours old.` : undefined}>
      {total ? (
        <div className="stats">
          <Stat label="Straight between devices" value={share(traffic.direct)} foot={`${fmtBytes(traffic.direct)} · costs nothing`} />
          <Stat label="Over TURN" value={share(traffic.turn)} foot={`${fmtBytes(traffic.turn)} · Azure traffic`} />
          <Stat label="Through the relay" value={share(traffic.relay)} foot={`${fmtBytes(traffic.relay)} · Render traffic`} />
        </div>
      ) : (
        <span className="muted">No device has reported any yet. Older app versions don’t.</span>
      )}
    </Panel>
  );
}

export function Relay() {
  const [range, setRange] = useState<Range>('24h');
  const data = useApi<RelaySeries>(`/relay?range=${range}`, 60_000);
  const overview = useApi<Overview>('/overview', 60_000);
  const [probing, setProbing] = useState(false);
  const [probeError, setProbeError] = useState<Error | null>(null);
  const r = data.data;
  const warm = (r?.points ?? []).filter((p) => p.ok && !p.coldStart);
  const sparse = (overview.data?.relay.probeIntervalMinutes ?? 30) > 10;
  const o = overview.data;
  const xFormat = range === '24h' ? fmtTime : fmtDayTime;

  const probe = async () => {
    setProbing(true);
    setProbeError(null);
    try {
      await api('/relay/probe', { body: {} });
      data.reload();
      overview.reload();
    } catch (e) {
      setProbeError(e instanceof ApiError ? e : new Error('Probe failed.'));
    } finally {
      setProbing(false);
    }
  };

  const latest = o?.relay.latest;

  return (
    <div className="page">
      <PageHead
        title="Relay"
        description={
          r ? (
            <>
              <a href={r.relayBaseUrl} target="_blank" rel="noreferrer noopener">
                {r.relayBaseUrl.replace(/^https?:\/\//, '')} <IconExternal size={12} />
              </a>{' '}
              · times in {timeZoneLabel}
            </>
          ) : undefined
        }
        actions={
          <>
            <Segmented<Range>
              label="Time range"
              value={range}
              onChange={setRange}
              options={[
                { value: '24h', label: '24 hours' },
                { value: '7d', label: '7 days' },
                { value: '30d', label: '30 days' },
              ]}
            />
            <button type="button" className="btn" onClick={probe} disabled={probing}>
              <IconRefresh />
              {probing ? 'Probing… (up to 60 s if asleep)' : 'Probe now'}
            </button>
          </>
        }
      />
      <ErrorNotice error={data.error ?? probeError} onRetry={data.error ? data.reload : undefined} />

      <Panel
        title="Current state"
        description={
          o ? (
            <>
              Probed every {o.relay.probeIntervalMinutes} min. Each probe wakes a sleeping free instance. <Link to="/config">Change interval</Link>
            </>
          ) : undefined
        }
        flush
      >
        {!latest ? (
          <Empty title="No probe yet">The first scheduled probe runs within 5 minutes of deploying, or press Probe now.</Empty>
        ) : (
          <dl className="kv">
            <dt>Status</dt>
            <dd>
              <Status tone={relayTone(o!.relay.status)}>{RELAY_LABEL[o!.relay.status]}</Status>
            </dd>
            <dt>Last probe</dt>
            <dd>
              {fmtDayTime(latest.at)} · {latest.trigger === 'manual' ? 'manual' : 'scheduled'} · {latest.ok ? fmtMs(latest.latencyMs) : latest.error}
            </dd>
            {latest.degradedReasons.length > 0 && (
              <>
                <dt>Degraded because</dt>
                <dd className="mono">{latest.degradedReasons.join(', ')}</dd>
              </>
            )}
            <dt>Connected now</dt>
            <dd className="num">
              {fmtInt(latest.connectedNodes)} phones and computers · {fmtInt(latest.connectedBrowsers)} browsers
            </dd>
            <dt>In flight</dt>
            <dd className="num">
              {fmtInt(latest.pendingRequests)} requests · {fmtInt(latest.activeStreams)} streams
            </dd>
          </dl>
        )}
      </Panel>

      {r && (
        <div className={data.refetching ? 'refetching' : undefined}>
          <div className="stats">
            <Stat label="Uptime" value={fmtPct(r.stats.uptime)} foot={`${fmtInt(r.stats.failures)} failed of ${fmtInt(r.stats.samples)} probes`} />
            <Stat label="Response p50" value={fmtMs(r.stats.latencyP50)} foot="Warm probes only" />
            <Stat label="Response p95" value={fmtMs(r.stats.latencyP95)} foot="Warm probes only" />
            <Stat label={`Requests${sparse ? ' (at least)' : ''}`} value={fmtCompact(r.stats.requests)} foot={`${fmtInt(r.stats.rejections)} rejected · ${fmtInt(r.stats.timeouts)} timeouts`} />
            <Stat label={`Data relayed${sparse ? ' (at least)' : ''}`} value={fmtBytes(r.stats.streamedBytes)} foot={sparse ? 'Counters reset while the relay sleeps' : undefined} />
            <Stat label="Woke from sleep" value={fmtInt(r.stats.coldStarts)} foot={`${fmtInt(r.stats.restarts)} unexpected restarts`} />
          </div>
        </div>
      )}

      {o && <Routes traffic={o.traffic} />}

      <Panel title="Availability" description="Each cell is one probe, oldest on the left">
        {sparse && (
          <div className="notice" style={{ marginBottom: 12 }}>
            The relay runs on Render’s free plan, which sleeps after about 15 idle minutes. At a {overview.data?.relay.probeIntervalMinutes}-minute probe interval most probes
            wake it, and traffic between probes is only partly counted. A 5–10 minute interval keeps it awake and makes the numbers complete, but uses most of the free monthly hours.
          </div>
        )}
        {r && r.points.length > 0 ? (
          <>
            <div className="strip" role="img" aria-label={`${r.points.filter((p) => p.ok).length} of ${r.points.length} probes answered`}>
              {r.points.slice(-180).map((p) => (
                <span
                  key={p.at}
                  className={!p.ok ? 'down' : p.coldStart ? 'cold' : 'ok'}
                  title={`${fmtDayTime(p.at)} · ${!p.ok ? 'no answer' : p.coldStart ? `cold start, ${fmtMs(p.latencyMs)}` : fmtMs(p.latencyMs)}`}
                />
              ))}
            </div>
            <div className="strip-legend">
              <span>
                <i style={{ background: 'var(--good)' }} /> Answered
              </span>
              <span>
                <i style={{ background: 'var(--warn)' }} /> Woke from sleep (over 8 s)
              </span>
              <span>
                <i style={{ background: 'var(--crit)' }} /> No answer
              </span>
            </div>
          </>
        ) : (
          <span className="muted">No probes in this range.</span>
        )}
      </Panel>

      <div className="grid-2">
        <ChartFrame
          title="Response time"
          subtitle="Warm probes · top rail: amber = woke from sleep, red = no answer"
          table={{ columns: ['Time', 'Response'], rows: (r?.points ?? []).map((p) => [xFormat(p.at), p.ok ? fmtMs(p.latencyMs) : 'no answer']) }}
        >
          <LineChart
            label="Relay response time"
            xs={warm.map((p) => p.at)}
            series={[{ name: 'Response time', color: 'var(--series-1)', values: warm.map((p) => p.latencyMs) }]}
            rail={railFor(r)}
            yFormat={fmtMs}
            xFormat={xFormat}
            area
          />
        </ChartFrame>
        <ChartFrame
          title="Connections at probe time"
          legend={[
            { name: 'Phones', color: 'var(--series-1)' },
            { name: 'Browsers', color: 'var(--series-2)' },
          ]}
          table={{
            columns: ['Time', 'Phones', 'Browsers'],
            rows: (r?.points ?? []).map((p) => [xFormat(p.at), fmtInt(p.connectedNodes), fmtInt(p.connectedBrowsers)]),
          }}
        >
          <LineChart
            label="Phones and browsers connected to the relay"
            xs={(r?.points ?? []).map((p) => p.at)}
            series={[
              { name: 'Phones', color: 'var(--series-1)', values: (r?.points ?? []).map((p) => p.connectedNodes) },
              { name: 'Browsers', color: 'var(--series-2)', values: (r?.points ?? []).map((p) => p.connectedBrowsers) },
            ]}
            yFormat={fmtInt}
            xFormat={xFormat}
            counts
          />
        </ChartFrame>
        <ChartFrame
          title="Requests"
          subtitle={r ? `Per ${r.bucketMs >= 86_400_000 ? 'day' : r.bucketMs >= 21_600_000 ? '6 hours' : 'hour'}` : undefined}
          table={{ columns: ['From', 'Requests', 'Rejected', 'Timeouts'], rows: (r?.buckets ?? []).map((b) => [xFormat(b.at), fmtInt(b.requests), fmtInt(b.rejections), fmtInt(b.timeouts)]) }}
        >
          <BarChart label="Relay requests" xs={(r?.buckets ?? []).map((b) => b.at)} values={(r?.buckets ?? []).map((b) => b.requests)} yFormat={fmtCompact} xFormat={xFormat} tooltipLabel="requests" />
        </ChartFrame>
        <ChartFrame title="Data relayed" table={{ columns: ['From', 'Bytes'], rows: (r?.buckets ?? []).map((b) => [xFormat(b.at), fmtBytes(b.streamedBytes)]) }}>
          <BarChart label="Bytes streamed through the relay" xs={(r?.buckets ?? []).map((b) => b.at)} values={(r?.buckets ?? []).map((b) => b.streamedBytes)} yFormat={fmtBytes} xFormat={xFormat} tooltipLabel="relayed" />
        </ChartFrame>
      </div>

      <Panel title="Events" description="Probes that failed, woke the relay, or saw a restart" flush>
        {!r || r.events.length === 0 ? (
          <Empty title="No events in this range" />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Time</th>
                  <th>Event</th>
                  <th>Detail</th>
                </tr>
              </thead>
              <tbody>
                {r.events.map((e) => (
                  <tr key={e.at}>
                    <td className="num">{fmtDayTime(e.at)}</td>
                    <td>
                      <Status tone={EVENT_TONE[e.kind]}>{EVENT_LABEL[e.kind]}</Status>
                    </td>
                    <td className="muted">{e.detail}</td>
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
