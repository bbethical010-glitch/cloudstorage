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
  ShieldAlert
} from "lucide-react";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Badge } from "../ui/badge";
import { Switch } from "../ui/switch";
import { useContext, useState } from "react";
import { toast } from "sonner";
import { AppStateContext, ActivityFeedContext, ActivityEvent } from "../../contexts";
import { androidBridge } from "../../bridge";
import { ShareQRDialog } from "./ShareQRDialog";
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

  const handleToggleNode = () => {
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
       androidBridge.showNotification("Access Control", isOnline ? "Access Stopped natively" : "Access Started independently");
    }
  };

  const shareCode = appState?.node?.shareCode || "----";

  return (
    <div className="min-h-screen bg-[#0B1220] text-[#E5E7EB] pb-24 font-sans selection:bg-[#2563EB]/30">
      <div className="max-w-3xl mx-auto w-full">
        {/* Top Card: Node Controller */}
        <div className="px-6 pt-10 pb-6">
          <Card className="bg-[#111827] border-[#1F2937] p-8 flex flex-col items-center text-center">
            
            {/* Backup Disclosure */}
            {!hasAcceptedBackup && !isOnline && (
              <div className="mb-6 p-4 bg-orange-500/10 border border-orange-500/20 rounded-xl max-w-sm text-left">
                <p className="text-xs text-orange-200 mb-3">
                  <strong className="text-orange-400 block mb-1">Backup Disclosure</strong>
                  PEER does not create backup copies of your files. Your files remain on your device. We recommend keeping a separate backup of important data.
                </p>
                <label className="flex items-center gap-2 cursor-pointer">
                  <input 
                    type="checkbox" 
                    className="w-4 h-4 rounded border-[#1F2937] bg-[#0B1220] text-[#2563EB] focus:ring-[#2563EB] focus:ring-offset-0"
                    checked={hasAcceptedBackup}
                    onChange={(e) => {
                      setHasAcceptedBackup(e.target.checked);
                      if (e.target.checked) {
                        localStorage.setItem('hasAcceptedBackup', 'true');
                      }
                    }}
                  />
                  <span className="text-xs font-medium text-[#E5E7EB]">I understand</span>
                </label>
              </div>
            )}

            <div className="node-switch-container mb-8">
              <input 
                type="checkbox" 
                id="checkbox"
                checked={isOnline}
                onChange={handleToggleNode}
              />
              <label htmlFor="checkbox" className="switch">
                {isOnline ? (
                  <Server className="w-5 h-5 text-white" />
                ) : (
                  <Power className="w-5 h-5 text-white" />
                )}
                <span>{isOnline ? "Ready for Access" : "Start Access"}</span>
              </label>
            </div>

            <div className="flex flex-col items-center gap-2 w-full max-w-md mx-auto">
              <span className="text-[10px] font-bold text-[#9CA3AF] uppercase tracking-[0.2em]">
                {isOnline ? "STATUS: ACTIVE" : "STATUS: OFFLINE"}
              </span>
              <h2 className="text-2xl font-bold text-white tracking-tight">
                {folderName || "No Storage"} • {displayStorageTotalGB} GB
              </h2>
              <span className="text-[10px] font-bold text-[#9CA3AF] uppercase tracking-[0.2em]">
                {isOnline ? "Access Active" : "Ready to Start"}
              </span>
            </div>

            <div className="mt-8 grid grid-cols-2 gap-4 w-full max-w-md mx-auto">
              <Button 
                onClick={() => {
                  if (!isOnline) {
                    toast.error("Start access first.");
                    return;
                  }
                  setShowShareQR(true);
                }} 
                variant="outline"
                className={`w-full border-transparent rounded-2xl h-12 text-[13px] font-medium flex gap-2 justify-start px-4 transition-colors truncate ${isOnline ? 'bg-[#1F2937]/80 hover:bg-[#1F2937] text-white' : 'bg-[#111827] opacity-60 text-[#6B7280]'}`}
              >
                <QrCode className={`w-4 h-4 shrink-0 ${isOnline ? 'text-[#A855F7]' : 'text-[#4B5563]'}`} />
                <span className="truncate">Share & QR</span>
              </Button>
              <Button 
                onClick={() => {
                  const url = appState?.node?.publicUrl || `https://${appState?.node?.relayBaseUrl}/node/${shareCode}`;
                  androidBridge.copyToClipboard(url, "Link Copied");
                }} 
                variant="outline"
                className="w-full bg-[#1F2937]/50 hover:bg-[#1F2937] border-transparent rounded-2xl h-12 text-[13px] font-medium flex justify-center gap-2 text-white transition-colors"
              >
                <Link2 className="w-4 h-4 text-[#2563EB]" />
                Copy Link
              </Button>
            </div>
          </Card>
        </div>

        <div className="px-6 flex flex-col gap-6 max-w-2xl mx-auto">
          {/* Connected Storage Card */}
          <Card className="bg-[#111827] border-[#1F2937] p-6 lg:p-8">
            <div className="flex items-center justify-between mb-8">
              <h3 className="text-[11px] font-bold text-[#9CA3AF] uppercase tracking-wider">Connected Storage</h3>
              <Badge variant="outline" className="px-2 py-0.5 text-[9px] font-bold border-[#059669] text-[#10B981] bg-[#059669]/10 rounded-full tracking-wider">
                READY
              </Badge>
            </div>
            
            <div className="flex items-center gap-6">
               <div className="relative w-20 h-20 md:w-32 md:h-32 max-w-72 max-h-72 flex items-center justify-center shrink-0 mx-auto">
                 <svg className="w-full h-full -rotate-90">
                  <circle cx="40" cy="40" r="34" fill="transparent" stroke="#1F2937" strokeWidth="6" />
                  <motion.circle
                    cx="40" cy="40" r="34" fill="transparent" stroke="#2563EB" strokeWidth="6"
                    strokeDasharray={213.6}
                    initial={{ strokeDashoffset: 213.6 }}
                    animate={{ strokeDashoffset: 213.6 * (1 - displayUsagePercent / 100) }}
                    transition={{ duration: 1.5, ease: "easeOut" }}
                    strokeLinecap="round"
                  />
                </svg>
                <div className="absolute inset-0 flex items-center justify-center">
                  <span className="text-xs font-bold text-white">{Math.round(displayUsagePercent)}%</span>
                </div>
              </div>
              
              <div className="flex-1 min-w-0 flex flex-col items-start">
                <div className="flex items-baseline gap-2 shrink-0">
                  <span className="text-2xl font-bold text-white tracking-tight">{displayStorageUsedGB} GB</span>
                  <span className="text-xs font-medium text-[#9CA3AF]">/ {displayStorageTotalGB} GB</span>
                </div>
                <div className="text-[11px] font-bold text-[#10B981] mt-1 mb-3">
                  {displayStorageFreeGB} GB FREE
                </div>
                <Button onClick={() => androidBridge.selectFolder()} variant="outline" className="w-full bg-[#0B1220]/50 hover:bg-[#0B1220] border-[#1F2937] rounded-full h-9 text-xs font-medium flex justify-between px-4 transition-colors">
                  <div className="flex items-center gap-2 truncate">
                    <FolderOpen className="w-4 h-4 text-[#2563EB]" />
                    <span className="truncate text-white">{folderName || "Select Folder"}</span>
                  </div>
                  <span className="text-[#6B7280] ml-2">&gt;</span>
                </Button>
              </div>
            </div>
          </Card>

          {/* Remote Access Card */}
          <Card className="bg-[#111827] border-[#1F2937] p-6 lg:p-8">
            <div className="flex items-start justify-between">
              <div>
                <h3 className="text-[13px] font-bold text-white tracking-wider flex items-center gap-2">
                  <Link2 className="w-4 h-4 text-[#A855F7]" />
                  REMOTE TUNNEL
                </h3>
                <p className="text-[11px] text-[#9CA3AF] mt-1">Enable secure access from anywhere.</p>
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
                  className="overflow-hidden mt-4 border-t border-[#1F2937] pt-4"
                >
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                      <div className="w-2 h-2 rounded-full bg-[#10B981] animate-pulse" />
                      <span className="text-xs text-[#10B981] font-bold">Tunnel Active</span>
                    </div>
                    <Button 
                      onClick={() => setShowShareQR(true)}
                      variant="ghost"
                      className="h-8 px-3 rounded-lg text-[11px] font-bold text-[#A855F7] hover:bg-[#A855F7]/10"
                    >
                      <QrCode className="w-3.5 h-3.5 mr-1.5" /> View QR & Links
                    </Button>
                  </div>
                  <p className="text-[10px] font-mono text-[#6B7280] mt-2 break-all bg-[#0B1220] py-2 px-3 rounded-lg border border-[#1F2937]">
                    {appState?.node?.publicUrl || `https://${appState?.node?.relayBaseUrl}/node/${shareCode}`}
                  </p>
                </motion.div>
              )}
            </AnimatePresence>
          </Card>

          {/* Connected Users Card */}
          <Card className="bg-[#111827] border-[#1F2937] p-6 lg:p-8">
            <div className="flex items-center justify-between mb-4">
              <h3 className="text-[13px] font-bold text-white tracking-wider flex items-center gap-2">
                <Users className="w-4 h-4 text-[#3B82F6]" />
                CONNECTED USERS
              </h3>
              <Badge 
                variant="outline" 
                className={`px-2 py-0.5 text-[9px] font-bold rounded-full tracking-wider ${
                  (appState?.node?.connectedPeers?.length || 0) > 0
                    ? 'border-[#3B82F6] text-[#60A5FA] bg-[#3B82F6]/10'
                    : 'border-[#374151] text-[#6B7280] bg-[#1F2937]/50'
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
                <div className="flex flex-col gap-2">
                  {appState?.node?.connectedPeers?.map((peer, index) => {
                    const colors = ['#3B82F6', '#A855F7', '#10B981', '#F59E0B', '#EF4444', '#EC4899'];
                    const avatarColor = colors[index % colors.length];
                    const connectedMs = Date.now() - peer.connectedAt;
                    const connectedMin = Math.floor(connectedMs / 60000);
                    const durationText = connectedMin < 1 ? 'Just now' : connectedMin < 60 ? `${connectedMin}m ago` : `${Math.floor(connectedMin / 60)}h ago`;

                    const roleColors: Record<string, string> = {
                      viewer: 'border-[#6B7280] text-[#9CA3AF] bg-[#374151]/30',
                      contributor: 'border-[#3B82F6] text-[#60A5FA] bg-[#3B82F6]/10',
                      manager: 'border-[#A855F7] text-[#C084FC] bg-[#A855F7]/10',
                      admin: 'border-[#10B981] text-[#34D399] bg-[#10B981]/10',
                    };
                    const roleIcons: Record<string, React.ReactNode> = {
                      viewer: <Shield className="w-3 h-3" />,
                      contributor: <ShieldCheck className="w-3 h-3" />,
                      manager: <ShieldAlert className="w-3 h-3" />,
                      admin: <ShieldCheck className="w-3 h-3" />,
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
                        className="bg-[#0B1220] rounded-2xl px-4 py-3 border border-[#1F2937]"
                      >
                        <div className="flex items-center gap-3">
                          <div
                            className="w-8 h-8 rounded-full flex items-center justify-center text-white text-xs font-bold shrink-0"
                            style={{ backgroundColor: avatarColor }}
                          >
                            {peer.displayName.charAt(peer.displayName.length - 1)}
                          </div>
                          <div className="flex-1 min-w-0">
                            <span className="text-xs font-bold text-white block truncate">{peer.displayName}</span>
                            <span className="text-[10px] text-[#6B7280] block truncate">{peer.browserId.slice(0, 8)}...</span>
                          </div>
                          <div className="flex items-center gap-1.5 shrink-0">
                            <Circle className="w-2 h-2 text-[#10B981] fill-[#10B981]" />
                            <span className="text-[10px] text-[#9CA3AF] font-medium">{durationText}</span>
                          </div>
                        </div>
                        {/* Role selector */}
                        <div className="mt-2 relative">
                          <button
                            onClick={() => setRoleDropdownPeerId(isDropdownOpen ? null : peer.browserId)}
                            className={`flex items-center gap-1.5 px-2.5 py-1 rounded-full text-[10px] font-bold border transition-all ${roleColors[peerRole] || roleColors.viewer}`}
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
                                className="absolute left-0 top-full mt-1 z-20 bg-[#1F2937] border border-[#374151] rounded-xl overflow-hidden shadow-xl"
                              >
                                {(['viewer', 'contributor', 'manager'] as const).map(role => (
                                  <button
                                    key={role}
                                    onClick={() => {
                                      androidBridge.changePeerRole(peer.browserId, role);
                                      setRoleDropdownPeerId(null);
                                      toast.success(`${peer.displayName} → ${role.charAt(0).toUpperCase() + role.slice(1)}`);
                                    }}
                                    className={`flex items-center gap-2 w-full px-4 py-2 text-[11px] font-medium transition-colors hover:bg-[#374151] ${
                                      peerRole === role ? 'text-[#3B82F6] bg-[#3B82F6]/5' : 'text-[#E5E7EB]'
                                    }`}
                                  >
                                    {roleIcons[role]}
                                    <span>{role.charAt(0).toUpperCase() + role.slice(1)}</span>
                                    {peerRole === role && <span className="ml-auto text-[#3B82F6]">✓</span>}
                                  </button>
                                ))}
                              </motion.div>
                            )}
                          </AnimatePresence>
                        </div>
                      </motion.div>
                    );
                  })}
                </div>
              ) : (
                <motion.div
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 1 }}
                  className="flex flex-col items-center py-4 gap-2"
                >
                  <Users className="w-8 h-8 text-[#374151]" />
                  <span className="text-[11px] text-[#6B7280] font-medium">No active connections</span>
                  <span className="text-[10px] text-[#4B5563]">Users will appear here when they connect</span>
                </motion.div>
              )}
            </AnimatePresence>
          </Card>

          {/* Activity Feed Card */}
          <Card className="bg-[#111827] border-[#1F2937] p-6 lg:p-8">
            <div className="flex items-center justify-between mb-4">
              <h3 className="text-[13px] font-bold text-white tracking-wider flex items-center gap-2">
                <Activity className="w-4 h-4 text-[#10B981]" />
                ACTIVITY FEED
              </h3>
              <Badge
                variant="outline"
                className={`px-2 py-0.5 text-[9px] font-bold rounded-full tracking-wider ${
                  activityFeed.length > 0
                    ? 'border-[#10B981] text-[#34D399] bg-[#10B981]/10'
                    : 'border-[#374151] text-[#6B7280] bg-[#1F2937]/50'
                }`}
              >
                {activityFeed.length > 0 ? 'LIVE' : 'IDLE'}
              </Badge>
            </div>

            <AnimatePresence mode="popLayout">
              {activityFeed.length > 0 ? (
                <div className="flex flex-col gap-1.5 max-h-[280px] overflow-y-auto scrollbar-thin">
                  {activityFeed.slice(0, 10).map((event, i) => {
                    const actionIcons: Record<string, React.ReactNode> = {
                      upload: <Upload className="w-3.5 h-3.5 text-[#3B82F6]" />,
                      delete: <Trash2 className="w-3.5 h-3.5 text-[#EF4444]" />,
                      rename: <Pencil className="w-3.5 h-3.5 text-[#F59E0B]" />,
                      create_folder: <FolderPlus className="w-3.5 h-3.5 text-[#10B981]" />,
                      bulk_delete: <Trash2 className="w-3.5 h-3.5 text-[#EF4444]" />,
                      bulk_move: <FolderOpen className="w-3.5 h-3.5 text-[#A855F7]" />,
                      role_change: <Shield className="w-3.5 h-3.5 text-[#EC4899]" />,
                    };
                    const actionLabels: Record<string, string> = {
                      upload: 'uploaded',
                      delete: 'deleted',
                      rename: 'renamed',
                      create_folder: 'created',
                      bulk_delete: 'bulk deleted',
                      bulk_move: 'moved',
                      role_change: 'role changed',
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
                        className="flex items-center gap-3 bg-[#0B1220] rounded-xl px-3 py-2.5 border border-[#1F2937]"
                      >
                        <div className="w-7 h-7 rounded-lg bg-[#1F2937] flex items-center justify-center shrink-0">
                          {actionIcons[event.action] || <Activity className="w-3.5 h-3.5 text-[#6B7280]" />}
                        </div>
                        <div className="flex-1 min-w-0">
                          <div className="text-[11px] text-[#E5E7EB] truncate">
                            <span className="font-bold text-white">{event.actor}</span>
                            {' '}{actionLabels[event.action] || event.action}{' '}
                            <span className="text-[#60A5FA] font-medium">{event.fileName}</span>
                          </div>
                          {event.details && (
                            <span className="text-[9px] text-[#6B7280] block truncate">{event.details}</span>
                          )}
                        </div>
                        <span className="text-[9px] text-[#4B5563] font-medium shrink-0">{timeText}</span>
                      </motion.div>
                    );
                  })}
                </div>
              ) : (
                <motion.div
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 1 }}
                  className="flex flex-col items-center py-4 gap-2"
                >
                  <Activity className="w-8 h-8 text-[#374151]" />
                  <span className="text-[11px] text-[#6B7280] font-medium">No activity yet</span>
                  <span className="text-[10px] text-[#4B5563]">File operations will appear here in real-time</span>
                </motion.div>
              )}
            </AnimatePresence>
          </Card>




          {/* Fourth Section: System Info */}
          <div className="mt-2">
            <h3 className="text-[11px] font-bold text-[#9CA3AF] uppercase tracking-widest mb-4">System Information</h3>
            <Card className="bg-[#111827] border-[#1F2937] p-5 flex items-center gap-4 rounded-3xl">
              <div className={`w-12 h-12 rounded-2xl flex items-center justify-center shrink-0 ${isOnline ? 'bg-[#059669]/10' : 'bg-red-500/10'}`}>
                <svg className={`w-6 h-6 ${isOnline ? 'text-[#10B981]' : 'text-red-500'}`} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <polyline points="22 12 18 12 15 21 9 3 6 12 2 12"></polyline>
                </svg>
              </div>
              <div className="flex-1 min-w-0">
                <div className="flex justify-between items-center mb-0.5">
                  <span className="text-[15px] font-bold text-white">{isOnline ? "Ready for Access" : "Access Unavailable"}</span>
                  <span className="text-[9px] font-bold text-[#6B7280] uppercase tracking-wider">Just Now</span>
                </div>
                <span className="text-xs text-[#9CA3AF] truncate block">
                  {isOnline ? "Device is actively accessible." : "Access is currently unavailable."}
                </span>
              </div>
            </Card>
          </div>
        </div>
      </div>

      {/* Share QR Dialog */}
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
