import { useState, type FormEvent } from 'react';
import { api, ApiError, useApi } from '../api';
import { Empty, ErrorNotice, LoadingRows, PageHead, Panel, Segmented, Status } from '../components/ui';
import { fmtAgo, fmtDayTime, fmtInt } from '../format';

interface Problem {
  kind: 'error' | 'crash' | 'manual';
  title: string;
  code: string;
  count: number;
  notes: number;
  first_at: number;
  last_at: number;
  versions: string | null;
  screens: string | null;
  /** android, macos, windows, comma separated. */
  platforms: string | null;
}

interface Report {
  id: string;
  received_at: number;
  happened_at: number;
  screen: string;
  note: string | null;
  app_version_name: string | null;
  app_version_code: number | null;
  android_sdk: number | null;
  platform: string | null;
  device: string | null;
  resolved_at: number | null;
  resolved_by: string | null;
}

type FullReport = Report & Pick<Problem, 'kind' | 'title' | 'code'> & { logs: string; status: 'open' | 'resolved' };
type Filter = 'open' | 'resolved';

const keyOf = (p: Problem) => `${p.kind} ${p.title} ${p.code}`;
const KIND = { error: 'Error', crash: 'Crash', manual: 'Written by a person' };

/** The system it came from. Reports from before computers have no platform and are all from phones. */
const systemOf = (r: Report) => (r.platform === 'macos' ? 'Mac' : r.platform === 'windows' ? 'Windows PC' : `Android API ${r.android_sdk ?? '?'}`);
const PLATFORM: Record<string, string> = { android: 'Phones', macos: 'Macs', windows: 'Windows PCs' };

/** What went wrong and the log, ready to paste where the fix is made. */
const asText = (r: FullReport) =>
  [
    `${KIND[r.kind]}: ${r.title}`,
    `Code: ${r.code}`,
    `Screen: ${r.screen}`,
    `App: ${r.app_version_name ?? '?'}${r.app_version_code === null ? '' : ` (${r.app_version_code})`}, ${systemOf(r)}${r.device ? `, ${r.device}` : ''}`,
    `Happened: ${new Date(r.happened_at).toISOString()}`,
    ...(r.note ? [`Note: ${r.note}`] : []),
    '',
    r.logs,
  ].join('\n');

function Log({ id }: { id: string }) {
  const full = useApi<{ report: FullReport }>(`/problems/reports/${id}`);
  const [copied, setCopied] = useState(false);
  if (full.error) return <ErrorNotice error={full.error} onRetry={full.reload} />;
  if (!full.data) return <LoadingRows rows={3} />;
  const report = full.data.report;
  return (
    <div className="stack">
      <pre className="report-log mono" tabIndex={0} aria-label="Log sent with the report">
        {report.logs || 'No log was sent.'}
      </pre>
      <div className="inline">
        <button type="button" className="btn small" onClick={() => void navigator.clipboard.writeText(asText(report)).then(() => setCopied(true))}>
          {copied ? 'Copied' : 'Copy report'}
        </button>
        <span className="faint">{KIND[report.kind]} · {report.title}</span>
      </div>
    </div>
  );
}

function Reports({ problem, filter }: { problem: Problem; filter: Filter }) {
  const query = new URLSearchParams({ status: filter, kind: problem.kind, title: problem.title, code: problem.code });
  const reports = useApi<{ reports: Report[] }>(`/problems/reports?${query}`);
  const [openId, setOpenId] = useState<string | null>(null);
  if (reports.error) return <ErrorNotice error={reports.error} onRetry={reports.reload} />;
  if (!reports.data) return <LoadingRows rows={2} />;
  return (
    <ul className="report-list">
      {reports.data.reports.map((r) => (
        <li key={r.id}>
          <div className="inline" style={{ justifyContent: 'space-between' }}>
            <span>
              <span className="mono">{r.id.slice(0, 8)}</span> · <span title={fmtDayTime(r.happened_at)}>{fmtAgo(r.happened_at)}</span>
              <span className="sub">
                {r.screen} · {r.app_version_name ?? 'unknown version'} · {systemOf(r)}
                {r.device ? ` · ${r.device}` : ''}
              </span>
            </span>
            <button type="button" className="btn small" aria-expanded={openId === r.id} onClick={() => setOpenId(openId === r.id ? null : r.id)}>
              {openId === r.id ? 'Hide log' : 'Show log'}
            </button>
          </div>
          {r.note && <p className="report-note">{r.note}</p>}
          {openId === r.id && <Log id={r.id} />}
        </li>
      ))}
    </ul>
  );
}

