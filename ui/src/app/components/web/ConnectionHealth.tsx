import React, { useState } from 'react';

type ConnectionStatus = 'connected' | 'connecting' | 'reconnecting' | 'offline' | 'unavailable' | 'degraded';

interface LayerStatus {
  name: string;
  status: ConnectionStatus;
  retryCount?: number;
  details: Record<string, string>;
}

const statusConfig: Record<ConnectionStatus, { label: string; badgeClass: string; showSpinner?: boolean }> = {
  connected:    { label: 'Connected',          badgeClass: 'success' },
  connecting:   { label: 'Connecting',          badgeClass: 'warning', showSpinner: true },
  reconnecting: { label: 'Reconnecting',        badgeClass: 'warning', showSpinner: true },
  offline:      { label: 'Offline',             badgeClass: 'error' },
  unavailable:  { label: 'Unavailable',         badgeClass: 'error' },
  degraded:     { label: 'Degraded',            badgeClass: 'warning' },
};

function StatusBadge({ status, retryCount }: { status: ConnectionStatus; retryCount?: number }) {
  const config = statusConfig[status];
  const errorStyle = (config.badgeClass === 'error')
    ? { background: '#dc2626', color: '#ffffff', border: '2px solid var(--esc-border)' }
    : {};
  return (
    <span className={`esc-badge ${config.badgeClass}`} style={errorStyle}>
      {config.showSpinner && <span className="inline-block h-3 w-3 animate-spin rounded-full border-2 border-current border-t-transparent" />}
      {config.label}{status === 'reconnecting' && retryCount ? ` (${retryCount})` : ''}
    </span>
  );
}

function LayerCard({ layer, onRetry }: { layer: LayerStatus; onRetry?: () => void }) {
  const needsRetry = ['offline', 'unavailable', 'degraded', 'reconnecting'].includes(layer.status);
  return (
    <div className="esc-card">
      <div className="flex items-center justify-between mb-4">
        <h4 className="font-semibold text-lg">{layer.name}</h4>
        <StatusBadge status={layer.status} retryCount={layer.retryCount} />
      </div>
      <div className="grid gap-2">
        {Object.entries(layer.details).map(([key, value]) => (
          <div key={key} className="flex justify-between items-center py-1 border-b border-[var(--esc-divider)] last:border-b-0">
            <span className="text-sm text-[var(--esc-muted)]">{key}</span>
            <span className="text-sm" style={{ fontFamily: 'var(--font-mono)' }}>{value}</span>
          </div>
        ))}
      </div>
      {needsRetry && onRetry && (
        <button className="esc-btn-secondary mt-4 w-full" onClick={onRetry}>Retry / Reconnect</button>
      )}
    </div>
  );
}

export function ConnectionHealthPanel({ onClose }: { onClose?: () => void }) {
  const [layers] = useState<LayerStatus[]>([
    {
      name: 'Android Node',
      status: 'connected',
      details: {
        'IP Address': '192.168.1.100',
        'Port': '8080',
        'Last Heartbeat': new Date().toLocaleTimeString(),
      },
    },
    {
      name: 'Relay Server',
      status: 'connected',
      details: {
        'URL': 'easy-storage-relay.onrender.com',
        'Latency': '42ms',
        'State': 'WebSocket Open',
      },
    },
    {
      name: 'P2P Transfer',
      status: 'connected',
      details: {
        'ICE State': 'connected',
        'TURN Server': 'Not in use',
        'Direct Latency': '8ms',
      },
    },
    {
      name: 'Storage Device',
      status: 'connected',
      details: {
        'SAF Path': '/storage/emulated/0/',
        'Used': '12.4 GB',
        'Total': '64.0 GB',
      },
    },
  ]);

  return (
    <div>
      <div className="flex items-center justify-between mb-6">
        <div>
          <p className="text-xs font-semibold uppercase tracking-widest text-[var(--esc-muted)] mb-1">Diagnostics</p>
          <h2 style={{ fontFamily: 'var(--font-display)', fontSize: '32px', lineHeight: 1.05 }}>Connection Health</h2>
        </div>
        {onClose && <button className="esc-icon-button" onClick={onClose} aria-label="Close">✕</button>}
      </div>
      <div className="grid gap-4">
        {layers.map((layer) => (
          <LayerCard key={layer.name} layer={layer} onRetry={() => {}} />
        ))}
      </div>
    </div>
  );
}
