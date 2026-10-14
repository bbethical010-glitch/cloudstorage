import * as React from 'react';
import { Share2, Copy, Loader2, ChevronRight, ExternalLink } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Input } from './input';
import QRCode from 'react-qr-code';

interface ShareLinkModalProps {
  isOpen: boolean;
  onClose: () => void;
  shareUrl: string;
  isGenerating: boolean;
  isCopied: boolean;
  onGenerate: () => void;
}

export const ShareLinkModal = ({
  isOpen,
  onClose,
  shareUrl,
  isGenerating,
  isCopied,
  onGenerate,
}: ShareLinkModalProps) => {
  const [copied, setCopied] = React.useState(false);
  const [copyError, setCopyError] = React.useState('');

  React.useEffect(() => {
    setCopied(false);
    setCopyError('');
  }, [isOpen, shareUrl]);

  if (!isOpen) return null;

  const handleCopy = async () => {
    if (!shareUrl) return;
    try {
      await navigator.clipboard.writeText(shareUrl);
      setCopied(true);
      setCopyError('');
    } catch {
      setCopied(false);
      setCopyError('Copy failed. Select the link and copy it manually.');
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 backdrop-blur-sm">
      <div className="relative w-full max-w-md mx-4 p-4 bg-popover rounded-lg border border-popover/50 shadow-xl">
        <div className="flex justify-between items-start pb-4">
          <h2 className="text-lg font-semibold text-foreground">Share Link</h2>
          <button
            onClick={onClose}
            className="rounded-md p-2 hover:bg-muted/50 transition-colors"
            aria-label="Close"
          >
            <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        <div className="space-y-4">
          {/* QR Code Preview */}
          <div className="text-center">
            <div data-testid="share-qr" className="inline-flex items-center justify-center w-24 h-24 bg-primary/10 rounded-lg">
              {isGenerating ? (
                <Loader2 className="h-4 w-4 animate-spin text-primary" />
              ) : (
                <QRCode
                  value={shareUrl}
                  size={120}
                  bgColor="transparent"
                  fgColor="currentColor"
                  style={{ width: '100%', height: '100%' }}
                />
              )}
            </div>
            <p className="mt-2 text-sm text-muted-foreground">
              Scan to download on mobile
            </p>
          </div>

          {/* Share Link Input */}
          <div className="space-y-2">
            <label className="text-sm font-medium text-muted-foreground">Link to Share</label>
            <div className="flex gap-2">
              <Input
                value={shareUrl}
                readOnly
                className="flex-1"
                placeholder="https://example.com/share/abc123"
              />
              <button
                onClick={() => void handleCopy()}
                className="px-4 py-2 text-sm rounded-md hover:bg-muted/50 transition-colors"
                disabled={!shareUrl}
              >
                {isCopied || copied ? 'Copied!' : 'Copy'}
              </button>
            </div>
            {copyError && <p role="alert" className="text-sm text-destructive">{copyError}</p>}
          </div>

          {/* Action Buttons */}
          <div className="flex justify-end space-x-3">
            <button
              onClick={onClose}
              className="px-4 py-2 text-sm rounded-md hover:bg-muted/50 transition-colors"
            >
              Close
            </button>
            <button
              onClick={onGenerate}
              disabled={isGenerating}
              className="px-4 py-2 text-sm rounded-md bg-primary text-primary-foreground hover:bg-primary/90 transition-colors disabled:opacity-50"
            >
              {isGenerating ? 'Generating...' : 'Generate Link'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};

ShareLinkModal.displayName = 'ShareLinkModal';
