import * as React from 'react';
import { Upload, Check, Loader2, Trash2, ClipboardList } from 'lucide-react';
import { Button } from './button';
import { Progress } from '@/app/components/ui/progress';

interface UploadItem {
  id: string;
  name: string;
  size: number;
  progress: number; // 0-100
  status: 'uploading' | 'success' | 'error';
  error?: string;
}

interface UploadManagerProps {
  files: UploadItem[];
  onRemove: (id: string) => void;
  onRetry: (id: string) => void;
  onClearCompleted: () => void;
  isUploading: boolean;
}

const formatFileSize = (bytes: number) => {
  if (bytes === 0) return '0 Bytes';
  const k = 1024;
  const sizes = ['Bytes', 'KB', 'MB', 'GB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
};

export const UploadManager = ({
  files,
  onRemove,
  onRetry,
  onClearCompleted,
  isUploading,
}: UploadManagerProps) => {
  const activeFiles = files.filter(f => f.status === 'uploading');
  const completedFiles = files.filter(f => f.status === 'success' || f.status === 'error');

  return (
    <div className="glass-panel border-t-0 rounded-b-none shadow-[0_-10px_40px_-15px_rgba(0,0,0,0.1)] w-full max-w-md ml-auto mr-4 mb-0 overflow-hidden transform transition-all duration-300">
      {files.length > 0 && (
        <div className="px-4 py-3">
          {/* Header */}
          <div className="flex justify-between items-start mb-3">
            <h3 className="text-sm font-medium text-muted-foreground">Upload Queue</h3>
            {completedFiles.length > 0 && (
              <button
                onClick={onClearCompleted}
                className="text-xs text-muted-foreground hover:text-foreground transition-colors p-1.5 rounded-md hover:bg-surface"
              >
                Clear Completed
              </button>
            )}
          </div>

          {/* Progress Bar for Overall Upload */}
          {activeFiles.length > 0 && (
            <div className="mb-3">
              <div className="flex justify-between items-center mb-1">
                <span className="text-xs text-muted-foreground">Overall Progress</span>
                <span className="text-xs font-medium">{Math.round(
                  activeFiles.reduce((sum, f) => sum + f.progress, 0) / activeFiles.length
                )}%</span>
              </div>
              <div className="w-full h-1.5 bg-surface rounded-full overflow-hidden border border-glass-border">
                <div
                  className="h-full bg-accent transition-all duration-500 ease-out"
                  style={{ width: `${Math.round(
                    activeFiles.reduce((sum, f) => sum + f.progress, 0) / activeFiles.length
                  )}%` }}
                ></div>
              </div>
            </div>
          )}

          {/* File List */}
          <div className="space-y-2">
            {files.map((file) => (
              <div
                key={file.id}
                className="flex items-center p-2 rounded-border border border-transparent hover:border-muted/50 hover:bg-muted/50 transition-all"
              >
                {/* File Info */}
                <div className="flex-1 min-w-0">
                  <div className="flex items-center">
                    <div className="flex-shrink-0 h-8 w-8 flex items-center justify-center bg-muted/50 rounded">
                      <DividerIcon className="h-4 w-4 text-muted-foreground" />
                    </div>
                    <div className="ml-3">
                      <div className="flex justify-between w-full">
                        <div>
                          <p className="text-xs font-medium text-foreground truncate max-w-xs">{file.name}</p>
                          <p className="text-xs text-muted-foreground truncate">{formatFileSize(file.size)}</p>
                        </div>
                        {file.status === 'uploading' && (
                          <div className="flex flex-col items-end space-y-1">
                            <span className="text-[10px] font-mono text-primary font-bold">{file.progress}%</span>
                            <div className="w-24 h-1 bg-surface rounded-full overflow-hidden">
                              <div className="h-full bg-primary transition-all duration-300" style={{ width: `${file.progress}%` }}></div>
                            </div>
                          </div>
                        )}
                        {file.status === 'success' && (
                          <Check className="h-4 w-4 text-success" />
                        )}
                        {file.status === 'error' && (
                          <Trash2 className="h-4 w-4 text-destructive" />
                        )}
                      </div>
                    </div>
                  </div>
                </div>

                {/* Actions */}
                <div className="flex-shrink-0 flex space-x-1">
                  {file.status === 'uploading' && (
                    <button
                      onClick={() => onRemove(file.id)}
                      className="p-1 rounded hover:bg-muted/50 transition-colors"
                      aria-label="Cancel upload"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  )}
                  {file.status === 'error' && (
                    <>
                      <button
                        onClick={() => onRetry(file.id)}
                        className="p-1 rounded hover:bg-muted/50 transition-colors"
                        aria-label="Retry upload"
                      >
                        <RefreshCw className="h-4 w-4" />
                      </button>
                      <button
                        onClick={() => onRemove(file.id)}
                        className="p-1 rounded hover:bg-muted/50 transition-colors"
                        aria-label="Remove failed upload"
                      >
                        <X className="h-4 w-4" />
                      </button>
                    </>
                  )}
                  {(file.status === 'success' || file.status === 'error') && (
                    <button
                      onClick={() => onRemove(file.id)}
                      className="p-1 rounded hover:bg-muted/50 transition-colors"
                      aria-label="Remove from queue"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};

// Simple icon fallbacks
const DividerIcon = (props: React.SVGProps<SVGSVGElement>) => (
  <svg {...props} xmlns="http://www.w3.org/2000/svg" className={props.className ?? "h-4 w-4"} fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 6h16M4 12h16M4 18h16" />
  </svg>
);

const X = (props: React.SVGProps<SVGSVGElement>) => (
  <svg {...props} xmlns="http://www.w3.org/2000/svg" className={props.className ?? "h-4 w-4"} fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
  </svg>
);

const RefreshCw = (props: React.SVGProps<SVGSVGElement>) => (
  <svg {...props} xmlns="http://www.w3.org/2000/svg" className={props.className ?? "h-4 w-4"} fill="none" viewBox="0 0 24 24" stroke="currentColor">
    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9h0c-5.468 0-9.917 4.452-9.917 9.917 0 3.241 1.208 6.2 3.24 8.406a11.016 11.016 0 105.535-9.424z" />
  </svg>
);

UploadManager.displayName = 'UploadManager';
