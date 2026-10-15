import React, { useState } from 'react';
import { Shield, Key, Wifi, Server, Battery, Info, Check, Save } from 'lucide-react';
import { Card } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { TextInput, PasswordInput } from '../components/common/Input';
import { ConnectionBadge } from '../components/common/Badge';

interface SettingsScreenProps {
  relayUrl?: string;
  onUpdateRelayUrl?: (url: string) => void;
  guestAccessEnabled?: boolean;
  onToggleGuestAccess?: (enabled: boolean) => void;
  memoryMode?: string;
  onSetMemoryMode?: (mode: string) => void;
  onResetPassword?: () => void;
  phoneName?: string;
}

export const SettingsScreen: React.FC<SettingsScreenProps> = ({
  relayUrl = 'https://easy-storage-relay.example.com',
  onUpdateRelayUrl,
  guestAccessEnabled = false,
  onToggleGuestAccess,
  memoryMode = 'BALANCED',
  onSetMemoryMode,
  onResetPassword,
  phoneName = "Your Phone",
}) => {
  const [currentRelay, setCurrentRelay] = useState(relayUrl);
  const [relaySaved, setRelaySaved] = useState(false);
  const [currentGuest, setCurrentGuest] = useState(guestAccessEnabled);
  const [selectedMemory, setSelectedMemory] = useState(memoryMode);

  const handleSaveRelay = () => {
    if (onUpdateRelayUrl) {
      onUpdateRelayUrl(currentRelay);
      setRelaySaved(true);
      setTimeout(() => setRelaySaved(false), 2000);
    }
  };

  const handleToggleGuest = () => {
    const nextVal = !currentGuest;
    setCurrentGuest(nextVal);
    if (onToggleGuestAccess) onToggleGuestAccess(nextVal);
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '800px', margin: '0 auto', width: '100%' }}>
      {/* Header */}
      <div>
        <h2 style={{ fontSize: '22px', fontWeight: 700, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
          Settings
        </h2>
        <p style={{ margin: '4px 0 0 0', fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
          Manage your cloud security, network connections, and phone performance.
        </p>
      </div>

      {/* Security & Access */}
      <Card radius="lg" padding="lg">
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '16px' }}>
          <Shield size={20} color="var(--esc-midnight, #254B73)" />
          <h3 style={{ fontSize: '17px', fontWeight: 700, margin: 0 }}>Security & Passwords</h3>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingBottom: '16px', borderBottom: '1px solid var(--esc-divider, #F0EDE6)' }}>
            <div>
              <div style={{ fontWeight: 600, fontSize: '15px' }}>Phone Password</div>
              <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                Protect access to your cloud when connecting from new computers.
              </div>
            </div>
            {onResetPassword && (
              <Button variant="outline" size="sm" onClick={onResetPassword}>
                Change Password
              </Button>
            )}
          </div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <div>
              <div style={{ fontWeight: 600, fontSize: '15px' }}>Guest Wi-Fi Access</div>
              <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                Allow devices on your local Wi-Fi to view public shared files without a code.
              </div>
            </div>
            <button
              type="button"
              onClick={handleToggleGuest}
              className="pressable"
              style={{
                width: '48px',
                height: '28px',
                borderRadius: '14px',
                backgroundColor: currentGuest ? 'var(--esc-fresh-mint, #2EC4B6)' : 'var(--esc-ink-subtle, #9CA3AF)',
                border: 'none',
                cursor: 'pointer',
                position: 'relative',
                transition: 'background-color 0.2s ease',
              }}
              role="switch"
              aria-checked={currentGuest}
            >
              <div
                style={{
                  width: '22px',
                  height: '22px',
                  borderRadius: '50%',
                  backgroundColor: '#FFFFFF',
                  position: 'absolute',
                  top: '3px',
                  left: currentGuest ? '23px' : '3px',
                  transition: 'left 0.2s cubic-bezier(0.34, 1.56, 0.64, 1)',
                  boxShadow: '0 2px 4px rgba(0,0,0,0.2)',
                }}
              />
            </button>
          </div>
        </div>
      </Card>

      {/* Network & Relay */}
      <Card radius="lg" padding="lg">
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '16px' }}>
          <Wifi size={20} color="var(--esc-midnight, #254B73)" />
          <h3 style={{ fontSize: '17px', fontWeight: 700, margin: 0 }}>Network & Backup Connection</h3>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <TextInput
            label="Backup Relay Server URL"
            value={currentRelay}
            onChange={(e) => setCurrentRelay(e.target.value)}
            helperText="Used only when a direct peer-to-peer connection cannot be established."
          />

          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <Button
              variant="outline"
              size="sm"
              icon={relaySaved ? <Check size={16} /> : <Save size={16} />}
              onClick={handleSaveRelay}
            >
              {relaySaved ? 'Saved' : 'Save Relay URL'}
            </Button>
          </div>
        </div>
      </Card>

      {/* Performance & Memory Mode */}
      <Card radius="lg" padding="lg">
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '16px' }}>
          <Battery size={20} color="var(--esc-midnight, #254B73)" />
          <h3 style={{ fontSize: '17px', fontWeight: 700, margin: 0 }}>Memory & Battery</h3>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
          <div style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            Choose how your phone balances battery savings and transfer speed:
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: '12px' }}>
            {[
              { id: 'SAVER', title: 'Battery Saver', desc: 'Low memory, ideal for older phones' },
              { id: 'BALANCED', title: 'Balanced', desc: 'Recommended for daily use' },
              { id: 'HIGH', title: 'Fast Transfers', desc: 'Maximum speed for large video files' },
            ].map((m) => {
              const isSel = selectedMemory === m.id;
              return (
                <div
                  key={m.id}
                  onClick={() => {
                    setSelectedMemory(m.id);
                    if (onSetMemoryMode) onSetMemoryMode(m.id);
                  }}
                  className="pressable"
                  style={{
                    padding: '12px',
                    borderRadius: 'var(--radius-sm, 8px)',
                    border: isSel ? '2px solid var(--esc-midnight, #254B73)' : '1.5px solid var(--esc-border, #E5E1D8)',
                    backgroundColor: isSel ? 'var(--esc-ice-blue, #D9EAF7)' : 'var(--esc-surface, #FFFFFF)',
                    cursor: 'pointer',
                    textAlign: 'center',
                  }}
                >
                  <div style={{ fontWeight: 700, fontSize: '14px', color: 'var(--esc-ink, #202A35)' }}>{m.title}</div>
                  <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)', marginTop: '4px' }}>{m.desc}</div>
                </div>
              );
            })}
          </div>
        </div>
      </Card>
    </div>
  );
};
