import React, { useEffect, useState, useCallback, useRef } from 'react';
import { consoleFetch } from '../../lib/apiUtils';
import { usePermissions } from '../../hooks/usePermissions';

type NodeItem = {
  id: string;
  lastSeen: number;
  storageUsedBytes: number;
  storageTotalBytes: number;
  isPublic: boolean;
  isOnline: boolean;
}

const relativeTime = (ms: number) => {
  if (!ms) return 'never';
  const diff = Math.floor((Date.now() - ms) / 1000);
  if (diff < 60) return 'just now';
  if (diff < 3600) return `${Math.floor(diff / 60)} min ago`;
  return `${Math.floor(diff / 3600)} hr ago`;
};

const pct = (used: number, total: number) => total > 0 ? Math.min(100, Math.round((used / total) * 100)) : 0;

const NodesPanel: React.FC<{ nodeId: string }> = ({ nodeId }) => {
  const [nodes, setNodes] = useState<NodeItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [nodesError, setNodesError] = useState<string | null>(null);
  const perms = usePermissions();
  const pendingRequest = useRef<AbortController | null>(null);

  const fetchNodes = useCallback(async () => {
    pendingRequest.current?.abort();
    const request = new AbortController();
    pendingRequest.current = request;
    setLoading(true);
    setNodesError(null);
    try {
      if (!nodeId) {
        setNodes([]);
        setNodesError('Select a node to view its status');
        return;
      }
      const headers: Record<string,string> = { 'X-Node-Id': nodeId };
      const sessionToken = sessionStorage.getItem('node_session_token') || sessionStorage.getItem('cloud_storage_token') || '';
      if (sessionToken) headers['X-Session-Token'] = sessionToken;

      const res = await consoleFetch(`/api/nodes`, { headers, signal: request.signal });
      if (request.signal.aborted) return;

      if (res.status === 401) {
        setNodesError('Node status requires authentication');
        setNodes([]);
        return;
      }

      if (res.status === 403) {
        setNodesError('Your role cannot view node status');
        setNodes([]);
        return;
      }

      if (!res.ok) {
        setNodes([]);
        setNodesError(`Node query returned ${res.status}`);
      } else {
        const data = await res.json();
        if (request.signal.aborted) return;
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
      if (request.signal.aborted) return;
      setNodes([]);
      setNodesError('Could not reach relay server');
    } finally { 
      if (!request.signal.aborted) setLoading(false);
    }
  }, [nodeId]);

  useEffect(() => {
    setNodes([]);
    fetchNodes();
    const id = setInterval(fetchNodes, 10000);
    return () => {
      clearInterval(id);
      pendingRequest.current?.abort();
    };
  }, [fetchNodes]);

  const sendWake = async (nodeId: string) => {
    try {
      const res = await consoleFetch(`/api/nodes/${encodeURIComponent(nodeId)}/wake`, { method: 'POST' });
      if (res.ok) alert('Wake signal sent'); else alert('Wake failed: ' + res.status);
    } catch (e) { alert('Wake error: ' + String(e)); }
  };

  const togglePublic = async (nodeId: string, enable: boolean) => {
    if (!window.confirm(`Set node ${nodeId.slice(0, 8)} public=${enable}?`)) return;
    try {
      const res = await consoleFetch(`/api/node/public?nodeId=${encodeURIComponent(nodeId)}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ isPublic: enable })
      });
      if (!res.ok) { alert('Toggle failed: ' + res.status); return; }
      alert('Node public state updated');
      fetchNodes();
    } catch (e) { alert('Toggle error: ' + String(e)); }
  };

  return (
    <div className="esc-card p-4">
      <div className="flex items-center justify-between pb-2 mb-2 border-b border-border">
        <h3 className="text-sm font-semibold text-foreground">Node Status</h3>
        <button 
          onClick={fetchNodes}
          className="text-xs text-muted-foreground hover:text-foreground transition-colors"
        >
          Refresh
        </button>
      </div>

      <div className="space-y-3">
        {loading && nodes.length === 0 && <div className="text-xs text-muted-foreground">Loading node status…</div>}
        {!loading && nodesError && <div className="text-xs text-destructive">{nodesError}</div>}
        {!loading && !nodesError && nodes.length === 0 && <div className="text-xs text-muted-foreground">No registered nodes</div>}
        
        {nodes.filter(n => n.id === nodeId.toUpperCase()).map(n => {
          const usedPct = pct(n.storageUsedBytes, n.storageTotalBytes);
          return (
            <div key={n.id} className="p-2.5 rounded-lg border border-border bg-surface-hover/30 space-y-2">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className={`w-2 h-2 rounded-full ${n.isOnline ? 'bg-green-500 animate-pulse' : 'bg-gray-400'}`} />
                  <span className="font-mono text-xs font-semibold text-foreground">{n.id.substring(0, 8)}</span>
                </div>
                <span className="text-[10px] text-muted-foreground">
                  Last seen: {relativeTime(n.lastSeen)}
                </span>
              </div>

              {/* Storage Bar */}
              <div>
                <div className="flex justify-between items-center text-[10px] text-muted-foreground mb-1">
                  <span>Storage Used</span>
                  <span className="font-semibold text-foreground">{usedPct}%</span>
                </div>
                <div className="w-full h-1.5 bg-muted rounded-full overflow-hidden">
                  <div 
                    className="h-full bg-primary transition-all duration-300" 
                    style={{ width: `${usedPct}%` }}
                  />
                </div>
              </div>

              {/* Action Buttons */}
              <div className="flex gap-2 pt-1">
                {perms.canWakeNode && (
                  <button 
                    onClick={() => sendWake(n.id)} 
                    disabled={n.isOnline}
                    className="px-2.5 py-1 text-xs font-medium border border-border rounded-md hover:bg-surface text-foreground transition-colors disabled:opacity-40 disabled:cursor-not-allowed"
                  >
                    Wake
                  </button>
                )}
                {perms.canTogglePublic && (
                  <button 
                    onClick={() => togglePublic(n.id, !n.isPublic)}
                    className={`px-2.5 py-1 text-xs font-medium border rounded-md transition-colors ${
                      n.isPublic 
                        ? 'bg-primary/10 border-primary/30 text-primary hover:bg-primary/20' 
                        : 'border-border text-foreground hover:bg-surface'
                    }`}
                  >
                    {n.isPublic ? 'Public: ON' : 'Make Public'}
                  </button>
                )}
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};

export default NodesPanel;
