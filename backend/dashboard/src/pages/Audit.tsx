import { useEffect, useState } from 'react';
import { api, ApiError } from '../api';
import { Empty, ErrorNotice, LoadingRows, PageHead, Panel, Segmented, Status } from '../components/ui';
import { fmtFull } from '../format';

interface Entry {
  id: number;
  at: number;
  actor: string | null;
  action: string;
  target: string | null;
  detail: string | null;
  outcome: 'ok' | 'denied' | 'failed';
}

type Filter = 'all' | 'ok' | 'denied' | 'failed';

export function Audit() {
  const [filter, setFilter] = useState<Filter>('all');
  const [entries, setEntries] = useState<Entry[] | null>(null);
  const [error, setError] = useState<ApiError | null>(null);
  const [more, setMore] = useState(true);
  const [loading, setLoading] = useState(false);

  const load = async (before: number | null, reset: boolean) => {
    setLoading(true);
    try {
      const qs = new URLSearchParams();
      if (before) qs.set('before', String(before));
      if (filter !== 'all') qs.set('outcome', filter);
      const res = await api<{ entries: Entry[] }>(`/audit?${qs}`);
      setEntries((prev) => (reset || !prev ? res.entries : [...prev, ...res.entries]));
      setMore(res.entries.length === 100);
      setError(null);
    } catch (e) {
      setError(e instanceof ApiError ? e : new ApiError(0, 'network', 'Could not load the audit log.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    setEntries(null);
    void load(null, true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filter]);

  return (
    <div className="page">
      <PageHead
        title="Audit log"
        description="Every admin action and sign-in attempt, kept for one year. IP addresses are stored only as salted hashes."
        actions={
          <Segmented<Filter>
            label="Outcome"
            value={filter}
            onChange={setFilter}
            options={[
              { value: 'all', label: 'All' },
              { value: 'ok', label: 'Succeeded' },
              { value: 'failed', label: 'Failed' },
              { value: 'denied', label: 'Denied' },
            ]}
          />
        }
      />
      <ErrorNotice error={error} onRetry={() => void load(null, true)} />
      <Panel flush>
        {!entries ? (
          <LoadingRows rows={6} />
        ) : entries.length === 0 ? (
          <Empty title="No entries" />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Time</th>
                  <th>Action</th>
                  <th>Outcome</th>
                  <th>Actor</th>
                  <th>Detail</th>
                </tr>
              </thead>
              <tbody>
                {entries.map((e) => (
                  <tr key={e.id}>
                    <td className="num" style={{ whiteSpace: 'nowrap' }}>
                      {fmtFull(e.at)}
                    </td>
                    <td>
                      <span className="mono">{e.action}</span>
                      {e.target && <span className="sub">{e.target}</span>}
                    </td>
                    <td>
                      {e.outcome === 'ok' ? <Status tone="good">OK</Status> : e.outcome === 'denied' ? <Status tone="warn">Denied</Status> : <Status tone="crit">Failed</Status>}
                    </td>
                    <td className="muted">{e.actor ?? 'anonymous'}</td>
                    <td className="muted" style={{ maxWidth: 380, wordBreak: 'break-word' }}>
                      {e.detail}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {entries && more && (
          <div style={{ padding: 12, borderTop: '1px solid var(--border)' }}>
            <button type="button" className="btn small" disabled={loading} onClick={() => void load(entries[entries.length - 1]?.id ?? null, false)}>
              {loading ? 'Loading…' : 'Load older entries'}
            </button>
          </div>
        )}
      </Panel>
    </div>
  );
}
