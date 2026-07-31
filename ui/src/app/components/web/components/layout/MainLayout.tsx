import React from 'react';
import { CollapsibleSidebar } from './CollapsibleSidebar';
import { FileExplorerPanel } from './FileExplorerPanel';
import { PreviewPanel } from './PreviewPanel';
import { UploadManager } from '../ui/upload-manager';

interface MainLayoutProps {
  children: React.ReactNode;
  userInfo: {
    role?: string;
    username?: string;
    permissions?: string[];
  };
  onLogout: () => void;
  connectionStatus: string;
  nodeId: string;
  storageStats: {
    usedBytes?: number;
    freeBytes?: number;
    totalBytes?: number;
  };
  transferLog: string[];
  activeTransfer: {
    name: string;
    progress: number | null;
    transferred?: number;
    total?: number;
  };
  onTransferLog: (msg: string) => void;
  onActiveTransfer: (name: string, pct: number | null, transferred?: number, total?: number) => void;
  showPreview?: boolean;
  onTogglePreview?: () => void;
}

export const MainLayout = ({
  children,
  userInfo,
  onLogout,
  connectionStatus,
  nodeId,
  storageStats,
  transferLog,
  activeTransfer,
  onTransferLog,
  onActiveTransfer,
  showPreview = true,
  onTogglePreview
}: MainLayoutProps) => {
  return (
    <div className="flex h-[calc(100vh-56px)] bg-background">
      {/* Sidebar */}
      <CollapsibleSidebar />

      {/* Main Content Area */}
      <div className="flex-1 flex flex-col bg-background relative">
        {/* Status Bar */}
        <div className="flex flex-wrap items-center gap-3 px-4 py-2 bg-surface/50 backdrop-blur-sm rounded-lg border border-divider">
          <h1 className="text-lg font-bold">Easy Storage Cloud</h1>
          <div className="text-sm text-muted">Node: {nodeId}</div>
          <div className="text-sm text-muted">Mode: {connectionStatus.toUpperCase()}</div>
          <div
            className="text-sm"
            style={{ color: connectionStatus === "connected" ? "hsl(142 76% 36%)" : "hsl(0 84% 60%)" }}
          >
            {connectionStatus.toUpperCase()}
          </div>
          <div className="text-sm text-muted">Role: <strong>{userInfo.role || "viewer"}</strong></div>
          {userInfo.username && (
            <div className="text-sm text-muted">User: {userInfo.username}</div>
          )}
          {userInfo.permissions && userInfo.permissions.length > 0 && (
            <div className="text-sm text-muted">
              Perms: {userInfo.permissions.join(", ")}
            </div>
          )}
          <div className="ml-auto">
            <button
              onClick={onLogout}
              className="btn btn-sm btn-ghost hover:bg-primary/10"
            >
              Logout
            </button>
          </div>
        </div>

        {/* Storage Stats */}
        {(storageStats.totalBytes != null) && (
          <div className="card p-4 mb-4">
            <div className="flex justify-between items-start mb-2">
              <h2 className="text-lg font-semibold">Storage</h2>
            </div>
            <div className="text-sm text-muted">
              Used: {formatBytes(storageStats.usedBytes)} / Total: {formatBytes(storageStats.totalBytes)} / Free: {formatBytes(storageStats.freeBytes)}
            </div>
          </div>
        )}

        {/* Main Content Area */}
        <div className="flex-1 overflow-hidden">
          {children}

          {/* Optional Preview Panel */}
          {showPreview && (
            <div className="flex-shrink-0 border-l border-divider">
              <div className="flex h-full flex-col overflow-hidden">
                <div className="flex items-center px-4 py-2 border-b border-divider">
                  <h3 className="text-sm font-medium text-muted-foreground">
                    Preview
                  </h3>
                  {onTogglePreview && (
                    <button
                      onClick={onTogglePreview}
                      className="ml-auto p-1 text-muted-foreground hover:text-foreground transition-colors"
                      aria-label="Toggle preview"
                    >
                      <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                              d="M6 18L18 6M6 6l12 12" />
                      </svg>
                    </button>
                  )}
                </div>
                <div className="flex-1 overflow-auto">
                  <PreviewPanel />
                </div>
              </div>
            </div>
          )}

          {/* Upload Manager (at bottom) */}
          <UploadManager
            onTransferLog={onTransferLog}
            onActiveTransfer={onActiveTransfer}
          />
        </div>
      </div>
    </div>
  );
};

// Helper function to format bytes
function formatBytes(bytes?: number): string {
  if (!bytes || bytes === 0) return "0 B";
  const k = 1024;
  const sizes = ['Bytes', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
}