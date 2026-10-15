import React, { useState } from 'react';
import {
  Cloud,
  Copy,
  Check,
  HardDrive,
  Upload,
  Folder,
  Share2,
  Cpu,
  Activity,
  ArrowUpRight,
  Shield,
  Smartphone,
} from 'lucide-react';
import { Card } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { ConnectionBadge, ConnectionStatus } from '../components/common/Badge';
import { ProgressBar } from '../components/common/ProgressBar';

interface DashboardScreenProps {
  isRunning: boolean;
  onToggleCloud: () => void;
  connectCode: string;
  connectionStatus: ConnectionStatus;
  storage: {
    usedBytes: number;
    freeBytes: number;
    totalBytes: number;
  };
  phoneHealth?: {
    cpu?: string;
    memory?: string;
    ping?: string;
  };
  onNavigateToTab: (tab: 'files' | 'transfers' | 'shares' | 'activity') => void;
  onUploadClick: () => void;
}

export const DashboardScreen: React.FC<DashboardScreenProps> = ({
  isRunning = true,
  onToggleCloud,
  connectCode = 'DEMO-CODE',
  connectionStatus = 'direct',
  storage = { usedBytes: 15 * 1024 * 1024 * 1024, freeBytes: 45 * 1024 * 1024 * 1024, totalBytes: 60 * 1024 * 1024 * 1024 },
  phoneHealth = { cpu: '12%', memory: '48%', ping: '18ms' },
  onNavigateToTab,
  onUploadClick,
}) => {
  const [copied, setCopied] = useState(false);

  const formatSize = (bytes: number): string => {
    if (bytes <= 0) return '0 GB';
    const gb = bytes / (1024 * 1024 * 1024);
    if (gb >= 1) return `${gb.toFixed(1)} GB`;
    const mb = bytes / (1024 * 1024);
    return `${mb.toFixed(0)} MB`;
  };

  const handleCopyCode = () => {
    navigator.clipboard?.writeText(connectCode);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  const usedPct = storage.totalBytes > 0
    ? Math.min(100, Math.round((storage.usedBytes / storage.totalBytes) * 100))
    : 0;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '1100px', margin: '0 auto' }}>
      {/* Top Banner Grid */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: '20px' }}>
        {/* Cloud Status Hero Card */}
        <Card
          radius="lg"
          padding="lg"
          style={{
            backgroundColor: isRunning ? 'var(--esc-midnight, #254B73)' : 'var(--esc-surface, #FFFFFF)',
            color: isRunning ? '#FFFFFF' : 'var(--esc-ink, #202A35)',
            position: 'relative',
            overflow: 'hidden',
          }}
        >
          {/* Subtle Bauhaus geometric accent */}
          <div
            style={{
              position: 'absolute',
              top: '-20px',
              right: '-20px',
              width: '120px',
              height: '120px',
              borderRadius: '50%',
              backgroundColor: isRunning ? 'rgba(217, 234, 247, 0.1)' : 'var(--esc-ice-blue, #D9EAF7)',
              pointerEvents: 'none',
            }}
          />

          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: '16px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
              <Cloud size={24} color={isRunning ? '#2EC4B6' : 'var(--esc-ink-muted, #6B7280)'} />
              <span style={{ fontSize: '14px', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.5px' }}>
                {isRunning ? 'Cloud Active' : 'Cloud Paused'}
              </span>
            </div>
            <ConnectionBadge status={isRunning ? connectionStatus : 'offline'} />
          </div>

          <h2
            style={{
              fontSize: '24px',
              fontWeight: 700,
              fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
              color: isRunning ? '#FFFFFF' : 'var(--esc-ink, #202A35)',
              marginBottom: '8px',
            }}
          >
            {isRunning ? 'Your Cloud is Running' : 'Your Cloud is Off'}
          </h2>
          <p
            style={{
              fontSize: '14px',
              color: isRunning ? 'rgba(245, 244, 239, 0.8)' : 'var(--esc-ink-muted, #6B7280)',
              margin: '0 0 20px 0',
              lineHeight: 1.4,
            }}
          >
            {isRunning
              ? 'Your phone is securely serving your files. Connected devices can access their permitted folders.'
              : 'Turn on your cloud to allow browsing, uploading, and sharing from other devices.'}
          </p>

          <Button
            variant={isRunning ? 'secondary' : 'primary'}
            onClick={onToggleCloud}
          >
            {isRunning ? 'Turn Off Cloud' : 'Start Your Cloud'}
          </Button>
        </Card>

        {/* Connect Code Card */}
        <Card radius="lg" padding="lg">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '12px' }}>
            <span
              style={{
                fontSize: '13px',
                fontWeight: 600,
                color: 'var(--esc-ink-muted, #6B7280)',
                textTransform: 'uppercase',
                letterSpacing: '0.5px',
              }}
            >
              Your Connect Code
            </span>
            <span style={{ fontSize: '13px', color: 'var(--esc-fresh-mint, #2EC4B6)', fontWeight: 600 }}>
              Private & Direct
            </span>
          </div>

          <div
            style={{
              backgroundColor: 'var(--esc-canvas, #F5F4EF)',
              border: '1.5px solid var(--esc-border, #E5E1D8)',
              borderRadius: 'var(--radius-md, 16px)',
              padding: '16px',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              marginBottom: '14px',
            }}
          >
            <span
              style={{
                fontFamily: "var(--font-display, 'Space Grotesk', monospace)",
                fontSize: '24px',
                fontWeight: 700,
                letterSpacing: '2px',
                color: 'var(--esc-midnight, #254B73)',
              }}
            >
              {connectCode}
            </span>
            <Button
              variant={copied ? 'secondary' : 'outline'}
              size="sm"
              onClick={handleCopyCode}
              icon={copied ? <Check size={16} /> : <Copy size={16} />}
            >
              {copied ? 'Copied' : 'Copy'}
            </Button>
          </div>

          <p style={{ margin: 0, fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)', lineHeight: 1.4 }}>
            Enter this code on your laptop or give it to someone you invite. They will connect directly to your phone.
          </p>
        </Card>
      </div>

      {/* Storage and Health Row */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: '20px' }}>
        {/* Storage Card */}
        <Card radius="lg" padding="lg">
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '16px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
              <HardDrive size={20} color="var(--esc-midnight, #254B73)" />
              <h3 style={{ fontSize: '17px', fontWeight: 700, margin: 0 }}>Phone Storage</h3>
            </div>
            <span style={{ fontSize: '14px', fontWeight: 600, color: 'var(--esc-ink, #202A35)' }}>
              {usedPct}% used
            </span>
          </div>

          <ProgressBar progress={usedPct} height={10} color="mint" style={{ marginBottom: '14px' }} />

          <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            <div>
              <span style={{ fontWeight: 600, color: 'var(--esc-ink, #202A35)' }}>{formatSize(storage.usedBytes)}</span> used
            </div>
            <div>
              <span style={{ fontWeight: 600, color: 'var(--esc-ink, #202A35)' }}>{formatSize(storage.freeBytes)}</span> available
            </div>
            <div>
              <span style={{ fontWeight: 600, color: 'var(--esc-ink, #202A35)' }}>{formatSize(storage.totalBytes)}</span> total
            </div>
          </div>
        </Card>

        {/* System Health Card */}
        <Card radius="lg" padding="lg">
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '16px' }}>
            <Activity size={20} color="var(--esc-midnight, #254B73)" />
            <h3 style={{ fontSize: '17px', fontWeight: 700, margin: 0 }}>Phone Health</h3>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: '12px' }}>
            <div
              style={{
                backgroundColor: 'var(--esc-canvas, #F5F4EF)',
                padding: '12px',
                borderRadius: 'var(--radius-sm, 8px)',
                textAlign: 'center',
              }}
            >
              <span style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)', display: 'block', marginBottom: '4px' }}>
                Memory
              </span>
              <span style={{ fontSize: '18px', fontWeight: 700, color: 'var(--esc-midnight, #254B73)', fontFamily: "var(--font-display, 'Space Grotesk')" }}>
                {phoneHealth.memory || '42%'}
              </span>
            </div>
            <div
              style={{
                backgroundColor: 'var(--esc-canvas, #F5F4EF)',
                padding: '12px',
                borderRadius: 'var(--radius-sm, 8px)',
                textAlign: 'center',
              }}
            >
              <span style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)', display: 'block', marginBottom: '4px' }}>
                CPU
              </span>
              <span style={{ fontSize: '18px', fontWeight: 700, color: 'var(--esc-midnight, #254B73)', fontFamily: "var(--font-display, 'Space Grotesk')" }}>
                {phoneHealth.cpu || '15%'}
              </span>
            </div>
            <div
              style={{
                backgroundColor: 'var(--esc-canvas, #F5F4EF)',
                padding: '12px',
                borderRadius: 'var(--radius-sm, 8px)',
                textAlign: 'center',
              }}
            >
              <span style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)', display: 'block', marginBottom: '4px' }}>
                Speed
              </span>
              <span style={{ fontSize: '18px', fontWeight: 700, color: 'var(--esc-fresh-mint, #2EC4B6)', fontFamily: "var(--font-display, 'Space Grotesk')" }}>
                Fast
              </span>
            </div>
          </div>
        </Card>
      </div>

      {/* Quick Actions Grid */}
      <div>
        <h3 style={{ fontSize: '18px', fontWeight: 700, marginBottom: '14px', fontFamily: "var(--font-display, 'Space Grotesk')" }}>
          Quick Actions
        </h3>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '16px' }}>
          <Card
            variant="interactive"
            onClick={onUploadClick}
            style={{ display: 'flex', alignItems: 'center', gap: '14px', cursor: 'pointer' }}
          >
            <div
              style={{
                width: '42px',
                height: '42px',
                borderRadius: '10px',
                backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
                color: 'var(--esc-midnight, #254B73)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Upload size={22} />
            </div>
            <div>
              <div style={{ fontWeight: 700, fontSize: '15px' }}>Upload Files</div>
              <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>Send to phone</div>
            </div>
          </Card>

          <Card
            variant="interactive"
            onClick={() => onNavigateToTab('files')}
            style={{ display: 'flex', alignItems: 'center', gap: '14px', cursor: 'pointer' }}
          >
            <div
              style={{
                width: '42px',
                height: '42px',
                borderRadius: '10px',
                backgroundColor: 'rgba(46, 196, 182, 0.15)',
                color: '#1A7A70',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Folder size={22} />
            </div>
            <div>
              <div style={{ fontWeight: 700, fontSize: '15px' }}>Browse Files</div>
              <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>Explore folders</div>
            </div>
          </Card>

          <Card
            variant="interactive"
            onClick={() => onNavigateToTab('shares')}
            style={{ display: 'flex', alignItems: 'center', gap: '14px', cursor: 'pointer' }}
          >
            <div
              style={{
                width: '42px',
                height: '42px',
                borderRadius: '10px',
                backgroundColor: 'rgba(255, 107, 87, 0.12)',
                color: 'var(--esc-coral-flame, #FF6B57)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Share2 size={22} />
            </div>
            <div>
              <div style={{ fontWeight: 700, fontSize: '15px' }}>Share Link</div>
              <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>Invite a friend</div>
            </div>
          </Card>
        </div>
      </div>
    </div>
  );
};
