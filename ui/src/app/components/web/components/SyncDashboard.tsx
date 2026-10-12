import React, { useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';
import { useSyncStatus } from '../../../hooks/useSyncStatus';

const relativeTime = (ts: number) => {
  if (!ts) return 'never';
  const diff = Math.floor((Date.now() - ts) / 1000);
  if (diff < 60) return 'just now';
  if (diff < 3600) return `${Math.floor(diff / 60)} min ago`;
  return `${Math.floor(diff / 3600)} hr ago`;
};

export const SyncDashboard: React.FC<{ 
  baseUrl: string; 
  getHeaders?: (extra?: Record<string,string>) => Record<string,string> 
}> = ({ baseUrl, getHeaders }) => {
  const { entries, refresh } = useSyncStatus(baseUrl, getHeaders);
  const [addingPath, setAddingPath] = useState('');
  const [addingDestination, setAddingDestination] = useState('');
  const [addingInterval, setAddingInterval] = useState(24);
  const [loading, setLoading] = useState(false);
  const [showAddInput, setShowAddInput] = useState(false);

  const addFolder = async () => {
    const path = addingPath.trim();
    if (!path) return alert('Enter a folder path');
    setLoading(true);
    try {
      const destinationPath = addingDestination.trim();
      if (!destinationPath) return alert('Enter a destination folder path');
      const body = JSON.stringify({ path, destinationPath, intervalHours: addingInterval });
      const res = await consoleFetch(`${baseUrl}/api/sync/folders`, { 
        method: 'POST', 
        headers: { 'Content-Type': 'application/json', ...(getHeaders ? getHeaders() : {}) }, 
        body 
      });
      if (!res.ok) throw new Error(`Failed (${res.status})`);
      setAddingPath('');
      setAddingDestination('');
      setShowAddInput(false);
      refresh();
    } catch (e) {
      alert('Add failed: ' + String(e));
    } finally { 
      setLoading(false); 
    }
  };

  const removeFolder = async (path: string) => {
    if (!window.confirm(`Disable sync for ${path}?`)) return;
    try {
      const url = `${baseUrl}/api/sync/folders?path=${encodeURIComponent(path)}`;
      const res = await consoleFetch(url, { 
        method: 'DELETE', 
        headers: getHeaders ? getHeaders() : undefined 
      });
      if (!res.ok) throw new Error(`Failed (${res.status})`);
      refresh();
    } catch (e) {
      alert('Remove failed: ' + String(e));
    }
  };

  const triggerNow = async (path: string) => {
    try {
      await consoleFetch(`${baseUrl}/api/sync/trigger`, { 
        method: 'POST', 
        headers: { 'Content-Type': 'application/json', ...(getHeaders ? getHeaders() : {}) }, 
        body: JSON.stringify({ path }) 
      });
      setTimeout(() => refresh(), 1500);
    } catch (e) {
      alert('Trigger failed: ' + String(e));
    }
  };

  const getStatusDot = (status: string) => {
    const s = (status || '').toUpperCase();
    if (s === 'SYNCED') return <span className="w-2.5 h-2.5 rounded-full bg-green-500 shrink-0" title="SYNCED" />;
    if (s === 'SYNCING') return <span className="w-2.5 h-2.5 rounded-full bg-blue-500 animate-spin shrink-0" title="SYNCING" />;
    if (s === 'CONFLICT') return <span className="w-2.5 h-2.5 rounded-full bg-amber-500 shrink-0" title="CONFLICT" />;
    if (s === 'NEEDS_REVIEW') return <span className="w-2.5 h-2.5 rounded-full bg-orange-500 shrink-0" title="NEEDS_REVIEW" />;
    if (s === 'ERROR') return <span className="w-2.5 h-2.5 rounded-full bg-red-500 shrink-0" title="ERROR" />;
    return <span className="w-2.5 h-2.5 rounded-full bg-gray-400 shrink-0" title="IDLE" />;
  };

  return (
    <div className="esc-card p-4">
      <div className="flex items-center justify-between pb-2 mb-2 border-b border-border">
        <h3 className="text-sm font-semibold text-foreground">Folder Sync</h3>
        <button 
          onClick={() => setShowAddInput(!showAddInput)}
          className="text-xs text-primary hover:underline font-medium"
        >
          {showAddInput ? 'Cancel' : '+ Add'}
        </button>
      </div>

      <div className="space-y-2 text-xs">
        {showAddInput && (
          <div className="p-2 border border-primary/30 rounded-lg bg-primary/5 space-y-2 mb-3">
            <input 
              value={addingPath} 
              onChange={(e) => setAddingPath(e.target.value)} 
              placeholder="Folder path (e.g. /Photos)" 
              className="w-full px-2.5 py-1.5 border border-border rounded bg-surface text-xs text-foreground focus:outline-none focus:border-primary" 
            />
            <input
              value={addingDestination}
              onChange={(e) => setAddingDestination(e.target.value)}
              placeholder="Destination folder (e.g. Backup/Photos)"
              className="w-full px-2.5 py-1.5 border border-border rounded bg-surface text-xs text-foreground focus:outline-none focus:border-primary"
            />
            <div className="flex gap-2">
              <select 
                value={addingInterval} 
                onChange={(e) => setAddingInterval(Number(e.target.value))} 
                className="flex-1 px-2 py-1 border border-border rounded bg-surface text-xs text-foreground"
              >
                <option value={1}>Every 1h</option>
                <option value={6}>Every 6h</option>
                <option value={24}>Every 24h</option>
                <option value={168}>Weekly</option>
              </select>
              <button 
                onClick={addFolder} 
                disabled={loading || !addingPath.trim() || !addingDestination.trim()}
                className="px-3 py-1 bg-primary text-primary-foreground font-medium rounded text-xs hover:bg-primary/90 transition-colors disabled:opacity-50"
              >
                Enable
              </button>
            </div>
          </div>
        )}

        {entries.length === 0 && !showAddInput && (
          <div className="text-xs text-muted-foreground py-2 text-center">No synced folders configured</div>
        )}

        <div className="space-y-2">
          {entries.map((e) => (
            <div key={e.path} className="flex items-center justify-between p-2 rounded-lg border border-border bg-surface-hover/30 gap-2">
              <div className="min-w-0 flex-1">
                <div className="flex items-center gap-1.5">
                  {getStatusDot(e.status)}
                  <span className="font-medium text-foreground truncate" title={e.path}>{e.path}</span>
                </div>
                <div className="text-[10px] text-muted-foreground mt-0.5">
                   → {e.destinationPath || 'destination required'} · {e.status === 'SYNCED' ? `Synced ${relativeTime(e.lastSyncTimestamp)}` : (e.errorMessage || e.status)}
                </div>
              </div>
              <div className="flex items-center gap-1 shrink-0">
                <button 
                  onClick={() => triggerNow(e.path)} 
                  className="px-2 py-1 text-xs border border-border rounded hover:bg-surface text-foreground transition-colors font-medium"
                >
                  Sync Now
                </button>
                <button 
                  onClick={() => removeFolder(e.path)} 
                  className="p-1 text-muted-foreground hover:text-destructive rounded transition-colors"
                  title="Remove folder sync"
                >
                  ✕
                </button>
              </div>
            </div>
          ))}
        </div>

        {!showAddInput && (
          <button 
            onClick={() => setShowAddInput(true)} 
            className="w-full mt-2 py-1.5 px-3 border border-dashed border-border rounded-lg text-xs font-medium text-muted-foreground hover:text-foreground hover:border-primary/50 transition-colors text-center"
          >
            Add Folder to Sync
          </button>
        )}
      </div>
    </div>
  );
};

export default SyncDashboard;
