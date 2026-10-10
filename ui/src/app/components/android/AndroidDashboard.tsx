import React, { useState, useEffect } from "react";
import { motion } from "motion/react";
import { Power, QrCode, Server, HardDrive, Wifi, Activity, Link as LinkIcon, Settings2, Users } from "lucide-react";
import { Button } from "../ui/button";

// ─── Bridge Types & Helpers ───────────────────────────────────────────────────

interface NodeState {
  shareCode?: string;
  relayBaseUrl?: string;
  publicUrl?: string;
  lanUrl?: string;
  isRunning?: boolean;
  tunnelConnected?: boolean;
  tunnelStatus?: string;
  folderName?: string;
  health?: { cpu: string; memory: string; ping: string; io: string };
  connectedPeers?: Array<{ browserId: string; displayName: string; connectedAt: number; role?: string }>;
  guestAccessEnabled?: boolean;
}

interface StorageState {
  usedBytes?: number;
  totalBytes?: number;
  freeBytes?: number;
}

const bridge = (window as any).Android;
function callBridge(method: string, ...args: unknown[]) {
  if (bridge && typeof bridge[method] === "function") {
    return bridge[method](...args);
  }
  return null;
}

function fmtBytes(bytes?: number): string {
  if (bytes === undefined || !Number.isFinite(bytes)) return "Not available";
  if (bytes === 0) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let v = bytes;
  let i = 0;
  while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
  return `${v.toFixed(1)} ${units[i]}`;
}

// ─── Component ───────────────────────────────────────────────────────────────

