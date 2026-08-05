import React, { useEffect, useState } from 'react';
import { consoleFetch } from '../../lib/apiUtils';

type NodeItem = {
  id: string;
  lastSeen: number;
  storageUsedBytes: number;
  storageTotalBytes: number;
  isPublic: boolean;
  isOnline: boolean;
}

const formatDate = (ms: number) => new Date(ms).toLocaleString();
const pct = (used: number, total: number) => total > 0 ? Math.round((used / total) * 100) : 0;

const NodesPanel: React.FC = () => {
  const [nodes, setNodes] = useState<NodeItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [adminToken, setAdminToken] = useState<string>(() => sessionStorage.getItem('relay_admin_token') || '');
  const [nodesError, setNodesError] = useState<string | null>(null);

  const fetchNodes = async () => {
    setLoading(true);
    setNodesError(null);
    try {
      const headers: Record<string,string> = {};
      // Prefer using the user's session token (node_session_token). If not present, optional admin token may be used.
      const sessionToken = sessionStorage.getItem('node_session_token') || sessionStorage.getItem('cloud_storage_token') || '';
      if (sessionToken) headers['X-Session-Token'] = sessionToken;
      if (adminToken) headers['X-Admin-Token'] = adminToken;

      const res = await consoleFetch(`/api/nodes`, { headers });

      if (res.status === 401) {
        // Not authorized to list nodes via this token — show a non-destructive message
        setNodesError('Node list requires elevated access');
        setNodes([]);
        return;
      }

      if (!res.ok) {
        console.warn('nodes fetch failed', res.status);
        setNodes([]);
        setNodesError(`Failed to load nodes: ${res.status}`);
      } else {
        const data = await res.json();
        setNodes((data.nodes || []).map((n:any) => ({
          id: n.id,
          lastSeen: n.lastSeen || 0,
          storageUsedBytes: n.storageUsedBytes || 0,
          storageTotalBytes: n.storageTotalBytes || 0,
          isPublic: !!n.isPublic,
          isOnline: !!n.isOnline
        })));
      }
    } catch (e) {
      console.error('nodes error', e);
      setNodes([]);
      setNodesError('Could not reach relay server');
    } finally { setLoading(false); }
  };

  useEffect(() => {
    fetchNodes();
    const id = setInterval(fetchNodes, 10000);
    return () => clearInterval(id);
  }, [adminToken]);

  const sendWake = async (nodeId: string) => {
    try {
      const headers: Record<string,string> = {};
      if (adminToken) headers['X-Admin-Token'] = adminToken;
      const res = await consoleFetch(`/api/nodes/${encodeURIComponent(nodeId)}/wake`, { method: 'POST', headers });
      if (res.ok) alert('Wake signal sent'); else alert('Wake failed: ' + res.status);
    } catch (e) { alert('Wake error: ' + String(e)); }
  };

  const togglePublic = async (nodeId: string, enable: boolean) => {
    if (!window.confirm(`Set node ${nodeId} public=${enable}?`)) return;
    try {
      // Proxy to the node via relay by including nodeId query parameter
      const res = await consoleFetch(`/api/node/public?nodeId=${encodeURIComponent(nodeId)}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ isPublic: enable })
      });
      if (!res.ok) { alert('Toggle failed: ' + res.status); return; }
      alert('Toggled');
      fetchNodes();
    } catch (e) { alert('Toggle error: ' + String(e)); }
  };

  return (
    <div className="p-3">
      <div className="mb-2 text-xs text-muted">Relay Admin Token (stored in session for this tab)</div>
      <div className="flex gap-2 mb-4">
        <input className="input input-bordered flex-1" value={adminToken} onChange={(e) => { setAdminToken(e.target.value); sessionStorage.setItem('relay_admin_token', e.target.value); }} placeholder="X-Admin-Token" />
        <button className="btn" onClick={fetchNodes}>Refresh</button>
      </div>

      <div className="space-y-2">
        {loading && <div className="text-sm text-muted">Loading…</div>}
        {!loading && nodesError && <div className="text-sm text-muted text-destructive">{nodesError}</div>}
        {!loading && !nodesError && nodes.length === 0 && <div className="text-sm text-muted">No registered nodes</div>}
        {nodes.map(n => (
          <div key={n.id} className="p-2 border rounded bg-surface">
            <div className="flex items-center justify-between">
              <div>
                <div className="font-mono text-sm">{n.id.slice(0,8)}</div>
                <div className="text-xs text-muted">Last seen: {formatDate(n.lastSeen)}</div>
              </div>
              <div className="text-right">
                <div className="text-xs text-muted">{n.isOnline ? <span className="text-green-500">● Online</span> : <span className="text-gray-400">● Offline</span>}</div>
                <div className="text-xs text-muted">{pct(n.storageUsedBytes, n.storageTotalBytes)}%</div>
              </div>
            </div>
            <div className="h-2 bg-muted rounded mt-2 overflow-hidden">
              <div className="h-full bg-primary" style={{ width: `${pct(n.storageUsedBytes, n.storageTotalBytes)}%` }}></div>
            </div>
            <div className="flex gap-2 mt-3">
              <button className="btn btn-sm" onClick={() => sendWake(n.id)} disabled={n.isOnline}>Wake</button>
              <button className="btn btn-sm" onClick={() => togglePublic(n.id, !n.isPublic)}>Toggle Public</button>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

export default NodesPanel;
