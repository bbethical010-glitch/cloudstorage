import { Upload, Folder, Plus, HardDrive, Clock, Share2, Trash2 } from "lucide-react";

// formatSize helper extracted inline for simplicity or imported if exported from ConsoleUtils
function formatSize(bytes?: number): string {
  if (bytes === undefined || bytes === null || bytes === 0) return "--";
  const k = 1024;
  const sizes = ["B", "KB", "MB", "GB", "TB"];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return `${(bytes / Math.pow(k, i)).toFixed(i === 0 ? 0 : 1)} ${sizes[i]}`;
}

export interface SideNavProps {
  userRole: string;
  isNodeOffline: boolean;
  handleUpload: (e: any) => void;
  setIsMobileMenuOpen: (v: boolean) => void;
  setIsCreateFolderOpen: (v: boolean) => void;
  activeTab: string;
  setActiveTab: (v: string) => void;
  setCurrentPath: (v: string) => void;
  driveHealthStatus: string;
  driveHealthError: string | null;
  storageStats: { total: number; used: number; free: number };
}

export function SideNav({
  userRole,
  isNodeOffline,
  handleUpload,
  setIsMobileMenuOpen,
  setIsCreateFolderOpen,
  activeTab,
  setActiveTab,
  setCurrentPath,
  driveHealthStatus,
  driveHealthError,
  storageStats,
}: SideNavProps) {
  return (
    <div className="sidebar-content-wrapper" style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      {/* Sidebar Header */}
      <div className="sidebar-nav-label" style={{ padding: '24px 20px 12px', fontSize: '11px', color: '#E2E5F0', fontWeight: 800, letterSpacing: '0.1em' }}>
        THE VAULT
      </div>

      {/* Upload buttons */}
      <div className="sidebar-upload-section">
        {userRole !== 'VIEWER' && (
          <>
            <label className={`sidebar-btn sidebar-btn-primary ${isNodeOffline ? 'opacity-50 cursor-not-allowed' : 'cursor-pointer'} flex items-center justify-center`}>
              <Upload className="w-4 h-4 mr-2" /> Upload File
              <input type="file" style={{ display: 'none' }} disabled={isNodeOffline} multiple onChange={(e) => { handleUpload(e as any); setIsMobileMenuOpen(false); }} />
            </label>
            <label className={`sidebar-btn sidebar-btn-primary ${isNodeOffline ? 'opacity-50 cursor-not-allowed' : 'cursor-pointer'} flex items-center justify-center`}>
              <Folder className="w-4 h-4 mr-2" /> Upload Folder
              <input type="file" style={{ display: 'none' }} disabled={isNodeOffline} multiple {...{ webkitdirectory: "true", directory: "true" } as any} onChange={(e) => { handleUpload(e as any); setIsMobileMenuOpen(false); }} />
            </label>
            <button className="sidebar-btn sidebar-btn-ghost" disabled={isNodeOffline} onClick={() => { setIsCreateFolderOpen(true); setIsMobileMenuOpen(false); }}>
              <Plus className="w-4 h-4" /> New Folder
            </button>
          </>
        )}
      </div>

      <div className="sidebar-divider" />

      {/* Navigation */}
      <div className="sidebar-nav-label">MAIN</div>
      <div className="sidebar-nav-list">
        {[
          { label: "Drive", icon: HardDrive },
          { label: "Recent", icon: Clock },
          { label: "Shared", icon: Share2 },
          { label: "Trash", icon: Trash2 },
        ].map((item) => (
          <button
            key={item.label}
            onClick={() => { setActiveTab(item.label); setCurrentPath("/"); setIsMobileMenuOpen(false); }}
            className={`sidebar-nav-item ${activeTab === item.label ? 'active' : ''}`}
          >
            <span className="sidebar-nav-icon"><item.icon className="w-4 h-4" /></span>
            <span>{item.label}</span>
          </button>
        ))}
      </div>

      <div className="sidebar-divider" />

      {/* Drive Health */}
      <div className="sidebar-drive-health">
        <div className="sidebar-drive-health-label">DRIVE HEALTH</div>
        <div className="sidebar-storage-main">
          {driveHealthStatus === "error"
            ? "Storage Error"
            : storageStats.total > 0
              ? `${formatSize(storageStats.used)} / ${formatSize(storageStats.total)}`
              : driveHealthStatus === "loading" ? "Analyzing..." : "Waiting..."}
        </div>
        <div className="sidebar-storage-row">
          <span className="sidebar-storage-free">
            {storageStats.total > 0 ? `${formatSize(storageStats.free)} free` : "—"}
          </span>
          <span className="sidebar-storage-pct">
            {storageStats.total > 0 ? `${Math.round((storageStats.used / storageStats.total) * 100)}%` : "--"}
          </span>
        </div>
        <div className="sidebar-progress-bar">
          <div className="sidebar-progress-fill" style={{ width: `${storageStats.total > 0 ? (storageStats.used / storageStats.total) * 100 : 0}%` }} />
        </div>
        {driveHealthStatus === "error" && (
          <p style={{ fontSize: 11, color: '#EF4444', marginTop: 8 }}>{driveHealthError}</p>
        )}
      </div>
    </div>
  );
}
