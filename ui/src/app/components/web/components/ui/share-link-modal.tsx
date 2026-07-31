import * as React from 'react';
import { Share2, Copy, Loader2, ChevronRight, ExternalLink } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { qrcode } from 'qrcode.react';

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
  if (!isOpen) return null;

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
            <div className="inline-flex items-center justify-center w-24 h-24 bg-primary/10 rounded-lg">
              {isGenerating ? (
                <Loader2 className="h-4 w-4 animate-spin text-primary" />
              ) : (
                <qrcode
                  value={shareUrl}
                  size={120}
                  level="Q"
                  includeMargin={false}
                  svgProps={{ className: 'h-6 w-6 text-primary' }}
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
                onClick={() => navigator.clipboard.writeText(shareUrl).then(() => {
                  // In a real app, we'd update isCopied state
                  alert('Link copied to clipboard!');
                })}
                className="px-4 py-2 text-sm rounded-md hover:bg-muted/50 transition-colors"
                disabled={!shareUrl}
              >
                {isCopied ? 'Copied!' : 'Copy'}
              </button>
            </div>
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