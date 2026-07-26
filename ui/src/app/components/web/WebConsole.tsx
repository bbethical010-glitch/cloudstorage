/**
 * WebConsole.tsx — Minimal Testing Harness
 *
 * Zero design system. No Tailwind. No animations. No Radix. No Framer Motion.
 * Pure React + inline styles. System font, black text on white background.
 * Every feature is reachable, every state is visible, every action can be triggered.
 */

import React, { useState, useEffect, useCallback, useRef } from "react";
import { useParams } from "react-router";

// ─── Types ────────────────────────────────────────────────────────────────────

interface FileEntry {
  name: string;
  path: string;
  isDirectory: boolean;
  size?: number;
  modifiedAt?: number;
  mimeType?: string;
}

interface StorageStats {
  usedBytes?: number;
  freeBytes?: number;
  totalBytes?: number;
}

interface ConnectionState {
  mode: "relay" | "p2p" | "local";
  status: "connecting" | "connected" | "error" | "idle";
  nodeId?: string;
  detail?: string;
}

interface UserInfo {
  role?: string;
  username?: string;
  permissions?: string[];
}

type AuthPhase = "loading" | "need_node_id" | "login" | "console";

// ─── Constants ────────────────────────────────────────────────────────────────

const SESSION_KEY = "web_console_session_token";

// ─── Helpers ──────────────────────────────────────────────────────────────────

function fmtBytes(bytes?: number): string {
  if (!bytes || bytes === 0) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let v = bytes;
  let i = 0;
  while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
  return `${v.toFixed(1)} ${units[i]}`;
}

function fmtDate(ms?: number): string {
  if (!ms) return "—";
  return new Date(ms).toLocaleString();
}

function getToken(): string | null {
  return sessionStorage.getItem(SESSION_KEY);
}

function setToken(t: string) {
  sessionStorage.setItem(SESSION_KEY, t);
}

function clearToken() {
  sessionStorage.removeItem(SESSION_KEY);
}

// Module-level nodeId set once by the root WebConsole component.
// Every API call includes this as X-Node-Id so the relay can route to the correct node.
let _currentNodeId = "";

function getHeaders(extra: Record<string, string> = {}): Record<string, string> {
  const token = getToken();
  const base: Record<string, string> = { ...extra };
  if (token) {
    base["Authorization"] = `Bearer ${token}`;
    base["X-Session-Token"] = token;
  }
  if (_currentNodeId) base["X-Node-Id"] = _currentNodeId;
  return base;
}

/** Normalize paths — collapse multiple slashes into one */
function cleanPath(p: string): string {
  return p.replace(/\/\/+/g, '/');
}

// ─── Styles ───────────────────────────────────────────────────────────────────

const S = {
  page: {
    fontFamily: "system-ui, sans-serif",
    fontSize: 14,
    color: "#000",
    background: "#fff",
    padding: 16,
    maxWidth: 900,
    margin: "0 auto",
    minHeight: "100vh",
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
    flexWrap: "wrap",
  } as React.CSSProperties,
  btn: {
    padding: "5px 12px",
    border: "1px solid #555",
    background: "#fff",
    cursor: "pointer",
    fontFamily: "inherit",
    fontSize: 13,
  } as React.CSSProperties,
  btnPrimary: {
    padding: "5px 12px",
    border: "1px solid #000",
    background: "#000",
    color: "#fff",
    cursor: "pointer",
    fontFamily: "inherit",
    fontSize: 13,
  } as React.CSSProperties,
  btnDanger: {
    padding: "5px 12px",
    border: "1px solid #cc0000",
    background: "#fff",
    color: "#cc0000",
    cursor: "pointer",
    fontFamily: "inherit",
    fontSize: 13,
  } as React.CSSProperties,
  input: {
    padding: "5px 8px",
    border: "1px solid #999",
    fontFamily: "inherit",
    fontSize: 13,
    outline: "none",
  } as React.CSSProperties,
  mono: {
    fontFamily: "monospace",
    fontSize: 13,
    wordBreak: "break-all",
  } as React.CSSProperties,
  label: {
    color: "#555",
    minWidth: 100,
    display: "inline-block",
  } as React.CSSProperties,
  errorBox: {
    background: "#fff0f0",
    border: "1px solid #cc0000",
    color: "#cc0000",
    padding: "6px 10px",
    marginTop: 6,
    fontFamily: "monospace",
    fontSize: 12,
  } as React.CSSProperties,
  infoBox: {
    background: "#f0f8ff",
    border: "1px solid #0066cc",
    color: "#0066cc",
    padding: "6px 10px",
    marginTop: 6,
    fontSize: 12,
  } as React.CSSProperties,
  table: {
    width: "100%",
    borderCollapse: "collapse",
    fontFamily: "monospace",
    fontSize: 13,
  } as React.CSSProperties,
  th: {
    border: "1px solid #ccc",
    padding: "4px 8px",
    textAlign: "left",
    background: "#f0f0f0",
    fontWeight: "bold",
  } as React.CSSProperties,
  td: {
    border: "1px solid #ccc",
    padding: "4px 8px",
    verticalAlign: "top",
  } as React.CSSProperties,
  tdActions: {
    border: "1px solid #ccc",
    padding: "4px 8px",
    whiteSpace: "nowrap",
  } as React.CSSProperties,
  logBox: {
    height: 180,
    overflowY: "auto",
    border: "1px solid #ccc",
    padding: 6,
    fontFamily: "monospace",
    fontSize: 12,
    background: "#fafafa",
  } as React.CSSProperties,
};

