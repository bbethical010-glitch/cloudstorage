import React, { useState } from 'react';
import { Share2, Plus, Copy, Check, QrCode, Trash2, Shield, Link2, ExternalLink } from 'lucide-react';
import QRCode from 'react-qr-code';
import { Card } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { TextInput, PasswordInput } from '../components/common/Input';
import { Modal } from '../components/common/Modal';
import { RolePill, UserRoleType } from '../components/common/Badge';
import { EmptyState } from '../components/common/EmptyState';

export interface ShareLinkItem {
  id: string;
  token: string;
  folderPath: string;
  role: UserRoleType;
  hasPassword?: boolean;
  createdAt: number;
  shareUrl: string;
}

interface SharesScreenProps {
  shares: ShareLinkItem[];
  onCreateShare: (params: { folderPath: string; role: UserRoleType; password?: string }) => Promise<string>;
  onRevokeShare: (id: string) => Promise<void>;
  currentFolderPath?: string;
}

export const SharesScreen: React.FC<SharesScreenProps> = ({
  shares = [],
  onCreateShare,
  onRevokeShare,
  currentFolderPath = '/',
}) => {
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [folderPath, setFolderPath] = useState(currentFolderPath);
  const [selectedRole, setSelectedRole] = useState<UserRoleType>('VIEWER');
  const [password, setPassword] = useState('');
  const [createdUrl, setCreatedUrl] = useState<string | null>(null);
  const [qrModalItem, setQrModalItem] = useState<ShareLinkItem | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const roles: { value: UserRoleType; title: string; desc: string }[] = [
    { value: 'VIEWER', title: 'Can view & download', desc: 'Can view photos, stream media, and download files' },
    { value: 'EDITOR', title: 'Can add files', desc: 'Can view, download, and upload new files to this folder' },
    { value: 'MANAGER', title: 'Can organize files', desc: 'Can add, rename, and delete files inside this folder' },
    { value: 'OWNER', title: 'Full control', desc: 'Complete access to manage this folder and permissions' },
  ];

  const handleCopy = (id: string, url: string) => {
    navigator.clipboard?.writeText(url);
    setCopiedId(id);
    setTimeout(() => setCopiedId(null), 2000);
  };

  const handleCreate = async () => {
    const url = await onCreateShare({
      folderPath: folderPath.trim() || '/',
      role: selectedRole,
      password: password.trim() || undefined,
    });
    setCreatedUrl(url);
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '900px', margin: '0 auto', width: '100%' }}>
      {/* Header */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h2 style={{ fontSize: '22px', fontWeight: 700, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
            Shared Links
          </h2>
          <p style={{ margin: '4px 0 0 0', fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            Create secure links for friends and family to view or add files without needing an account.
          </p>
        </div>
        <Button
          variant="primary"
          icon={<Plus size={18} />}
          onClick={() => {
            setCreatedUrl(null);
            setPassword('');
            setIsCreateOpen(true);
          }}
        >
          Create Share Link
        </Button>
      </div>

      {shares.length === 0 ? (
        <Card padding="lg" radius="lg">
          <EmptyState
            icon={<Share2 size={44} />}
            title="No shared links yet"
            description="Share photos, videos or folders directly from your phone with people you choose."
            actionLabel="Create Share Link"
            onAction={() => {
              setCreatedUrl(null);
              setIsCreateOpen(true);
            }}
          />
        </Card>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
          {shares.map((share) => (
            <Card key={share.id} padding="md" radius="md">
              <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: '12px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                  <div
                    style={{
                      width: '40px',
                      height: '40px',
                      borderRadius: '10px',
                      backgroundColor: 'rgba(255, 107, 87, 0.12)',
                      color: 'var(--esc-coral-flame, #FF6B57)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                    }}
                  >
                    <Link2 size={20} />
                  </div>
                  <div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                      <span style={{ fontWeight: 700, fontSize: '15px' }}>{share.folderPath || 'Your Folder'}</span>
                      <RolePill role={share.role} />
                      {share.hasPassword && (
                        <span style={{ fontSize: '12px', color: 'var(--esc-amber, #F2A541)', fontWeight: 600 }}>
                          • Password protected
                        </span>
                      )}
                    </div>
                    <span style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                      Created {new Date(share.createdAt).toLocaleDateString()}
                    </span>
                  </div>
                </div>

                <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                  <Button
                    variant="outline"
                    size="sm"
                    icon={copiedId === share.id ? <Check size={16} /> : <Copy size={16} />}
                    onClick={() => handleCopy(share.id, share.shareUrl)}
                  >
                    {copiedId === share.id ? 'Copied' : 'Copy Link'}
                  </Button>
                  <Button
                    variant="ghost"
                    size="sm"
                    icon={<QrCode size={16} />}
                    onClick={() => setQrModalItem(share)}
                  >
                    QR Code
                  </Button>
                  <Button
                    variant="ghost"
                    size="sm"
                    style={{ color: 'var(--esc-alert-red, #E63946)' }}
                    icon={<Trash2 size={16} />}
                    onClick={() => onRevokeShare(share.id)}
                  >
                    Revoke
                  </Button>
                </div>
              </div>
            </Card>
          ))}
        </div>
      )}

      {/* Modal: Create Share Link */}
      <Modal
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
        title="Create Share Link"
        description="Choose what folder to share and what the recipient can do."
      >
        {createdUrl ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', textAlign: 'center', padding: '12px 0' }}>
            <div
              style={{
                width: '56px',
                height: '56px',
                borderRadius: '50%',
                backgroundColor: 'rgba(46, 196, 182, 0.15)',
                color: 'var(--esc-fresh-mint, #2EC4B6)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                margin: '0 auto',
              }}
            >
              <Check size={32} />
            </div>
            <h3 style={{ margin: 0, fontSize: '18px', fontWeight: 700 }}>Your Share Link is Ready!</h3>
            <p style={{ margin: 0, fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
              Anyone with this link can open your shared folder in their web browser.
            </p>

            <div
              style={{
                backgroundColor: 'var(--esc-canvas, #F5F4EF)',
                padding: '12px',
                borderRadius: 'var(--radius-sm, 8px)',
                border: '1px solid var(--esc-border, #E5E1D8)',
                wordBreak: 'break-all',
                fontSize: '13px',
                color: 'var(--esc-midnight, #254B73)',
                fontWeight: 600,
              }}
            >
              {createdUrl}
            </div>

            <Button
              variant="primary"
              fullWidth
              icon={<Copy size={18} />}
              onClick={() => {
                navigator.clipboard?.writeText(createdUrl);
                setIsCreateOpen(false);
              }}
            >
              Copy Link & Close
            </Button>
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
            <TextInput
              label="Folder to Share"
              value={folderPath}
              onChange={(e) => setFolderPath(e.target.value)}
              placeholder="e.g. /Photos or /"
            />

            <div>
              <label
                style={{
                  fontSize: '14px',
                  fontWeight: 600,
                  color: 'var(--esc-ink, #202A35)',
                  fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                  display: 'block',
                  marginBottom: '8px',
                }}
              >
                Access Level
              </label>
              <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                {roles.map((r) => {
                  const isSelected = selectedRole === r.value;
                  return (
                    <div
                      key={r.value}
                      onClick={() => setSelectedRole(r.value)}
                      className="pressable"
                      style={{
                        padding: '12px 14px',
                        borderRadius: 'var(--radius-sm, 8px)',
                        border: isSelected ? '2px solid var(--esc-midnight, #254B73)' : '1.5px solid var(--esc-border, #E5E1D8)',
                        backgroundColor: isSelected ? 'rgba(217, 234, 247, 0.3)' : 'var(--esc-surface, #FFFFFF)',
                        cursor: 'pointer',
                        display: 'flex',
                        flexDirection: 'column',
                        gap: '2px',
                      }}
                    >
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                        <span style={{ fontWeight: 700, fontSize: '14px', color: 'var(--esc-ink, #202A35)' }}>
                          {r.title}
                        </span>
                        {isSelected && <Check size={16} color="var(--esc-midnight, #254B73)" />}
                      </div>
                      <span style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                        {r.desc}
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>

            <PasswordInput
              label="Protect with Password (optional)"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Leave blank for open access"
            />

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
              <Button variant="ghost" onClick={() => setIsCreateOpen(false)}>
                Cancel
              </Button>
              <Button variant="primary" onClick={handleCreate}>
                Create Link
              </Button>
            </div>
          </div>
        )}
      </Modal>

      {/* Modal: QR Code */}
      <Modal
        isOpen={qrModalItem !== null}
        onClose={() => setQrModalItem(null)}
        title="Scan to Open Share"
        description="Point another phone's camera at this QR code to open the shared files instantly."
      >
        {qrModalItem && (
          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '16px', padding: '12px 0' }}>
            <div style={{ padding: '16px', backgroundColor: '#FFFFFF', borderRadius: '12px', boxShadow: 'var(--shadow-sm)' }}>
              <QRCode value={qrModalItem.shareUrl} size={200} />
            </div>
            <div style={{ textAlign: 'center' }}>
              <div style={{ fontWeight: 700, fontSize: '15px' }}>{qrModalItem.folderPath}</div>
              <RolePill role={qrModalItem.role} style={{ marginTop: '6px' }} />
            </div>
            <Button variant="outline" fullWidth onClick={() => setQrModalItem(null)}>
              Done
            </Button>
          </div>
        )}
      </Modal>
    </div>
  );
};