export function AndroidDashboard() {
  const [node, setNode] = useState<NodeState>({});
  const [storage, setStorage] = useState<StorageState>({});

  useEffect(() => {
    // Initial fetch. The bridge remains the source of truth; this screen does
    // not manufacture a successful server/storage state while it is loading.
    try {
      const st = callBridge("getNodeState");
      if (st) setNode(JSON.parse(st));
      const s = callBridge("getStorageState");
      if (s) setStorage(JSON.parse(s));
    } catch (e) {
      console.warn("Error parsing bridge state", e);
    }

    // Poll the bridge for UI updates.
    const interval = setInterval(() => {
      try {
        const st = callBridge("getNodeState");
        if (st) setNode(JSON.parse(st));
        const s = callBridge("getStorageState");
        if (s) setStorage(JSON.parse(s));
      } catch (e) {}
    }, 1000);
    return () => clearInterval(interval);
  }, []);

  const handleToggleServer = () => {
    if (node.isRunning) {
      callBridge("stopServer");
    } else {
      callBridge("startServer");
    }
  };

  const storageKnown = typeof storage.totalBytes === "number" && Number.isFinite(storage.totalBytes) && typeof storage.usedBytes === "number" && Number.isFinite(storage.usedBytes) && storage.totalBytes > 0;
  const storagePercentage = storageKnown ? Math.min(100, Math.max(0, ((storage.usedBytes || 0) / (storage.totalBytes || 1)) * 100)) : 0;

  return (
    <div className="min-h-screen bg-background pb-32 overflow-y-auto">
      {/* Top Header Background */}
      <div className="absolute top-0 left-0 right-0 h-64 bg-gradient-to-b from-primary/10 to-transparent pointer-events-none" />

      {/* Main Content */}
      <div className="px-5 pt-12 pb-6 space-y-6 relative z-10 max-w-lg mx-auto">
        
        {/* Header Section */}
        <header className="flex justify-between items-center mb-8">
          <div>
            <h1 className="text-3xl font-extrabold tracking-tight text-foreground">Dashboard</h1>
            <p className="text-muted-foreground font-medium flex items-center gap-2 mt-1">
              <span className={`w-2 h-2 rounded-full ${node.isRunning ? "bg-success animate-pulse" : "bg-muted-foreground"}`} />
              {node.isRunning ? "Node Online" : "Node Offline"}
            </p>
          </div>
          <Button 
            variant="ghost" 
            className="w-12 h-12 rounded-full glass-panel backdrop-blur-md border border-white/10 p-0 flex items-center justify-center"
            onClick={() => window.location.hash = "#/settings"}
          >
            <Settings2 className="w-6 h-6 text-foreground" />
          </Button>
        </header>

        {/* Server Status Card */}
        <motion.div 
          initial={{ opacity: 0, y: 10 }}
          animate={{ opacity: 1, y: 0 }}
          className="glass-panel backdrop-blur-xl border border-white/10 dark:border-white/5 rounded-3xl p-6 shadow-xl relative overflow-hidden"
        >
          <div className="absolute top-0 right-0 p-6 pointer-events-none">
            <Server className={`w-24 h-24 ${node.isRunning ? "text-primary/10" : "text-muted-foreground/10"}`} />
          </div>

          <div className="relative z-10 flex flex-col gap-6">
            <div>
              <h2 className="text-lg font-semibold text-muted-foreground">Server Engine</h2>
              <div className="text-2xl font-bold mt-1 text-foreground">
                {node.isRunning ? "Running" : "Stopped"}
              </div>
            </div>

            <Button 
              onClick={handleToggleServer}
              className={`w-full h-14 rounded-2xl text-lg font-bold shadow-lg transition-all duration-300 ${
                node.isRunning 
                  ? "bg-destructive/10 text-destructive hover:bg-destructive/20 shadow-none border border-destructive/20" 
                  : "bg-primary text-primary-foreground hover:bg-primary/90 shadow-primary/20"
              }`}
            >
              <Power className="w-5 h-5 mr-2" />
              {node.isRunning ? "Stop Node" : "Start Node"}
            </Button>
          </div>
        </motion.div>

        {/* Quick Actions (QR & Share) */}
        {node.isRunning && (
          <motion.div 
            initial={{ opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            className="grid grid-cols-2 gap-4"
          >
            <Button 
              variant="outline" 
              className="h-20 rounded-2xl glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 shadow-md flex flex-col gap-2 bg-background/50 hover:bg-accent/10 hover:border-accent/30 transition-all"
              onClick={() => callBridge("showQRDialog")}
            >
              <QrCode className="w-6 h-6 text-foreground" />
              <span className="font-semibold">Show QR</span>
            </Button>
            
            <Button 
              variant="outline" 
              className="h-20 rounded-2xl glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 shadow-md flex flex-col gap-2 bg-background/50 hover:bg-success/10 hover:border-success/30 transition-all"
              onClick={() => callBridge("shareUrl", node.publicUrl)}
            >
              <LinkIcon className="w-6 h-6 text-foreground" />
              <span className="font-semibold">Share Link</span>
            </Button>
          </motion.div>
        )}

        {/* Storage Card */}
        <motion.div 
          initial={{ opacity: 0, y: 10 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.1 }}
          className="glass-panel backdrop-blur-xl border border-white/10 dark:border-white/5 rounded-3xl p-6 shadow-lg"
        >
          <div className="flex justify-between items-center mb-4">
            <h3 className="text-lg font-semibold flex items-center gap-2">
              <HardDrive className="w-5 h-5 text-accent" />
              Storage Status
            </h3>
            <span className="text-sm font-medium text-muted-foreground">
              {node.folderName || "Storage not selected"}
            </span>
          </div>

          <div className="h-3 w-full bg-muted/50 rounded-full overflow-hidden mb-3 shadow-inner">
            <motion.div 
              className="h-full bg-accent rounded-full"
              initial={{ width: 0 }}
              animate={{ width: storageKnown ? `${storagePercentage}%` : "0%" }}
              transition={{ duration: 1, ease: "easeOut" }}
            />
          </div>

          <div className="flex justify-between text-sm font-medium">
            <span className="text-foreground">{fmtBytes(storage.usedBytes)} used</span>
            <span className="text-muted-foreground">{fmtBytes(storage.freeBytes)} free</span>
          </div>
        </motion.div>

        {/* Network & Peers Row */}
        <div className="grid grid-cols-2 gap-4">
          <motion.div 
            initial={{ opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: 0.2 }}
            className="glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 rounded-3xl p-5 flex flex-col justify-between shadow-lg h-32"
          >
            <div className="flex items-center gap-2 text-muted-foreground font-medium text-sm">
              <Wifi className="w-4 h-4" /> Network
            </div>
            <div>
              <div className="text-xl font-bold text-foreground">
                {node.health?.ping || "Not measured"}
              </div>
              <div className="text-xs text-muted-foreground font-medium mt-1">Latency</div>
            </div>
          </motion.div>

          <motion.div 
            initial={{ opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: 0.3 }}
            className="glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 rounded-3xl p-5 flex flex-col justify-between shadow-lg h-32"
          >
            <div className="flex items-center gap-2 text-muted-foreground font-medium text-sm">
              <Users className="w-4 h-4" /> Active Peers
            </div>
            <div>
              <div className="text-2xl font-bold text-foreground">
                {node.connectedPeers ? node.connectedPeers.length : "Not available"}
              </div>
              <div className="text-xs text-muted-foreground font-medium mt-1">Current count</div>
            </div>
          </motion.div>
        </div>

      </div>

      {/* FAB (Floating Action Button) - Bottom Right over Nav */}
      <div className="fixed bottom-24 right-6 z-50">
        <Button 
          className="w-14 h-14 rounded-full bg-primary text-primary-foreground shadow-[0_4px_20px_rgba(var(--primary),0.4)] flex items-center justify-center hover:scale-105 transition-transform"
          onClick={() => window.location.hash = "#/browser"}
        >
          <Activity className="w-6 h-6" />
        </Button>
      </div>

    </div>
  );
}

export default AndroidDashboard;
