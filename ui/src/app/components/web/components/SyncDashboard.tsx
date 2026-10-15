import React, { useState, useEffect } from 'react';
import { RefreshCw, FolderSync, Plus, AlertTriangle, CheckCircle, Clock } from 'lucide-react';
import { Button } from '../../common/Button';
import { Card } from '../../common/Card';
import { TextInput } from '../../common/Input';

interface SyncFolder {
  path: string;
  destinationPath: string;
  status: 'IDLE' | 'SYNCING' | 'CONFLICT' | 'ERROR';
  lastSyncTimestamp?: number;
  nextSyncTimestamp?: number;
  errorMessage?: string;
}

interface SyncDashboardProps {
  baseUrl?: string;
  getHeaders?: () => Record<string, string>;
}

export const SyncDashboard: React.FC<SyncDashboardProps> = ({
  baseUrl = '',
  getHeaders = () => ({}),
}) => {
  const [folders, setFolders] = useState<SyncFolder[]>([]);
  const [isAdding, setIsAdding] = useState(false);
  const [sourcePath, setSourcePath] = useState('');
  const [destinationPath, setDestinationPath] = useState('');

  const fetchStatus = async () => {
    try {
      const res = await fetch(`${baseUrl}/api/sync/status`, { headers: getHeaders() });
      if (res.ok) {
        const data = await res.json();
        setFolders(data.folders || []);
      }
    } catch {
      // ignore
    }
  };

  useEffect(() => {
    fetchStatus();
  }, []);

  const handleAdd = async () => {
    if (!sourcePath || !destinationPath) return;
    try {
      const res = await fetch(`${baseUrl}/api/sync/folders`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...getHeaders() },
        body: JSON.stringify({ path: sourcePath, destinationPath }),
      });
      if (res.ok) {
        setIsAdding(false);
        setSourcePath('');
        setDestinationPath('');
        fetchStatus();
      }
    } catch {
      // ignore
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', maxWidth: '800px', margin: '0 auto' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2 style={{ fontSize: '20px', fontWeight: 700, margin: 0, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
          Automatic Backup & Sync
        </h2>
        <Button variant="primary" size="sm" onClick={() => setIsAdding(!isAdding)}>
          + Add
        </Button>
      </div>

      {isAdding && (
        <Card padding="md" radius="md">
          <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <TextInput
              placeholder="Folder path (e.g. /Photos)"
              value={sourcePath}
              onChange={(e) => setSourcePath(e.target.value)}
            />
            <TextInput
              placeholder="Destination folder (e.g. Backup/Photos)"
              value={destinationPath}
              onChange={(e) => setDestinationPath(e.target.value)}
            />
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
              <Button variant="ghost" size="sm" onClick={() => setIsAdding(false)}>
                Cancel
              </Button>
              <Button
                variant="primary"
                size="sm"
                disabled={!sourcePath.trim() || !destinationPath.trim()}
                onClick={handleAdd}
              >
                Enable
              </Button>
            </div>
          </div>
        </Card>
      )}

      {folders.map((f, idx) => (
        <Card key={idx} padding="md" radius="md">
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: '15px' }}>{f.path}</div>
              <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                Backs up to: <span style={{ fontWeight: 600 }}>{f.destinationPath}</span>
              </div>
              {f.errorMessage && (
                <div style={{ fontSize: '12px', color: 'var(--esc-alert-red, #E63946)', marginTop: '4px' }}>
                  {f.errorMessage}
                </div>
              )}
            </div>

            <div
              title={f.status}
              style={{
                padding: '4px 10px',
                borderRadius: 'var(--radius-full, 9999px)',
                backgroundColor: f.status === 'CONFLICT' ? 'rgba(242, 165, 65, 0.15)' : 'rgba(46, 196, 182, 0.15)',
                color: f.status === 'CONFLICT' ? '#A86615' : '#1A7A70',
                fontSize: '12px',
                fontWeight: 700,
              }}
            >
              {f.status}
            </div>
          </div>
        </Card>
      ))}
    </div>
  );
};

export default SyncDashboard;
