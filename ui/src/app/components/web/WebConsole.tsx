import React, { useState, useEffect, useCallback, useRef } from "react";
import { useParams } from "react-router";
import { useAuth } from "./components/web/hooks/useAuth";
import { uploadManager } from "../../lib/upload/UploadManager";
import { createTarArchiveStream, filesToArchiveEntries, type ArchiveSourceFile } from "../../lib/upload/tarStream";
import { consoleFetch } from "../../lib/apiUtils";
import SyncDashboard from "./components/SyncDashboard";
import { OwnerDashboard } from "./dashboards/OwnerDashboard";
import { ManagerDashboard } from "./dashboards/ManagerDashboard";
import { ContributorDashboard } from "./dashboards/ContributorDashboard";
import { ViewerDashboard } from "./dashboards/ViewerDashboard";
import AdvancedSearch from "./AdvancedSearch";
import { useSyncStatus } from "../../hooks/useSyncStatus";
import ShareModal from "./components/ShareModal";
import NodesPanel from "./NodesPanel";
import ShareManager from "./components/ShareManager";
import { ActivityDashboard } from "./components/ActivityDashboard";
import { 
  enqueue, 
  replayAll, 
  cancel, 
  clear, 
  getAllActions, 
  setConnectionRestoredListener,
  showToast,
  type QueuedAction,
  type ActionStatus 
} from "./console/ActionQueue";
import { toast } from "sonner";

// ─── Types ────────────────────────────────────────────────────────────────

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
  free?: number | string;
  used?: number;
  total?: number;
}

interface ConnectionState {
  mode: "relay" | "p2p" | "local";
  status: "connecting" | "connected" | "error" | "idle" | "disconnected";
  nodeId?: string;
  detail?: string;
}

interface UserInfo {
  role?: string;
  username?: string;
  displayName?: string;
  profileId?: string;
  permissions?: string[];
}

type AuthPhase = "loading" | "need_node_id" | "login" | "console";

// ─── Constants ────────────────────────────────────────────────────────────

const SESSION_KEY = "node_session_token";

// ─── Helpers ──────────────────────────────────────────────────────────────

