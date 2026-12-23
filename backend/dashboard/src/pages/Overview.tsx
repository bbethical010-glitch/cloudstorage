import { useApi } from '../api';
import { BarChart, ChartFrame, LineChart } from '../components/charts';
import { IconAlert, IconCheck, IconCloud, IconInfo, IconPhone, IconRefresh, IconRelay, IconServer, IconX } from '../components/icons';
import { CiStatus, RELAY_LABEL, relayTone } from '../components/shared';
import { ErrorNotice, PageHead, Panel, Skeleton, Stat, Status } from '../components/ui';
import { fmtAgo, fmtBytes, fmtCompact, fmtInt, fmtMs, fmtPct, fmtTime } from '../format';
import { Link } from '../router';
import type { Overview as OverviewData, ProjectData, RelaySeries } from '../types';

export type RailEvent = { at: number; label: string; tone: 'warn' | 'crit' };

export function railFor(r: RelaySeries | null): RailEvent[] {
  return (r?.points ?? []).flatMap((p): RailEvent[] =>
    !p.ok
      ? [{ at: p.at, label: 'No answer', tone: 'crit' }]
      : p.coldStart
        ? [{ at: p.at, label: `Woke from sleep · ${fmtMs(p.latencyMs)}`, tone: 'warn' }]
        : [],
  );
}

const SEVERITY_ICON = { critical: IconX, warning: IconAlert, info: IconInfo };

function SystemStrip({ o }: { o: OverviewData }) {
  const latest = o.relay.latest;
  return (
    <section className="topology" aria-label="System path">
      <div className="hop">
        <div className="hop-name">
          <IconPhone size={14} /> Phones and computers
        </div>
        {o.fleet.wired ? (
          <>
            <div className="hop-value num">
              {fmtInt(latest?.connectedNodes ?? o.fleet.onlineNow)} <span className="muted" style={{ fontWeight: 400 }}>connected</span>
            </div>
            <div className="hop-detail">{fmtInt(o.fleet.active24h)} checked in today · {fmtInt(o.fleet.total)} registered</div>
          </>
        ) : (
          <>
            <div className="hop-value num">
              {fmtInt(latest?.connectedNodes)} <span className="muted" style={{ fontWeight: 400 }}>on relay</span>
            </div>
            <div className="hop-detail">Nothing has checked in yet</div>
          </>
        )}
      </div>
      <div className="hop">
        <div className="hop-name">
          <IconRelay size={14} /> Relay · Render
        </div>
        <div className="hop-value">
          <Status tone={relayTone(o.relay.status)}>{RELAY_LABEL[o.relay.status]}</Status>
        </div>
        <div className="hop-detail">
          {latest ? `${fmtMs(latest.latencyMs)} · probed ${fmtAgo(latest.at)}` : 'Waiting for the first probe'}
        </div>
      </div>
      <div className="hop">
        <div className="hop-name">
          <IconServer size={14} /> Control API · Workers
        </div>
        <div className="hop-value">
          {!o.controlApi.configured ? (
            <Status tone="neutral">Not configured</Status>
          ) : o.controlApi.reachable ? (
            <Status tone="good">Reachable</Status>
          ) : (
            <Status tone="crit">Unreachable</Status>
          )}
        </div>
        <div className="hop-detail">{o.controlApi.error ?? 'Phone check-ins, relay events, public config'}</div>
      </div>
      <div className="hop">
        <div className="hop-name">
          <IconCloud size={14} /> TURN · Azure
        </div>
        <div className="hop-value">
          {o.turn.configured === true ? (
            <Status tone="good">Configured</Status>
          ) : o.turn.configured === false ? (
            <Status tone="warn">Not configured</Status>
          ) : (
            <Status tone="neutral">Unknown</Status>
          )}
        </div>
        <div className="hop-detail">
          {o.turn.configured === true
            ? `Relay issues short-lived logins · reported ${fmtAgo(o.turn.sampledAt ?? 0)}`
            : o.turn.configured === false
              ? 'Relay has no TURN secret. Set TURN_SHARED_SECRET on Render'
              : 'Waiting for a relay probe'}
        </div>
      </div>
    </section>
  );
}

