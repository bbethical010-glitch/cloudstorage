/**
 * AndroidDashboard.tsx — Minimal Testing Harness
 *
 * Zero design system. No Tailwind. No animations. No Radix. No custom components.
 * Pure React + inline styles. Black text on white background. System font.
 * Every feature is exposed. Every state is visible. Every action is triggerable.
 */

import React, { useState, useEffect, useRef, useCallback } from "react";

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

// ─── Styles ───────────────────────────────────────────────────────────────────

const S = {
  page: {
    fontFamily: "system-ui, sans-serif",
    fontSize: 14,
    color: "#000",
    background: "#fff",
    padding: 16,
    maxWidth: 720,
    margin: "0 auto",
  } as React.CSSProperties,
  section: {
    border: "1px solid #999",
    padding: 12,
    marginBottom: 16,
  } as React.CSSProperties,
  h2: {
    margin: "0 0 10px",
    fontSize: 16,
    fontWeight: "bold",
    borderBottom: "1px solid #ccc",
    paddingBottom: 4,
  } as React.CSSProperties,
  row: {
    display: "flex",
    gap: 8,
    alignItems: "center",
    marginBottom: 6,
  } as React.CSSProperties,
  btn: {
    padding: "4px 10px",
    border: "1px solid #555",
    background: "#fff",
    cursor: "pointer",
    fontFamily: "inherit",
    fontSize: 13,
  } as React.CSSProperties,
  mono: {
    fontFamily: "monospace",
    fontSize: 13,
    wordBreak: "break-all",
  } as React.CSSProperties,
  label: {
    color: "#555",
    minWidth: 80,
    display: "inline-block",
  } as React.CSSProperties,
  logBox: {
    height: 200,
    overflowY: "auto",
    border: "1px solid #ccc",
    padding: 6,
    fontFamily: "monospace",
    fontSize: 12,
    background: "#fafafa",
  } as React.CSSProperties,
  statusBig: (running: boolean): React.CSSProperties => ({
    fontSize: 28,
    fontWeight: "bold",
    color: running ? "#006600" : "#cc0000",
    marginBottom: 8,
    fontFamily: "monospace",
  }),
};

// ─── Main Component ───────────────────────────────────────────────────────────

