import React, { useState } from 'react';
import { Button } from '@/components/ui/button';

interface PreviewPanelProps {
  className?: string;
}

export const PreviewPanel = ({
  className = ''
}: PreviewPanelProps) => {
  const [previewFile, setPreviewFile] = useState<FilePreviewItem | null>(null);
  const [isLoading, setIsLoading] = useState(false);

  // Mock file data
  const mockFiles = [
    {
      id: '1',
      name: 'document.pdf',
      path: '/documents/document.pdf',
      isDirectory: false,
      size: 2457600,
      modifiedAt: Date.now() - 86400000,
      mimeType: 'application/pdf'
    },
    {
      id: '2',
      name: 'vacation.jpg',
      path: '/photos/vacation.jpg',
      isDirectory: false,
      size: 5242880,
      modifiedAt: Date.now() - 86400000,
      mimeType: 'image/jpeg'
    }
  ];

  const handleFileSelect = (file: typeof mockFiles[0]) => {
    setIsLoading(true);
    setPreviewFile({
      ...file,
      // In a real app, we'd fetch preview data based on file type
      previewUrl: `/api/files/${encodeURIComponent(file.path)}?preview=true`,
      downloadUrl: `/api/files/${encodeURIComponent(file.path)}?download=true`
    });

    // Simulate loading delay
    setTimeout(() => {
      setIsLoading(false);
    }, 500);
  };

  const handleClose = () => {
    setPreviewFile(null);
  };

  return (
    <div className={`flex flex-col overflow-hidden bg-panel/50 border-l border-divider ${className}`}>
      {/* Header */}
      <div className="flex items-center justify-between px-4 py-3 border-b border-divider bg-background/50">
        <h3 className="text-sm font-medium text-foreground">
          Preview
        </h3>
        <Button
          variant="ghost"
          size="icon"
          onClick={handleClose}
          aria-label="Close preview"
        >
          <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                  d="M6 18L18 6M6 6l12 12" />
          </svg>
        </Button>
      </div>

      {/* Content */}
      <div className="flex-1 overflow-hidden">
        {isLoading ? (
          <div className="flex flex-col items-center justify-center h-full">
            <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-primary"></div>
            <p className="mt-2 text-sm text-muted-foreground">Loading preview...</p>
          </div>
        ) : (!previewFile ? (
          <div className="flex flex-col items-center justify-center h-full text-center py-12">
            <div className="h-12 w-12 flex items-center justify-center bg-muted/50 rounded-lg">
              <svg className="h-6 w-6" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                      d="M8 7V3m8 4V3m-9 8h10M5 21h14a2 2 0 002-2V9a2 2 0 00-2-2H5a2 2 0 00-2-2v10a2 2 0 002 2z" />
              </svg>
            </div>
            <p className="mt-4 text-sm text-muted-foreground">Select a file to preview</p>
          </div>
        ) : (
          <div className="p-6">
            {/* File Info */}
            <div className="mb-4">
              <p className="text-sm font-medium text-foreground truncate">
                {previewFile.name}
              </p>
              <p className="text-xs text-muted-foreground truncate">
                {previewFile.path}
              </p>
            </div>

            {/* Preview Content */}
            <div className="mb-4">
              {previewFile.mimeType?.startsWith('image/') && (
                <img
                  src={previewFile.previewUrl || '#'}
                  alt={`${previewFile.name} preview`}
                  className="w-full h-64 object-contain rounded-lg bg-muted"
                />
              )}

              {previewFile.mimeType?.startsWith('video/') && (
                <video
                  src={previewFile.previewUrl || '#'}
                  controls
                  className="w-full h-64 rounded-lg bg-muted"
                />
              )}

              {previewFile.mimeType === 'application/pdf' && (
                <div className="w-full h-64 bg-muted flex items-center justify-center rounded-lg">
                  <div className="text-center">
                    <svg className="h-8 w-8 mb-2 text-muted-foreground" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                            d="M9 12h6m2 0a2 2 0 100-4 2 2 0 000 4zm-9 3a9 9 0 1118 0 9 9 0 01-18 0z" />
                    </svg>
                    <p className="text-xs text-muted-foreground">PDF Document</p>
                  </div>
                </div>
              )}

              {/* Default fallback for other file types */}
              {!previewFile.mimeType?.startsWith('image/') &&
                !previewFile.mimeType?.startsWith('video/') &&
                previewFile.mimeType !== 'application/pdf' && (
                  <div className="w-full h-64 bg-muted flex items-center justify-center rounded-lg">
                    <div className="text-center">
                      <div className="h-8 w-8 flex items-center justify-circle bg-primary/20 rounded-lg mb-2">
                        <span className="text-xs text-primary font-medium">
                          {previewFile.name.split('.').pop()?.toUpperCase() || 'FILE'}
                        </span>
                      </div>
                      <p className="text-xs text-muted-foreground">
                        {previewFile.mimeType || 'Unknown file type'}
                      </p>
                    </div>
                  </div>
                )}
            </div>

            {/* File Details */}
            <div className="space-y-2 text-xs">
              <div className="flex items-center">
                <span className="w-20 font-mono text-muted-foreground">Size:</span>
                <span className="font-mono text-foreground">
                  {(previewFile.size / 1024 / 1024).toFixed(2)} MB
                </span>
              </div>
              <div className="flex items-center">
                <span className="w-20 font-mono text-muted-foreground">Type:</span>
                <span className="font-mono text-foreground">
                  {previewFile.mimeType || 'Unknown'}
                </span>
              </div>
              <div className="flex items-center">
                <span className="w-20 font-mono text-muted-foreground">Modified:</span>
                <span className="font-mono text-foreground">
                  {new Date(previewFile.modifiedAt).toLocaleString()}
                </span>
              </div>
            </div>

            {/* Action Buttons */}
            <div className="mt-6 pt-4 border-t border-divider">
              <div className="flex w-full gap-2">
                <Button
                  variant="outline"
                  onClick={() => {
                    // Open in new tab
                    window.open(previewFile.downloadUrl || '#', '_blank');
                  }}
                >
                  Open in New Tab
                </Button>

                <Button
                  variant="secondary"
                  onClick={() => {
                    // Download file
                    window.location.href = previewFile.downloadUrl || '#';
                  }}
                >
                  Download
                </Button>
              </div>
            </div>
          </div>
        )}
      </div>

      {/* Resize Handle (for future implementation) */}
      <div className="h-1 w-1 cursor-col-resize bg-transparent" />
    </div>
  );
};

// Type definitions
interface FilePreviewItem {
  id: string;
  name: string;
  path: string;
  isDirectory: boolean;
  size?: number;
  modifiedAt?: number;
  mimeType?: string;
  previewUrl?: string;
  downloadUrl?: string;
}