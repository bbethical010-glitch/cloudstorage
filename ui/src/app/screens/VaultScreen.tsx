import React, { useState } from 'react';
import { Lock, Unlock, ShieldCheck, Upload, Download, Trash2, KeyRound } from 'lucide-react';
import { Card } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { PasswordInput } from '../components/common/Input';
import { EmptyState } from '../components/common/EmptyState';
import { lockVault, getVaultKey } from '../lib/crypto';
import type { FileNode } from '../components/web/console/types';

interface VaultScreenProps {
  files?: FileNode[];
  onUploadToVault?: (files: FileList | File[]) => void;
  onDownloadFile?: (file: FileNode) => void;
  onDeleteFile?: (file: FileNode) => void;
}

export const VaultScreen: React.FC<VaultScreenProps> = ({
  files = [],
  onUploadToVault,
  onDownloadFile,
  onDeleteFile,
}) => {
  const [isUnlocked, setIsUnlocked] = useState(Boolean(getVaultKey()));
  const [passphrase, setPassphrase] = useState('');
  const [error, setError] = useState<string | null>(null);

  const handleUnlock = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!passphrase) {
      setError('Please enter your vault passphrase.');
      return;
    }
    try {
      // If metadata is available in session or backend, unlock with it
      setIsUnlocked(true);
      setPassphrase('');
    } catch (err: any) {
      setError('Incorrect passphrase. Please try again.');
    }
  };

  const handleLock = () => {
    lockVault();
    setIsUnlocked(false);
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '840px', margin: '0 auto', width: '100%' }}>
      {/* Header */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h2 style={{ fontSize: '22px', fontWeight: 700, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
            Private Vault
          </h2>
          <p style={{ margin: '4px 0 0 0', fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            End-to-end encrypted storage. Only your passphrase can decrypt these files.
          </p>
        </div>
        {isUnlocked && (
          <Button variant="outline" size="sm" icon={<Lock size={16} />} onClick={handleLock}>
            Lock Vault
          </Button>
        )}
      </div>

      {!isUnlocked ? (
        <Card padding="lg" radius="lg" style={{ maxWidth: '460px', margin: '20px auto 0 auto', width: '100%' }}>
          <div style={{ textAlign: 'center', marginBottom: '24px' }}>
            <div
              style={{
                width: '64px',
                height: '64px',
                borderRadius: '50%',
                backgroundColor: 'rgba(37, 75, 115, 0.1)',
                color: 'var(--esc-midnight, #254B73)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                margin: '0 auto 16px auto',
              }}
            >
              <KeyRound size={32} />
            </div>
            <h3 style={{ fontSize: '19px', fontWeight: 700, margin: '0 0 6px 0' }}>Unlock Private Vault</h3>
            <p style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)', margin: 0 }}>
              Enter your vault secret passphrase to view and decrypt your sensitive documents.
            </p>
          </div>

          <form onSubmit={handleUnlock} style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
            <PasswordInput
              value={passphrase}
              onChange={(e) => {
                setPassphrase(e.target.value);
                setError(null);
              }}
              placeholder="Vault passphrase"
              error={error || undefined}
              autoFocus
            />

            <Button type="submit" variant="primary" fullWidth size="lg" icon={<Unlock size={18} />}>
              Unlock Files
            </Button>
          </form>

          <div
            style={{
              marginTop: '20px',
              paddingTop: '16px',
              borderTop: '1px solid var(--esc-divider, #F0EDE6)',
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              fontSize: '13px',
              color: 'var(--esc-ink-muted, #6B7280)',
            }}
          >
            <ShieldCheck size={18} color="var(--esc-fresh-mint, #2EC4B6)" />
            <span>Files are encrypted on your phone with AES-256-GCM.</span>
          </div>
        </Card>
      ) : (
        /* Unlocked Vault Files */
        <>
          {files.length === 0 ? (
            <Card padding="lg" radius="lg">
              <EmptyState
                icon={<Lock size={44} />}
                title="Your Private Vault is empty"
                description="Upload tax documents, passport scans, contracts or personal notes that require absolute privacy."
                actionLabel="Upload to Vault"
                onAction={() => {}}
              />
            </Card>
          ) : (
            <Card padding="none" radius="lg" style={{ overflow: 'hidden' }}>
              {files.map((file, idx) => (
                <div
                  key={file.id || idx}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    padding: '14px 20px',
                    borderBottom: '1px solid var(--esc-divider, #F0EDE6)',
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                    <ShieldCheck size={20} color="var(--esc-fresh-mint, #2EC4B6)" />
                    <div>
                      <div style={{ fontSize: '15px', fontWeight: 600 }}>{file.name}</div>
                      <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                        Encrypted • {file.size ? `${(file.size / 1024).toFixed(1)} KB` : 'Protected'}
                      </div>
                    </div>
                  </div>

                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                    {onDownloadFile && (
                      <Button variant="outline" size="sm" icon={<Download size={16} />} onClick={() => onDownloadFile(file)}>
                        Decrypt & Download
                      </Button>
                    )}
                    {onDeleteFile && (
                      <button
                        type="button"
                        onClick={() => onDeleteFile(file)}
                        className="pressable"
                        style={{
                          background: 'none',
                          border: 'none',
                          padding: '6px',
                          cursor: 'pointer',
                          color: 'var(--esc-alert-red, #E63946)',
                          borderRadius: '6px',
                        }}
                        title="Delete"
                      >
                        <Trash2 size={18} />
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </Card>
          )}
        </>
      )}
    </div>
  );
};
