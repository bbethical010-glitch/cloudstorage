import { useState, type FormEvent } from 'react';
import { api, ApiError, useApi } from '../api';
import { Empty, ErrorNotice, LoadingRows, PageHead, Panel, Segmented, Status } from '../components/ui';
import { fmtAgo, fmtDayTime } from '../format';

interface Report {
  id: string;
  created_at: number;
  link: string;
  category: string;
  details: string | null;
  contact: string | null;
  status: 'open' | 'actioned' | 'rejected';
  resolved_at: number | null;
  resolved_by: string | null;
  resolution: string | null;
}

interface BlockEntry {
  id: number;
  kind: 'node' | 'share';
  value: string;
  reason: string;
  created_at: number;
  created_by: string;
  removed_at: number | null;
  removed_by: string | null;
}

const CATEGORY: Record<string, string> = {
  csam: 'Child sexual abuse material',
  copyright: 'Copyright',
  malware: 'Malware',
  phishing: 'Phishing',
  harassment: 'Harassment',
  other: 'Other',
};

function ResolveForm({ report, onDone }: { report: Report; onDone: () => void }) {
  const [status, setStatus] = useState<'actioned' | 'rejected'>('actioned');
  const [resolution, setResolution] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api(`/abuse/${report.id}/resolve`, { body: { status, resolution } });
      onDone();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save.');
    } finally {
      setBusy(false);
    }
  };
  return (
    <form className="stack" onSubmit={submit} style={{ marginTop: 10 }}>
      <Segmented<'actioned' | 'rejected'>
        label="Outcome"
        value={status}
        onChange={setStatus}
        options={[
          { value: 'actioned', label: 'Action taken' },
          { value: 'rejected', label: 'No action needed' },
        ]}
      />
      <div className="field">
        <label htmlFor={`res-${report.id}`}>What you did and why</label>
        <textarea id={`res-${report.id}`} required maxLength={500} value={resolution} onChange={(e) => setResolution(e.target.value)} />
      </div>
      {error && <span className="status crit">{error}</span>}
      <div>
        <button type="submit" className="btn primary small" disabled={busy || !resolution.trim()}>
          Close report
        </button>
      </div>
    </form>
  );
}

