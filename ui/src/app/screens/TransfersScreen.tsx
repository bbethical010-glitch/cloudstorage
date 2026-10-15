import React from 'react';
import { ArrowDownUp, CheckCircle2, XCircle, ArrowUp, ArrowDown, X } from 'lucide-react';
import { Card } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { ProgressBar } from '../components/common/ProgressBar';
import { EmptyState } from '../components/common/EmptyState';

export interface TransferItem {
  id: string;
  name: string;
  direction: 'upload' | 'download';
  progress: number; // 0 to 100
  speed?: string;
  bytesTransferred?: number;
  totalBytes?: number;
  status: 'active' | 'completed' | 'failed' | 'cancelled';
  timestamp: number;
}

interface TransfersScreenProps {
  transfers: TransferItem[];
  onCancelTransfer?: (id: string) => void;
  onClearHistory?: () => void;
}

export const TransfersScreen: React.FC<TransfersScreenProps> = ({
  transfers = [],
  onCancelTransfer,
  onClearHistory,
}) => {
  const activeTransfers = transfers.filter((t) => t.status === 'active');
  const pastTransfers = transfers.filter((t) => t.status !== 'active');

  const formatBytes = (bytes?: number): string => {
    if (!bytes) return '';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return `${(bytes / Math.pow(k, i)).toFixed(1)} ${sizes[i]}`;
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '900px', margin: '0 auto', width: '100%' }}>
      {/* Header */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h2 style={{ fontSize: '22px', fontWeight: 700, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
            Transfers
          </h2>
          <p style={{ margin: '4px 0 0 0', fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            Monitor active uploads and downloads between this computer and your phone.
          </p>
        </div>
        {pastTransfers.length > 0 && onClearHistory && (
          <Button variant="ghost" size="sm" onClick={onClearHistory}>
            Clear History
          </Button>
        )}
      </div>

      {transfers.length === 0 ? (
        <Card padding="lg" radius="lg">
          <EmptyState
            icon={<ArrowDownUp size={44} />}
            title="No transfers yet"
            description="When you upload files or download them from your phone, their live progress will show up right here."
          />
        </Card>
      ) : (
        <>
          {/* Active Transfers */}
          {activeTransfers.length > 0 && (
            <div>
              <h3 style={{ fontSize: '16px', fontWeight: 700, marginBottom: '12px', color: 'var(--esc-midnight, #254B73)' }}>
                Active Transfers ({activeTransfers.length})
              </h3>
              <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
                {activeTransfers.map((item) => (
                  <Card key={item.id} padding="md" radius="md">
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '8px' }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                        <div
                          style={{
                            width: '32px',
                            height: '32px',
                            borderRadius: '8px',
                            backgroundColor: item.direction === 'upload' ? 'rgba(46, 196, 182, 0.15)' : 'var(--esc-ice-blue, #D9EAF7)',
                            color: item.direction === 'upload' ? '#1A7A70' : 'var(--esc-midnight, #254B73)',
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                          }}
                        >
                          {item.direction === 'upload' ? <ArrowUp size={18} /> : <ArrowDown size={18} />}
                        </div>
                        <div>
                          <span style={{ fontWeight: 600, fontSize: '15px' }}>{item.name}</span>
                          <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                            {item.direction === 'upload' ? 'Uploading to phone' : 'Downloading to computer'}
                            {item.speed ? ` • ${item.speed}` : ''}
                          </div>
                        </div>
                      </div>

                      {onCancelTransfer && (
                        <button
                          type="button"
                          onClick={() => onCancelTransfer(item.id)}
                          className="pressable"
                          style={{
                            background: 'none',
                            border: 'none',
                            padding: '6px',
                            cursor: 'pointer',
                            color: 'var(--esc-ink-muted, #6B7280)',
                            borderRadius: '6px',
                          }}
                          title="Cancel transfer"
                          aria-label={`Cancel ${item.name}`}
                        >
                          <X size={18} />
                        </button>
                      )}
                    </div>

                    <ProgressBar progress={item.progress} height={8} color="mint" />

                    <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '12px', marginTop: '6px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                      <span>
                        {item.bytesTransferred && item.totalBytes
                          ? `${formatBytes(item.bytesTransferred)} / ${formatBytes(item.totalBytes)}`
                          : ''}
                      </span>
                      <span style={{ fontWeight: 600, color: 'var(--esc-ink, #202A35)' }}>
                        {Math.round(item.progress)}%
                      </span>
                    </div>
                  </Card>
                ))}
              </div>
            </div>
          )}

          {/* Past Transfers */}
          {pastTransfers.length > 0 && (
            <div>
              <h3 style={{ fontSize: '16px', fontWeight: 700, marginBottom: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                Transfer History
              </h3>
              <Card padding="none" radius="md" style={{ overflow: 'hidden' }}>
                {pastTransfers.map((item) => (
                  <div
                    key={item.id}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      padding: '12px 18px',
                      borderBottom: '1px solid var(--esc-divider, #F0EDE6)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                      {item.status === 'completed' ? (
                        <CheckCircle2 size={18} color="var(--esc-fresh-mint, #2EC4B6)" />
                      ) : (
                        <XCircle size={18} color="var(--esc-alert-red, #E63946)" />
                      )}
                      <div>
                        <div style={{ fontSize: '14px', fontWeight: 600 }}>{item.name}</div>
                        <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                          {item.direction === 'upload' ? 'Upload' : 'Download'} •{' '}
                          {item.status === 'completed' ? 'Finished successfully' : 'Failed or cancelled'}
                        </div>
                      </div>
                    </div>

                    <span style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                      {new Date(item.timestamp).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                    </span>
                  </div>
                ))}
              </Card>
            </div>
          )}
        </>
      )}
    </div>
  );
};