function formatBytes(bytes?: number): string {
  if (!bytes || bytes === 0) return "0 B";
  const k = 1024;
  const sizes = ['Bytes', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
}

function formatDate(ms?: number): string {
  if (!ms) return "—";
  return new Date(ms).toLocaleString();
}

function relativeTime(ts?: number): string {
  if (!ts) return 'never';
  const diff = Math.floor((Date.now() - ts) / 1000);
  if (diff < 60) return 'just now';
  if (diff < 3600) return `${Math.floor(diff / 60)} min ago`;
  return `${Math.floor(diff / 3600)} hr ago`;
}

function getToken(): string | null {
  return sessionStorage.getItem(SESSION_KEY);
}

function setToken(t: string) {
  sessionStorage.setItem(SESSION_KEY, t);
  try { sessionStorage.setItem('node_login_timestamp', String(Date.now())); } catch(e) {}
}

function clearToken() {
  sessionStorage.removeItem(SESSION_KEY);
  try { sessionStorage.removeItem('node_login_timestamp'); } catch(e) {}
}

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

function cleanPath(p: string): string {
  return p.replace(/\/\/+/g, '/');
}

type BrowserFile = File & { webkitRelativePath?: string };

function getWebkitRelativePath(file: File): string {
  return ((file as BrowserFile).webkitRelativePath || '').replace(/\\/g, '/').replace(/^\/+/, '');
}

function getUploadDisplayName(files: File[], isFolderUpload: boolean): string {
  if (isFolderUpload) {
    const firstRoot = getWebkitRelativePath(files[0]!)
      .split('/')
      .filter(Boolean)[0];
    return firstRoot || `${files.length} folder files`;
  }
  return files.length === 1 ? files[0]!.name : `${files.length} files`;
}

function validateFolderArchiveEntries(paths: string[]) {
  if (paths.length === 0) {
    throw new Error('Folder upload contains no files.');
  }

  for (const relativePath of paths) {
    const segments = relativePath.split('/').filter(Boolean);
    if (segments.length < 2) {
      throw new Error(`Folder upload path is missing its top-level folder: ${relativePath}`);
    }
  }
}

async function postFolderManifest(baseUrl: string, currentPath: string, entries: ArchiveSourceFile[]) {
  const normalizedBaseUrl = baseUrl.replace(/\/+$/, '');
  const manifestPath = currentPath === '/' ? '' : currentPath;
  const body = JSON.stringify(entries.map((entry) => ({
    relativePath: entry.path,
    size: entry.size,
    lastModified: entry.lastModified,
  })));

  const res = await consoleFetch(`${normalizedBaseUrl}/api/folder_manifest?path=${encodeURIComponent(manifestPath)}`, {
    method: 'POST',
    headers: { ...getHeaders(), 'Content-Type': 'application/json' },
    body,
  });

  const payload = await parseUploadJson(res);
  if (res.status !== 200) {
    throw new Error(`Folder manifest failed (${res.status}): ${extractUploadError(payload) || res.statusText || 'manifest was not accepted'}`);
  }
  if (typeof payload === 'object' && payload && 'success' in payload && (payload as { success?: unknown }).success === false) {
    throw new Error(`Folder manifest rejected: ${extractUploadError(payload) || 'Android node could not create the folder tree'}`);
  }
}

async function parseUploadJson(response: Response): Promise<unknown> {
  const text = await response.text().catch(() => '');
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

function extractUploadError(payload: unknown): string | null {
  if (!payload) return null;
  if (typeof payload === 'string') return payload;
  if (typeof payload !== 'object') return null;
  const maybePayload = payload as { error?: unknown; message?: unknown; details?: unknown; code?: unknown };
  return [maybePayload.message, maybePayload.error, maybePayload.details, maybePayload.code]
    .find((value): value is string => typeof value === 'string' && value.trim().length > 0) ?? null;
}

// ─── Auth Gate ────────────────────────────────────────────────────────────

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

  useEffect(() => {
    if (!inviteCode) return;
    (async () => {
      try {
        const res = await consoleFetch(`${baseUrl}/api/auth/invite/${encodeURIComponent(inviteCode)}`, {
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
      const res = await consoleFetch(`${baseUrl}/api/auth/verify?nodeId=${encodeURIComponent(nodeId)}`, {
        method: "POST",
        headers: { ...getHeaders(), "Content-Type": "application/json" },
        body: JSON.stringify({ username, password }),
      });

      let data: any = {};
      try {
        data = await res.json();
      } catch {
        data = {};
      }

      if (!res.ok) {
        if (res.status === 500) {
          setError(data.details || data.error || "Server error during authentication.");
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
      const roleRes = await consoleFetch(`${baseUrl}/api/auth/me`, { headers: getHeaders() });
      const roleData = roleRes.ok ? await roleRes.json() : {};
      onSuccess(roleData.role || data.role || "viewer", roleData.permissions || data.permissions || []);
    } catch (err) {
      setError("Cannot reach the node. Check your connection.");
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="w-full max-w-xs mx-auto mt-12 p-6 bg-surface/80 backdrop-blur-sm rounded-xl border border-divider">
      <h1 className="text-2xl font-bold text-center mb-2">Easy Storage Cloud</h1>
      <p className="text-center text-muted mb-6">Node: {nodeId || "(unknown)"}</p>

      <h2 className="text-lg font-semibold mb-3">Sign In</h2>
      <p className="text-sm text-muted mb-4">Use the credentials configured in the Android app.</p>
      <form onSubmit={handleLogin}>
        <div className="mb-4">
          <label className="block text-sm font-medium mb-1">Username:</label>
          <input
            className="w-full px-3 py-2 border border-divider rounded-md bg-surface/50 focus:border-primary focus:ring-primary/20"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            autoFocus
            required
          />
        </div>
        <div className="mb-4">
          <label className="block text-sm font-medium mb-1">Password:</label>
          <input
            type="password"
            className="w-full px-3 py-2 border border-divider rounded-md bg-surface/50 focus:border-primary focus:ring-primary/20"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />
        </div>
        {error && (
          <div className="p-3 bg-destructive/10 border border-destructive/20 rounded-md text-destructive">
            {error}
          </div>
        )}
        <button
          type="submit"
          className="w-full bg-primary text-white px-4 py-2 rounded-md hover:bg-primary/90 disabled:opacity-50"
          disabled={loading}
        >
          {loading ? "Signing in…" : "Sign In"}
        </button>
      </form>
    </div>
  );
};

// ─── File Browser Interface ───────────────────────────────────────────────

const FileBrowserInterface: React.FC<{
  baseUrl: string;
  userInfo?: UserInfo;
  onTransferLog: (msg: string) => void;
  onActiveTransfer: (name: string, pct: number | null, transferred?: number, total?: number) => void;
}> = ({ baseUrl, userInfo, onTransferLog, onActiveTransfer }) => {
  const [path, setPath] = useState("/");
  const [files, setFiles] = useState<FileEntry[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [newFolderName, setNewFolderName] = useState("");
  const [renaming, setRenaming] = useState<FileEntry | null>(null);
  const [renameTo, setRenameTo] = useState("");
  const [uploadPct, setUploadPct] = useState<number | null>(null);
  const [uploadBytes, setUploadBytes] = useState<{ transferred: number; total: number } | null>(null);
  const [uploadName, setUploadName] = useState("");
  const [downloadPct, setDownloadPct] = useState<number | null>(null);
  const [downloadBytes, setDownloadBytes] = useState<{ transferred: number; total: number } | null>(null);
  const [downloadName, setDownloadName] = useState("");
  const [isDragging, setIsDragging] = useState(false);
  const [isSearchActive, setIsSearchActive] = useState(false);
  const [activeSearchQuery, setActiveSearchQuery] = useState("");
  const [totalFilteredCount, setTotalFilteredCount] = useState<number | null>(null);
  const [storageWarning, setStorageWarning] = useState<{ percentage: number, remainingBytes: number } | null>(null);
  const [isWarningDismissed, setIsWarningDismissed] = useState(() => sessionStorage.getItem("storage_warning_dismissed") === "true");
  const fileInputRef = useRef<HTMLInputElement>(null);
  const dirInputRef = useRef<HTMLInputElement>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [shareModalOpen, setShareModalOpen] = React.useState(false);
  const [shareTarget, setShareTarget] = React.useState<string>("");
  const { entriesMap, refresh: refreshSync } = useSyncStatus(baseUrl, getHeaders as any);
  const [previewDownloadUrl, setPreviewDownloadUrl] = useState<string | null>(null);
  const [previewName, setPreviewName] = useState("");
  const [hasMore, setHasMore] = useState(false);
  const currentOffsetRef = useRef(0);
  const isFetchingRef = useRef(false);
  const observerRef = useRef<IntersectionObserver | null>(null);
  
  // Action Queue state
  const [queuedActions, setQueuedActions] = useState<QueuedAction[]>([]);
  const [isReplaying, setIsReplaying] = useState(false);
  const [replayCount, setReplayCount] = useState(0);
  const [connectionStatus, setConnectionStatus] = useState<ConnectionState['status']>('idle');
  const replayDebounceRef = useRef(0);

  const buildFileUrl = (file: FileEntry, isDownload: boolean = false, mediaToken?: string): string => {
    const params = new URLSearchParams({
      path: cleanPath(file.path),
    });
    if (mediaToken) params.set("token", mediaToken);
    if (_currentNodeId) params.set("nodeId", _currentNodeId);
    if (isDownload) params.set("download", "true");

    return `${baseUrl}/api/file-content?${params.toString()}`;
  };

  const loadFiles = useCallback(async (p: string, loadMore: boolean = false, retries: number = 3) => {
    if (isFetchingRef.current) return;
    isFetchingRef.current = true;
    if (!loadMore) setLoading(true);
    setError("");
    const token = getToken();
    if (!token) {
      if (retries > 0) {
        setTimeout(() => { isFetchingRef.current = false; loadFiles(p, loadMore, retries - 1); }, 300);
        return;
      } else {
        setLoading(false);
        isFetchingRef.current = false;
        return;
      }
    }

    const limit = 100;
    const offset = loadMore ? currentOffsetRef.current : 0;
    try {
      const res = await consoleFetch(`${baseUrl}/api/files?path=${encodeURIComponent(p)}&limit=${limit}&offset=${offset}`, {
        headers: getHeaders(),
      });
      if (!res.ok) { setError(`Failed to list files (${res.status})`); if (!loadMore) setFiles([]); }
      else {
        const data = await res.json();
        const fileList = Array.isArray(data) ? data : (data.items || data.entries || data.files || []);
        
        if (data.warning === "storage_low") {
          setStorageWarning({ percentage: data.percentage || 0, remainingBytes: data.remainingBytes || 0 });
        } else {
          setStorageWarning(null);
        }
        
        setTotalFilteredCount(data.total !== undefined ? data.total : null);
        
        if (loadMore) {
          setFiles(prev => [...prev, ...fileList]);
        } else {
          setFiles(fileList);
          setPath(p);
        }
        setHasMore(!!data.hasMore);
        const newOffset = offset + fileList.length;
        currentOffsetRef.current = newOffset;
      }
    } catch (e) {
      setError("Error loading files: " + String(e));
    } finally {
      setLoading(false);
      isFetchingRef.current = false;
    }
  }, [baseUrl]);

  const lastElementRef = useCallback((node: HTMLTableRowElement | null) => {
    if (isFetchingRef.current) return;
    if (observerRef.current) observerRef.current.disconnect();
    if (node && hasMore) {
      observerRef.current = new IntersectionObserver(entries => {
        if (entries[0].isIntersecting) {
          loadFiles(path, true);
        }
      }, { rootMargin: '200px' });
      observerRef.current.observe(node);
    }
  }, [hasMore, loadFiles, path]);

  useEffect(() => { loadFiles("/"); }, [loadFiles]);

  // Listen for connection state changes from WebRTC
  useEffect(() => {
    const handleConnectionChange = (e: CustomEvent) => {
      const status = e.detail?.status;
      if (status) {
        setConnectionStatus(status);
      }
    };
    
    const handleAgentStatus = (e: CustomEvent) => {
      const agentOnline = e.detail?.agentOnline;
      if (agentOnline !== undefined) {
        setConnectionStatus(agentOnline ? 'connected' : 'disconnected');
      }
    };

    window.addEventListener('p2p-connection-change', handleConnectionChange as EventListener);
    window.addEventListener('agent-status', handleAgentStatus as EventListener);
    
    return () => {
      window.removeEventListener('p2p-connection-change', handleConnectionChange as EventListener);
      window.removeEventListener('agent-status', handleAgentStatus as EventListener);
    };
  }, []);

  // Initialize action queue listener for connection restored
  useEffect(() => {
    setConnectionRestoredListener(() => {
      const now = Date.now();
      if (now - replayDebounceRef.current >= 5000) {
        replayDebounceRef.current = now;
        triggerReplay();
      }
    });

    // Load initial queued actions
    loadQueuedActions();
    
    return () => {
      setConnectionRestoredListener(null);
    };
  }, []);

  const loadQueuedActions = async () => {
    try {
      const actions = await getAllActions();
      // Filter to show only relevant actions (not old completed ones)
      const relevantActions = actions.filter(a => 
        a.status === 'PENDING' || a.status === 'REPLAYING' || 
        a.status === 'FAILED' || 
        (a.status === 'COMPLETED' && Date.now() - a.queuedAt < 24 * 60 * 60 * 1000) // Show completed from last 24h
      );
      setQueuedActions(relevantActions);
    } catch (e) {
      console.error('[ActionQueue] Failed to load actions:', e);
    }
  };

  const triggerReplay = async () => {
    if (isReplaying) return;
    
    const pendingActions = queuedActions.filter(a => a.status === 'PENDING');
    if (pendingActions.length === 0) return;
    
    setIsReplaying(true);
    setReplayCount(pendingActions.length);
    
    try {
      const result = await replayAll(baseUrl, getHeaders);
      if (result.success > 0) {
        toast.success(`Replayed ${result.success} queued action${result.success > 1 ? 's' : ''}`);
      }
      if (result.failed > 0) {
        toast.error(`${result.failed} action${result.failed > 1 ? 's' : ''} failed permanently`);
      }
      loadFiles(path);
    } catch (e) {
      console.error('[ActionQueue] Replay failed:', e);
      toast.error('Failed to replay queued actions');
    } finally {
      setIsReplaying(false);
      setReplayCount(0);
      loadQueuedActions();
    }
  };

  const navigate = (p: string) => {
    setIsSearchActive(false);
    setActiveSearchQuery("");
    loadFiles(p);
  };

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
    let mediaToken = "";
    try {
      const res = await consoleFetch(`/api/media/token?path=${encodeURIComponent(cleanPath(file.path))}`);
      if (res.ok) {
        const data = await res.json();
        mediaToken = data.token;
      }
    } catch(e) {}
    const url = buildFileUrl(file, true, mediaToken);
    onTransferLog(`Download started: ${file.name}`);
    
    setDownloadName(file.name);
    setDownloadPct(0);
    setDownloadBytes({ transferred: 0, total: file.size || 0 });

    try {
      const res = await consoleFetch(url, { headers: getHeaders() });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      
      const contentLength = res.headers.get('content-length');
      const total = contentLength ? parseInt(contentLength, 10) : (file.size || 0);
      
      let loaded = 0;
      const reader = res.body?.getReader();
      if (!reader) throw new Error("ReadableStream not supported");
      
      const chunks: Uint8Array[] = [];
      
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        if (value) {
          chunks.push(value);
          loaded += value.length;
          const pct = total ? Math.min(100, Math.round((loaded / total) * 100)) : 0;
          setDownloadPct(pct);
          setDownloadBytes({ transferred: loaded, total });
        }
      }
      
      const blob = new Blob(chunks);
      const objectUrl = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = objectUrl;
      a.download = file.name;
      a.click();
      URL.revokeObjectURL(objectUrl);
      
      onTransferLog(`Downloaded: ${file.name}`);
    } catch (e) {
      onTransferLog(`Download failed: ${file.name}`);
      console.error(e);
    } finally {
      setTimeout(() => {
        setDownloadPct(null);
        setDownloadBytes(null);
        setDownloadName("");
      }, 3000);
    }
  };

  const handleDelete = async (file: FileEntry) => {
    if (!window.confirm(`Delete "${file.name}"?`)) return;
    
    // Check connection status - if not connected, enqueue instead
    if (connectionStatus !== 'connected') {
      const action = {
        id: crypto.randomUUID(),
        type: 'delete' as const,
        payload: {
          path: cleanPath(file.path),
          name: file.name,
        },
        queuedAt: Date.now(),
        status: 'PENDING' as const,
        attempts: 0,
      };
      await enqueue(action);
      setQueuedActions(prev => [...prev, action]);
      toast('Action queued — will run when reconnected');
      loadQueuedActions();
      return;
    }
    
    try {
      const res = await consoleFetch(`${baseUrl}/api/delete?path=${encodeURIComponent(cleanPath(file.path))}`, {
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

  const handleToggleFolderSync = async (folderPath: string) => {
    const isSynced = !!entriesMap?.[folderPath];
    if (isSynced) {
      if (!window.confirm(`Disable sync for "${folderPath}"?`)) return;
      try {
        const res = await consoleFetch(`${baseUrl}/api/sync/folders?path=${encodeURIComponent(folderPath)}`, {
          method: "DELETE",
          headers: getHeaders(),
        });
        if (res.ok) refreshSync();
      } catch (e) {
        alert("Disable sync failed: " + String(e));
      }
    } else {
      try {
        const body = JSON.stringify({ path: folderPath, intervalHours: 24 });
        const res = await consoleFetch(`${baseUrl}/api/sync/folders`, {
          method: "POST",
          headers: { "Content-Type": "application/json", ...getHeaders() },
          body,
        });
        if (res.ok) refreshSync();
      } catch (e) {
        alert("Enable sync failed: " + String(e));
      }
    }
  };

  const handleCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) return;
    const fullPath = path === "/" ? `/${name}` : `${path}/${name}`;
    
    // Check connection status - if not connected, enqueue instead
    if (connectionStatus !== 'connected') {
      const action = {
        id: crypto.randomUUID(),
        type: 'mkdir' as const,
        payload: {
          path: path === "/" ? "" : path,
          name,
        },
        queuedAt: Date.now(),
        status: 'PENDING' as const,
        attempts: 0,
      };
      await enqueue(action);
      setQueuedActions(prev => [...prev, action]);
      toast('Action queued — will run when reconnected');
      setNewFolderName("");
      loadQueuedActions();
      return;
    }
    
    try {
      const params = new URLSearchParams();
      params.append("path", path === "/" ? "" : path);
      params.append("name", name);
      const res = await consoleFetch(`${baseUrl}/api/mkdir`, {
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
    
    // Check connection status - if not connected, enqueue instead
    if (connectionStatus !== 'connected') {
      const action = {
        id: crypto.randomUUID(),
        type: 'rename' as const,
        payload: {
          path: path === "/" ? "" : path,
          oldName: renaming.name,
          newName: renameTo.trim(),
        },
        queuedAt: Date.now(),
        status: 'PENDING' as const,
        attempts: 0,
      };
      await enqueue(action);
      setQueuedActions(prev => [...prev, action]);
      toast('Action queued — will run when reconnected');
      setRenaming(null);
      setRenameTo("");
      loadQueuedActions();
      return;
    }
    
    try {
      const params = new URLSearchParams();
      params.append("path", path === "/" ? "" : path);
      params.append("oldName", renaming.name);
      params.append("newName", renameTo.trim());
      const res = await consoleFetch(`${baseUrl}/api/rename`, {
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

    const selectedFiles = Array.from(fs);
    const isFolderUpload = selectedFiles.some((file) => getWebkitRelativePath(file).length > 0);
    const displayName = getUploadDisplayName(selectedFiles, isFolderUpload);

    // Check connection status - if not connected, enqueue instead
    if (connectionStatus !== 'connected') {
      const action = {
        id: crypto.randomUUID(),
        type: 'upload' as const,
        payload: {
          files: selectedFiles,
          targetPath: path,
          isFolderUpload,
          displayName,
        },
        queuedAt: Date.now(),
        status: 'PENDING' as const,
        attempts: 0,
      };
      await enqueue(action);
      setQueuedActions(prev => [...prev, action]);
      toast('Action queued — will run when reconnected');
      loadQueuedActions();
      e.target.value = "";
      return;
    }

    setError("");
    setUploadName(displayName);
    setUploadPct(0);
    setUploadBytes({ transferred: 0, total: selectedFiles.reduce((sum, file) => sum + file.size, 0) });

    try {
      if (isFolderUpload) {
        const archiveEntries = filesToArchiveEntries(selectedFiles);
        validateFolderArchiveEntries(archiveEntries.map((entry) => entry.path));
        const archive = createTarArchiveStream(archiveEntries);
        setUploadBytes({ transferred: 0, total: archive.byteLength });
        await postFolderManifest(baseUrl, path, archiveEntries);
        onTransferLog(`Folder manifest accepted: ${displayName}`);
      }

      await uploadManager.enqueue(
        selectedFiles,
        path,
        sessionStorage.getItem(SESSION_KEY),
        baseUrl,
        {
          onProgress: (sent, total, status, errorMessage) => {
            if (status === 'error' || status === 'partial') {
              const message = errorMessage || `Upload failed for ${displayName}`;
              setError(message);
              onTransferLog(message);
              return;
            }

            const pct = total > 0 ? Math.min(100, Math.round((sent / total) * 100)) : 0;
            setUploadPct(pct);
            setUploadBytes({ transferred: sent, total });
          },
          onComplete: () => {
            setUploadPct(null);
            setUploadBytes(null);
            setUploadName("");
            onTransferLog(`Uploaded: ${displayName}`);
            loadFiles(path);
          },
          onError: (uploadError) => {
            const message = `Upload failed for ${displayName}: ${uploadError.message}`;
            setError(message);
            setUploadPct(null);
            setUploadBytes(null);
            setUploadName("");
            onTransferLog(message);
          },
        },
        getHeaders(),
      );
    } catch (uploadError) {
      const message = uploadError instanceof Error
        ? uploadError.message
        : `Upload failed for ${displayName}: ${String(uploadError)}`;
      setError(message);
      setUploadPct(null);
      setUploadBytes(null);
      setUploadName("");
      onTransferLog(message);
    } finally {
      e.target.value = "";
    }
  };

  const handlePreview = async (file: FileEntry) => {
    let mediaToken = "";
    try {
      const res = await consoleFetch(`/api/media/token?path=${encodeURIComponent(cleanPath(file.path))}`);
      if (res.ok) {
        const data = await res.json();
        mediaToken = data.token;
      }
    } catch(e) {}
    const url = buildFileUrl(file, false, mediaToken);
    setPreviewUrl(url);
    setPreviewDownloadUrl(buildFileUrl(file, true, mediaToken));
    setPreviewName(file.name);
  };

  return (
    <div className="relative min-h-[50vh] p-4 flex-1 overflow-auto">
      {/* Replay Banner */}
      {isReplaying && replayCount > 0 && (
        <div className="fixed top-16 left-0 right-0 z-40 bg-primary/95 text-primary-foreground px-4 py-2 flex items-center justify-between shadow-lg animate-slide-down">
          <div className="flex items-center gap-2">
            <div className="w-4 h-4 border-2 border-current border-t-transparent rounded-full animate-spin" />
            <span className="font-medium">Replaying {replayCount} queued action{replayCount > 1 ? 's' : ''}…</span>
          </div>
        </div>
      )}

      {/* Action Queue Section - visible only when there are queued, replaying, or recently failed actions */}
      {(queuedActions.length > 0) && (
        <div className="mb-4 bg-surface border border-border rounded-xl shadow-xs overflow-hidden">
          <div className="px-4 py-3 bg-surface-hover/50 border-b border-border flex items-center justify-between">
            <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
              <svg className="w-4 h-4 text-primary" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 6h16M4 12h16M4 18h16" /></svg>
              Action Queue ({queuedActions.filter(a => a.status !== 'COMPLETED').length} pending)
            </h3>
            {queuedActions.some(a => a.status === 'COMPLETED' || a.status === 'FAILED') && (
              <button
                onClick={async () => {
                  await clear();
                  loadQueuedActions();
                }}
                className="px-3 py-1 text-xs font-medium text-muted-foreground hover:text-foreground bg-surface border border-border rounded-lg transition-colors"
              >
                Clear Completed
              </button>
            )}
          </div>
          <div className="divide-y divide-border">
            {queuedActions
              .filter(a => a.status !== 'COMPLETED' || Date.now() - a.queuedAt < 24 * 60 * 60 * 1000)
              .sort((a, b) => {
                // Sort by status priority: REPLAYING > PENDING > FAILED > COMPLETED
                const statusOrder = { 'REPLAYING': 0, 'PENDING': 1, 'FAILED': 2, 'COMPLETED': 3 };
                if (statusOrder[a.status] !== statusOrder[b.status]) {
                  return statusOrder[a.status] - statusOrder[b.status];
                }
                // Within same status, sort by queuedAt
                return a.queuedAt - b.queuedAt;
              })
              .map((action, index) => (
                <div 
                  key={action.id} 
                  className="px-4 py-3 flex items-center gap-3 hover:bg-surface-hover/50 transition-colors"
                  style={{ opacity: action.status === 'COMPLETED' ? 0.6 : 1 }}
                >
                  {/* Action Type Icon */}
                  <div className={`flex-shrink-0 w-8 h-8 rounded-lg flex items-center justify-center ${
                    action.type === 'upload' ? 'bg-blue-500/10 text-blue-500' :
                    action.type === 'delete' ? 'bg-red-500/10 text-red-500' :
                    action.type === 'rename' ? 'bg-amber-500/10 text-amber-500' :
                    'bg-green-500/10 text-green-500'
                  }`}>
                    {action.type === 'upload' && (
                      <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-8l-4-4m0 0L8 8m4-4v12" /></svg>
                    )}
                    {action.type === 'delete' && (
                      <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" /></svg>
                    )}
                    {action.type === 'rename' && (
                      <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M11 5H6a2 2 0 00-2 2v11a2 2 0 002 2h11a2 2 0 002-2v-5m-1.414-9.414a2 2 0 112.828 2.828L11.828 15H9v-2.828l8.586-8.586z" /></svg>
                    )}
                    {action.type === 'mkdir' && (
                      <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 7v10a2 2 0 002 2h14a2 2 0 002-2V9a2 2 0 00-2-2h-6l-2-2H5a2 2 0 00-2 2z" /></svg>
                    )}
                  </div>
                  
                  {/* Description */}
                  <div className="flex-1 min-w-0">
                    <p className="text-sm font-medium text-foreground truncate">
                      {action.type === 'upload' && (
                        <>Upload {action.payload.displayName} to {action.payload.targetPath === '/' ? 'root' : action.payload.targetPath}</>
                      )}
                      {action.type === 'delete' && (
                        <>Delete {action.payload.name}</>
                      )}
                      {action.type === 'rename' && (
                        <>Rename {action.payload.oldName} to {action.payload.newName}</>
                      )}
                      {action.type === 'mkdir' && (
                        <>Create folder {action.payload.name} in {action.payload.path === '' ? 'root' : action.payload.path}</>
                      )}
                    </p>
                    <p className="text-xs text-muted-foreground font-mono">
                      Queued: {new Date(action.queuedAt).toLocaleTimeString()}
                    </p>
                  </div>
                  
                  {/* Status Badge */}
                  <span className={`shrink-0 px-2 py-1 rounded-full text-xs font-medium ${
                    action.status === 'PENDING' ? 'bg-yellow-500/10 text-yellow-600' :
                    action.status === 'REPLAYING' ? 'bg-blue-500/10 text-blue-600 animate-pulse' :
                    action.status === 'COMPLETED' ? 'bg-green-500/10 text-green-600' :
                    'bg-red-500/10 text-red-600'
                  }`}>
                    {action.status}
                  </span>
                  
                  {/* Actions */}
                  <div className="flex items-center gap-1 shrink-0">
                    {(action.status === 'PENDING' || action.status === 'FAILED') && (
                      <button
                        onClick={() => {
                          // Move up in queue
                          const newActions = [...queuedActions];
                          const idx = newActions.findIndex(a => a.id === action.id);
                          if (idx > 0) {
                            [newActions[idx], newActions[idx - 1]] = [newActions[idx - 1], newActions[idx]];
                            setQueuedActions(newActions);
                          }
                        }}
                        className="p-1.5 rounded hover:bg-surface-hover transition-colors text-muted-foreground hover:text-foreground"
                        title="Move up"
                        disabled={index === 0}
                      >
                        <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M5 15l7-7 7 7" /></svg>
                      </button>
                    )}
                    {(action.status === 'PENDING' || action.status === 'FAILED' || action.status === 'REPLAYING') && (
                      <button
                        onClick={async () => {
                          await cancel(action.id);
                          loadQueuedActions();
                        }}
                        className="p-1.5 rounded hover:bg-destructive/10 transition-colors text-muted-foreground hover:text-destructive"
                        title="Cancel"
                      >
                        <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" /></svg>
                      </button>
                    )}
                  </div>
                </div>
              ))}
          </div>
        </div>
      )}

      {/* Storage Warning Banner */}
      {storageWarning && !isWarningDismissed && (
        <div className="mb-4 p-3 bg-red-500/10 border border-red-500/30 rounded-md text-red-500 flex justify-between items-center text-sm shadow-sm">
          <span>
            <strong>Warning:</strong> Device storage is nearly full — {formatBytes(storageWarning.remainingBytes)} remaining.
          </span>
          <button 
            onClick={() => { setIsWarningDismissed(true); sessionStorage.setItem("storage_warning_dismissed", "true"); }} 
            className="p-1 hover:bg-black/10 rounded ml-4 transition-colors"
          >
            ✕
          </button>
        </div>
      )}
      
      {/* Search Bar Component (Fix 6: Duplicate search bar removed) */}
      <div className="mb-4">
        <AdvancedSearch 
          baseUrl={baseUrl} 
          tokenHeaders={getHeaders()} 
          onResults={(items, total, hasMore, offset, queryStr) => {
            if (queryStr) {
              setIsSearchActive(true);
              setActiveSearchQuery(queryStr);
              setFiles(items.map((it:any) => ({ name: it.name, path: it.path, isDirectory: false, size: it.size, modifiedAt: it.modifiedAt, mimeType: it.mimeType })));
              setTotalFilteredCount(total);
              setHasMore(hasMore);
              currentOffsetRef.current = offset;
            } else {
              setIsSearchActive(false);
              setActiveSearchQuery("");
              loadFiles(path, false);
            }
          }} 
        />
      </div>

      {/* Advanced Search Results Header (Fix 7) */}
      {isSearchActive && (
        <div className="mb-4 p-3 bg-surface border border-border rounded-xl flex items-center justify-between shadow-xs">
          <span className="text-sm font-semibold text-foreground">
            Search results for "{activeSearchQuery}" — {totalFilteredCount ?? files.length} files found
          </span>
          <button
            onClick={() => {
              setIsSearchActive(false);
              setActiveSearchQuery("");
              loadFiles(path, false);
            }}
            className="px-3 py-1 bg-surface-hover text-foreground border border-border rounded-lg text-xs font-medium hover:bg-surface transition-colors"
          >
            Clear Search
          </button>
        </div>
      )}

      {/* Breadcrumb */}
      {!isSearchActive && (
        <div className="mb-3">
          <div className="flex items-center gap-1.5 text-sm text-muted-foreground">
            <span className="font-semibold text-foreground">Path:</span>
            {breadcrumbs().map((crumb, i, arr) => (
              <React.Fragment key={crumb.path}>
                <a
                  href="#"
                  onClick={(e) => { e.preventDefault(); navigate(crumb.path); }}
                  className="text-primary font-medium hover:underline"
                >
                  {crumb.label}
                </a>
                {i < arr.length - 1 && <span>/</span>}
              </React.Fragment>
            ))}
          </div>
        </div>
      )}

      {/* Action Bar */}
      <div className="flex flex-wrap items-center gap-3 mb-4 bg-surface p-3 rounded-xl border border-border shadow-xs">
        {/* Permission Check for Mutate Buttons */}
        {userInfo?.role !== 'viewer' && (!userInfo?.role || userInfo?.role === 'owner' || userInfo?.role === 'manager' || (userInfo?.role === 'contributor' && userInfo.profileId && path.startsWith(`/Workspace/${userInfo.profileId}`))) && (
          <>
            <button
              onClick={() => fileInputRef.current?.click()}
              className="flex items-center gap-2 px-4 py-2 bg-primary text-primary-foreground rounded-lg font-medium text-sm hover:bg-primary/90 transition-colors shadow-xs"
            >
              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-8l-4-4m0 0L8 8m4-4v12" /></svg>
              Upload Files
            </button>
            <button
              onClick={() => dirInputRef.current?.click()}
              className="flex items-center gap-2 px-4 py-2 bg-surface-hover text-foreground border border-border rounded-lg font-medium text-sm hover:bg-surface transition-colors"
            >
              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 7v10a2 2 0 002 2h14a2 2 0 002-2V9a2 2 0 00-2-2h-6l-2-2H5a2 2 0 00-2 2z" /></svg>
              Upload Folder
            </button>
            <div className="h-6 w-px bg-border mx-1"></div>
            <div className="flex-1 min-w-[200px] flex items-center gap-2">
              <div className="relative flex-1">
                <svg className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 6v6m0 0v6m0-6h6m-6 0H6" /></svg>
                <input
                  className="w-full bg-surface border border-border focus:border-primary rounded-lg pl-9 pr-4 py-2 text-sm outline-none transition-all"
                  placeholder="New folder name…"
                  value={newFolderName}
                  onChange={(e) => setNewFolderName(e.target.value)}
                  onKeyDown={(e) => { if (e.key === "Enter") handleCreateFolder(); }}
                />
              </div>
              <button
                onClick={handleCreateFolder}
                disabled={!newFolderName.trim()}
                className="px-4 py-2 bg-surface-hover text-foreground border border-border rounded-lg font-medium text-sm hover:bg-surface transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
              >
                Create
              </button>
            </div>
            <input ref={fileInputRef} type="file" multiple className="hidden" onChange={handleUploadFiles} />
            <input ref={dirInputRef} type="file" multiple webkitdirectory="" className="hidden" onChange={handleUploadFiles} />
          </>
        )}
        <button
          onClick={() => loadFiles(path)}
          className="p-2 text-muted-foreground hover:text-foreground hover:bg-surface-hover rounded-lg transition-colors ml-auto"
          title="Refresh"
        >
          <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" /></svg>
        </button>
      </div>

      {error && (
        <div className="mb-4 p-3 bg-destructive/10 border border-destructive/20 rounded-md text-destructive text-sm">
          {error}
        </div>
      )}
      {loading && <div className="mb-4 text-sm text-muted-foreground">Loading…</div>}

      {/* File Table (Fix 2 & Fix 5 & Fix 7) */}
      <div className="bg-surface border border-border overflow-x-auto rounded-xl shadow-xs mb-6">
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="bg-surface-hover/50 border-b border-border">
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Name</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider hidden sm:table-cell">Type</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Size</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider hidden md:table-cell">Modified</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider text-right">Actions</th>
            </tr>
          </thead>
          <tbody>
            {path !== "/" && !isSearchActive && (
              <tr className="border-b border-border hover:bg-surface-hover/50 transition-colors">
                <td colSpan={5} className="py-2 px-4">
                  <button
                    onClick={(e) => { e.preventDefault(); const parent = path.substring(0, path.lastIndexOf("/")) || "/"; navigate(parent); }}
                    className="flex items-center gap-2 text-primary hover:text-primary/80 transition-colors font-medium text-sm"
                  >
                    <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M11 17l-5-5m0 0l5-5m-5 5h12" /></svg>
                    Back (up)
                  </button>
                </td>
              </tr>
            )}
            {files.length === 0 && !loading && (
              <tr>
                <td colSpan={5} className="text-center py-12 text-muted-foreground bg-surface/30">
                  <div className="flex flex-col items-center justify-center">
                    <svg className="w-12 h-12 text-muted-foreground/30 mb-3" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" /></svg>
                    <span className="text-base font-semibold text-foreground mb-1">
                      {isSearchActive ? "No files match your search" : "This folder is empty"}
                    </span>
                    {isSearchActive && (
                      <button
                        onClick={() => {
                          setIsSearchActive(false);
                          setActiveSearchQuery("");
                          loadFiles(path, false);
                        }}
                        className="mt-3 px-4 py-1.5 bg-primary text-primary-foreground text-xs font-medium rounded-lg hover:bg-primary/90 transition-colors"
                      >
                        Clear Filters
                      </button>
                    )}
                  </div>
                </td>
              </tr>
            )}
            {files.map((file) => {
              const syncInfo = entriesMap?.[file.path];
              return (
                <tr key={file.path} className="border-b border-border/50 hover:bg-surface-hover/60 transition-colors group">
                  <td className="py-3 px-4">
                    {file.isDirectory ? (
                      <button
                        onClick={(e) => { e.preventDefault(); navigate(cleanPath(file.path)); }}
                        className="flex items-center gap-3 text-foreground hover:text-primary transition-colors text-sm font-medium w-full text-left"
                      >
                        <svg className="w-5 h-5 text-accent shrink-0" fill="currentColor" viewBox="0 0 20 20"><path d="M2 6a2 2 0 012-2h5l2 2h5a2 2 0 012 2v6a2 2 0 01-2 2H4a2 2 0 01-2-2V6z" /></svg>
                        <div className="flex flex-col min-w-0">
                          <div className="flex items-center gap-1.5">
                            <span className="truncate">{file.name}</span>
                            {/* Fix 5: Sync Status Badge */}
                            {syncInfo && (
                              <span 
                                title={`Last sync: ${syncInfo.lastSyncTimestamp ? relativeTime(syncInfo.lastSyncTimestamp) : 'never'}`} 
                                className={`ml-2 inline-block h-2.5 w-2.5 rounded-full shrink-0 cursor-help ${
                                  syncInfo.status === 'SYNCED' ? 'bg-green-500' : 
                                  syncInfo.status === 'SYNCING' ? 'bg-blue-500 animate-spin' : 
                                  syncInfo.status === 'ERROR' ? 'bg-red-500' : 'bg-gray-400'
                                }`}
                              />
                            )}
                          </div>
                          {isSearchActive && (
                            <span className="text-[11px] text-muted-foreground font-mono block truncate">{file.path}</span>
                          )}
                        </div>
                      </button>
                    ) : (
                      <div className="flex items-center gap-3 text-sm font-medium text-foreground">
                        <svg className="w-5 h-5 text-muted-foreground shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M7 21h10a2 2 0 002-2V9.414a1 1 0 00-.293-.707l-5.414-5.414A1 1 0 0012.586 3H7a2 2 0 00-2 2v14a2 2 0 002 2z" /></svg>
                        <div className="flex flex-col min-w-0">
                          <span className="truncate">{file.name}</span>
                          {isSearchActive && (
                            <span className="text-[11px] text-muted-foreground font-mono block truncate">{file.path}</span>
                          )}
                        </div>
                      </div>
                    )}
                  </td>
                  <td className="py-3 px-4 text-sm text-muted-foreground hidden sm:table-cell">
                    {file.isDirectory ? <span className="px-2 py-0.5 rounded-full bg-surface text-[10px] font-semibold tracking-wider border border-border">DIR</span> : <span className="px-2 py-0.5 rounded-full bg-primary/10 text-[10px] font-semibold tracking-wider text-primary border border-primary/20 truncate max-w-[100px] inline-block">{file.mimeType || "FILE"}</span>}
                  </td>
                  <td className="py-3 px-4 text-sm font-mono text-muted-foreground">{file.isDirectory ? "—" : formatBytes(file.size)}</td>
                  <td className="py-3 px-4 text-sm text-muted-foreground hidden md:table-cell">{formatDate(file.modifiedAt)}</td>
                  
                  {/* Fix 2: Action buttons ALWAYS visible on every row */}
                  <td className="py-2 px-4 text-right">
                    <div className="flex justify-end items-center gap-1">
                      {file.isDirectory ? (
                        <>
                          <button
                            onClick={() => navigate(cleanPath(file.path))}
                            className="p-1.5 rounded-md text-muted-foreground hover:text-primary hover:bg-surface-hover transition-colors"
                            title="Open folder"
                          >
                            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 7v10a2 2 0 002 2h14a2 2 0 002-2V9a2 2 0 00-2-2h-6l-2-2H5a2 2 0 00-2 2z" /></svg>
                          </button>
                          {/* Permissions Check for Share and Delete */}
                          {userInfo?.role !== 'viewer' && (!userInfo?.role || userInfo?.role === 'owner' || userInfo?.role === 'manager' || (userInfo?.role === 'contributor' && path.startsWith('/Workspace/'))) && (
                            <>
                              <button
                                onClick={() => { setShareTarget(file.path); setShareModalOpen(true); }}
                                className="p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-surface-hover transition-colors"
                                title="Share link"
                              >
                                <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M8.684 13.342C8.886 12.938 9 12.482 9 12c0-.482-.114-.938-.316-1.342m0 2.684a3 3 0 110-2.684m0 2.684l6.632 3.316m-6.632-6l6.632-3.316m0 0a3 3 0 105.367-2.684 3 3 0 00-5.367 2.684zm0 9.316a3 3 0 105.368 2.684 3 3 0 00-5.368-2.684z" /></svg>
                              </button>
                              <button
                                onClick={() => handleDelete(file)}
                                className="p-1.5 rounded-md text-muted-foreground hover:text-destructive hover:bg-destructive/10 transition-colors"
                                title="Delete"
                              >
                                <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" /></svg>
                              </button>
                            </>
                          )}
                        </>
                      ) : (
                        <>
                          <button
                            onClick={() => handleDownload(file)}
                            className="p-1.5 rounded-md text-muted-foreground hover:text-primary hover:bg-primary/10 transition-colors"
                            title="Download"
                          >
                            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4" /></svg>
                          </button>
                          <button
                            onClick={() => handlePreview(file)}
                            className="p-1.5 rounded-md text-muted-foreground hover:text-accent hover:bg-accent/10 transition-colors"
                            title="Preview"
                          >
                            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" /><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z" /></svg>
                          </button>
                          {/* Permissions Check for Share and Delete */}
                          {userInfo?.role !== 'viewer' && (!userInfo?.role || userInfo?.role === 'owner' || userInfo?.role === 'manager' || (userInfo?.role === 'contributor' && path.startsWith('/Workspace/'))) && (
                            <>
                              <button
                                onClick={() => { setShareTarget(file.path); setShareModalOpen(true); }}
                                className="p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-surface-hover transition-colors"
                                title="Share link"
                              >
                                <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M8.684 13.342C8.886 12.938 9 12.482 9 12c0-.482-.114-.938-.316-1.342m0 2.684a3 3 0 110-2.684m0 2.684l6.632 3.316m-6.632-6l6.632-3.316m0 0a3 3 0 105.367-2.684 3 3 0 00-5.367 2.684zm0 9.316a3 3 0 105.368 2.684 3 3 0 00-5.368-2.684z" /></svg>
                              </button>
                              <button
                                onClick={() => handleDelete(file)}
                                className="p-1.5 rounded-md text-muted-foreground hover:text-destructive hover:bg-destructive/10 transition-colors"
                                title="Delete"
                              >
                                <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" /></svg>
                              </button>
                            </>
                          )}
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              );
            })}
            {hasMore && (
              <tr ref={lastElementRef}>
                <td colSpan={5} className="text-center py-6 text-muted-foreground">
                  <div className="flex items-center justify-center gap-2">
                    <div className="w-4 h-4 border-2 border-primary border-t-transparent rounded-full animate-spin"></div>
                    <span>Loading more...</span>
                  </div>
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      {/* Rename modal */}
      {renaming && (
        <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
          <div className="bg-surface rounded-xl p-6 w-full max-w-xs border border-border shadow-lg">
            <h3 className="mb-4 text-lg font-semibold text-foreground">Rename "{renaming.name}"</h3>
            <input
              className="mb-4 px-3 py-2 border border-border rounded-lg bg-surface-hover w-full text-sm text-foreground focus:outline-none focus:border-primary"
              value={renameTo}
              onChange={(e) => setRenameTo(e.target.value)}
              autoFocus
              onKeyDown={(e) => { if (e.key === "Enter") handleRename(); if (e.key === "Escape") setRenaming(null); }}
            />
            <div className="flex justify-end gap-2">
              <button onClick={() => setRenaming(null)} className="px-4 py-2 text-sm font-medium text-muted-foreground hover:text-foreground">
                Cancel
              </button>
              <button onClick={handleRename} className="px-4 py-2 text-sm font-medium bg-primary text-primary-foreground rounded-lg hover:bg-primary/90">
                Rename
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Share modal */}
      {shareModalOpen && (
        <ShareModal 
          baseUrl={baseUrl} 
          path={shareTarget} 
          onClose={() => { setShareModalOpen(false); setShareTarget(""); }} 
          getHeaders={getHeaders as any} 
        />
      )}

      {/* Preview modal */}
      {previewUrl && (
        <div className="fixed inset-0 bg-black/50 backdrop-blur-xs flex items-center justify-center z-50 p-4">
          <div className="bg-surface rounded-xl p-4 max-w-[90vw] max-h-[90vh] overflow-auto border border-border shadow-xl">
            <div className="flex justify-between items-center mb-4 border-b border-border pb-3">
              <strong className="block text-base font-semibold text-foreground truncate max-w-md">{previewName}</strong>
              <div className="flex gap-2">
                <a
                  href={previewDownloadUrl || previewUrl}
                  download={previewName}
                  className="px-3 py-1.5 text-xs font-medium bg-primary text-primary-foreground rounded-lg hover:bg-primary/90 transition-colors"
                >
                  Download
                </a>
                <button
                  onClick={() => { setPreviewUrl(null); setPreviewDownloadUrl(null); }}
                  className="px-3 py-1.5 text-xs font-medium bg-surface-hover text-foreground border border-border rounded-lg hover:bg-surface transition-colors"
                >
                  Close
                </button>
              </div>
            </div>
            <iframe
              src={previewUrl}
              className="w-full h-[70vh] border border-border rounded-lg bg-surface/50"
              title="Preview"
            />
          </div>
        </div>
      )}
    </div>
  );
};

// ─── Connected Users Panel (Fix 3) ──────────────────────────────────────────

const ConnectedUsersPanel: React.FC<{ baseUrl: string }> = ({ baseUrl }) => {
  const [peers, setPeers] = useState<any[]>([]);

  const fetchPeers = useCallback(async () => {
    try {
      const res = await consoleFetch(`${baseUrl}/api/peers`, { headers: getHeaders() });
      if (res.ok) {
        const data = await res.json();
        if (data.peers) setPeers(data.peers);
      }
    } catch {}
  }, [baseUrl]);

  useEffect(() => {
    fetchPeers();
    const interval = setInterval(fetchPeers, 3000);
    return () => clearInterval(interval);
  }, [fetchPeers]);

  useEffect(() => {
    const handlePush = (e: any) => {
      const msg = e.detail;
      if (msg.event === 'peer_joined' || msg.event === 'peer_left' || msg.event === 'peer-joined' || msg.event === 'peer-left' || msg.type === 'joined' || msg.type === 'left') {
        fetchPeers();
      }
    };
    window.addEventListener('p2p-push', handlePush);
    return () => window.removeEventListener('p2p-push', handlePush);
  }, [fetchPeers]);

  return (
    <div className="bg-surface rounded-xl p-3 border border-[#e0e0e0] shadow-sm mb-2">
      <div className="flex items-center justify-between pb-2 mb-2 border-b border-border">
        <h3 className="text-sm font-semibold text-foreground">
          Connected Users ({peers.length})
        </h3>
      </div>
      <div className="space-y-2 text-xs">
        {peers.length === 0 && <p className="text-xs text-muted-foreground py-2 text-center">No users connected</p>}
        {peers.map((p, i) => (
          <div key={i} className="flex justify-between items-center text-xs p-2 bg-surface-hover/30 rounded-lg border border-border">
            <div className="flex items-center gap-2">
              <span className="font-mono font-medium text-foreground">{(p.browserId || p.id || 'User').substring(0, 8)}</span>
              <span className="px-1.5 py-0.5 bg-primary/10 text-primary border border-primary/20 rounded text-[10px] uppercase font-bold">
                {p.role || 'GUEST'}
              </span>
            </div>
            <span className="text-muted-foreground text-[10px] shrink-0 ml-2">{relativeTime(p.connectedAt)}</span>
          </div>
        ))}
      </div>
    </div>
  );
};

// ─── Activity Feed Panel (Fix 3) ─────────────────────────────────────────────

const ActivityFeedPanel: React.FC<{ baseUrl: string }> = ({ baseUrl }) => {
  const [events, setEvents] = useState<any[]>([]);
  const [expanded, setExpanded] = useState(false);

  const fetchActivity = useCallback(async () => {
    try {
      const res = await consoleFetch(`${baseUrl}/api/activity`, { headers: getHeaders() });
      if (res.ok) {
        const data = await res.json();
        if (data.events) setEvents(data.events);
      }
    } catch {}
  }, [baseUrl]);

  useEffect(() => {
    fetchActivity();
    const interval = setInterval(fetchActivity, 5000);
    return () => clearInterval(interval);
  }, [fetchActivity]);

  useEffect(() => {
    const handlePush = (e: any) => {
      const msg = e.detail;
      if (msg.event === 'activity') {
        setEvents(prev => {
          const newEvents = [msg, ...prev.filter(ev => ev.timestamp !== msg.timestamp || ev.fileName !== msg.fileName)];
          return newEvents.slice(0, 50);
        });
      }
    };
    window.addEventListener('p2p-push', handlePush);
    return () => window.removeEventListener('p2p-push', handlePush);
  }, []);

  const getActionIcon = (action: string) => {
    switch(action?.toLowerCase()) {
      case 'upload': return '⬆️';
      case 'download': return '⬇️';
      case 'delete': return '🗑️';
      case 'rename': return '✏️';
      case 'create_folder': return '📁';
      default: return '📄';
    }
  };

  const displayedEvents = expanded ? events : events.slice(0, 10);

  return (
    <div className="bg-surface rounded-xl p-3 border border-[#e0e0e0] shadow-sm mb-2">
      <div className="flex items-center justify-between pb-2 mb-2 border-b border-border">
        <h3 className="text-sm font-semibold text-foreground">
          Activity Feed
        </h3>
      </div>
      <div className="space-y-2 text-xs">
        {events.length === 0 && <p className="text-xs text-muted-foreground py-2 text-center">No activity yet</p>}
        {displayedEvents.map((ev, i) => (
          <div key={i} className="flex gap-2 text-xs p-2 items-start bg-surface-hover/30 rounded-lg border border-border">
            <span className="shrink-0 leading-4">{getActionIcon(ev.action)}</span>
            <div className="flex flex-col min-w-0 flex-1">
              <span className="truncate leading-4 font-medium text-foreground" title={ev.fileName}>{ev.fileName || 'Unknown File'}</span>
              <div className="flex justify-between items-center mt-1 text-[10px] text-muted-foreground">
                <span className="truncate pr-2">{ev.actor || 'System'}</span>
                <span className="shrink-0">{new Date(ev.timestamp).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</span>
              </div>
            </div>
          </div>
        ))}
        {events.length > 10 && (
          <button 
            onClick={() => setExpanded(!expanded)}
            className="w-full mt-1 text-center text-xs font-medium text-primary hover:underline py-1"
          >
            {expanded ? 'Show Less' : `View All (${events.length})`}
          </button>
        )}
      </div>
    </div>
  );
};

// ─── Main Console ─────────────────────────────────────────────────────────

const WebConsoleMain: React.FC<{
  baseUrl: string;
  nodeId: string;
  userInfo: UserInfo;
  onLogout: () => void;
}> = ({ baseUrl, nodeId, userInfo, onLogout }) => {
  const [storage, setStorage] = useState<StorageStats>({});
  const [isNodePublic, setIsNodePublic] = useState(false);
  const [transferLog, setTransferLog] = useState<string[]>([]);
  const [activeTransferName, setActiveTransferName] = useState("");
  const [activeTransferPct, setActiveTransferPct] = useState<number | null>(null);

  // Inject animation styles for replay banner
  useEffect(() => {
    const style = document.createElement('style');
    style.textContent = `
      @keyframes slide-down {
        from {
          opacity: 0;
          transform: translateY(-100%);
        }
        to {
          opacity: 1;
          transform: translateY(0);
        }
      }
      .animate-slide-down {
        animation: slide-down 0.3s ease-out forwards;
      }
    `;
    document.head.appendChild(style);
    return () => document.head.removeChild(style);
  }, []);

  const handleActiveTransfer = useCallback((name: string, pct: number | null, transferred?: number, total?: number) => {
    setActiveTransferName(name);
    setActiveTransferPct(pct);
  }, []);

  const fetchStatus = useCallback(async () => {
    try {
      const res = await consoleFetch(`${baseUrl}/api/status`, { headers: getHeaders() });
      if (res.ok) {
        const data = await res.json();
        if (data.storage) setStorage(data.storage);
        if (data.node?.isPublic !== undefined) setIsNodePublic(!!data.node.isPublic);
      }
    } catch {}
  }, [baseUrl]);

  useEffect(() => {
    fetchStatus();
    const interval = setInterval(fetchStatus, 10000);
    return () => clearInterval(interval);
  }, [fetchStatus]);

  const toggleNodePublic = async () => {
    const nextState = !isNodePublic;
    try {
      const res = await consoleFetch(`${baseUrl}/api/node/public?nodeId=${encodeURIComponent(nodeId)}`, {
        method: "POST",
        headers: { "Content-Type": "application/json", ...getHeaders() },
        body: JSON.stringify({ isPublic: nextState })
      });
      if (res.ok) {
        setIsNodePublic(nextState);
      }
    } catch (e) {}
  };

  const addTransferLog = useCallback((msg: string) => {
    const line = `[${new Date().toLocaleTimeString()}] ${msg}`;
    setTransferLog((prev) => [line, ...prev].slice(0, 50));
  }, []);

  const handleLogout = async () => {
    try {
      await consoleFetch(`${baseUrl}/api/auth/logout`, { method: "POST", headers: getHeaders() as any });
    } catch {}
    clearToken();
    onLogout();
  };

  // Storage calculation (Fix 1: Formatted to 1 decimal place followed by GB free)
  const freeGB = storage.freeBytes !== undefined 
    ? (storage.freeBytes / (1024 * 1024 * 1024)).toFixed(1) 
    : storage.free !== undefined 
      ? Number(storage.free).toFixed(1) 
      : "0.0";

  const usedPct = storage.totalBytes && storage.usedBytes 
    ? Math.min(100, Math.round((storage.usedBytes / storage.totalBytes) * 100))
    : storage.total && storage.used 
      ? Math.min(100, Math.round((storage.used / storage.total) * 100))
      : 0;

  return (
    <div className="flex h-screen w-full flex-col bg-background text-foreground">
      {/* Header (Fix 1 & Fix 8) */}
      <header className="glass-header flex h-16 items-center justify-between px-6 z-10 border-b border-border shrink-0">
         <div className="flex items-center gap-3">
           <div className="bg-primary/10 p-1.5 rounded-lg border border-primary/20 shadow-xs">
             <svg className="w-5 h-5 text-primary" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 15a4 4 0 004 4h9a5 5 0 10-.1-9.999 5.002 5.002 0 10-9.78 2.096A4.001 4.001 0 003 15z" /></svg>
           </div>
           <h1 className="font-bold text-lg tracking-tight hidden sm:block text-foreground">Easy Storage Cloud</h1>
           <span className="text-[10px] px-2.5 py-1 rounded-full bg-surface border border-border font-mono tracking-widest uppercase ml-1 text-muted-foreground shadow-xs">
             NODE: {nodeId.substring(0, 8)}
           </span>
         </div>

         <div className="flex items-center gap-4 text-sm">
           {/* Fix 8: Multi-Profile Indicator */}
           <div className="flex items-center gap-1.5 px-3 py-1 rounded-full bg-primary/10 border border-primary/20 text-primary text-xs font-semibold shadow-xs">
             <span>{userInfo?.username || userInfo?.displayName || 'Admin'}</span>
             <span className="text-[10px] uppercase font-bold px-1.5 py-0.2 rounded bg-primary/20">
               {userInfo?.role?.toUpperCase() || 'OWNER'}
             </span>
           </div>

           {/* Fix 1: Topbar Storage Display */}
           <div className="hidden md:flex items-center gap-2">
             <div className="w-20 h-1.5 bg-muted rounded-full overflow-hidden">
               <div className="h-full bg-accent transition-all duration-300" style={{ width: `${usedPct}%` }} />
             </div>
             <span className="text-muted-foreground text-xs font-medium">
               {freeGB} GB free
             </span>
           </div>

           {/* Fix 1: Labelled Public Toggle */}
           <div className="h-4 w-px bg-border hidden sm:block" />
           <label className="hidden lg:flex items-center gap-2 cursor-pointer text-xs font-medium text-muted-foreground hover:text-foreground">
             <span className="font-semibold text-foreground">Public</span>
             <input 
               type="checkbox" 
               checked={isNodePublic} 
               onChange={toggleNodePublic} 
               className="toggle toggle-xs border-border" 
             />
           </label>

           <div className="h-4 w-px bg-border hidden sm:block" />
           <button onClick={handleLogout} className="text-muted-foreground hover:text-destructive text-sm font-medium transition-colors">
             Logout
           </button>
         </div>
      </header>

      <div className="flex flex-1 overflow-hidden">
        {/* Logical Sidebar Navigation based on role */}
        <div className="w-48 border-r border-border bg-surface p-4 flex flex-col gap-2">
          {userInfo?.role === 'owner' && (
            <>
              <button className="text-left px-3 py-2 rounded bg-purple-500/10 text-purple-600 font-bold">Dashboard</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Users</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Storage</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Analytics</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Settings</button>
            </>
          )}
          {userInfo?.role === 'manager' && (
            <>
              <button className="text-left px-3 py-2 rounded bg-orange-500/10 text-orange-600 font-bold">Dashboard</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Team</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Sharing</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Activity</button>
            </>
          )}
          {userInfo?.role === 'contributor' && (
            <>
              <button className="text-left px-3 py-2 rounded bg-blue-500/10 text-blue-600 font-bold">Dashboard</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Workspace</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Uploads</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Activity</button>
            </>
          )}
          {(!userInfo?.role || userInfo?.role === 'viewer') && (
            <>
              <button className="text-left px-3 py-2 rounded bg-green-500/10 text-green-600 font-bold">Dashboard</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Shared With Me</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Favorites</button>
              <button className="text-left px-3 py-2 rounded hover:bg-surface-hover text-muted-foreground">Recent</button>
            </>
          )}
        </div>

        {/* Dashboard Content */}
        <div className="flex-1 overflow-hidden flex flex-col">
          {userInfo?.role === 'owner' && <OwnerDashboard />}
          {userInfo?.role === 'manager' && <ManagerDashboard />}
          {userInfo?.role === 'contributor' && <ContributorDashboard />}
          {(!userInfo?.role || userInfo?.role === 'viewer') && <ViewerDashboard />}
          
          <FileBrowserInterface
            baseUrl={baseUrl}
            userInfo={userInfo}
            onTransferLog={addTransferLog}
            onActiveTransfer={handleActiveTransfer}
          />
        </div>

        {/* Right Side Panels (Fix 3: Redesigned Card Layout with 8px gaps) */}
        <div className="w-[320px] shrink-0 border-l border-border bg-surface/30 p-3 overflow-y-auto space-y-2 flex flex-col h-full">
          {activeTransferPct !== null && (
            <div className="bg-surface rounded-xl p-3 border border-primary/40 shadow-xs relative overflow-hidden shrink-0">
              <div className="absolute top-0 left-0 h-full bg-primary/10 transition-all duration-300" style={{ width: `${activeTransferPct}%` }} />
              <div className="relative flex justify-between items-center">
                <div className="min-w-0 flex-1 pr-2">
                  <span className="text-[10px] font-bold text-primary tracking-wider uppercase block">Active Transfer</span>
                  <span className="text-xs font-medium truncate block text-foreground">{activeTransferName}</span>
                </div>
                <span className="text-xs font-mono font-bold bg-background/50 px-2 py-1 rounded border border-border">{activeTransferPct}%</span>
              </div>
            </div>
          )}
          
          {(userInfo?.role === 'owner' || userInfo?.role === 'manager') && (
            <>
              <ConnectedUsersPanel baseUrl={baseUrl} />
              <SyncDashboard baseUrl={baseUrl} getHeaders={getHeaders as any} />
              <ShareManager baseUrl={baseUrl} getHeaders={getHeaders as any} />
            </>
          )}
          
          {userInfo?.role === 'owner' && <NodesPanel />}
          
          {(!userInfo?.role || ['owner', 'manager', 'contributor'].includes(userInfo.role)) && (
            <ActivityDashboard baseUrl={baseUrl} getHeaders={getHeaders} />
          )}
        </div>
      </div>
    </div>
  );
};

// ─── Node ID Entry ────────────────────────────────────────────────────────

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
    <div className="w-full max-w-xs mx-auto mt-12 p-6 bg-surface/80 backdrop-blur-sm rounded-xl border border-divider">
      <h1 className="text-2xl font-bold text-center mb-2">Easy Storage Cloud</h1>
      <p className="text-center text-muted mb-6">
        Enter the Node ID from your Android app to connect.
      </p>
      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label className="block text-sm font-medium mb-1">Node ID:</label>
          <input
            className="w-full px-3 py-2 border border-divider rounded-md bg-surface/50 focus:border-primary focus:ring-primary/20 text-center uppercase letter-spacing-wide font-mono"
            value={inputId}
            onChange={(e) => setInputId(e.target.value)}
            placeholder="e.g. 35E2110E7E"
            autoFocus
            required
          />
        </div>
        {error && (
          <div className="p-3 bg-destructive/10 border border-destructive/20 rounded-md text-destructive">
            {error}
          </div>
        )}
        <button
          type="submit"
          className="w-full bg-primary text-white px-4 py-2 rounded-md hover:bg-primary/90"
        >
          Connect
        </button>
      </form>
    </div>
  );
};

// ─── Root ─────────────────────────────────────────────────────────────────

const WebConsole: React.FC = () => {
  const [phase, setPhase] = useState<AuthPhase>("loading");
  const [userInfo, setUserInfo] = useState<UserInfo>({});
  const [baseUrl, setBaseUrl] = useState("");
  const [nodeId, setNodeId] = useState("");
  const [inviteCode, setInviteCode] = useState<string | undefined>();

  const { shareCode: routeShareCode, subview: routeSubview } = useParams<{ shareCode?: string; subview?: string }>();

  useEffect(() => {
    const { origin } = window.location;
    const base = origin;
    setBaseUrl(base);

    const params = new URLSearchParams(window.location.search);
    const resolvedNodeId = (routeShareCode || params.get("nodeId") || "").trim().toUpperCase();
    const inviteFromQuery = params.get("invite") || routeSubview || undefined;
    setNodeId(resolvedNodeId);
    _currentNodeId = resolvedNodeId;
    setInviteCode(inviteFromQuery);

    if (!resolvedNodeId) {
      setPhase("need_node_id");
      return;
    }

    const token = getToken();
    if (token) {
      (async () => {
        try {
          const res = await consoleFetch(`${base}/api/auth/me`, {
            headers: getHeaders({ Authorization: `Bearer ${token}` }),
          });
          if (res.ok) {
            const data = await res.json();
            if (data && data.role) {
              setUserInfo({
                role: data.role.toLowerCase(),
                username: data.username,
                displayName: data.displayName,
                profileId: data.profileId,
                permissions: data.permissions
              });
            }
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
    setUserInfo({ role: role.toLowerCase(), permissions });
    setPhase("console");
  };

  const handleLogout = () => {
    setPhase("login");
  };

  if (phase === "loading") {
    return (
      <div className="min-h-screen flex items-center justify-center bg-background">
        <div className="text-center">
          <div className="inline-block w-8 h-8 border-2 border-primary border-t-transparent rounded-full animate-spin"></div>
          <p className="mt-3 text-muted">Connecting…</p>
        </div>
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