// ─── Auth Gate ────────────────────────────────────────────────────────────────

const AuthGate: React.FC<{
  baseUrl: string;
  nodeId: string;
  inviteCode?: string;
  onSuccess: (role: string, permissions: string[]) => void;
}> = ({ baseUrl, nodeId, inviteCode, onSuccess }) => {
  const [username, setUsername] = useState("admin");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  // If invite code — try to redeem first
  useEffect(() => {
    if (!inviteCode) return;
    (async () => {
      try {
        const res = await fetch(`${baseUrl}/api/auth/invite/${encodeURIComponent(inviteCode)}`, {
          headers: getHeaders(),
        });
        if (!res.ok) { setError(`Invite invalid or expired (${res.status})`); return; }
        const data = await res.json();
        if (data.token) {
          setToken(data.token);
          onSuccess(data.role || "viewer", data.permissions || []);
        }
      } catch (e) {
        setError("Failed to redeem invite: " + String(e));
      }
    })();
  }, [inviteCode, baseUrl, onSuccess]);

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setError("");
    setLoading(true);
    try {
      const res = await fetch(`${baseUrl}/api/auth/verify?nodeId=${encodeURIComponent(nodeId)}`, {
        method: "POST",
        headers: { ...getHeaders(), "Content-Type": "application/json" },
        body: JSON.stringify({ username, password }),
      });

      // Safely parse JSON response
      let data: any = {};
      try {
        data = await res.json();
      } catch {
        data = {};
      }

      if (!res.ok) {
        if (res.status === 500) {
          setError(data.details || data.error || "Server error during authentication. Check that your Android app is running.");
        } else if (res.status === 401) {
          setError("Incorrect username or password.");
        } else if (res.status === 404) {
          setError("No account configured on this node.");
        } else {
          setError(data.error || `Auth failed (${res.status})`);
        }
        setLoading(false);
        return;
      }
      setToken(data.token);
      const roleRes = await fetch(`${baseUrl}/api/auth/me`, { headers: getHeaders() });
      const roleData = roleRes.ok ? await roleRes.json() : {};
      onSuccess(roleData.role || data.role || "viewer", roleData.permissions || data.permissions || []);
    } catch (err) {
      setError("Cannot reach the node. Check your connection.");
    } finally {
      setLoading(false);
    }
  };

  return (
    <div style={{ maxWidth: 360, margin: "80px auto", padding: 24, border: "1px solid #999" }}>
      <h1 style={{ fontSize: 20, fontWeight: "bold", marginBottom: 4, fontFamily: "monospace" }}>
        Easy Storage Cloud
      </h1>
      <p style={{ fontSize: 12, color: "#666", marginBottom: 16, fontFamily: "monospace" }}>
        Node: {nodeId || "(unknown)"}
      </p>

      <h2 style={{ fontSize: 16, fontWeight: "bold", marginBottom: 12 }}>Sign In</h2>
      <p style={{ fontSize: 11, color: "#888", marginBottom: 12 }}>
        Use the credentials configured in the Android app.
      </p>
      <form onSubmit={handleLogin}>
        <div style={{ marginBottom: 8 }}>
          <div style={{ marginBottom: 4 }}>Username:</div>
          <input
            style={{ ...S.input, width: "100%", boxSizing: "border-box" }}
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            autoFocus
            required
          />
        </div>
        <div style={{ marginBottom: 12 }}>
          <div style={{ marginBottom: 4 }}>Password:</div>
          <input
            type="password"
            style={{ ...S.input, width: "100%", boxSizing: "border-box" }}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />
        </div>
        {error && <div style={S.errorBox}>{error}</div>}
        <button type="submit" style={{ ...S.btnPrimary, width: "100%", marginTop: 12 }} disabled={loading}>
          {loading ? "Signing in…" : "Sign In"}
        </button>
      </form>
    </div>
  );
};