const AndroidDashboard: React.FC = () => {
  const [node, setNode] = useState<NodeState>({});
  const [storage, setStorage] = useState<StorageState>({});
  const [transfer, setTransfer] = useState<TransferItem | null>(null);
  const [activityLog, setActivityLog] = useState<ActivityEvent[]>([]);
  const [peerLog, setPeerLog] = useState<string[]>([]);
  const [relayUrlInput, setRelayUrlInput] = useState("");
  const [debugJson, setDebugJson] = useState("");
  const [tunnelEnabled, setTunnelEnabled] = useState(false);
  const logEndRef = useRef<HTMLDivElement>(null);

  // ── Register global callbacks ──────────────────────────────────────────────

  useEffect(() => {
    // Called by Android bridge whenever state changes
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

    // Request initial state from bridge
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

  // Scroll log to top on new events
  useEffect(() => {
    logEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [activityLog]);

  // ── Status helpers ──────────────────────────────────────────────────────────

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

  // ── Actions ─────────────────────────────────────────────────────────────────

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
  const handleTestUpload = () => {
    // Trigger a test upload via the bridge share invite (exercises invite creation pipeline)
    callBridge("shareInvite");
  };
  const handleScanQR = () => callBridge("scanQRCode");
  const handleScanDoc = () => callBridge("scanDocument");
  const handleResetPassword = () => callBridge("resetNodePassword");
  const handleToggleGuest = () => callBridge("toggleGuestAccess", !node.guestAccessEnabled);
  const handleBatterySettings = () => callBridge("openBatterySettings");

  // ─── Render ─────────────────────────────────────────────────────────────────

  return (
    <div style={S.page}>
      <h1 style={{ fontSize: 20, fontWeight: "bold", marginBottom: 16, fontFamily: "monospace" }}>
        Easy Storage — Debug Dashboard
      </h1>

      {/* ── Section 1: Server Control ─────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>1. Server Control</h2>
        <div style={S.statusBig(isRunning)}>{serverStatus}</div>
        <div style={S.row}>
          <button style={S.btn} onClick={handleToggleNode}>
            {isRunning ? "Stop Server" : "Start Server"}
          </button>
        </div>
        <div style={S.row}>
          <span style={S.label}>Node ID:</span>
          <code style={S.mono}>{nodeId}</code>
          <button style={S.btn} onClick={() => handleCopy(nodeId, "Node ID copied")}>Copy</button>
        </div>
        <div style={S.row}>
          <span style={S.label}>Tunnel:</span>
          <span style={{ fontFamily: "monospace", color: node.tunnelConnected ? "#006600" : "#cc0000" }}>
            {tunnelStatus}
          </span>
        </div>
        {node.health && (
          <div style={{ marginTop: 8, fontFamily: "monospace", fontSize: 12, color: "#444" }}>
            CPU: {node.health.cpu} | MEM: {node.health.memory} | PING: {node.health.ping} | I/O: {node.health.io}
          </div>
        )}
      </div>

      {/* ── Section 2: Storage ────────────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>2. Storage</h2>
        <div style={S.row}>
          <span style={S.label}>Folder:</span>
          <span style={S.mono}>{node.folderName || "(none selected)"}</span>
        </div>
        <div style={S.row}>
          <button style={S.btn} onClick={handleSelectFolder}>Select Storage Folder</button>
        </div>
        <div style={{ fontFamily: "monospace", fontSize: 13, lineHeight: 2 }}>
          <div>Used:  {fmtBytes(storage.usedBytes)}</div>
          <div>Total: {fmtBytes(storage.totalBytes)}</div>
          <div>Free:  {fmtBytes(storage.freeBytes)}</div>
          <div>Usage: {usedPct}%</div>
        </div>
      </div>

      {/* ── Section 3: Relay Tunnel ───────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>3. Relay Tunnel</h2>
        <div style={S.row}>
          <label style={{ display: "flex", alignItems: "center", gap: 6, cursor: "pointer" }}>
            <input
              type="checkbox"
              checked={tunnelEnabled}
              onChange={() => {}}
              readOnly
              style={{ width: 16, height: 16 }}
            />
            Enable Remote Tunnel (controlled via Start/Stop Server)
          </label>
        </div>
        <div style={S.row}>
          <span style={S.label}>Relay URL:</span>
          <code style={{ ...S.mono, flex: 1 }}>{node.relayBaseUrl || "(not set)"}</code>
        </div>
        {relayUrl && (
          <>
            <div style={S.row}>
              <span style={S.label}>Public URL:</span>
              <code style={{ ...S.mono, flex: 1 }}>{relayUrl}</code>
            </div>
            <div style={S.row}>
              <button style={S.btn} onClick={() => handleCopy(relayUrl, "URL copied")}>Copy URL</button>
              <button style={S.btn} onClick={() => handleShareUrl(relayUrl)}>Share</button>
            </div>
          </>
        )}
        {lanUrl && (
          <div style={S.row}>
            <span style={S.label}>LAN URL:</span>
            <code style={{ ...S.mono, flex: 1 }}>{lanUrl}</code>
            <button style={S.btn} onClick={() => handleCopy(lanUrl, "LAN URL copied")}>Copy</button>
          </div>
        )}
        <div style={S.row}>
          <span style={S.label}>Status:</span>
          <span style={{ fontFamily: "monospace", color: node.tunnelConnected ? "#006600" : "#999" }}>
            {tunnelStatus}
          </span>
        </div>
        <div style={{ marginTop: 8 }}>
          <div style={S.row}>
            <input
              type="text"
              value={relayUrlInput}
              onChange={(e) => setRelayUrlInput(e.target.value)}
              placeholder="New relay endpoint URL..."
              style={{ flex: 1, padding: "4px 8px", fontFamily: "monospace", fontSize: 13, border: "1px solid #999" }}
            />
            <button style={S.btn} onClick={handleUpdateRelay}>Update Relay</button>
          </div>
        </div>
      </div>

      {/* ── Section 4: Connected Users ────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>4. Connected Users ({peers.length})</h2>
        {peers.length === 0 ? (
          <p style={{ color: "#888", margin: 0 }}>No active sessions.</p>
        ) : (
          <ul style={{ margin: 0, padding: "0 0 0 20px", fontFamily: "monospace", fontSize: 13, lineHeight: 2 }}>
            {peers.map((p) => (
              <li key={p.browserId}>
                <strong>{truncate(p.browserId, 8)}</strong>
                {" · "}
                {p.displayName || "Unknown"}
                {" · "}
                Role: <strong>{p.role || "viewer"}</strong>
                {" · "}
                Connected: {fmtTime(p.connectedAt)}
              </li>
            ))}
          </ul>
        )}
        {peerLog.length > 0 && (
          <div style={{ marginTop: 8 }}>
            <div style={{ fontSize: 12, color: "#666", marginBottom: 4 }}>Recent peer events:</div>
            {peerLog.slice(0, 5).map((line, i) => (
              <div key={i} style={{ fontFamily: "monospace", fontSize: 12 }}>{line}</div>
            ))}
          </div>
        )}
      </div>

      {/* ── Section 5: Active Transfers ───────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>5. Active Transfers</h2>
        {!transfer || transfer.state === "idle" ? (
          <p style={{ color: "#888", margin: 0 }}>No active transfers.</p>
        ) : (
          <ul style={{ margin: 0, padding: "0 0 0 20px", fontFamily: "monospace", fontSize: 13 }}>
            <li>
              <strong>{transfer.fileName || "Unknown file"}</strong>
              {transfer.state === "active" && (
                <>
                  {" · "}
                  {fmtBytes(transfer.bytesWritten)} / {fmtBytes(transfer.totalBytes)}
                  {" · "}
                  {transfer.progressPercent ?? 0}%
                  {transfer.speedBps != null && ` · ${fmtBytes(transfer.speedBps)}/s`}
                  {transfer.activeCount != null && transfer.activeCount > 1 && ` · (${transfer.activeCount} active)`}
                </>
              )}
              {transfer.state === "extracting" && ` · Extracting… (${fmtBytes(transfer.totalBytes)})`}
              {transfer.state === "completing" && ` · Completing… (${fmtBytes(transfer.totalBytes)})`}
            </li>
          </ul>
        )}
      </div>

      {/* ── Section 6: Activity Log ───────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>6. Activity Log ({activityLog.length})</h2>
        <div style={S.logBox}>
          {activityLog.length === 0 && (
            <span style={{ color: "#888" }}>No activity yet. Start server and connect a browser.</span>
          )}
          {activityLog.map((ev, i) => (
            <div key={i} style={{ marginBottom: 2 }}>
              <span style={{ color: "#555" }}>{fmtTime(ev.timestamp)}</span>
              {" "}
              <span style={{ color: "#006" }}>[{ev.action}]</span>
              {" "}
              {ev.fileName}
              {ev.actor && ` (by ${ev.actor})`}
              {ev.details && ` — ${ev.details}`}
            </div>
          ))}
          <div ref={logEndRef} />
        </div>
        <div style={{ marginTop: 4 }}>
          <button style={S.btn} onClick={() => setActivityLog([])}>Clear Log</button>
        </div>
      </div>

      {/* ── Section 7: Debug Controls ─────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>7. Debug Controls</h2>
        <div style={{ display: "flex", flexWrap: "wrap", gap: 6, marginBottom: 12 }}>
          <button style={S.btn} onClick={handleForceReconnect}>Force Relay Reconnect</button>
          <button style={S.btn} onClick={handleResetPassword}>Reset Node Password</button>
          <button style={S.btn} onClick={handleDumpState}>Dump State JSON</button>
          <button style={S.btn} onClick={handleTestUpload}>Test Upload (Share Invite)</button>
          <button style={S.btn} onClick={handleScanQR}>Scan QR Code</button>
          <button style={S.btn} onClick={handleScanDoc}>Scan Document (Camera)</button>
          <button style={S.btn} onClick={handleBatterySettings}>Battery Settings</button>
          <button style={S.btn} onClick={handleToggleGuest}>
            Guest Access: {node.guestAccessEnabled ? "ON" : "OFF"}
          </button>
        </div>

        {debugJson && (
          <>
            <div style={{ fontSize: 12, color: "#555", marginBottom: 4 }}>Server State Dump:</div>
            <textarea
              value={debugJson}
              readOnly
              rows={14}
              style={{
                width: "100%",
                fontFamily: "monospace",
                fontSize: 11,
                border: "1px solid #ccc",
                padding: 6,
                resize: "vertical",
                boxSizing: "border-box",
              }}
            />
          </>
        )}
      </div>
    </div>
  );
};

export { AndroidDashboard };
export default AndroidDashboard;
