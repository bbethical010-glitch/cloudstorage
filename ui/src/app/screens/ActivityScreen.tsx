import React, { useState } from 'react';
import { History, Upload, Download, Trash2, FolderPlus, Edit, UserCheck, Shield } from 'lucide-react';
import { Card } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { EmptyState } from '../components/common/EmptyState';
import type { ActivityEvent } from '../components/web/console/types';

interface ActivityScreenProps {
  events?: ActivityEvent[];
  onClearEvents?: () => void;
}

export const ActivityScreen: React.FC<ActivityScreenProps> = ({
  events = [
    { id: '1', timestamp: Date.now() - 1000 * 60 * 12, action: 'UPLOAD', actor: 'You', detail: 'Uploaded 3 photos to Family' },
    { id: '2', timestamp: Date.now() - 1000 * 60 * 55, action: 'FOLDER_CREATE', actor: 'You', detail: 'Created folder Receipts 2026' },
    { id: '3', timestamp: Date.now() - 1000 * 60 * 60 * 3, action: 'CONNECT', actor: 'Laptop Chrome', detail: 'Connected to your phone' },
    { id: '4', timestamp: Date.now() - 1000 * 60 * 60 * 8, action: 'DOWNLOAD', actor: 'Friend (Invite)', detail: 'Downloaded vacation_video.mp4' },
  ],
  onClearEvents,
}) => {
  const getActionIcon = (action: string) => {
    switch (action.toUpperCase()) {
      case 'UPLOAD':
        return <Upload size={18} color="var(--esc-fresh-mint, #2EC4B6)" />;
      case 'DOWNLOAD':
        return <Download size={18} color="var(--esc-midnight, #254B73)" />;
      case 'DELETE':
        return <Trash2 size={18} color="var(--esc-alert-red, #E63946)" />;
      case 'FOLDER_CREATE':
        return <FolderPlus size={18} color="var(--esc-midnight, #254B73)" />;
      case 'CONNECT':
      case 'LOGIN':
        return <UserCheck size={18} color="#1A7A70" />;
      default:
        return <History size={18} color="var(--esc-ink-muted, #6B7280)" />;
    }
  };

  const formatTime = (ts: number): string => {
    const diffMin = Math.round((Date.now() - ts) / 60000);
    if (diffMin < 1) return 'Just now';
    if (diffMin < 60) return `${diffMin}m ago`;
    const diffHours = Math.round(diffMin / 60);
    if (diffHours < 24) return `${diffHours}h ago`;
    return new Date(ts).toLocaleDateString(undefined, { month: 'short', day: 'numeric' });
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '800px', margin: '0 auto', width: '100%' }}>
      {/* Header */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h2 style={{ fontSize: '22px', fontWeight: 700, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
            Recent Activity
          </h2>
          <p style={{ margin: '4px 0 0 0', fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            Plain-language log of what happened on your cloud storage recently.
          </p>
        </div>
        {events.length > 0 && onClearEvents && (
          <Button variant="ghost" size="sm" onClick={onClearEvents}>
            Clear History
          </Button>
        )}
      </div>

      {events.length === 0 ? (
        <Card padding="lg" radius="lg">
          <EmptyState
            icon={<History size={44} />}
            title="No recent activity"
            description="When you or invited guests upload, download or organize files, you'll see a record here."
          />
        </Card>
      ) : (
        <Card padding="none" radius="lg" style={{ overflow: 'hidden' }}>
          {events.map((event, idx) => (
            <div
              key={event.id || idx}
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '16px 20px',
                borderBottom: idx === events.length - 1 ? 'none' : '1px solid var(--esc-divider, #F0EDE6)',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: '14px' }}>
                <div
                  style={{
                    width: '36px',
                    height: '36px',
                    borderRadius: '50%',
                    backgroundColor: 'rgba(37, 75, 115, 0.08)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  {getActionIcon(event.action)}
                </div>
                <div>
                  <div style={{ fontSize: '15px', fontWeight: 600, color: 'var(--esc-ink, #202A35)' }}>
                    {event.detail || event.action}
                  </div>
                  <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                    by {event.actor}
                  </div>
                </div>
              </div>

              <span style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)', fontWeight: 500 }}>
                {formatTime(event.timestamp)}
              </span>
            </div>
          ))}
        </Card>
      )}
    </div>
  );
};
