import React, { useState, useEffect, useCallback, useRef } from 'react';
import { RefreshCw, Server, AlertCircle } from 'lucide-react';
import { Button } from '../common/Button';
import { Card } from '../common/Card';

interface NodeInfo {
  id: string;
  lastSeen?: number;
  storageUsedBytes?: number;
  storageTotalBytes?: number;
  isPublic?: boolean;
  isOnline?: boolean;
}

interface NodesPanelProps {
  nodeId: string;
}

export const NodesPanel: React.FC<NodesPanelProps> = ({ nodeId }) => {
  const [nodeData, setNodeData] = useState<NodeInfo | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const activeNodeIdRef = useRef(nodeId);

  useEffect(() => {
    activeNodeIdRef.current = nodeId;
    setNodeData(null);
    setErrorMsg(null);
  }, [nodeId]);

  const fetchNode = useCallback(async () => {
    const requestedNodeId = activeNodeIdRef.current;
    setIsLoading(true);
    setErrorMsg(null);
    try {
      const token = sessionStorage.getItem('node_session_token') || '';
      const res = await fetch('/api/nodes', {
        headers: {
          'x-node-id': requestedNodeId,
          'x-session-token': token,
        },
      });

      if (activeNodeIdRef.current !== requestedNodeId) {
        // Discard stale response
        return;
      }

      if (res.status === 403) {
        setErrorMsg('Your role cannot view node status');
        setNodeData(null);
        return;
      }
      if (res.status === 401) {
        setErrorMsg('Node status requires authentication');
        setNodeData(null);
        return;
      }
      if (!res.ok) {
        setErrorMsg(`Failed to load node status (${res.status})`);
        setNodeData(null);
        return;
      }

      const data = await res.json();
      const nodes: NodeInfo[] = data.nodes || [];
      const found = nodes.find((n) => n.id === requestedNodeId) || nodes[0] || null;
      setNodeData(found);
    } catch (err: any) {
      if (activeNodeIdRef.current === requestedNodeId) {
        setErrorMsg(err.message || 'Error fetching node status');
      }
    } finally {
      if (activeNodeIdRef.current === requestedNodeId) {
        setIsLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    fetchNode();
  }, [fetchNode, nodeId]);

  return (
    <Card padding="md" radius="md">
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '12px' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
          <Server size={18} color="var(--esc-midnight, #254B73)" />
          <span style={{ fontWeight: 700, fontSize: '15px' }}>Node Status</span>
        </div>
        <Button variant="ghost" size="sm" icon={<RefreshCw size={14} />} onClick={fetchNode}>
          Refresh
        </Button>
      </div>

      {errorMsg ? (
        <div style={{ padding: '12px', backgroundColor: 'rgba(230, 57, 70, 0.1)', color: 'var(--esc-alert-red, #E63946)', borderRadius: '6px', fontSize: '14px' }}>
          {errorMsg}
        </div>
      ) : nodeData ? (
        <div>
          <span style={{ fontWeight: 700, fontSize: '15px', color: 'var(--esc-midnight, #254B73)' }}>
            {nodeData.id}
          </span>
          <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)', marginTop: '4px' }}>
            {nodeData.isOnline ? 'Online' : 'Offline'}
          </div>
        </div>
      ) : isLoading ? (
        <div style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>Loading…</div>
      ) : null}
    </Card>
  );
};

export default NodesPanel;
