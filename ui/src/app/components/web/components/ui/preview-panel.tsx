import * as React from 'react';
import { Calendar } from 'lucide-react';

interface PreviewPanelProps {
  file: {
    name: string;
    type: string;
    size: number;
    modifiedAt: number;
    previewUrl?: string;
    content?: string;
  } | null;
  onClose: () => void;
}

export const PreviewPanel = ({ file, onClose }: PreviewPanelProps) => {
  if (!file) return null;

  const getFileIcon = () => {
    if (file.type.startsWith('image/')) return <ImageIcon className="h-6 w-6" />;
    if (file.type.startsWith('video/')) return <VideoIcon className="h-6 w-6" />;
    if (file.type === 'application/pdf') return <FileTextIcon className="h-6 w-6" />;
    if (file.type.startsWith('text/')) return <TextIcon className="h-6 w-6" />;
    return <FileIcon className="h-6 w-6" />;
  };

  const getFileTypeText = () => {
    if (file.type.startsWith('image/')) return 'Image';
    if (file.type.startsWith('video/')) return 'Video';
    if (file.type === 'application/pdf') return 'PDF Document';
    if (file.type.startsWith('text/')) return 'Text Document';
    return 'File';
  };

  const formatDate = (timestamp: number) => {
    return new Date(timestamp).toLocaleDateString(undefined, {
      year: 'numeric',
      month: 'short',
      day: 'numeric',
      hour: '2-digit',
      minute: '2-digit'
    });
  };

  const formatFileSize = (bytes: number) => {
    if (bytes === 0) return '0 Bytes';
    const k = 1024;
    const sizes = ['Bytes', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
  };

  return (
    <div className="flex flex-col h-[calc(100vh-4rem)] p-4 space-y-4">
      <div className="flex justify-between items-start">
        <h2 className="text-lg font-semibold text-foreground">{file.name}</h2>
        <button
          onClick={onClose}
          className="rounded-md p-2 hover:bg-muted/50 transition-colors"
          aria-label="Close preview"
        >
          <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
          </svg>
        </button>
      </div>

      <div className="grid grid-cols-1 gap-4">
        {/* File Info */}
        <div className="space-y-2 text-sm text-muted-foreground">
          <div className="flex items-center space-x-2">
            {getFileIcon()}
            <span>{getFileTypeText()}</span>
          </div>
          <div>Size: {formatFileSize(file.size)}</div>
          <div>Modified: {formatDate(file.modifiedAt)}</div>
          {file.previewUrl && (
            <div>
              <a href={file.previewUrl} target="_blank" rel="noopener noreferrer" className="underline">
                Download Original
              </a>
            </div>
          )}
        </div>

        {/* Preview Content */}
        <div className="flex-1 overflow-auto rounded-border border border-divider bg-muted/50">
          {file.type.startsWith('image/') && file.previewUrl && (
            <img
              src={file.previewUrl}
              alt={`${file.name} preview`}
              className="w-full h-full object-contain"
            />
          )}
          {file.type.startsWith('video/') && file.previewUrl && (
            <video controls className="w-full h-full">
              <source src={file.previewUrl} type={file.type} />
              Your browser does not support the video tag.
            </video>
          )}
          {file.type === 'application/pdf' && file.previewUrl && (
            <embed
              src={file.previewUrl}
              type="application/pdf"
              className="w-full h-full"
            />
          )}
          {file.type.startsWith('text/') && file.content && (
            <div className="p-4 font-mono text-sm whitespace-pre-wrap">
              {file.content}
            </div>
          )}
          {!file.previewUrl && !file.content && (
            <div className="flex flex-col items-center justify-center py-8 text-center text-muted-foreground">
              <DocumentIcon className="h-8 w-8 mb-3" />
              <p>Preview not available for this file type</p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

// Simple icon components (would normally import from lucide-react)
const ImageIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16l4.586-4.586a2 2 0 012.828 0L16 16m-2-2l1.586-1.586a2 2 0 012.828 0L20 14m-6-6h.01M6 20h12a2 2 0 002-2V6a2 2 0 00-2-2H6a2 2 0 00-2 2v12a2 2 0 002 2z" />
  </svg>
);

const VideoIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 4v16m8-8H4" />
  </svg>
);

const FileTextIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12h6m2 0a2 2 0 110-4h-1m-1 4H9m-2 2h.01M7 20h10a2 2 0 002-2V6a2 2 0 00-2-2H7a2 2 0 00-2 2v12a2 2 0 002 2z" />
  </svg>
);

const TextIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12h6m2 0a2 2 0 110-4h-1m-1 4H9m-2 2h.01M7 20h10a2 2 0 002-2V6a2 2 0 00-2-2H7a2 2 0 00-2 2v12a2 2 0 002 2z" />
  </svg>
);

const FileIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12h6m2 0a2 2 0 110-4h-1m-1 4H9m-2 2h.01M7 20h10a2 2 0 002-2V6a2 2 0 00-2-2H7a2 2 0 00-2 2v12a2 2 0 002 2z" />
  </svg>
);

const DocumentIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12h6m2 0a2 2 0 110-4h-1m-1 4H9m-2 2h.01M7 20h10a2 2 0 002-2V6a2 2 0 00-2-2H7a2 2 0 00-2 2v12a2 2 0 002 2z" />
  </svg>
);

PreviewPanel.displayName = 'PreviewPanel';