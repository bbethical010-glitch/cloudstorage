import React, { useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';
import { useSyncStatus } from '../../../hooks/useSyncStatus';

export const SyncDashboard: React.FC<{ baseUrl: string; getHeaders?: (extra?: Record<string,string>) => Record<string,string> }> = ({ baseUrl, getHeaders }) => {
  const { entries, refresh } = useSyncStatus(baseUrl, getHeaders);
  const [addingPath, setAddingPath] = useState('');
  const [addingInterval, setAddingInterval] = useState(24);
  const [loading, setLoading] = useState(false);

  const addFolder = async () => {
    const path = addingPath.trim();
    if (!path) return alert('Enter a folder path');
    setLoading(true);
    try {
      const body = JSON.stringify({ path, intervalHours: addingInterval });
      const res = await consoleFetch(`${baseUrl}/api/sync/folders`, { method: 'POST', headers: { 'Content-Type': 'application/json', ...(getHeaders ? getHeaders() : {}) }, body });
      if (!res.ok) throw new Error(`Failed (${res.status})`);
      setAddingPath('');
      refresh();
    } catch (e) {
      alert('Add failed: ' + String(e));
    } finally { setLoading(false); }
  };

  const removeFolder = async (path: string) => {
    if (!window.confirm(`Disable sync for ${path}?`)) return;
    try {
      const url = `${baseUrl}/api/sync/folders?path=${encodeURIComponent(path)}`;
      const res = await consoleFetch(url, { method: 'DELETE', headers: getHeaders ? getHeaders() : undefined });
      if (!res.ok) throw new Error(`Failed (${res.status})`);
      refresh();
    } catch (e) {
      alert('Remove failed: ' + String(e));
    }
  };

  const triggerNow = async (path: string) => {
    try {
      await consoleFetch(`${baseUrl}/api/sync/trigger`, { method: 'POST', headers: { 'Content-Type': 'application/json', ...(getHeaders ? getHeaders() : {}) }, body: JSON.stringify({ path }) });
      // optimistic refresh
      setTimeout(() => refresh(), 1500);
    } catch (e) {
      alert('Trigger failed: ' + String(e));
    }
  };

  return (
    <div className="glass-panel mb-4 mx-4 overflow-auto">
      <div className="flex items-center justify-between px-4 py-3 border-b border-glass-border bg-surface-hover">
        <h3 className="text-sm font-medium text-muted-foreground">Sync Dashboard</h3>
        <div className="text-xs text-muted-foreground">Auto-refreshes</div>
      </div>
      <div className="p-3 space-y-3">
        <div className="flex gap-2">
          <input value={addingPath} onChange={(e) => setAddingPath(e.target.value)} placeholder="Folder path (e.g. /Photos)" className="input input-bordered flex-1" />
          <select value={addingInterval} onChange={(e) => setAddingInterval(Number(e.target.value))} className="input input-bordered w-32">
            <option value={1}>Every hour</option>
            <option value={6}>Every 6 hours</option>
            <option value={24}>Every 24 hours</option>
            <option value={168}>Weekly</option>
          </select>
          <button onClick={addFolder} className="btn btn-primary" disabled={loading}>Enable</button>
        </div>

        {entries.length === 0 && <div className="text-xs text-muted-foreground">No synced folders configured.</div>}

        <div className="space-y-2">
          {entries.map((e) => (
            <div key={e.path} className="flex items-center justify-between p-2 bg-surface/50 rounded border border-divider text-sm">
              <div className="min-w-0">
                <div className="font-medium truncate">{e.path}</div>
                <div className="text-xs text-muted-foreground truncate">{e.status} • Last: {e.lastSyncTimestamp ? new Date(e.lastSyncTimestamp).toLocaleString() : '—'}</div>
              </div>
              <div className="flex items-center gap-2">
                <button onClick={() => triggerNow(e.path)} className="btn btn-sm">Sync Now</button>
                <button onClick={() => removeFolder(e.path)} className="btn btn-sm btn-ghost">Disable</button>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

export default SyncDashboard;
