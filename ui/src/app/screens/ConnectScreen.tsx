import React, { useState } from 'react';
import { Smartphone, Lock, ArrowRight, ShieldCheck, Wifi } from 'lucide-react';
import { Button } from '../components/common/Button';
import { CodeInput, PasswordInput, TextInput } from '../components/common/Input';
import { Card } from '../components/common/Card';

interface ConnectScreenProps {
  onConnect: (connectCode: string, password?: string) => Promise<void>;
  defaultConnectCode?: string;
  isConnecting?: boolean;
  error?: string | null;
}

export const ConnectScreen: React.FC<ConnectScreenProps> = ({
  onConnect,
  defaultConnectCode = '',
  isConnecting = false,
  error = null,
}) => {
  const [code, setCode] = useState(defaultConnectCode);
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLocalError(null);
    if (!code.trim()) {
      setLocalError('Please enter the Connect Code shown on your phone.');
      return;
    }
    try {
      await onConnect(code.trim(), password ? password.trim() : undefined);
    } catch (err: any) {
      setLocalError(err.message || 'Could not connect to your phone. Check that your cloud is turned on.');
    }
  };

  return (
    <div
      style={{
        minHeight: '100vh',
        backgroundColor: 'var(--esc-canvas, #F5F4EF)',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '24px',
      }}
    >
      <div style={{ width: '100%', maxWidth: '440px' }}>
        {/* Brand Header with Bauhaus motif */}
        <div style={{ textAlign: 'center', marginBottom: '32px' }}>
          <div
            style={{
              position: 'relative',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              width: '72px',
              height: '72px',
              marginBottom: '16px',
            }}
          >
            <div
              style={{
                position: 'absolute',
                width: '64px',
                height: '64px',
                borderRadius: '50%',
                backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
                top: '4px',
                left: '4px',
              }}
            />
            <div
              style={{
                position: 'absolute',
                width: '18px',
                height: '18px',
                borderRadius: '50%',
                backgroundColor: 'var(--esc-coral-flame, #FF6B57)',
                top: '0',
                right: '0',
              }}
            />
            <div
              style={{
                position: 'relative',
                zIndex: 1,
                color: 'var(--esc-midnight, #254B73)',
              }}
            >
              <Smartphone size={36} />
            </div>
          </div>

          <h1
            style={{
              fontSize: '26px',
              fontWeight: 700,
              color: 'var(--esc-ink, #202A35)',
              fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
              margin: '0 0 8px 0',
            }}
          >
            Connect to Your Phone
          </h1>
          <p
            style={{
              fontSize: '15px',
              color: 'var(--esc-ink-muted, #6B7280)',
              margin: 0,
              lineHeight: 1.5,
            }}
          >
            Enter your Connect Code to securely manage your files from this computer.
          </p>
        </div>

        {/* Connect Card */}
        <Card padding="lg" radius="lg">
          <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
            <CodeInput
              value={code}
              onChange={(val) => {
                setCode(val);
                setLocalError(null);
              }}
              label="Connect Code"
              placeholder="XXXX-XXXX"
            />

            <div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
                <label
                  style={{
                    fontSize: '14px',
                    fontWeight: 600,
                    color: 'var(--esc-ink, #202A35)',
                    fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                  }}
                >
                  Password (optional)
                </label>
                <span style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                  If set on your phone
                </span>
              </div>
              <PasswordInput
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Enter password"
              />
            </div>

            {(error || localError) && (
              <div
                style={{
                  backgroundColor: 'rgba(230, 57, 70, 0.1)',
                  border: '1px solid rgba(230, 57, 70, 0.3)',
                  borderRadius: 'var(--radius-sm, 8px)',
                  padding: '12px 14px',
                  color: 'var(--esc-alert-red, #E63946)',
                  fontSize: '14px',
                  lineHeight: 1.4,
                }}
              >
                {error || localError}
              </div>
            )}

            <Button
              type="submit"
              variant="primary"
              size="lg"
              fullWidth
              disabled={isConnecting}
              iconRight={<ArrowRight size={18} />}
            >
              {isConnecting ? 'Connecting to your phone…' : 'Open My Cloud'}
            </Button>
          </form>

          {/* Reassurance pills */}
          <div
            style={{
              marginTop: '24px',
              paddingTop: '20px',
              borderTop: '1px solid var(--esc-divider, #F0EDE6)',
              display: 'flex',
              flexDirection: 'column',
              gap: '10px',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px', fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
              <ShieldCheck size={16} color="var(--esc-fresh-mint, #2EC4B6)" />
              <span>Direct encrypted connection — no third party sees your files.</span>
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px', fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
              <Wifi size={16} color="var(--esc-midnight, #254B73)" />
              <span>Works on your local Wi-Fi or securely over the internet.</span>
            </div>
          </div>
        </Card>
      </div>
    </div>
  );
};
