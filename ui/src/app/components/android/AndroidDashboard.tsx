/**
 * AndroidDashboard.tsx — Testing Harness (Glassmorphism Minimal UI)
 *
 * Restyled with Tailwind CSS and glassmorphism.
 * Every feature is exposed. Every state is visible. Every action is triggerable.
 */

import React, { useState, useEffect, useRef } from "react";
import { Button } from "../ui/button";

// ─── Types ────────────────────────────────────────────────────────────────────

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

interface TransferItem {
  state: string;
  fileName?: string;
  progressPercent?: number;
  bytesWritten?: number;
  totalBytes?: number;
  speedBps?: number;
  activeCount?: number;
}

interface ActivityEvent {
  action: string;
  fileName: string;
  actor: string;
  timestamp: number;
  details: string;
}

interface PeerEvent {
  type: "joined" | "left";
  browserId: string;
  displayName: string;
}

// ─── Android Bridge ───────────────────────────────────────────────────────────

const bridge = (window as any).Android;

function callBridge(method: string, ...args: unknown[]) {
  if (bridge && typeof bridge[method] === "function") {
    return bridge[method](...args);
  }
  console.warn(`[Bridge] Android.${method} not available`);
  return null;
}

// ─── Helpers ──────────────────────────────────────────────────────────────────

function fmtBytes(bytes?: number): string {
  if (!bytes || bytes === 0) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let v = bytes;
  let i = 0;
  while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
  return `${v.toFixed(1)} ${units[i]}`;
}

function fmtTime(ms?: number): string {
  if (!ms) return "—";
  return new Date(ms).toLocaleTimeString();
}

function truncate(s: string, n = 8): string {
  return s.length > n ? s.slice(0, n) + "…" : s;
}

// ─── Main Component ───────────────────────────────────────────────────────────

