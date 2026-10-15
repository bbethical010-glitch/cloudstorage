import React, { useState } from 'react';
import { Users, User, Shield, Trash2, Smartphone, Laptop } from 'lucide-react';
import { Card } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { RolePill, UserRoleType } from '../components/common/Badge';
import { EmptyState } from '../components/common/EmptyState';
import type { ConnectedPeer } from '../components/web/console/types';

interface ProfilesScreenProps {
  peers?: ConnectedPeer[];
  onChangeRole?: (browserId: string, newRole: UserRoleType) => void;
  onDisconnectPeer?: (browserId: string) => void;
  canManage?: boolean;
}

export const ProfilesScreen: React.FC<ProfilesScreenProps> = ({
  peers = [
    { browserId: 'b-owner-1', connectedAt: Date.now() - 3600000, displayName: 'This Computer (Chrome)', role: 'OWNER' },
    { browserId: 'b-family-2', connectedAt: Date.now() - 7200000, displayName: 'Priya’s iPhone', role: 'VIEWER' },
  ],
  onChangeRole,
  onDisconnectPeer,
  canManage = true,
}) => {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '840px', margin: '0 auto', width: '100%' }}>
      {/* Header */}
      <div>
        <h2 style={{ fontSize: '22px', fontWeight: 700, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
          People & Access
        </h2>
        <p style={{ margin: '4px 0 0 0', fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
          Devices and people who currently have access to browse or upload to your phone.
        </p>
      </div>

      {peers.length === 0 ? (
        <Card padding="lg" radius="lg">
          <EmptyState
            icon={<Users size={44} />}
            title="No connected devices"
            description="When you or someone you invite signs in with your Connect Code, their device will appear here."
          />
        </Card>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
          {peers.map((peer) => {
            const isOwner = peer.role.toUpperCase() === 'OWNER';
            return (
              <Card key={peer.browserId} padding="md" radius="md">
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '14px' }}>
                    <div
                      style={{
                        width: '40px',
                        height: '40px',
                        borderRadius: '50%',
                        backgroundColor: isOwner ? 'rgba(37, 75, 115, 0.12)' : 'var(--esc-ice-blue, #D9EAF7)',
                        color: 'var(--esc-midnight, #254B73)',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                      }}
                    >
                      {peer.displayName.toLowerCase().includes('phone') ? <Smartphone size={20} /> : <Laptop size={20} />}
                    </div>
                    <div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                        <span style={{ fontWeight: 700, fontSize: '15px' }}>{peer.displayName}</span>
                        <RolePill role={peer.role} />
                      </div>
                      <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                        Connected {new Date(peer.connectedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                      </div>
                    </div>
                  </div>

                  {canManage && !isOwner && onDisconnectPeer && (
                    <Button
                      variant="ghost"
                      size="sm"
                      style={{ color: 'var(--esc-alert-red, #E63946)' }}
                      icon={<Trash2 size={16} />}
                      onClick={() => onDisconnectPeer(peer.browserId)}
                    >
                      Remove Access
                    </Button>
                  )}
                </div>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
};
