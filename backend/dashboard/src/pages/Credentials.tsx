import { useState } from 'react';
import { api, useApi } from '../api';
import { IconShield } from '../components/icons';
import { ErrorNotice, LoadingRows, PageHead, Panel, Status, type Tone } from '../components/ui';
import { fmtAgo } from '../format';

interface CredentialItem {
  name: string;
  purpose: string;
  location: string;
  status: 'configured' | 'missing' | 'optional_missing' | 'external' | 'action';
  detail: string;
  rotateDays: number | null;
  rotatedAt: number | null;
  rotationDueAt: number | null;
}

const STATUS: Record<CredentialItem['status'], { tone: Tone; label: string }> = {
  configured: { tone: 'good', label: 'Configured' },
  missing: { tone: 'crit', label: 'Missing' },
  optional_missing: { tone: 'neutral', label: 'Not set (optional)' },
  external: { tone: 'info', label: 'Managed elsewhere' },
  action: { tone: 'warn', label: 'Action needed' },
};

export function Credentials() {
  const creds = useApi<{ items: CredentialItem[]; controlApi: { error: string | null } }>('/credentials');
  const [marking, setMarking] = useState<string | null>(null);
  const now = Date.now();

  const markRotated = async (name: string) => {
    setMarking(name);
    try {
      await api(`/credentials/${encodeURIComponent(name)}/rotated`, { body: {} });
      creds.reload();
    } finally {
      setMarking(null);
    }
  };

  return (
    <div className="page">
      <PageHead title="Credentials" description="Where each secret lives and whether it is set. Values never leave Cloudflare, Render or your machine, and are never sent to this page." />
      <div className="notice">
        <IconShield size={14} />
        <span>
          To change a Worker secret run <span className="mono">npx wrangler secret put NAME</span> in <span className="mono">backend/</span>. After rotating anything, press “Mark rotated” so the
          reminder resets.
        </span>
      </div>
      <ErrorNotice error={creds.error} onRetry={creds.reload} />
      <Panel flush>
        {!creds.data ? (
          <LoadingRows rows={6} />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Credential</th>
                  <th>Lives in</th>
                  <th>Status</th>
                  <th>Rotation</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {creds.data.items.map((c) => {
                  const overdue = c.rotationDueAt !== null && c.rotationDueAt < now;
                  return (
                    <tr key={c.name}>
                      <td>
                        <span className="mono">{c.name}</span>
                        <span className="sub">{c.purpose}</span>
                      </td>
                      <td className="muted">{c.location}</td>
                      <td>
                        <Status tone={STATUS[c.status].tone}>{STATUS[c.status].label}</Status>
                        <span className="sub">{c.detail}</span>
                      </td>
                      <td>
                        {c.rotateDays === null ? (
                          <span className="faint">No schedule</span>
                        ) : c.rotatedAt === null ? (
                          <span className="muted">Every {c.rotateDays} d · not recorded</span>
                        ) : overdue ? (
                          <Status tone="warn">Overdue since {fmtAgo(c.rotationDueAt)}</Status>
                        ) : (
                          <span className="muted">
                            Rotated {fmtAgo(c.rotatedAt)} · next {fmtAgo(c.rotationDueAt)}
                          </span>
                        )}
                      </td>
                      <td className="row-actions">
                        {c.rotateDays !== null && (
                          <button type="button" className="btn small" disabled={marking === c.name} onClick={() => void markRotated(c.name)}>
                            Mark rotated
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
    </div>
  );
}
