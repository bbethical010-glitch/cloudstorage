import React, { useState } from 'react';
import { Modal } from '../../common/Modal';
import { Button } from '../../common/Button';
import { RolePill, UserRoleType } from '../../common/Badge';

interface ShareModalProps {
  baseUrl?: string;
  path: string;
  getHeaders?: () => Record<string, string>;
  onClose: () => void;
}

export const ShareModal: React.FC<ShareModalProps> = ({
  baseUrl = '',
  path,
  getHeaders = () => ({}),
  onClose,
}) => {
  const [role, setRole] = useState<'READ_ONLY' | 'READ_WRITE'>('READ_ONLY');
  const [isProtected, setIsProtected] = useState(false);
  const [password, setPassword] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [shareData, setShareData] = useState<{ shareUrl: string; passwordProtected?: boolean } | null>(null);

  const handleGenerate = async () => {
    setErrorMsg(null);
    if (isProtected) {
      if (!password || password.length < 8 || password.length > 1024) {
        setErrorMsg('Password must be between 8–1024 characters in length.');
        return;
      }
    }

    try {
      const headers: Record<string, string> = getHeaders();
      const nodeId = headers['X-Node-Id'] || headers['x-node-id'] || '';

      const res = await fetch(`${baseUrl}/api/shares`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          ...headers,
        },
        body: JSON.stringify({
          path,
          permission: role,
          expiresInHours: 24,
          passwordProtected: isProtected,
          ...(isProtected ? { password } : {}),
        }),
      });

      if (!res.ok) {
        setErrorMsg('Your current role cannot create this share.');
        return;
      }

      const data = await res.json();
      if (!data.shareUrl || (nodeId && !data.shareUrl.includes(nodeId))) {
        setErrorMsg('Could not produce a valid share link for this node.');
        return;
      }

      if (isProtected && !data.passwordProtected) {
        setErrorMsg('Backend failed to confirm the requested protection and permissions.');
        return;
      }

      setShareData(data);
    } catch (err: any) {
      setErrorMsg('Your current role cannot create this share: ' + err.message);
    }
  };

  return (
    <Modal isOpen onClose={onClose} title="Create Share Link" showCloseButton={false}>
      {errorMsg && (
        <div
          role="alert"
          style={{
            padding: '10px 14px',
            backgroundColor: 'rgba(230, 57, 70, 0.1)',
            border: '1px solid rgba(230, 57, 70, 0.3)',
            borderRadius: '6px',
            color: 'var(--esc-alert-red, #E63946)',
            fontSize: '13px',
            marginBottom: '14px',
          }}
        >
          {errorMsg}
        </div>
      )}

      {shareData ? (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <h2 style={{ fontSize: '18px', fontWeight: 700, margin: 0 }}>Link Ready</h2>
          <p style={{ margin: 0, fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            Share this link to provide direct access:
          </p>
          <div
            style={{
              padding: '10px 12px',
              backgroundColor: 'var(--esc-canvas, #F5F4EF)',
              borderRadius: '6px',
              fontSize: '13px',
              wordBreak: 'break-all',
              fontWeight: 600,
            }}
          >
            {shareData.shareUrl}
          </div>

          {shareData.passwordProtected && (
            <div style={{ fontSize: '13px', color: 'var(--esc-amber, #F2A541)', fontWeight: 600 }}>
              Password required to view or download files.
            </div>
          )}

          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '8px' }}>
            <Button variant="primary" onClick={onClose}>
              Done
            </Button>
          </div>
        </div>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <div>
            <label style={{ fontSize: '13px', fontWeight: 600, display: 'block', marginBottom: '6px' }}>
              Permissions
            </label>
            <div style={{ display: 'flex', gap: '8px' }}>
              <Button
                variant={role === 'READ_ONLY' ? 'primary' : 'outline'}
                size="sm"
                onClick={() => setRole('READ_ONLY')}
              >
                Read Only
              </Button>
              <Button
                variant={role === 'READ_WRITE' ? 'primary' : 'outline'}
                size="sm"
                onClick={() => setRole('READ_WRITE')}
              >
                Read & Write
              </Button>
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '8px 0' }}>
            <label htmlFor="share-password-protection" style={{ fontSize: '14px', fontWeight: 600 }}>
              Password Protection
            </label>
            <button
              id="share-password-protection"
              type="button"
              role="switch"
              aria-label="Password Protection"
              aria-checked={isProtected}
              onClick={() => setIsProtected(!isProtected)}
              style={{
                width: '44px',
                height: '24px',
                borderRadius: '12px',
                backgroundColor: isProtected ? 'var(--esc-midnight, #254B73)' : 'var(--esc-border, #E5E1D8)',
                border: 'none',
                cursor: 'pointer',
                position: 'relative',
              }}
            >
              <div
                style={{
                  width: '18px',
                  height: '18px',
                  borderRadius: '50%',
                  backgroundColor: '#FFFFFF',
                  position: 'absolute',
                  top: '3px',
                  left: isProtected ? '23px' : '3px',
                  transition: 'left 0.15s ease',
                }}
              />
            </button>
          </div>

          {isProtected && (
            <div>
              <label htmlFor="share-password-input" style={{ fontSize: '13px', fontWeight: 600, display: 'block', marginBottom: '4px' }}>
                Share password
              </label>
              <input
                id="share-password-input"
                aria-label="Share password"
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Enter 8-1024 character password"
                style={{
                  width: '100%',
                  height: '40px',
                  padding: '0 12px',
                  borderRadius: '6px',
                  border: '1.5px solid var(--esc-border, #E5E1D8)',
                  fontSize: '14px',
                }}
                autoFocus
              />
            </div>
          )}

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px', marginTop: '12px' }}>
            <Button variant="ghost" onClick={onClose}>
              Close
            </Button>
            <Button variant="primary" onClick={handleGenerate}>
              Generate Link
            </Button>
          </div>
        </div>
      )}
    </Modal>
  );
};

export default ShareModal;
