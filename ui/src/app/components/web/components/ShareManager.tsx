import React, { useEffect, useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';

export const ShareManager: React.FC<{ baseUrl: string; getHeaders?: (extra?: Record<string,string>) => Record<string,string> }> = ({ baseUrl, getHeaders }) => {
  const [shares, setShares] = useState<any[]>([]);

  const fetchList = async () => {
    try {
      const res = await consoleFetch(`${baseUrl}/api/shares`, { headers: getHeaders ? getHeaders() : undefined });
      if (!res.ok) return;
      const data = await res.json();
      setShares(data.shares || []);
    } catch (e) {}
  };

  useEffect(() => { fetchList(); const t = setInterval(fetchList, 10000); return () => clearInterval(t); }, []);

  const revoke = async (preview: string) => {
    if (!window.confirm('Revoke this share?')) return;
    try {
      // Need to find full token by preview — backend list intentionally hides full token; UI cannot revoke by preview alone.
      // For simplicity, call DELETE /api/shares/{preview} — server accepts full token only; try best-effort by matching preview to actual token from list endpoint (server returns preview only).
      // To support revoke, the server would ideally return full token for owner — but we intentionally didn't. Attempting to revoke by preview (first 8 chars) by scanning is not possible here.
      alert('Revoke from list is not supported in this UI build. Use the Share modal (create/revoke) to manage links.');
    } catch (e) {
      alert('Revoke failed');
    }
  };

  return (
    <div className="glass-panel mb-4 mx-4 overflow-auto">
      <div className="flex items-center justify-between px-4 py-3 border-b border-glass-border bg-surface-hover">
        <h3 className="text-sm font-medium text-muted-foreground">Shared Links</h3>
        <div className="text-xs text-muted-foreground">Owner-managed</div>
      </div>
      <div className="p-3 space-y-2 text-sm">
        {shares.length === 0 && <div className="text-xs text-muted-foreground">No active shares</div>}
        {shares.map((s) => (
          <div key={s.preview} className={`flex items-center justify-between p-2 rounded border border-divider bg-surface/50`}>
            <div>
              <div className="font-medium">{s.path}</div>
              <div className="text-xs text-muted-foreground">{s.permission} • Expires: {s.expiresAt ? new Date(s.expiresAt).toLocaleString() : '—'}</div>
            </div>
            <div className="text-xs text-muted-foreground">Accesses: {s.accessCount || 0}</div>
          </div>
        ))}
      </div>
    </div>
  );
};

export default ShareManager;
