import { Upload, Folder, Plus, HardDrive, Clock, Share2, Trash2, RefreshCw, Activity, ChevronRight, X } from "lucide-react";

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
  driveHealthStatus?: string;
  driveStatus?: string;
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
  driveStatus,
  driveHealthError,
  storageStats,
}: SideNavProps) {
  const allNavItems = [
    { label: "Drive", icon: HardDrive },
    { label: "Recent", icon: Clock },
    { label: "Shared", icon: Share2, roles: ['MANAGER', 'OWNER'] },
    { label: "Trash", icon: Trash2, roles: ['MANAGER', 'OWNER'] },
    { label: "Transfers", icon: RefreshCw },
    { label: "Diagnostics", icon: Activity, roles: ['MANAGER', 'OWNER'] },
  ];
  const navItems = allNavItems.filter(item => !item.roles || item.roles.includes(userRole.toUpperCase()));

  return (
    <div className="glass-panel flex flex-col h-full overflow-hidden border-r border-[var(--color-glass-border)] bg-[var(--color-glass)] backdrop-blur-md">
      {/* Header */}
      <div className="flex items-center justify-between p-6">
        <h2 className="text-xs font-bold tracking-widest text-muted-foreground uppercase">
          The Vault
        </h2>
        <button 
          className="md:hidden text-muted-foreground hover:text-foreground"
          onClick={() => setIsMobileMenuOpen(false)}
        >
          <X className="w-5 h-5" />
        </button>
      </div>

      {/* Upload Actions */}
      <div className="px-4 pb-6 space-y-2">
        {userRole !== 'VIEWER' && (
          <>
            <label className={`w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-md text-sm font-medium transition-all ${
              isNodeOffline 
                ? 'bg-muted text-muted-foreground cursor-not-allowed opacity-50' 
                : 'bg-primary text-primary-foreground hover:bg-primary/90 cursor-pointer shadow-sm'
            }`}>
              <Upload className="w-4 h-4" /> 
              <span>Upload File</span>
              <input type="file" className="hidden" disabled={isNodeOffline} multiple onChange={(e) => { handleUpload(e as any); setIsMobileMenuOpen(false); }} />
            </label>
            
            <div className="grid grid-cols-2 gap-2">
              <label className={`flex items-center justify-center gap-2 py-2 px-2 rounded-md text-xs font-medium transition-all border ${
                isNodeOffline 
                  ? 'border-border text-muted-foreground cursor-not-allowed opacity-50' 
                  : 'border-border bg-surface hover:bg-surface-hover cursor-pointer text-foreground'
              }`}>
                <Folder className="w-3.5 h-3.5" /> 
                <span>Folder</span>
                <input type="file" className="hidden" disabled={isNodeOffline} multiple {...{ webkitdirectory: "true", directory: "true" } as any} onChange={(e) => { handleUpload(e as any); setIsMobileMenuOpen(false); }} />
              </label>
              
              <button
                className={`flex items-center justify-center gap-2 py-2 px-2 rounded-md text-xs font-medium transition-all border ${
                  isNodeOffline 
                    ? 'border-border text-muted-foreground cursor-not-allowed opacity-50' 
                    : 'border-border bg-surface hover:bg-surface-hover cursor-pointer text-foreground'
                }`}
                disabled={isNodeOffline}
                onClick={() => { setIsCreateFolderOpen(true); setIsMobileMenuOpen(false); }}
              >
                <Plus className="w-3.5 h-3.5" /> 
                <span>New</span>
              </button>
            </div>
          </>
        )}
      </div>

      {/* Navigation */}
      <div className="flex-1 overflow-y-auto px-3">
        <h3 className="px-3 text-[10px] font-semibold text-muted-foreground uppercase tracking-wider mb-2 mt-4">Main</h3>
        <nav className="space-y-1">
          {navItems.map((item) => {
            const isActive = activeTab === item.label;
            return (
              <button
                key={item.label}
                onClick={() => { setActiveTab(item.label); setCurrentPath("/"); setIsMobileMenuOpen(false); }}
                className={`w-full flex items-center gap-3 px-3 py-2 rounded-lg text-sm transition-all duration-200 group ${
                  isActive 
                    ? 'bg-accent/10 text-accent font-medium' 
                    : 'text-muted-foreground hover:bg-surface-hover hover:text-foreground'
                }`}
              >
                <item.icon className={`w-4 h-4 ${isActive ? 'text-accent' : 'text-muted-foreground group-hover:text-foreground'}`} />
                <span>{item.label}</span>
                {isActive && <ChevronRight className="w-4 h-4 ml-auto opacity-50" />}
              </button>
            );
          })}
        </nav>
      </div>

      {/* Storage Status */}
      <div className="p-4 mt-auto border-t border-[var(--color-glass-border)]">
        <h3 className="text-[10px] font-semibold text-muted-foreground uppercase tracking-wider mb-3">Storage Health</h3>
        <div className="bg-surface/50 rounded-lg p-3 border border-border">
          <div className="flex justify-between items-center mb-1 text-sm">
            <span className="font-medium text-foreground">
              {driveStatus === "error" ? "Error" : driveStatus === "loading" ? "Analyzing..." : "Capacity"}
            </span>
            <span className="text-muted-foreground text-xs">
              {storageStats.total > 0 ? `${Math.round((storageStats.used / storageStats.total) * 100)}%` : "--"}
            </span>
          </div>
          
          <div className="h-2 bg-muted rounded-full overflow-hidden my-2">
            <div 
              className="h-full rounded-full transition-all duration-500 ease-out bg-accent"
              style={{ width: `${storageStats.total > 0 ? (storageStats.used / storageStats.total) * 100 : 0}%` }} 
            />
          </div>
          
          <div className="flex justify-between items-center text-[10px] text-muted-foreground">
            <span>{storageStats.total > 0 ? `${formatSize(storageStats.used)} used` : "Waiting..."}</span>
            <span>{storageStats.total > 0 ? `${formatSize(storageStats.total)} total` : "—"}</span>
          </div>
          
          {driveStatus === "error" && (
            <p className="text-[10px] text-destructive mt-2">{driveHealthError}</p>
          )}
        </div>
      </div>
    </div>
  );
}