function FindByReference() {
  const [value, setValue] = useState('');
  const [found, setFound] = useState<string | null>(null);
  const reference = value.trim().toLowerCase();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setFound(reference);
  };
  return (
    <Panel title="Find a report" description="People see a reference after sending. It is the first 8 characters of the report.">
      <form className="inline" onSubmit={submit}>
        <input type="search" aria-label="Reference" placeholder="1a2b3c4d" value={value} maxLength={32} onChange={(e) => setValue(e.target.value)} style={{ width: 240 }} />
        <button type="submit" className="btn" disabled={!/^[a-f0-9]{8,32}$/.test(reference)}>
          Find
        </button>
      </form>
      {found && (
        <div style={{ marginTop: 12 }}>
          <Log key={found} id={found} />
        </div>
      )}
    </Panel>
  );
}

export function Problems() {
  const [filter, setFilter] = useState<Filter>('open');
  const [openKey, setOpenKey] = useState<string | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const problems = useApi<{ problems: Problem[] }>(`/problems?status=${filter}`);

  const resolve = async (p: Problem) => {
    setBusy(true);
    setFailed(null);
    try {
      await api('/problems/resolve', { body: { kind: p.kind, title: p.title, code: p.code, upTo: p.last_at } });
      setOpenKey(null);
      problems.reload();
    } catch (err) {
      setFailed(err instanceof ApiError ? err.message : 'Could not save.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="page">
      <PageHead title="Problem reports" description="Sent by people from an error in the app, with its recent log. Not linked to a device or a name. Kept for 90 days." />
      <Panel
        title="Problems"
        description="The same error from several people is one line."
        actions={
          <Segmented
            label="Problem status"
            value={filter}
            onChange={(v) => {
              setFilter(v);
              setOpenKey(null);
            }}
            options={[
              { value: 'open', label: 'Open' },
              { value: 'resolved', label: 'Fixed' },
            ]}
          />
        }
        flush
      >
        <ErrorNotice error={problems.error} onRetry={problems.reload} />
        {failed && (
          <div className="notice error" role="alert">
            {failed}
          </div>
        )}
        {!problems.data ? (
          !problems.error && <LoadingRows />
        ) : problems.data.problems.length === 0 ? (
          <Empty title={filter === 'open' ? 'No open problems' : 'Nothing marked as fixed'}>
            {filter === 'open' ? 'Reports show up here when someone taps “Report this problem” in the app.' : null}
          </Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Problem</th>
                  <th>Reports</th>
                  <th>Versions</th>
                  <th>Last</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {problems.data.problems.map((p) => {
                  const key = keyOf(p);
                  const open = openKey === key;
                  return [
                    <tr key={key}>
                      <td style={{ maxWidth: 420 }}>
                        {p.kind === 'crash' ? <Status tone="crit">{p.title}</Status> : <strong>{p.title}</strong>}
                        <span className="sub mono" style={{ wordBreak: 'break-word' }}>{p.code}</span>
                        <span className="sub">{(p.screens ?? '').split(',').join(', ')}</span>
                      </td>
                      <td className="num">
                        {fmtInt(p.count)}
                        {p.notes > 0 && <span className="sub">{p.notes} with a note</span>}
                      </td>
                      <td>
                        {(p.versions ?? '–').split(',').join(', ')}
                        <span className="sub">{(p.platforms ?? 'android').split(',').map((s) => PLATFORM[s] ?? s).join(', ')}</span>
                      </td>
                      <td className="num" title={fmtDayTime(p.last_at)}>{fmtAgo(p.last_at)}</td>
                      <td>
                        <div className="inline">
                          <button type="button" className="btn small" aria-expanded={open} onClick={() => setOpenKey(open ? null : key)}>
                            {open ? 'Close' : 'Open'}
                          </button>
                          {filter === 'open' && (
                            <button type="button" className="btn small" disabled={busy} onClick={() => void resolve(p)}>
                              Mark fixed
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>,
                    open && (
                      <tr key={`${key} reports`}>
                        <td colSpan={5}>
                          <Reports problem={p} filter={filter} />
                        </td>
                      </tr>
                    ),
                  ];
                })}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
      <FindByReference />
    </div>
  );
}