function Attention({ items }: { items: OverviewData['attention'] }) {
  return (
    <Panel title="Needs attention" flush>
      {items.length === 0 ? (
        <div className="empty" style={{ flexDirection: 'row', alignItems: 'center' }}>
          <Status tone="good">Nothing needs attention right now</Status>
        </div>
      ) : (
        <ul className="attention">
          {items.map((a) => {
            const Icon = SEVERITY_ICON[a.severity];
            return (
              <li key={a.title}>
                <Icon className={`sev-${a.severity}`} size={16} aria-label={a.severity} />
                <div>
                  <div className="title">{a.title}</div>
                  <div className="detail">{a.detail}</div>
                </div>
                <Link to={a.href} className="btn small">
                  Open
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </Panel>
  );
}

function Delivery() {
  const project = useApi<ProjectData>('/project');
  const gh = project.data?.github;
  return (
    <Panel
      title="Delivery"
      description={project.data ? `${project.data.repo}` : undefined}
      actions={
        <Link to="/project" className="btn small">
          Details
        </Link>
      }
      flush
    >
      {project.loading ? (
        <div className="stack" style={{ padding: 16 }}>
          <Skeleton />
          <Skeleton width="70%" />
        </div>
      ) : !gh?.data ? (
        <div className="empty">
          <strong>GitHub data unavailable</strong>
          <span>{gh?.error ?? 'Set GITHUB_REPO to see CI, pull requests and releases.'}</span>
        </div>
      ) : (
        <table>
          <tbody>
            {gh.data.workflows.slice(0, 4).map((w) => (
              <tr key={w.name}>
                <td>
                  <a href={w.url} target="_blank" rel="noreferrer noopener">
                    {w.name}
                  </a>
                  <span className="sub">
                    {w.branch} · {fmtAgo(w.createdAt)}
                  </span>
                </td>
                <td style={{ textAlign: 'right' }}>
                  <CiStatus status={w.status} conclusion={w.conclusion} />
                </td>
              </tr>
            ))}
            <tr>
              <td className="muted">Open pull requests</td>
              <td className="num">{gh.data.pulls.length}</td>
            </tr>
            <tr>
              <td className="muted">Latest release</td>
              <td style={{ textAlign: 'right' }}>{gh.data.releases[0]?.tag ?? <span className="faint">None yet</span>}</td>
            </tr>
          </tbody>
        </table>
      )}
    </Panel>
  );
}

export function Overview() {
  const overview = useApi<OverviewData>('/overview', 60_000);
  const relay = useApi<RelaySeries>('/relay?range=24h', 60_000);
  const o = overview.data;
  const r = relay.data;
  const warm = (r?.points ?? []).filter((p) => p.ok && !p.coldStart);
  const rail = railFor(r);
  // Render free instances sleep after ~15 idle minutes and their counters restart from zero, so sparse
  // probes see only part of the traffic.
  const sparse = (o?.relay.probeIntervalMinutes ?? 30) > 10;

  return (
    <div className={`page ${overview.refetching ? '' : ''}`}>
      <PageHead
        title="Overview"
        description={o ? `Updated ${fmtTime(o.generatedAt)} · refreshes every minute` : 'Loading the current state of every component'}
        actions={
          <button
            type="button"
            className="btn"
            onClick={() => {
              overview.reload();
              relay.reload();
            }}
            disabled={overview.refetching}
          >
            <IconRefresh />
            Refresh
          </button>
        }
      />
      <ErrorNotice error={overview.error} onRetry={overview.reload} />

      {o?.config.remoteAccessEnabled === false && (
        <div className="notice error" role="alert">
          <IconX size={14} />
          <span>
            <strong>Kill switch is on.</strong> Clients are told remote access is paused. <Link to="/config">Change in Remote config</Link>
          </span>
        </div>
      )}

      {!o ? (
        <div className="topology" aria-busy="true">
          {[0, 1, 2, 3].map((i) => (
            <div className="hop" key={i}>
              <Skeleton width="50%" height={12} />
              <div style={{ height: 10 }} />
              <Skeleton width="70%" height={18} />
            </div>
          ))}
        </div>
      ) : (
        <>
          <SystemStrip o={o} />
          <div className={overview.refetching ? 'refetching' : undefined}>
            <div className="stats">
              <Stat label="Relay uptime · 7 d" value={fmtPct(o.relay.week.uptime)} foot={`${fmtInt(o.relay.week.samples)} probes`} />
              <Stat label="Response p95 · 24 h" value={fmtMs(o.relay.day.latencyP95)} foot={`median ${fmtMs(o.relay.day.latencyP50)}`} />
              <Stat
                label={`Relay requests · 24 h${sparse ? ' (at least)' : ''}`}
                value={fmtCompact(o.relay.day.requests)}
                foot={sparse ? 'Counters reset while the relay sleeps' : `${fmtInt(o.relay.day.rejections)} rejected · ${fmtInt(o.relay.day.timeouts)} timed out`}
              />
              <Stat label={`Data relayed · 24 h${sparse ? ' (at least)' : ''}`} value={fmtBytes(o.relay.day.streamedBytes)} foot={sparse ? 'Only traffic seen between probes' : 'Streamed through the relay'} />
              <Stat label="Woke from sleep · 7 d" value={fmtInt(o.relay.week.coldStarts)} foot={`${fmtInt(o.relay.week.restarts)} unexpected restarts`} />
            </div>
          </div>
        </>
      )}

      <div className="grid-2">
        {o ? <Attention items={o.attention} /> : <Panel title="Needs attention"><Skeleton /></Panel>}
        <Delivery />
      </div>

      <div className="grid-2">
        <ChartFrame
          title="Relay response time"
          subtitle={`Last 24 h · warm probes · top rail: amber = woke from sleep, red = no answer`}
          table={{
            columns: ['Time', 'Response'],
            rows: (r?.points ?? []).map((p) => [fmtTime(p.at), p.ok ? fmtMs(p.latencyMs) : 'no answer']),
          }}
        >
          <LineChart
            label="Relay response time over the last 24 hours"
            xs={warm.map((p) => p.at)}
            series={[{ name: 'Response time', color: 'var(--series-1)', values: warm.map((p) => p.latencyMs) }]}
            rail={rail}
            yFormat={fmtMs}
            xFormat={fmtTime}
            area
          />
        </ChartFrame>
        <ChartFrame
          title="Relay requests"
          subtitle={sparse ? "Per hour, last 24 h · lower bound: counters reset whenever the free relay sleeps" : "Per hour, last 24 h · counted from relay counters between probes"}
          table={{ columns: ['Hour', 'Requests', 'Data'], rows: (r?.buckets ?? []).map((b) => [fmtTime(b.at), fmtInt(b.requests), fmtBytes(b.streamedBytes)]) }}
        >
          <BarChart
            label="Relay requests per hour over the last 24 hours"
            xs={(r?.buckets ?? []).map((b) => b.at)}
            values={(r?.buckets ?? []).map((b) => b.requests)}
            yFormat={fmtCompact}
            xFormat={fmtTime}
            tooltipLabel="requests"
          />
        </ChartFrame>
      </div>

      {o && (
        <div className="grid-3">
          <Panel title="Fleet" flush actions={<Link to="/fleet" className="btn small">Devices</Link>}>
            <dl className="kv">
              <dt>Phones</dt>
              <dd className="num">{fmtInt(o.fleet.total - o.fleet.computers)}</dd>
              <dt>Computers</dt>
              <dd className="num">{fmtInt(o.fleet.computers)}</dd>
              <dt>Active · 7 d</dt>
              <dd className="num">{fmtInt(o.fleet.active7d)}</dd>
              <dt>Phones below minimum</dt>
              <dd className="num">{fmtInt(o.fleet.belowMinVersion)}</dd>
              <dt>Minimum versionCode</dt>
              <dd className="num">{o.fleet.minVersion || 'off'}</dd>
              <dt>Push notifications</dt>
              <dd>
                {!o.push.configured ? (
                  <Status tone="neutral">Not configured</Status>
                ) : (
                  <span className="num">
                    {fmtInt(o.push.tokens)} phones · {fmtInt(o.push.sent24h)} sent
                    {o.push.failed24h ? ` · ${fmtInt(o.push.failed24h)} failed` : ''} · 24 h
                  </span>
                )}
              </dd>
            </dl>
          </Panel>
          <Panel title="Security" flush actions={<Link to="/security" className="btn small">Sessions</Link>}>
            <dl className="kv">
              <dt>Cloudflare Access</dt>
              <dd>{o.security.accessEnforced ? <Status tone="good">Enforced</Status> : <Status tone="warn">Off</Status>}</dd>
              <dt>Active admin sessions</dt>
              <dd className="num">{fmtInt(o.security.activeSessions)}</dd>
              <dt>Failed sign-ins · 24 h</dt>
              <dd className="num">{fmtInt(o.security.failedLogins24h)}</dd>
            </dl>
          </Panel>
          <Panel title="Abuse" flush actions={<Link to="/abuse" className="btn small">Review</Link>}>
            <dl className="kv">
              <dt>Open reports</dt>
              <dd className="num">{fmtInt(o.security.openAbuseReports)}</dd>
              <dt>Active blocks</dt>
              <dd className="num">{fmtInt(o.security.activeBlocks)}</dd>
              <dt>Maintenance banner</dt>
              <dd>{o.config.maintenanceBanner ? <span title={o.config.maintenanceBanner}>Showing</span> : <span className="faint">Off</span>}</dd>
            </dl>
          </Panel>
        </div>
      )}
      {o && (
        <p className="faint" style={{ fontSize: 12 }}>
          <IconCheck size={12} /> Relay data comes from the public <span className="mono">/api/relay/status</span> and <span className="mono">/metrics</span> endpoints. No file names, paths or contents
          ever reach this dashboard.
        </p>
      )}
    </div>
  );
}