// ─── File Browser ──────────────────────────────────────────────────────────────

const FileBrowser: React.FC<{
  baseUrl: string;
  onTransferLog: (msg: string) => void;
  onActiveTransfer: (name: string, pct: number | null, transferred?: number, total?: number) => void;
}> = ({ baseUrl, onTransferLog, onActiveTransfer }) => {
  const [path, setPath] = useState("/");
  const [files, setFiles] = useState<FileEntry[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [newFolderName, setNewFolderName] = useState("");
  const [renaming, setRenaming] = useState<FileEntry | null>(null);
  const [renameTo, setRenameTo] = useState("");
  const [uploadPct, setUploadPct] = useState<number | null>(null);
  const [uploadBytes, setUploadBytes] = useState<{ transferred: number, total: number } | null>(null);
  const [uploadName, setUploadName] = useState("");
  const fileInputRef = useRef<HTMLInputElement>(null);
  const dirInputRef = useRef<HTMLInputElement>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [previewDownloadUrl, setPreviewDownloadUrl] = useState<string | null>(null);
  const [previewName, setPreviewName] = useState("");

  const buildFileUrl = (file: FileEntry, isDownload: boolean = false): string => {
    const token = getToken() || 
      localStorage.getItem("cloud_storage_token") || 
      localStorage.getItem("cloud_storage_android_token") || 
      sessionStorage.getItem("node_session_token") || "";
      
    const params = new URLSearchParams({
      path: cleanPath(file.path),
    });
    if (token) params.set("token", token);
    if (_currentNodeId) params.set("nodeId", _currentNodeId);
    if (isDownload) params.set("download", "true");
    
    return `${baseUrl}/api/file-content?${params.toString()}`;
  };

  const loadFiles = useCallback(async (p: string) => {
    setLoading(true);
    setError("");
    try {
      const res = await fetch(`${baseUrl}/api/files?path=${encodeURIComponent(p)}`, {
        headers: getHeaders(),
      });
      if (!res.ok) { setError(`Failed to list files (${res.status})`); setFiles([]); }
      else {
        const data = await res.json();
        const fileList = Array.isArray(data) ? data : (data.entries || data.files || []);
        setFiles(Array.isArray(fileList) ? fileList : []);
        setPath(p);
      }
    } catch (e) {
      setError("Error loading files: " + String(e));
    } finally {
      setLoading(false);
    }
  }, [baseUrl]);

  useEffect(() => { loadFiles("/"); }, [loadFiles]);
  useEffect(() => { 
    onActiveTransfer(uploadName, uploadPct, uploadBytes?.transferred, uploadBytes?.total); 
  }, [uploadPct, uploadName, uploadBytes, onActiveTransfer]);

  const navigate = (p: string) => loadFiles(p);

  const breadcrumbs = () => {
    const parts = path.split("/").filter(Boolean);
    const crumbs: { label: string; path: string }[] = [{ label: "root", path: "/" }];
    let built = "";
    for (const p of parts) {
      built += "/" + p;
      crumbs.push({ label: p, path: built });
    }
    return crumbs;
  };

  const handleDownload = async (file: FileEntry) => {
    const url = buildFileUrl(file, true);
    const a = document.createElement("a");
    a.href = url;
    a.download = file.name;
    a.click();
    onTransferLog(`Download started: ${file.name}`);
  };

  const handleDelete = async (file: FileEntry) => {
    if (!confirm(`Delete "${file.name}"?`)) return;
    try {
      const res = await fetch(`${baseUrl}/api/delete?path=${encodeURIComponent(cleanPath(file.path))}`, {
        method: "DELETE",
        headers: getHeaders(),
      });
      if (!res.ok) { alert(`Delete failed (${res.status})`); return; }
      onTransferLog(`Deleted: ${file.name}`);
      loadFiles(path);
    } catch (e) {
      alert("Delete failed: " + String(e));
    }
  };

  const handleCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) return;
    const fullPath = path === "/" ? `/${name}` : `${path}/${name}`;
    try {
      const params = new URLSearchParams();
      params.append("path", path === "/" ? "" : path);
      params.append("name", name);
      const res = await fetch(`${baseUrl}/api/mkdir`, {
        method: "POST",
        headers: { ...getHeaders(), "Content-Type": "application/x-www-form-urlencoded" },
        body: params.toString(),
      });
      if (!res.ok) { alert(`Create folder failed (${res.status})`); return; }
      setNewFolderName("");
      onTransferLog(`Created folder: ${fullPath}`);
      loadFiles(path);
    } catch (e) {
      alert("Error: " + String(e));
    }
  };

  const handleRename = async () => {
    if (!renaming || !renameTo.trim()) return;
    const newPath = path === "/" ? `/${renameTo.trim()}` : `${path}/${renameTo.trim()}`;
    try {
      const params = new URLSearchParams();
      params.append("path", path === "/" ? "" : path);
      params.append("oldName", renaming.name);
      params.append("newName", renameTo.trim());
      const res = await fetch(`${baseUrl}/api/rename`, {
        method: "POST",
        headers: { ...getHeaders(), "Content-Type": "application/x-www-form-urlencoded" },
        body: params.toString(),
      });
      if (!res.ok) { alert(`Rename failed (${res.status})`); return; }
      onTransferLog(`Renamed: ${renaming.name} → ${renameTo.trim()}`);
      setRenaming(null);
      setRenameTo("");
      loadFiles(path);
    } catch (e) {
      alert("Rename error: " + String(e));
    }
  };

  const handleUploadFiles = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const fs = e.target.files;
    if (!fs || fs.length === 0) return;

    // ── Fix 2: Pre-create folder hierarchy for folder uploads ──
    const isFolderUpload = Array.from(fs).some(f => (f as any).webkitRelativePath);
    if (isFolderUpload) {
      const dirSet = new Set<string>();
      for (let i = 0; i < fs.length; i++) {
        const rel = (fs[i] as any).webkitRelativePath as string;
        if (rel) {
          const parts = rel.split('/');
          // Build each ancestor path: e.g., "A", "A/B", "A/B/C"
          for (let d = 1; d < parts.length; d++) {
            dirSet.add(parts.slice(0, d).join('/'));
          }
        }
      }
      if (dirSet.size > 0) {
        const sortedDirs = Array.from(dirSet).sort((a, b) => a.split('/').length - b.split('/').length);
        const manifestBody = JSON.stringify(sortedDirs.map(p => ({ path: p })));
        const manifestPath = path === '/' ? '' : path;
        try {
          const mres = await fetch(`${baseUrl}/api/folder_manifest?path=${encodeURIComponent(manifestPath)}`, {
            method: 'POST',
            headers: { ...getHeaders(), 'Content-Type': 'application/json' },
            body: manifestBody,
          });
          if (!mres.ok) {
            onTransferLog(`Folder manifest creation failed (${mres.status})`);
          }
        } catch (err) {
          onTransferLog(`Folder manifest error: ${String(err)}`);
        }
      }
    }

    for (let i = 0; i < fs.length; i++) {
      const file = fs[i];
      setUploadName(file.name);
      setUploadPct(0);
      setUploadBytes({ transferred: 0, total: file.size });
      const CHUNK_SIZE = 5 * 1024 * 1024; // 5MB chunks
      const totalChunks = Math.max(1, Math.ceil(file.size / CHUNK_SIZE));
      // For folder uploads, use relative directory path; otherwise use current path
      let uploadPath: string;
      const relPath = (file as any).webkitRelativePath as string | undefined;
      if (relPath) {
        const relDir = relPath.substring(0, relPath.lastIndexOf('/'));
        uploadPath = path === '/' ? `/${relDir}` : `${path}/${relDir}`;
      } else {
        uploadPath = path === '/' ? '' : path;
      }
      let uploadOk = true;
      let bytesTransferred = 0;
      try {
        for (let chunkIdx = 0; chunkIdx < totalChunks; chunkIdx++) {
          const start = chunkIdx * CHUNK_SIZE;
          const end = Math.min(start + CHUNK_SIZE, file.size);
          const chunk = file.slice(start, end);
          const chunkBytes = await chunk.arrayBuffer();
          const paramObj: Record<string, string> = {
            filename: file.name,
            chunkIndex: String(chunkIdx),
            totalChunks: String(totalChunks),
            totalSize: String(file.size),
            chunkSize: String(CHUNK_SIZE),
          };
          // Only include path when non-empty to avoid sending path= with empty value
          if (uploadPath) {
            paramObj.path = uploadPath;
          }
          const params = new URLSearchParams(paramObj);
          const res = await fetch(`${baseUrl}/api/upload_chunk?${params.toString()}`, {
            method: "POST",
            headers: { ...getHeaders(), "Content-Type": "application/octet-stream" },
            body: chunkBytes,
          });
          if (!res.ok) {
            const errData = await res.json().catch(() => ({}));
            onTransferLog(`Upload failed: ${file.name} chunk ${chunkIdx}/${totalChunks} (${res.status}) ${errData.error || ""}`);
            uploadOk = false;
            break;
          }
          bytesTransferred += chunk.size;
          setUploadPct(Math.round((bytesTransferred / file.size) * 100));
          setUploadBytes({ transferred: bytesTransferred, total: file.size });
        }
        if (uploadOk) {
          // Signal upload complete
          await fetch(`${baseUrl}/api/upload_complete`, {
            method: "POST",
            headers: { ...getHeaders(), "Content-Type": "application/json" },
            body: JSON.stringify({ filename: file.name, path: uploadPath }),
          });
          onTransferLog(`Uploaded: ${file.name} (${fmtBytes(file.size)})`);
        }
      } catch (err) {
        onTransferLog(`Upload error: ${file.name} — ${String(err)}`);
      } finally {
        setUploadPct(null);
        setUploadName("");
      }
    }
    e.target.value = "";
    loadFiles(path);
  };

  const handlePreview = (file: FileEntry) => {
    const url = buildFileUrl(file, false);
    setPreviewUrl(url);
    setPreviewDownloadUrl(buildFileUrl(file, true));
    setPreviewName(file.name);
  };

  return (
    <div>
      {/* Breadcrumb */}
      <div style={{ marginBottom: 8, fontFamily: "monospace", fontSize: 13 }}>
        Path:{" "}
        {breadcrumbs().map((crumb, i, arr) => (
          <span key={crumb.path}>
            <a
              href="#"
              onClick={(e) => { e.preventDefault(); navigate(crumb.path); }}
              style={{ color: "#0000cc", textDecoration: "underline" }}
            >
              {crumb.label}
            </a>
            {i < arr.length - 1 && " / "}
          </span>
        ))}
      </div>

      {/* Upload controls */}
      <div style={{ ...S.row, marginBottom: 10 }}>
        <button style={S.btn} onClick={() => fileInputRef.current?.click()}>Upload Files</button>
        <button style={S.btn} onClick={() => dirInputRef.current?.click()}>Upload Folder</button>
        <input
          ref={fileInputRef}
          type="file"
          multiple
          style={{ display: "none" }}
          onChange={handleUploadFiles}
        />
        <input
          ref={dirInputRef}
          type="file"
          multiple
          // @ts-ignore
          webkitdirectory=""
          style={{ display: "none" }}
          onChange={handleUploadFiles}
        />
        {uploadPct !== null && (
          <span style={{ fontFamily: "monospace", fontSize: 12 }}>
            Uploading {uploadName}…
          </span>
        )}
        <button style={S.btn} onClick={() => loadFiles(path)}>Refresh</button>
      </div>

      {/* Create folder */}
      <div style={{ ...S.row, marginBottom: 10 }}>
        <input
          style={S.input}
          placeholder="New folder name…"
          value={newFolderName}
          onChange={(e) => setNewFolderName(e.target.value)}
          onKeyDown={(e) => { if (e.key === "Enter") handleCreateFolder(); }}
        />
        <button style={S.btn} onClick={handleCreateFolder}>Create Folder</button>
      </div>

      {error && <div style={S.errorBox}>{error}</div>}
      {loading && <div style={{ color: "#666", marginBottom: 8 }}>Loading…</div>}

      {/* File table */}
      <table style={S.table}>
        <thead>
          <tr>
            <th style={S.th}>Name</th>
            <th style={S.th}>Type</th>
            <th style={S.th}>Size</th>
            <th style={S.th}>Modified</th>
            <th style={S.th}>Actions</th>
          </tr>
        </thead>
        <tbody>
          {path !== "/" && (
            <tr>
              <td colSpan={5} style={S.td}>
                <a
                  href="#"
                  onClick={(e) => { e.preventDefault(); const parent = path.substring(0, path.lastIndexOf("/")) || "/"; navigate(parent); }}
                  style={{ color: "#0000cc" }}
                >
                  .. (up)
                </a>
              </td>
            </tr>
          )}
          {files.length === 0 && !loading && (
            <tr><td colSpan={5} style={{ ...S.td, color: "#888" }}>Empty directory</td></tr>
          )}
          {files.map((file) => (
            <tr key={file.path}>
              <td style={S.td}>
                {file.isDirectory ? (
                  <a
                    href="#"
                    onClick={(e) => { e.preventDefault(); navigate(cleanPath(file.path)); }}
                    style={{ color: "#0000cc", textDecoration: "underline" }}
                  >
                    📁 {file.name}
                  </a>
                ) : (
                  <span>📄 {file.name}</span>
                )}
              </td>
              <td style={S.td}>{file.isDirectory ? "folder" : (file.mimeType || "file")}</td>
              <td style={S.td}>{file.isDirectory ? "—" : fmtBytes(file.size)}</td>
              <td style={S.td}>{fmtDate(file.modifiedAt)}</td>
              <td style={S.tdActions}>
                {!file.isDirectory && (
                  <>
                    <button style={{ ...S.btn, marginRight: 4 }} onClick={() => handleDownload(file)}>Download</button>
                    <button style={{ ...S.btn, marginRight: 4 }} onClick={() => handlePreview(file)}>Preview</button>
                  </>
                )}
                <button
                  style={{ ...S.btn, marginRight: 4 }}
                  onClick={() => { setRenaming(file); setRenameTo(file.name); }}
                >
                  Rename
                </button>
                <button style={S.btnDanger} onClick={() => handleDelete(file)}>Delete</button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      {/* Rename modal */}
      {renaming && (
        <div style={{
          position: "fixed", inset: 0, background: "rgba(0,0,0,0.4)",
          display: "flex", alignItems: "center", justifyContent: "center", zIndex: 100,
        }}>
          <div style={{ background: "#fff", border: "1px solid #999", padding: 20, minWidth: 300 }}>
            <h3 style={{ margin: "0 0 12px", fontSize: 16 }}>Rename "{renaming.name}"</h3>
            <input
              style={{ ...S.input, width: "100%", boxSizing: "border-box", marginBottom: 10 }}
              value={renameTo}
              onChange={(e) => setRenameTo(e.target.value)}
              autoFocus
              onKeyDown={(e) => { if (e.key === "Enter") handleRename(); if (e.key === "Escape") setRenaming(null); }}
            />
            <div style={{ display: "flex", gap: 8 }}>
              <button style={S.btnPrimary} onClick={handleRename}>Rename</button>
              <button style={S.btn} onClick={() => setRenaming(null)}>Cancel</button>
            </div>
          </div>
        </div>
      )}

      {/* Preview modal */}
      {previewUrl && (
        <div style={{
          position: "fixed", inset: 0, background: "rgba(0,0,0,0.6)",
          display: "flex", alignItems: "center", justifyContent: "center", zIndex: 200,
          flexDirection: "column",
        }}>
          <div style={{
            background: "#fff", border: "1px solid #999", padding: 12,
            maxWidth: "90vw", maxHeight: "90vh", overflow: "auto",
          }}>
            <div style={{ ...S.row, marginBottom: 8 }}>
              <strong style={{ fontFamily: "monospace" }}>{previewName}</strong>
              <a href={previewDownloadUrl || previewUrl} download={previewName} style={{ ...S.btn, textDecoration: "none" }}>Download</a>
              <button style={S.btn} onClick={() => { setPreviewUrl(null); setPreviewDownloadUrl(null); }}>Close</button>
            </div>
            <iframe
              src={previewUrl}
              style={{ width: "70vw", height: "70vh", border: "1px solid #ccc" }}
              title="Preview"
            />
          </div>
        </div>
      )}
    </div>
  );
};

// ─── Main Console ──────────────────────────────────────────────────────────────

const WebConsoleMain: React.FC<{
  baseUrl: string;
  nodeId: string;
  userInfo: UserInfo;
  onLogout: () => void;
}> = ({ baseUrl, nodeId, userInfo, onLogout }) => {
  const [conn, setConn] = useState<ConnectionState>({ mode: "relay", status: "connected", nodeId });
  const [storage, setStorage] = useState<StorageStats>({});
  const [transferLog, setTransferLog] = useState<string[]>([]);
  const [activeTransferName, setActiveTransferName] = useState("");
  const [activeTransferPct, setActiveTransferPct] = useState<number | null>(null);
  const [activeTransferBytes, setActiveTransferBytes] = useState<{ transferred: number, total: number } | null>(null);

  const handleActiveTransfer = useCallback((name: string, pct: number | null, transferred?: number, total?: number) => {
    setActiveTransferName(name);
    setActiveTransferPct(pct);
    if (transferred !== undefined && total !== undefined) {
      setActiveTransferBytes({ transferred, total });
    } else {
      setActiveTransferBytes(null);
    }
  }, []);

  // Load storage stats on mount
  useEffect(() => {
    (async () => {
      try {
        const res = await fetch(`${baseUrl}/api/status`, { headers: getHeaders() });
        if (res.ok) {
          const data = await res.json();
          if (data.storage) setStorage(data.storage);
        }
      } catch {}
    })();
  }, [baseUrl]);

  const addTransferLog = useCallback((msg: string) => {
    const line = `[${new Date().toLocaleTimeString()}] ${msg}`;
    setTransferLog((prev) => [line, ...prev].slice(0, 50));
  }, []);

  const handleLogout = async () => {
    try {
      await fetch(`${baseUrl}/api/auth/logout`, { method: "POST", headers: getHeaders() as any });
    } catch {}
    clearToken();
    onLogout();
  };

  return (
    <div style={S.page}>
      {/* ── Status Bar ──────────────────────────────────────────────────────── */}
      <div style={{
        border: "1px solid #999",
        padding: "6px 12px",
        marginBottom: 16,
        display: "flex",
        gap: 16,
        flexWrap: "wrap",
        alignItems: "center",
        fontFamily: "monospace",
        fontSize: 13,
      }}>
        <strong>Easy Storage Cloud</strong>
        <span>Node: {nodeId}</span>
        <span>Mode: {conn.mode.toUpperCase()}</span>
        <span style={{ color: conn.status === "connected" ? "#006600" : "#cc0000" }}>
          {conn.status.toUpperCase()}
        </span>
        <span>Role: <strong>{userInfo.role || "viewer"}</strong></span>
        {userInfo.username && <span>User: {userInfo.username}</span>}
        {userInfo.permissions && userInfo.permissions.length > 0 && (
          <span style={{ color: "#555" }}>
            Perms: {userInfo.permissions.join(", ")}
          </span>
        )}
        <button style={{ ...S.btn, marginLeft: "auto" }} onClick={handleLogout}>Logout</button>
      </div>

      {/* ── Storage Stats ─────────────────────────────────────────────────── */}
      {(storage.totalBytes != null) && (
        <div style={{ ...S.section, marginBottom: 16 }}>
          <h2 style={S.h2}>Storage</h2>
          <div style={{ fontFamily: "monospace", fontSize: 13 }}>
            Used: {fmtBytes(storage.usedBytes)} / Total: {fmtBytes(storage.totalBytes)} / Free: {fmtBytes(storage.freeBytes)}
          </div>
        </div>
      )}

      {/* ── File Browser ──────────────────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>File Browser</h2>
        <FileBrowser baseUrl={baseUrl} onTransferLog={addTransferLog} onActiveTransfer={handleActiveTransfer} />
      </div>

      {/* ── Transfer Log ──────────────────────────────────────────────────── */}
      <div style={S.section}>
        <h2 style={S.h2}>Transfer Log ({transferLog.length})</h2>
        <div style={S.logBox}>
          {activeTransferPct !== null && (
            <div style={{ color: "blue", fontWeight: "bold" }}>
              [Active] {activeTransferName}: {activeTransferPct}% 
              {activeTransferBytes && ` (${fmtBytes(activeTransferBytes.transferred)} / ${fmtBytes(activeTransferBytes.total)})`}
            </div>
          )}
          {transferLog.length === 0 && activeTransferPct === null && (
            <span style={{ color: "#888" }}>No transfers yet.</span>
          )}
          {transferLog.map((line, i) => (
            <div key={i}>{line}</div>
          ))}
        </div>
        <div style={{ marginTop: 4 }}>
          <button style={S.btn} onClick={() => setTransferLog([])}>Clear</button>
        </div>
      </div>
    </div>
  );
};

// ─── Node ID Entry (when no shareCode in URL) ──────────────────────────────────────────

const NodeIdEntry: React.FC<{ onSubmit: (id: string) => void }> = ({ onSubmit }) => {
  const [inputId, setInputId] = useState("");
  const [error, setError] = useState("");

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = inputId.trim();
    if (!trimmed) { setError("Node ID is required"); return; }
    onSubmit(trimmed);
  };

  return (
    <div style={{ maxWidth: 360, margin: "80px auto", padding: 24, border: "1px solid #999" }}>
      <h1 style={{ fontSize: 20, fontWeight: "bold", marginBottom: 4, fontFamily: "monospace" }}>
        Easy Storage Cloud
      </h1>
      <p style={{ fontSize: 12, color: "#666", marginBottom: 16 }}>
        Enter the Node ID from your Android app to connect.
      </p>
      <form onSubmit={handleSubmit}>
        <div style={{ marginBottom: 12 }}>
          <div style={{ marginBottom: 4 }}>Node ID:</div>
          <input
            style={{ ...S.input, width: "100%", boxSizing: "border-box", textTransform: "uppercase", letterSpacing: 2, fontFamily: "monospace", fontSize: 16 }}
            value={inputId}
            onChange={(e) => setInputId(e.target.value)}
            placeholder="e.g. 35E2110E7E"
            autoFocus
            required
          />
        </div>
        {error && <div style={S.errorBox}>{error}</div>}
        <button type="submit" style={{ ...S.btnPrimary, width: "100%", marginTop: 8 }}>
          Connect
        </button>
      </form>
    </div>
  );
};

// ─── Root ──────────────────────────────────────────────────────────────────────

const WebConsole: React.FC = () => {
  const [phase, setPhase] = useState<AuthPhase>("loading");
  const [userInfo, setUserInfo] = useState<UserInfo>({});
  const [baseUrl, setBaseUrl] = useState("");
  const [nodeId, setNodeId] = useState("");
  const [inviteCode, setInviteCode] = useState<string | undefined>();

  // Use react-router params to get shareCode from hash route (e.g. #/console/ABC123)
  const { shareCode: routeShareCode, subview: routeSubview } = useParams<{ shareCode?: string; subview?: string }>();

  useEffect(() => {
    // Determine baseUrl from current URL
    const { origin } = window.location;
    const base = origin; // For relay: full origin
    setBaseUrl(base);

    // Extract node ID from react-router params (hash route) or query string fallback
    const params = new URLSearchParams(window.location.search);
    const resolvedNodeId = (routeShareCode || params.get("nodeId") || "").trim().toUpperCase();
    const inviteFromQuery = params.get("invite") || routeSubview || undefined;
    setNodeId(resolvedNodeId);
    _currentNodeId = resolvedNodeId; // Set module-level for getHeaders()
    setInviteCode(inviteFromQuery);

    // If no nodeId is available, show the Node ID entry screen
    if (!resolvedNodeId) {
      setPhase("need_node_id");
      return;
    }

    // Check if already logged in
    const token = getToken();
    if (token) {
      // Try to validate token
      (async () => {
        try {
          const res = await fetch(`${base}/api/auth/me`, {
            headers: getHeaders({ Authorization: `Bearer ${token}` }),
          });
          if (res.ok) {
            const data = await res.json();
            setUserInfo({ role: data.role, username: data.username, permissions: data.permissions });
            setPhase("console");
          } else {
            clearToken();
            setPhase("login");
          }
        } catch {
          clearToken();
          setPhase("login");
        }
      })();
    } else {
      setPhase("login");
    }
  }, [routeShareCode, routeSubview]);

  const handleAuthSuccess = (role: string, permissions: string[]) => {
    setUserInfo({ role, permissions });
    setPhase("console");
  };

  const handleLogout = () => {
    setPhase("login");
  };

  if (phase === "loading") {
    return (
      <div style={{ ...S.page, textAlign: "center", paddingTop: 80, fontFamily: "monospace" }}>
        Connecting…
      </div>
    );
  }

  if (phase === "need_node_id") {
    return <NodeIdEntry onSubmit={(id) => {
      const upper = id.trim().toUpperCase();
      setNodeId(upper);
      _currentNodeId = upper;
      setPhase("login");
    }} />;
  }

  if (phase === "login") {
    return (
      <AuthGate
        baseUrl={baseUrl}
        nodeId={nodeId}
        inviteCode={inviteCode}
        onSuccess={handleAuthSuccess}
      />
    );
  }

  return (
    <WebConsoleMain
      baseUrl={baseUrl}
      nodeId={nodeId}
      userInfo={userInfo}
      onLogout={handleLogout}
    />
  );
};

export { WebConsole };
export default WebConsole;

