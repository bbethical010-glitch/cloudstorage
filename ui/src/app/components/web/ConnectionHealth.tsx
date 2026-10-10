import React, { useState } from 'react';

type ConnectionStatus = 'connected' | 'connecting' | 'reconnecting' | 'offline' | 'unavailable' | 'degraded' | 'not-checked';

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
  'not-checked': { label: 'Not checked',        badgeClass: 'neutral' },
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

export function ConnectionHealthPanel({ onClose, transportMode = 'Relay fallback' }: { onClose?: () => void; transportMode?: 'P2P' | 'Relay fallback' | 'Connecting' }) {
  const [layers] = useState<LayerStatus[]>([
    {
      name: 'Node session',
      status: 'connected',
      details: {
        'State': 'Authenticated console session',
        'Identity': 'Current node selection',
      },
    },
    {
      name: 'Browser transport',
      status: transportMode === 'Connecting' ? 'connecting' : 'connected',
      details: {
        'Mode': transportMode,
        'Fallback': 'Authenticated relay HTTP',
      },
    },
    {
      name: 'Vault protection',
      status: 'unavailable',
      details: {
        'State': 'Unavailable until S14',
        'Claim': 'No blanket end-to-end status',
      },
    },
    {
      name: 'Storage provider',
      status: 'not-checked',
      details: {
        'State': 'Not queried from this panel',
        'Path': 'Not exposed in diagnostics',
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
