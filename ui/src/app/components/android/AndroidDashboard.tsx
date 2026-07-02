import { Link } from "react-router";
import { motion, AnimatePresence } from "motion/react";
import {
  Server,
  Link2,
  FolderOpen,
  Power,
  QrCode,
  Users,
  Circle,
  Activity,
  Upload,
  Trash2,
  Pencil,
  FolderPlus,
  ChevronDown,
  Shield,
  ShieldCheck,
  ShieldAlert,
  Cloud,
  Globe
} from "lucide-react";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Badge } from "../ui/badge";
import { Switch } from "../ui/switch";
import { useContext, useState } from "react";
import { toast } from "sonner";
import { AppStateContext, ActivityFeedContext } from "../../contexts";
import { androidBridge } from "../../bridge";
import { ShareQRDialog } from "./ShareQRDialog";
import { EmptyState } from "../ui/empty-state";
import "../../../styles/node-switch.css";

export function AndroidDashboard() {
  const ctx = useContext(AppStateContext);
  const appState = ctx?.state;
  const activityFeed = useContext(ActivityFeedContext);
  const [isRemoteAccessEnabled, setIsRemoteAccessEnabled] = useState(false);
  const [showShareQR, setShowShareQR] = useState(false);
  const [roleDropdownPeerId, setRoleDropdownPeerId] = useState<string | null>(null);
  const [hasAcceptedBackup, setHasAcceptedBackup] = useState(() => {
    return localStorage.getItem('hasAcceptedBackup') === 'true';
  });

  const isOnline = appState?.node?.isRunning ?? false;
  const folderName = appState?.node?.folderName;
  const storageTotal = appState?.storage?.totalBytes;
  const storageUsed = appState?.storage?.usedBytes;
  
  const displayStorageTotalGB = storageTotal !== undefined ? (storageTotal / Math.pow(1024, 3)).toFixed(2) : "0.00";
  const displayStorageUsedGB = storageUsed !== undefined ? (storageUsed / Math.pow(1024, 3)).toFixed(2) : "0.00";
  const displayStorageFreeGB = storageTotal !== undefined && storageUsed !== undefined ? Math.max(0, (storageTotal - storageUsed) / Math.pow(1024, 3)).toFixed(2) : "0.00";
  const displayUsagePercent = storageTotal && storageTotal > 0 && storageUsed ? (storageUsed / storageTotal) * 100 : 0;

  const handleToggleAccess = () => {
    if (!hasAcceptedBackup && !isOnline) {
      toast.error("Please acknowledge the backup disclosure before starting access.");
      return;
    }
    if (!folderName || folderName === "No storage selected") {
      toast.error("Please select a storage folder first");
      androidBridge.selectFolder();
      return;
    }
    androidBridge.toggleNode();
    toast.info(isOnline ? "Stopping access..." : "Starting access...");
    
    const appSet = JSON.parse(localStorage.getItem('appSettings') || '{}');
    if (appSet.notifications !== 'None') {
       androidBridge.showNotification("Access Control", isOnline ? "Access Stopped" : "Access Started");
    }
  };

  const shareCode = appState?.node?.shareCode || "----";

  return (
    <div className="min-h-screen bg-background text-foreground pb-24 font-sans selection:bg-primary/30">
      <div className="max-w-3xl mx-auto w-full">
        {/* Top Header Section */}
        <div className="px-6 pt-10 pb-6">
          <Card className="bg-card border-border p-8 flex flex-col items-center text-center overflow-hidden relative shadow-2xl shadow-black/20">
            {/* Background Glow */}
            <div className={`absolute top-0 left-1/2 -translate-x-1/2 w-full max-w-md h-32 blur-[100px] pointer-events-none transition-colors duration-1000 ${isOnline ? 'bg-success/20' : 'bg-primary/10'}`} />

            {/* Backup Disclosure */}
            {!hasAcceptedBackup && !isOnline && (
              <div className="mb-6 p-4 bg-warning/10 border border-warning/20 rounded-xl max-w-sm text-left relative z-10">
                <p className="text-sm text-warning-foreground mb-3 leading-relaxed">
                  <strong className="text-warning block mb-1">Backup Disclosure</strong>
                  Your files remain on your device. We recommend keeping a separate backup of important data.
                </p>
                <label className="flex items-center gap-3 cursor-pointer">
                  <input 
                    type="checkbox" 
                    className="w-5 h-5 rounded border-border bg-background text-primary focus:ring-primary focus:ring-offset-0"
                    checked={hasAcceptedBackup}
                    onChange={(e) => {
                      setHasAcceptedBackup(e.target.checked);
                      if (e.target.checked) {
                        localStorage.setItem('hasAcceptedBackup', 'true');
                      }
                    }}
                  />
                  <span className="text-sm font-medium text-foreground">I understand</span>
                </label>
              </div>
            )}

            <div className="node-switch-container mb-8 relative z-10">
              <input 
                type="checkbox" 
                id="checkbox"
                checked={isOnline}
                onChange={handleToggleAccess}
              />
              <label htmlFor="checkbox" className="switch">
                {isOnline ? (
                  <Cloud className="w-5 h-5 text-white" />
                ) : (
                  <Power className="w-5 h-5 text-white" />
                )}
                <span>{isOnline ? "Active" : "Start"}</span>
              </label>
            </div>

            <div className="flex flex-col items-center gap-2 w-full max-w-md mx-auto relative z-10">
              <Badge variant="outline" className={`px-3 py-1 text-[10px] font-bold rounded-full tracking-widest uppercase ${isOnline ? 'border-success/50 text-success bg-success/10' : 'border-muted text-muted-foreground bg-muted/20'}`}>
                {isOnline ? "PLATFORM ACTIVE" : "PLATFORM OFFLINE"}
              </Badge>
              <h2 className="text-3xl font-bold text-foreground tracking-tight mt-2">
                {folderName || "No Storage"}
              </h2>
              <span className="text-sm font-medium text-muted-foreground">
                {displayStorageTotalGB} GB Total Capacity
              </span>
            </div>

            <div className="mt-8 grid grid-cols-2 gap-4 w-full max-w-md mx-auto relative z-10">
              <Button 
                onClick={() => {
                  if (!isOnline) {
                    toast.error("Start access first.");
                    return;
                  }
                  setShowShareQR(true);
                }} 
                variant="outline"
                className={`w-full border-transparent rounded-xl h-12 text-sm font-semibold flex gap-2 justify-center px-4 transition-all shadow-sm ${isOnline ? 'bg-primary text-primary-foreground hover:bg-primary/90' : 'bg-muted opacity-60 text-muted-foreground'}`}
              >
                <QrCode className="w-4 h-4 shrink-0" />
                <span>Share Access</span>
              </Button>
              <Button 
                onClick={() => {
                  const url = appState?.node?.publicUrl || `https://${appState?.node?.relayBaseUrl}/node/${shareCode}`;
                  androidBridge.copyToClipboard(url, "Link Copied");
                }} 
                variant="outline"
                className="w-full bg-secondary hover:bg-secondary/80 border-transparent rounded-xl h-12 text-sm font-semibold flex justify-center gap-2 text-foreground transition-all shadow-sm"
              >
                <Link2 className="w-4 h-4 text-primary" />
                Copy Link
              </Button>
            </div>
          </Card>
        </div>

        <div className="px-6 flex flex-col gap-6 max-w-2xl mx-auto">
          {/* Storage Health & Capacity */}
          <Card className="bg-card border-border p-6 lg:p-8">
            <div className="flex items-center justify-between mb-8">
              <h3 className="text-xs font-bold text-muted-foreground uppercase tracking-wider">Storage Capacity</h3>
              <Badge variant="outline" className="px-2 py-0.5 text-[10px] font-bold border-success text-success bg-success/10 rounded-full tracking-wider">
                HEALTHY
              </Badge>
            </div>
            
            <div className="flex items-center gap-8">
               <div className="relative w-24 h-24 md:w-32 md:h-32 flex items-center justify-center shrink-0 mx-auto">
                 <svg className="w-full h-full -rotate-90">
                  <circle cx="50%" cy="50%" r="42%" fill="transparent" stroke="var(--border)" strokeWidth="8" />
                  <motion.circle
                    cx="50%" cy="50%" r="42%" fill="transparent" stroke="var(--primary)" strokeWidth="8"
                    strokeDasharray={264}
                    initial={{ strokeDashoffset: 264 }}
                    animate={{ strokeDashoffset: 264 * (1 - displayUsagePercent / 100) }}
                    transition={{ duration: 1.5, ease: "easeOut" }}
                    strokeLinecap="round"
                  />
                </svg>
                <div className="absolute inset-0 flex flex-col items-center justify-center">
                  <span className="text-lg font-bold text-foreground">{Math.round(displayUsagePercent)}%</span>
                  <span className="text-[10px] text-muted-foreground uppercase tracking-wider font-semibold">Used</span>
                </div>
              </div>
              
              <div className="flex-1 min-w-0 flex flex-col items-start">
                <div className="flex items-baseline gap-2 shrink-0">
                  <span className="text-3xl font-bold text-foreground tracking-tight">{displayStorageUsedGB}</span>
                  <span className="text-sm font-medium text-muted-foreground">GB Used</span>
                </div>
                <div className="text-xs font-bold text-success mt-1 mb-4 flex items-center gap-1.5">
                  <div className="w-1.5 h-1.5 rounded-full bg-success" />
                  {displayStorageFreeGB} GB AVAILABLE
                </div>
                <Button onClick={() => androidBridge.selectFolder()} variant="outline" className="w-full bg-background hover:bg-muted border-border rounded-xl h-10 text-xs font-medium flex justify-between px-4 transition-colors">
                  <div className="flex items-center gap-2 truncate">
                    <FolderOpen className="w-4 h-4 text-primary" />
                    <span className="truncate text-foreground font-semibold">{folderName || "Select Location"}</span>
                  </div>
                  <span className="text-muted-foreground ml-2">Change</span>
                </Button>
              </div>
            </div>
          </Card>

          {/* Remote Access Card */}
          <Card className="bg-card border-border p-6 lg:p-8">
            <div className="flex items-start justify-between">
              <div>
                <h3 className="text-sm font-bold text-foreground tracking-wider flex items-center gap-2">
                  <Globe className="w-4 h-4 text-highlight" />
                  GLOBAL ACCESS
                </h3>
                <p className="text-xs text-muted-foreground mt-1">Enable secure access from anywhere.</p>
              </div>
              <Switch 
                checked={isRemoteAccessEnabled} 
                onCheckedChange={setIsRemoteAccessEnabled}
                disabled={appState?.node?.tunnelStatus !== 'Connected'}
              />
            </div>
            <AnimatePresence>
              {isRemoteAccessEnabled && appState?.node?.tunnelStatus === 'Connected' && (
                <motion.div 
                  initial={{ opacity: 0, height: 0 }}
                  animate={{ opacity: 1, height: 'auto' }}
                  exit={{ opacity: 0, height: 0 }}
                  className="overflow-hidden mt-5 border-t border-border pt-5"
                >
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                      <div className="w-2 h-2 rounded-full bg-success animate-pulse" />
                      <span className="text-xs text-success font-bold tracking-wide">Connection Active</span>
                    </div>
                    <Button 
                      onClick={() => setShowShareQR(true)}
                      variant="ghost"
                      className="h-8 px-3 rounded-lg text-xs font-bold text-highlight hover:bg-highlight/10"
                    >
                      <QrCode className="w-4 h-4 mr-2" /> View Sharing Options
                    </Button>
                  </div>
                  <div className="mt-3 bg-background border border-border rounded-xl p-3 flex items-center justify-between group">
                    <p className="text-xs font-mono text-muted-foreground truncate">
                      {appState?.node?.publicUrl || `https://${appState?.node?.relayBaseUrl}/node/${shareCode}`}
                    </p>
                    <Button variant="ghost" size="icon" className="h-6 w-6 text-muted-foreground hover:text-foreground shrink-0" onClick={() => androidBridge.copyToClipboard(appState?.node?.publicUrl || "", "Link Copied")}>
                      <Link2 className="w-3.5 h-3.5" />
                    </Button>
                  </div>
                </motion.div>
              )}
            </AnimatePresence>
          </Card>

          {/* Connected Users Card */}
          <Card className="bg-card border-border p-6 lg:p-8">
            <div className="flex items-center justify-between mb-6">
              <h3 className="text-sm font-bold text-foreground tracking-wider flex items-center gap-2">
                <Users className="w-4 h-4 text-primary" />
                ACTIVE SESSIONS
              </h3>
              <Badge 
                variant="outline" 
                className={`px-3 py-1 text-[10px] font-bold rounded-full tracking-wider ${
                  (appState?.node?.connectedPeers?.length || 0) > 0
                    ? 'border-primary/50 text-primary bg-primary/10'
                    : 'border-border text-muted-foreground bg-muted/20'
                }`}
              >
                {(appState?.node?.connectedPeers?.length || 0) > 0
                  ? `${appState?.node?.connectedPeers?.length} ONLINE`
                  : 'NO USERS'
                }
              </Badge>
            </div>

            <AnimatePresence mode="popLayout">
              {(appState?.node?.connectedPeers?.length || 0) > 0 ? (
                <div className="flex flex-col gap-3">
                  {appState?.node?.connectedPeers?.map((peer, index) => {
                    const colors = ['#6fc2ff', '#A855F7', '#38c1b0', '#ffde00', '#f38e84', '#EC4899'];
                    const avatarColor = colors[index % colors.length];
                    const connectedMs = Date.now() - peer.connectedAt;
                    const connectedMin = Math.floor(connectedMs / 60000);
                    const durationText = connectedMin < 1 ? 'Just now' : connectedMin < 60 ? `${connectedMin}m ago` : `${Math.floor(connectedMin / 60)}h ago`;

                    const roleColors: Record<string, string> = {
                      viewer: 'border-border text-muted-foreground bg-muted/30',
                      contributor: 'border-primary/30 text-primary bg-primary/10',
                      manager: 'border-highlight/30 text-highlight bg-highlight/10',
                      admin: 'border-success/30 text-success bg-success/10',
                    };
                    const roleIcons: Record<string, React.ReactNode> = {
                      viewer: <Shield className="w-3.5 h-3.5" />,
                      contributor: <ShieldCheck className="w-3.5 h-3.5" />,
                      manager: <ShieldAlert className="w-3.5 h-3.5" />,
                      admin: <ShieldCheck className="w-3.5 h-3.5" />,
                    };
                    const peerRole = peer.role || 'viewer';
                    const isDropdownOpen = roleDropdownPeerId === peer.browserId;

                    return (
                      <motion.div
                        key={peer.browserId}
                        initial={{ opacity: 0, x: -20 }}
                        animate={{ opacity: 1, x: 0 }}
                        exit={{ opacity: 0, x: 20 }}
                        transition={{ duration: 0.3 }}
                        className="bg-background rounded-2xl px-5 py-4 border border-border shadow-sm"
                      >
                        <div className="flex items-center gap-4">
                          <div
                            className="w-10 h-10 rounded-full flex items-center justify-center text-white text-sm font-bold shrink-0 shadow-inner"
                            style={{ backgroundColor: avatarColor }}
                          >
                            {peer.displayName.charAt(peer.displayName.length - 1)}
                          </div>
                          <div className="flex-1 min-w-0">
                            <span className="text-sm font-bold text-foreground block truncate">{peer.displayName}</span>
                            <span className="text-xs text-muted-foreground block truncate font-mono mt-0.5">{peer.browserId.slice(0, 8)}...</span>
                          </div>
                          <div className="flex flex-col items-end gap-1.5 shrink-0">
                             <div className="flex items-center gap-1.5">
                               <Circle className="w-2 h-2 text-success fill-success animate-pulse" />
                               <span className="text-xs text-muted-foreground font-medium">{durationText}</span>
                             </div>
                             {/* Role selector */}
                             <div className="relative">
                               <button
                                 onClick={() => setRoleDropdownPeerId(isDropdownOpen ? null : peer.browserId)}
                                 className={`flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-bold border transition-all ${roleColors[peerRole] || roleColors.viewer}`}
                               >
                                 {roleIcons[peerRole]}
                                 {peerRole.charAt(0).toUpperCase() + peerRole.slice(1)}
                                 <ChevronDown className={`w-3 h-3 transition-transform ${isDropdownOpen ? 'rotate-180' : ''}`} />
                               </button>
                               <AnimatePresence>
                                 {isDropdownOpen && (
                                   <motion.div
                                     initial={{ opacity: 0, y: -8 }}
                                     animate={{ opacity: 1, y: 0 }}
                                     exit={{ opacity: 0, y: -8 }}
                                     transition={{ duration: 0.15 }}
                                     className="absolute right-0 top-full mt-2 w-40 z-20 bg-popover border border-border rounded-xl overflow-hidden shadow-2xl"
                                   >
                                     {(['viewer', 'contributor', 'manager'] as const).map(role => (
                                       <button
                                         key={role}
                                         onClick={() => {
                                           androidBridge.changePeerRole(peer.browserId, role);
                                           setRoleDropdownPeerId(null);
                                           toast.success(`${peer.displayName} → ${role.charAt(0).toUpperCase() + role.slice(1)}`);
                                         }}
                                         className={`flex items-center gap-3 w-full px-4 py-3 text-xs font-semibold transition-colors hover:bg-muted ${
                                           peerRole === role ? 'text-primary bg-primary/5' : 'text-foreground'
                                         }`}
                                       >
                                         {roleIcons[role]}
                                         <span>{role.charAt(0).toUpperCase() + role.slice(1)}</span>
                                         {peerRole === role && <span className="ml-auto text-primary">✓</span>}
                                       </button>
                                     ))}
                                   </motion.div>
                                 )}
                               </AnimatePresence>
                             </div>
                          </div>
                        </div>
                      </motion.div>
                    );
                  })}
                </div>
              ) : (
                <motion.div
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 1 }}
                >
                  <EmptyState 
                    icon={<Users className="w-8 h-8 opacity-50" />}
                    title="No active sessions"
                    description="Users will appear here when they connect"
                  />
                </motion.div>
              )}
            </AnimatePresence>
          </Card>

          {/* Activity Preview Card */}
          <Card className="bg-card border-border p-6 lg:p-8">
            <div className="flex items-center justify-between mb-6">
              <h3 className="text-sm font-bold text-foreground tracking-wider flex items-center gap-2">
                <Activity className="w-4 h-4 text-success" />
                RECENT ACTIVITY
              </h3>
              <Badge
                variant="outline"
                className={`px-3 py-1 text-[10px] font-bold rounded-full tracking-wider ${
                  activityFeed.length > 0
                    ? 'border-success/50 text-success bg-success/10'
                    : 'border-border text-muted-foreground bg-muted/20'
                }`}
              >
                {activityFeed.length > 0 ? 'LIVE FEED' : 'IDLE'}
              </Badge>
            </div>

            <AnimatePresence mode="popLayout">
              {activityFeed.length > 0 ? (
                <div className="flex flex-col gap-2 max-h-[320px] overflow-y-auto scrollbar-thin pr-1">
                  {activityFeed.slice(0, 10).map((event, i) => {
                    const actionIcons: Record<string, React.ReactNode> = {
                      upload: <Upload className="w-4 h-4 text-primary" />,
                      delete: <Trash2 className="w-4 h-4 text-destructive" />,
                      rename: <Pencil className="w-4 h-4 text-warning" />,
                      create_folder: <FolderPlus className="w-4 h-4 text-success" />,
                      bulk_delete: <Trash2 className="w-4 h-4 text-destructive" />,
                      bulk_move: <FolderOpen className="w-4 h-4 text-highlight" />,
                      role_change: <Shield className="w-4 h-4 text-highlight" />,
                    };
                    const actionLabels: Record<string, string> = {
                      upload: 'uploaded',
                      delete: 'deleted',
                      rename: 'renamed',
                      create_folder: 'created folder',
                      bulk_delete: 'bulk deleted',
                      bulk_move: 'moved',
                      role_change: 'changed role of',
                    };
                    const elapsed = Date.now() - event.timestamp;
                    const secs = Math.floor(elapsed / 1000);
                    const timeText = secs < 60 ? `${secs}s ago` : secs < 3600 ? `${Math.floor(secs / 60)}m ago` : `${Math.floor(secs / 3600)}h ago`;

                    return (
                      <motion.div
                        key={`${event.timestamp}-${i}`}
                        initial={{ opacity: 0, y: -10 }}
                        animate={{ opacity: 1, y: 0 }}
                        exit={{ opacity: 0 }}
                        transition={{ duration: 0.2, delay: i * 0.03 }}
                        className="flex items-center gap-4 bg-background rounded-xl px-4 py-3 border border-border hover:border-muted transition-colors"
                      >
                        <div className="w-10 h-10 rounded-xl bg-muted/30 flex items-center justify-center shrink-0 border border-border/50">
                          {actionIcons[event.action] || <Activity className="w-4 h-4 text-muted-foreground" />}
                        </div>
                        <div className="flex-1 min-w-0">
                          <div className="text-sm text-foreground truncate">
                            <span className="font-bold">{event.actor}</span>
                            {' '}<span className="text-muted-foreground">{actionLabels[event.action] || event.action}</span>{' '}
                            <span className="text-primary font-semibold">{event.fileName}</span>
                          </div>
                          {event.details && (
                            <span className="text-xs text-muted-foreground block truncate mt-0.5">{event.details}</span>
                          )}
                        </div>
                        <span className="text-xs text-muted-foreground font-semibold shrink-0 bg-muted/20 px-2 py-1 rounded-md">{timeText}</span>
                      </motion.div>
                    );
                  })}
                </div>
              ) : (
                <motion.div
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 1 }}
                >
                  <EmptyState 
                    icon={<Activity className="w-8 h-8 opacity-50" />}
                    title="No recent activity"
                    description="File operations will appear here in real-time"
                  />
                </motion.div>
              )}
            </AnimatePresence>
          </Card>

        </div>
      </div>

      <ShareQRDialog
        open={showShareQR}
        onClose={() => setShowShareQR(false)}
        relayBaseUrl={appState?.node?.relayBaseUrl || ""}
        shareCode={shareCode}
        lanUrl={appState?.node?.lanUrl}
        tunnelConnected={appState?.node?.tunnelStatus === 'Connected'}
      />

    </div>
  );
}