export function AndroidDashboard() {
  const [node, setNode] = useState<NodeState>({});
  const [storage, setStorage] = useState<StorageState>({});
  const [transfer, setTransfer] = useState<TransferItem | null>(null);
  const [activityLog, setActivityLog] = useState<ActivityEvent[]>([]);
  const [peerLog, setPeerLog] = useState<string[]>([]);
  const [relayUrlInput, setRelayUrlInput] = useState("");
  const [debugJson, setDebugJson] = useState("");
  const [tunnelEnabled, setTunnelEnabled] = useState(false);
  const logEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    (window as any).updateWebState = (rawJson: string) => {
      try {
        const parsed = JSON.parse(rawJson);
        if (parsed.node) setNode(parsed.node);
        if (parsed.storage) setStorage(parsed.storage);
        if (parsed.node?.tunnelConnected !== undefined) {
          setTunnelEnabled(parsed.node.tunnelConnected);
        }
      } catch (e) {
        console.error("[updateWebState] parse error", e);
      }
    };

    (window as any).onTransferProgress = (rawJson: string) => {
      try {
        const t = JSON.parse(rawJson) as TransferItem;
        setTransfer(t.state === "idle" ? null : t);
      } catch {}
    };

    (window as any).onActivityEvent = (rawJson: string) => {
      try {
        const ev = JSON.parse(rawJson) as ActivityEvent;
        setActivityLog((prev) => [ev, ...prev].slice(0, 50));
      } catch {}
    };

    (window as any).onPeerEvent = (rawJson: string) => {
      try {
        const ev = JSON.parse(rawJson) as PeerEvent;
        const line = `${ev.type === "joined" ? "+" : "-"} ${ev.displayName} (${truncate(ev.browserId)}) @ ${new Date().toLocaleTimeString()}`;
        setPeerLog((prev) => [line, ...prev].slice(0, 30));
      } catch {}
    };

    (window as any).onPeersUpdated = (rawJson: string) => {
      try {
        const peers = JSON.parse(rawJson);
        if (Array.isArray(peers)) {
          setNode((prev: any) => prev ? { ...prev, connectedPeers: peers } : prev);
        }
      } catch {}
    };

    try {
      const raw = callBridge("getInitialState");
      if (raw) {
        const parsed = JSON.parse(raw);
        if (parsed.node) setNode(parsed.node);
        if (parsed.storage) setStorage(parsed.storage);
        if (parsed.node?.tunnelConnected !== undefined) {
          setTunnelEnabled(parsed.node.tunnelConnected);
        }
      }
    } catch {}

    return () => {
      delete (window as any).updateWebState;
      delete (window as any).onTransferProgress;
      delete (window as any).onActivityEvent;
      delete (window as any).onPeerEvent;
      delete (window as any).onPeersUpdated;
    };
  }, []);

  useEffect(() => {
    logEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [activityLog]);

  const isRunning = !!node.isRunning;
  const serverStatus = isRunning ? "ONLINE" : "OFFLINE";
  const nodeId = node.shareCode || "—";
  const relayUrl = node.publicUrl || "";
  const lanUrl = node.lanUrl || "";
  const tunnelStatus = node.tunnelConnected ? "ACTIVE" : "DISCONNECTED";
  const peers = node.connectedPeers || [];
  const usedPct = storage.totalBytes && storage.totalBytes > 0
    ? Math.round(((storage.usedBytes || 0) / storage.totalBytes) * 100)
    : 0;

  const handleToggleNode = () => callBridge("toggleNode");
  const handleSelectFolder = () => callBridge("selectFolder");
  const handleCopy = (text: string, label = "Copied") => callBridge("copyToClipboard", text, label);
  const handleShareUrl = (url: string) => callBridge("shareLink", url);
  const handleUpdateRelay = () => {
    if (relayUrlInput.trim()) callBridge("updateRelayBaseUrl", relayUrlInput.trim());
  };
  const handleForceReconnect = () => {
    callBridge("toggleNode");
    setTimeout(() => callBridge("toggleNode"), 1500);
  };
  const handleDumpState = () => {
    const dump = JSON.stringify({ node, storage, transfer, peers }, null, 2);
    setDebugJson(dump);
  };
  const handleTestUpload = () => callBridge("shareInvite");
  const handleScanQR = () => callBridge("scanQRCode");
  const handleScanDoc = () => callBridge("scanDocument");
  const handleResetPassword = () => callBridge("resetNodePassword");
  const handleToggleGuest = () => callBridge("toggleGuestAccess", !node.guestAccessEnabled);
  const handleBatterySettings = () => callBridge("openBatterySettings");

  return (
    <div className="min-h-screen bg-background p-4 md:p-8 space-y-6 max-w-4xl mx-auto">
      <h1 className="text-3xl font-bold tracking-tight text-primary mb-8">
        Easy Storage
      </h1>

      {/* ── Section 1: Server Control ─────────────────────────────────────── */}
      <div className="glass-panel p-6 space-y-4">
        <h2 className="text-xl font-semibold border-b pb-2">1. Server Control</h2>
        <div className={`text-4xl font-mono font-bold ${isRunning ? "text-green-600" : "text-red-600"}`}>
          {serverStatus}
        </div>
        <div className="flex items-center gap-4">
          <Button onClick={handleToggleNode} variant={isRunning ? "destructive" : "default"}>
            {isRunning ? "Stop Server" : "Start Server"}
          </Button>
        </div>
        <div className="flex items-center gap-2 mt-4 text-sm">
          <span className="font-medium text-muted-foreground w-20">Node ID:</span>
          <code className="bg-secondary px-2 py-1 rounded">{nodeId}</code>
          <Button variant="outline" size="sm" onClick={() => handleCopy(nodeId)}>Copy</Button>
        </div>
        <div className="flex items-center gap-2 text-sm">
          <span className="font-medium text-muted-foreground w-20">Tunnel:</span>
          <span className={`font-mono ${node.tunnelConnected ? "text-green-600" : "text-red-600"}`}>
            {tunnelStatus}
          </span>
        </div>
        {node.health && (
          <div className="text-xs text-muted-foreground font-mono mt-2 bg-secondary p-2 rounded">
            CPU: {node.health.cpu} | MEM: {node.health.memory} | PING: {node.health.ping} | I/O: {node.health.io}
          </div>
        )}
      </div>

      {/* ── Section 2: Storage ────────────────────────────────────────────── */}
      <div className="glass-panel p-6 space-y-4">
        <h2 className="text-xl font-semibold border-b pb-2">2. Storage</h2>
        <div className="flex items-center gap-2 text-sm">
          <span className="font-medium text-muted-foreground w-20">Folder:</span>
          <code className="bg-secondary px-2 py-1 rounded flex-1">{node.folderName || "(none selected)"}</code>
        </div>
        <div>
          <Button variant="outline" onClick={handleSelectFolder}>Select Storage Folder</Button>
        </div>
        <div className="grid grid-cols-2 md:grid-cols-4 gap-4 mt-4 font-mono text-sm bg-secondary p-4 rounded">
          <div><span className="text-muted-foreground block">Used</span>{fmtBytes(storage.usedBytes)}</div>
          <div><span className="text-muted-foreground block">Total</span>{fmtBytes(storage.totalBytes)}</div>
          <div><span className="text-muted-foreground block">Free</span>{fmtBytes(storage.freeBytes)}</div>
          <div><span className="text-muted-foreground block">Usage</span>{usedPct}%</div>
        </div>
      </div>

      {/* ── Section 3: Relay Tunnel ───────────────────────────────────────── */}
      <div className="glass-panel p-6 space-y-4">
        <h2 className="text-xl font-semibold border-b pb-2">3. Relay Tunnel</h2>
        <label className="flex items-center gap-2 cursor-pointer text-sm">
          <input type="checkbox" checked={tunnelEnabled} readOnly className="w-4 h-4" />
          Enable Remote Tunnel (controlled via Start/Stop Server)
        </label>
        
        <div className="flex items-center gap-2 text-sm overflow-hidden">
          <span className="font-medium text-muted-foreground w-24 shrink-0">Relay URL:</span>
          <code className="bg-secondary px-2 py-1 rounded truncate flex-1">{node.relayBaseUrl || "(not set)"}</code>
        </div>
        
        {relayUrl && (
          <>
            <div className="flex items-center gap-2 text-sm overflow-hidden">
              <span className="font-medium text-muted-foreground w-24 shrink-0">Public URL:</span>
              <code className="bg-secondary px-2 py-1 rounded truncate flex-1">{relayUrl}</code>
            </div>
            <div className="flex gap-2">
              <Button variant="outline" size="sm" onClick={() => handleCopy(relayUrl)}>Copy URL</Button>
              <Button variant="default" size="sm" onClick={() => handleShareUrl(relayUrl)}>Share</Button>
            </div>
          </>
        )}
        
        {lanUrl && (
          <div className="flex items-center gap-2 text-sm overflow-hidden mt-2">
            <span className="font-medium text-muted-foreground w-24 shrink-0">LAN URL:</span>
            <code className="bg-secondary px-2 py-1 rounded truncate flex-1">{lanUrl}</code>
            <Button variant="outline" size="sm" onClick={() => handleCopy(lanUrl)}>Copy</Button>
          </div>
        )}

        <div className="flex gap-2 mt-4 pt-4 border-t">
          <input
            type="text"
            value={relayUrlInput}
            onChange={(e) => setRelayUrlInput(e.target.value)}
            placeholder="New relay endpoint URL..."
            className="flex-1 px-3 py-2 bg-background border rounded text-sm font-mono focus:outline-none focus:border-accent"
          />
          <Button variant="secondary" onClick={handleUpdateRelay}>Update Relay</Button>
        </div>
      </div>

      {/* ── Section 4: Connected Users ────────────────────────────────────── */}
      <div className="glass-panel p-6 space-y-4">
        <h2 className="text-xl font-semibold border-b pb-2">4. Connected Users ({peers.length})</h2>
        {peers.length === 0 ? (
          <p className="text-muted-foreground text-sm">No active sessions.</p>
        ) : (
          <ul className="space-y-2 text-sm font-mono bg-secondary p-4 rounded">
            {peers.map((p) => (
              <li key={p.browserId} className="flex flex-wrap gap-x-2">
                <strong>{truncate(p.browserId, 8)}</strong>
                <span className="text-muted-foreground">·</span>
                {p.displayName || "Unknown"}
                <span className="text-muted-foreground">·</span>
                Role: <strong className="text-accent">{p.role || "viewer"}</strong>
                <span className="text-muted-foreground">·</span>
                Connected: {fmtTime(p.connectedAt)}
              </li>
            ))}
          </ul>
        )}
        {peerLog.length > 0 && (
          <div className="mt-4">
            <div className="text-xs text-muted-foreground mb-2">Recent peer events:</div>
            <div className="bg-background border p-3 rounded font-mono text-xs space-y-1">
              {peerLog.slice(0, 5).map((line, i) => (
                <div key={i}>{line}</div>
              ))}
            </div>
          </div>
        )}
      </div>

      {/* ── Section 5: Active Transfers ───────────────────────────────────── */}
      <div className="glass-panel p-6 space-y-4">
        <h2 className="text-xl font-semibold border-b pb-2">5. Active Transfers</h2>
        {!transfer || transfer.state === "idle" ? (
          <p className="text-muted-foreground text-sm">No active transfers.</p>
        ) : (
          <div className="bg-secondary p-4 rounded text-sm font-mono">
            <strong>{transfer.fileName || "Unknown file"}</strong>
            {transfer.state === "active" && (
              <div className="mt-2 flex flex-wrap gap-x-4 text-muted-foreground">
                <span>{fmtBytes(transfer.bytesWritten)} / {fmtBytes(transfer.totalBytes)}</span>
                <span>{transfer.progressPercent ?? 0}%</span>
                {transfer.speedBps != null && <span>{fmtBytes(transfer.speedBps)}/s</span>}
                {transfer.activeCount != null && transfer.activeCount > 1 && <span>({transfer.activeCount} active)</span>}
              </div>
            )}
            {transfer.state === "extracting" && <div className="mt-2 text-accent">Extracting… ({fmtBytes(transfer.totalBytes)})</div>}
            {transfer.state === "completing" && <div className="mt-2 text-accent">Completing… ({fmtBytes(transfer.totalBytes)})</div>}
          </div>
        )}
      </div>

      {/* ── Section 6: Activity Log ───────────────────────────────────────── */}
      <div className="glass-panel p-6 space-y-4">
        <h2 className="text-xl font-semibold border-b pb-2">6. Activity Log ({activityLog.length})</h2>
        <div className="h-48 overflow-y-auto bg-secondary border rounded p-3 font-mono text-xs space-y-2">
          {activityLog.length === 0 && (
            <span className="text-muted-foreground">No activity yet. Start server and connect a browser.</span>
          )}
          {activityLog.map((ev, i) => (
            <div key={i}>
              <span className="text-muted-foreground">{fmtTime(ev.timestamp)}</span>
              {" "}
              <span className="text-accent font-semibold">[{ev.action}]</span>
              {" "}
              {ev.fileName}
              {ev.actor && <span className="italic text-muted-foreground"> (by {ev.actor})</span>}
              {ev.details && ` — ${ev.details}`}
            </div>
          ))}
          <div ref={logEndRef} />
        </div>
        <div>
          <Button variant="outline" size="sm" onClick={() => setActivityLog([])}>Clear Log</Button>
        </div>
      </div>

      {/* ── Section 7: Debug Controls ─────────────────────────────────────── */}
      <div className="glass-panel p-6 space-y-4">
        <h2 className="text-xl font-semibold border-b pb-2">7. Debug Controls</h2>
        <div className="flex flex-wrap gap-2">
          <Button variant="outline" size="sm" onClick={handleForceReconnect}>Force Relay Reconnect</Button>
          <Button variant="outline" size="sm" onClick={handleResetPassword}>Reset Node Password</Button>
          <Button variant="outline" size="sm" onClick={handleDumpState}>Dump State JSON</Button>
          <Button variant="outline" size="sm" onClick={handleTestUpload}>Test Upload (Share Invite)</Button>
          <Button variant="outline" size="sm" onClick={handleScanQR}>Scan QR Code</Button>
          <Button variant="outline" size="sm" onClick={handleScanDoc}>Scan Document (Camera)</Button>
          <Button variant="outline" size="sm" onClick={handleBatterySettings}>Battery Settings</Button>
          <Button variant={node.guestAccessEnabled ? "default" : "outline"} size="sm" onClick={handleToggleGuest}>
            Guest Access: {node.guestAccessEnabled ? "ON" : "OFF"}
          </Button>
        </div>

        {debugJson && (
          <div className="mt-4">
            <div className="text-xs text-muted-foreground mb-2">Server State Dump:</div>
            <textarea
              value={debugJson}
              readOnly
              rows={14}
              className="w-full bg-secondary border rounded p-3 font-mono text-xs focus:outline-none"
            />
          </div>
        )}
      </div>
    </div>
  );
}

export default AndroidDashboard;
