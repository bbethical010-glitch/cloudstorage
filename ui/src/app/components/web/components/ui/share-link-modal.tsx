import React, { useState } from 'react';
import QRCode from 'react-qr-code';
import { Modal } from '../../../common/Modal';
import { Button } from '../../../common/Button';

interface ShareLinkModalProps {
  isOpen: boolean;
  onClose: () => void;
  shareUrl: string;
  isGenerating?: boolean;
  isCopied?: boolean;
  onGenerate?: () => void;
}

export const ShareLinkModal: React.FC<ShareLinkModalProps> = ({
  isOpen,
  onClose,
  shareUrl,
  isGenerating = false,
  isCopied = false,
  onGenerate,
}) => {
  const [copied, setCopied] = useState(isCopied);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(shareUrl);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // ignore
    }
  };

  return (
    <Modal isOpen={isOpen} onClose={onClose} title="Share Link" description="Scan QR or copy link to share.">
      <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '16px' }}>
        <div data-testid="share-qr" style={{ padding: '16px', backgroundColor: '#FFFFFF', borderRadius: '12px', border: '1px solid var(--esc-border, #E5E1D8)' }}>
          <QRCode value={shareUrl || 'https://example.com'} size={180} />
        </div>

        <div
          style={{
            width: '100%',
            padding: '10px 14px',
            backgroundColor: 'var(--esc-canvas, #F5F4EF)',
            borderRadius: 'var(--radius-sm, 8px)',
            fontSize: '13px',
            color: 'var(--esc-midnight, #254B73)',
            wordBreak: 'break-all',
            fontWeight: 600,
          }}
        >
          {shareUrl}
        </div>

        <Button variant="primary" fullWidth onClick={handleCopy}>
          {copied ? 'Copied!' : 'Copy'}
        </Button>
      </div>
    </Modal>
  );
};
