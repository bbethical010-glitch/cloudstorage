import { useState } from 'react';
import { useApi } from '../api';
import { IconExternal, IconRefresh } from '../components/icons';
import { CiStatus } from '../components/shared';
import { Empty, ErrorNotice, LoadingRows, PageHead, Panel, Status } from '../components/ui';
import { fmtAgo, fmtDayTime } from '../format';
import type { ProjectData } from '../types';

function fmtDuration(sec: number | null) {
  if (sec === null) return '—';
  const m = Math.floor(sec / 60);
  return m ? `${m}m ${sec % 60}s` : `${sec}s`;
}

const DEPLOY_TONE: Record<string, 'good' | 'crit' | 'info' | 'neutral' | 'warn'> = {
  live: 'good',
  deactivated: 'neutral',
  build_failed: 'crit',
  update_failed: 'crit',
  pre_deploy_failed: 'crit',
  canceled: 'neutral',
  build_in_progress: 'info',
  update_in_progress: 'info',
  pre_deploy_in_progress: 'info',
  created: 'info',
};

export function Project() {
  const [refreshKey, setRefreshKey] = useState(0);
  const project = useApi<ProjectData>(refreshKey ? `/project?refresh=1&k=${refreshKey}` : '/project');
  const p = project.data;
  const gh = p?.github;
  const render = p?.render;

  return (
    <div className="page">
      <PageHead
        title="Delivery"
        description={p ? `GitHub ${p.repo}${gh?.fetchedAt ? ` · fetched ${fmtAgo(gh.fetchedAt)}` : ''}` : 'CI, pull requests, releases and relay deploys'}
        actions={
          <button type="button" className="btn" onClick={() => setRefreshKey((k) => k + 1)} disabled={project.refetching || project.loading}>
            <IconRefresh />
            Refresh
          </button>
        }
      />
      <ErrorNotice error={project.error} onRetry={project.reload} />
      {gh?.error && (
        <div className="notice warn" role="status">
          GitHub: {gh.error}
          {gh.data ? ' Showing the last good data.' : ''}
        </div>
      )}

      <Panel title="Workflows" description={gh?.data ? `Latest run of each workflow` : undefined} flush>
        {project.loading && !p ? (
          <LoadingRows />
        ) : !gh?.data ? (
          <Empty title="No CI data">Add a read-only GITHUB_TOKEN if the repository is private.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Workflow</th>
                  <th>Result</th>
                  <th>Branch</th>
                  <th>Commit</th>
                  <th className="num">Started</th>
                </tr>
              </thead>
              <tbody>
                {gh.data.workflows.map((w) => (
                  <tr key={w.name}>
                    <td>
                      <a href={w.url} target="_blank" rel="noreferrer noopener">
                        {w.name}
                      </a>
                      <span className="sub">{w.title}</span>
                    </td>
                    <td>
                      <CiStatus status={w.status} conclusion={w.conclusion} />
                    </td>
                    <td className="mono">{w.branch}</td>
                    <td className="mono">{w.sha}</td>
                    <td className="num">{fmtAgo(w.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>

      {gh?.data && (
        <div className="grid-2">
          <Panel title="Open pull requests" flush>
            {gh.data.pulls.length === 0 ? (
              <Empty title="No open pull requests" />
            ) : (
              <table>
                <tbody>
                  {gh.data.pulls.map((pr) => (
                    <tr key={pr.number}>
                      <td>
                        <a href={pr.url} target="_blank" rel="noreferrer noopener">
                          #{pr.number} {pr.title}
                        </a>
                        <span className="sub">
                          {pr.author} · opened {fmtAgo(pr.createdAt)}
                          {pr.draft ? ' · draft' : ''}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </Panel>
          <Panel title={`Recent commits on ${gh.data.defaultBranch}`} flush>
            <table>
              <tbody>
                {gh.data.commits.map((c) => (
                  <tr key={c.sha}>
                    <td className="mono">
                      <a href={c.url} target="_blank" rel="noreferrer noopener">
                        {c.sha}
                      </a>
                    </td>
                    <td>
                      {c.message}
                      <span className="sub">
                        {c.author} · {fmtAgo(c.date)}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Panel>
          <Panel title="Recent CI runs" flush>
            <div className="table-wrap" style={{ maxHeight: 360, overflowY: 'auto' }}>
              <table>
                <thead>
                  <tr>
                    <th>Workflow</th>
                    <th>Result</th>
                    <th className="num">Duration</th>
                    <th className="num">When</th>
                  </tr>
                </thead>
                <tbody>
                  {gh.data.recentRuns.map((r, i) => (
                    <tr key={i}>
                      <td>
                        {r.name}
                        <span className="sub mono">{r.branch}</span>
                      </td>
                      <td>
                        <CiStatus status={r.status} conclusion={r.conclusion} />
                      </td>
                      <td className="num">{fmtDuration(r.durationSec)}</td>
                      <td className="num">{fmtAgo(r.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Panel>
          <Panel title="Releases" flush>
            {gh.data.releases.length === 0 ? (
              <Empty title="No releases published yet">Tag a release on GitHub and it appears here.</Empty>
            ) : (
              <table>
                <tbody>
                  {gh.data.releases.map((r) => (
                    <tr key={r.tag}>
                      <td>
                        <a href={r.url} target="_blank" rel="noreferrer noopener">
                          {r.name}
                        </a>
                        <span className="sub mono">{r.tag}</span>
                      </td>
                      <td>{r.prerelease ? <span className="tag">Pre-release</span> : null}</td>
                      <td className="num">{r.publishedAt ? fmtAgo(r.publishedAt) : 'draft'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </Panel>
        </div>
      )}

      <Panel
        title="Relay deploys · Render"
        description={render?.data ? `${render.data.service.name}${render.data.service.plan ? ` · ${render.data.service.plan}` : ''}${render.data.service.region ? ` · ${render.data.service.region}` : ''}` : undefined}
        actions={
          render?.data?.service.url ? (
            <a className="btn small" href={render.data.service.url} target="_blank" rel="noreferrer noopener">
              Open <IconExternal size={12} />
            </a>
          ) : undefined
        }
        flush
      >
        {!render?.configured ? (
          <Empty title="Render isn’t connected">
            Optional. Add <span className="mono">RENDER_API_KEY</span> and <span className="mono">RENDER_SERVICE_ID</span> as Worker secrets to see deploy history and suspension state here.
          </Empty>
        ) : !render.data ? (
          <Empty title="Render data unavailable">{render.error}</Empty>
        ) : (
          <div className="table-wrap">
            {render.data.service.suspended && render.data.service.suspended !== 'not_suspended' && (
              <div className="notice error" style={{ margin: 12 }}>
                Service is suspended.
              </div>
            )}
            <table>
              <thead>
                <tr>
                  <th>Deploy</th>
                  <th>Status</th>
                  <th>Trigger</th>
                  <th className="num">Started</th>
                </tr>
              </thead>
              <tbody>
                {render.data.deploys.map((d) => (
                  <tr key={d.id}>
                    <td>
                      <span className="mono">{d.commit ?? d.id.slice(0, 10)}</span>
                      <span className="sub">{d.message}</span>
                    </td>
                    <td>
                      <Status tone={DEPLOY_TONE[d.status] ?? 'neutral'}>{d.status.replace(/_/g, ' ')}</Status>
                    </td>
                    <td className="muted">{d.trigger?.replace(/_/g, ' ') ?? '—'}</td>
                    <td className="num" title={fmtDayTime(d.createdAt)}>
                      {fmtAgo(d.createdAt)}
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