function Reports() {
  const [filter, setFilter] = useState<'open' | 'actioned' | 'rejected'>('open');
  const [openId, setOpenId] = useState<string | null>(null);
  const reports = useApi<{ reports: Report[] }>(`/abuse?status=${filter}`);
  return (
    <Panel
      title="Abuse reports"
      description="Submitted through the public report form. Keep a record of every decision."
      actions={
        <Segmented
          label="Report status"
          value={filter}
          onChange={setFilter}
          options={[
            { value: 'open', label: 'Open' },
            { value: 'actioned', label: 'Actioned' },
            { value: 'rejected', label: 'Rejected' },
          ]}
        />
      }
      flush
    >
      <ErrorNotice error={reports.error} onRetry={reports.reload} />
      {!reports.data ? (
        <LoadingRows />
      ) : reports.data.reports.length === 0 ? (
        <Empty title={filter === 'open' ? 'No open reports' : `No ${filter} reports`}>
          {filter === 'open' ? 'Reports arrive from POST /v1/public/abuse-reports once the website form is live.' : null}
        </Empty>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Received</th>
                <th>Category</th>
                <th>Reported link</th>
                <th>{filter === 'open' ? '' : 'Resolution'}</th>
              </tr>
            </thead>
            <tbody>
              {reports.data.reports.map((r) => (
                <tr key={r.id}>
                  <td className="num" title={fmtDayTime(r.created_at)}>
                    {fmtAgo(r.created_at)}
                    <span className="sub mono">{r.id}</span>
                  </td>
                  <td>{r.category === 'csam' ? <Status tone="crit">{CATEGORY[r.category]}</Status> : CATEGORY[r.category] ?? r.category}</td>
                  <td style={{ maxWidth: 420 }}>
                    <span className="mono" style={{ wordBreak: 'break-all' }}>
                      {r.link}
                    </span>
                    {r.details && <span className="sub">{r.details}</span>}
                    {r.contact && <span className="sub">Contact: {r.contact}</span>}
                    {openId === r.id && (
                      <ResolveForm
                        report={r}
                        onDone={() => {
                          setOpenId(null);
                          reports.reload();
                        }}
                      />
                    )}
                  </td>
                  <td>
                    {r.status === 'open' ? (
                      <button type="button" className="btn small" aria-expanded={openId === r.id} onClick={() => setOpenId(openId === r.id ? null : r.id)}>
                        {openId === r.id ? 'Cancel' : 'Resolve'}
                      </button>
                    ) : (
                      <>
                        {r.resolution}
                        <span className="sub">
                          {r.resolved_by} · {r.resolved_at ? fmtAgo(r.resolved_at) : ''}
                        </span>
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Panel>
  );
}

function Blocklist() {
  const list = useApi<{ entries: BlockEntry[] }>('/blocklist');
  const [kind, setKind] = useState<'share' | 'node'>('share');
  const [value, setValue] = useState('');
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const add = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api('/blocklist', { body: { kind, value: value.trim(), reason: reason.trim() } });
      setValue('');
      setReason('');
      list.reload();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not block.');
    } finally {
      setBusy(false);
    }
  };

  const remove = async (id: number) => {
    try {
      await api(`/blocklist/${id}/remove`, { body: {} });
      list.reload();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not unblock.');
    }
  };

  const active = list.data?.entries.filter((e) => !e.removed_at) ?? [];
  const removed = list.data?.entries.filter((e) => e.removed_at) ?? [];

  return (
    <Panel title="Blocklist" description="The relay refuses blocked share links and phones once it reads this list (relay integration pending)." flush>
      <form onSubmit={add} className="settings-row" style={{ gridTemplateColumns: 'auto minmax(0, 1fr) minmax(0, 1fr) auto', alignItems: 'end', gap: 12 }}>
        <div className="field">
          <span className="label">Type</span>
          <Segmented
            label="Block type"
            value={kind}
            onChange={setKind}
            options={[
              { value: 'share', label: 'Share link' },
              { value: 'node', label: 'Phone' },
            ]}
          />
        </div>
        <div className="field">
          <label htmlFor="block-value">{kind === 'share' ? 'Share token' : 'Node ID (64 hex)'}</label>
          <input id="block-value" type="text" className="mono" spellCheck={false} value={value} onChange={(e) => setValue(e.target.value)} required />
        </div>
        <div className="field">
          <label htmlFor="block-reason">Reason</label>
          <input id="block-reason" type="text" maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)} required />
        </div>
        <button type="submit" className="btn primary" disabled={busy || !value.trim() || !reason.trim()}>
          Block
        </button>
      </form>
      {error && (
        <div style={{ padding: '0 16px 12px' }}>
          <span className="status crit" role="alert">
            {error}
          </span>
        </div>
      )}
      {!list.data ? (
        <LoadingRows rows={2} />
      ) : active.length === 0 && removed.length === 0 ? (
        <Empty title="Nothing is blocked" />
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Blocked</th>
                <th>Reason</th>
                <th>By</th>
                <th className="num">When</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {[...active, ...removed].map((e) => (
                <tr key={e.id}>
                  <td>
                    <span className="tag">{e.kind === 'share' ? 'Share' : 'Phone'}</span>{' '}
                    <span className="mono" title={e.value}>
                      {e.value.length > 24 ? `${e.value.slice(0, 24)}…` : e.value}
                    </span>
                  </td>
                  <td>{e.reason}</td>
                  <td className="muted">{e.created_by}</td>
                  <td className="num">{fmtAgo(e.created_at)}</td>
                  <td className="row-actions">
                    {e.removed_at ? (
                      <span className="faint">Removed {fmtAgo(e.removed_at)}</span>
                    ) : (
                      <button type="button" className="btn small danger" onClick={() => void remove(e.id)}>
                        Unblock
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Panel>
  );
}

export function Abuse() {
  return (
    <div className="page">
      <PageHead title="Abuse & blocks" description="Hosting rules expect a published reporting contact and timely, recorded decisions." />
      <Reports />
      <Blocklist />
    </div>
  );
}
