import React, { useState, useEffect, useCallback, useRef } from "react";
import { useLocation, useParams } from "react-router";
import { useAuth } from "./hooks/useAuth";
import { uploadManager } from "../../lib/upload/UploadManager";
import { filesToArchiveEntries } from "../../lib/upload/tarStream";
import { consoleFetch, publicFetch } from "../../lib/apiUtils";
import SyncDashboard from "./components/SyncDashboard";
import AdvancedSearch from "./AdvancedSearch";
import { useSyncStatus } from "../../hooks/useSyncStatus";
import ShareModal from "./components/ShareModal";
import NodesPanel from "./NodesPanel";
import ShareManager from "./components/ShareManager";
import { ActivityDashboard } from "./components/ActivityDashboard";
import { usePermissions, notifyRoleChanged } from "../../hooks/usePermissions";
import { ConnectionHealthPanel } from "./ConnectionHealth";
import { 
  enqueue, 
  replayAll, 
  cancel, 
  clear, 
  getAllActions, 
  setConnectionRestoredListener,
  showToast,
  captureOfflineContext, cachedOfflineContext, quarantineCount, discardLegacy, moveUp, reselect,
  reviewAction, approveReviewedAction, reconcileAction, discardLocalQueues,
  type OfflineContext,
  type UploadPayload,
  type DeletePayload,
  type RenamePayload,
  type MkdirPayload,
  type QueuedAction,
  type ActionStatus 
} from "./console/ActionQueue";
import { storageMessage } from '../../lib/offline/BrowserStore';
import { legacyResumeCount, discardLegacyResumes, terminalResumeCount, clearTerminalResumes } from '../../lib/upload/ResumableUploadManager';
import { toast } from "sonner";
import { useWebRTC } from "../../hooks/useWebRTC";
import { useWebRTCStore } from "../../stores/useWebRTCStore";
import { browserTransportController } from "../../lib/p2p/TransportController";
import {
  createVaultMetadata,
  decryptFilename,
  encryptFilename,
  encryptVaultFile,
  getVaultKey,
  lockVault,
  unlockVault,
  VAULT_MAX_SINGLE_FILE_BYTES,
  type VaultMetadata,
} from "../../lib/crypto";

function queuedActionDescription(action: QueuedAction): React.ReactNode {
  switch (action.type) {
    case 'upload': {
      const payload = action.payload as UploadPayload;
      return <>Upload {payload.displayName} to {!payload.targetPath || payload.targetPath === '/' ? 'root' : payload.targetPath}</>;
    }
    case 'delete': {
      const payload = action.payload as DeletePayload;
      return <>Delete {payload.name}</>;
    }
    case 'rename': {
      const payload = action.payload as RenamePayload;
      return <>Rename {payload.oldName} to {payload.newName}</>;
    }
    case 'mkdir': {
      const payload = action.payload as MkdirPayload;
      return <>Create folder {payload.name} in {payload.path === '' ? 'root' : payload.path}</>;
    }
  }
}

// ─── Types ────────────────────────────────────────────────────────────────

interface FileEntry {
  name: string;
  path: string;
  storedName?: string;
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
  status: "connecting" | "connected" | "relay" | "error" | "idle" | "disconnected";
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

function getFileAccent(file: FileEntry): "folder" | "image" | "video" | "pdf" | "code" | "document" {
  if (file.isDirectory) return "folder";
  const ext = file.name.split(".").pop()?.toLowerCase() || "";
  if (["png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "ico"].includes(ext)) return "image";
  if (["mp4", "webm", "mov", "avi", "mkv"].includes(ext)) return "video";
  if (ext === "pdf") return "pdf";
  if (["js", "ts", "tsx", "jsx", "py", "java", "kt", "go", "rs", "c", "cpp", "h", "css", "scss", "html", "htm", "xml", "json", "yaml", "yml", "toml", "md", "txt", "log"].includes(ext)) {
    return "code";
  }
  return "document";
}

function getFileAccentLabel(file: FileEntry): string {
  switch (getFileAccent(file)) {
    case "folder": return "DIR";
    case "image": return "IMG";
    case "video": return "VID";
    case "pdf": return "PDF";
    case "code": return "CODE";
    default: return "FILE";
  }
}

function escapeHtml(value: string): string {
  return value.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
}

function highlightCode(value: string): string {
  return escapeHtml(value)
    .replace(/(\/\/.*$)/gm, '<span class="token-comment">$1</span>')
    .replace(/(".*?"|'.*?')/g, '<span class="token-string">$1</span>')
    .replace(/\b(\d+(\.\d+)?)\b/g, '<span class="token-number">$1</span>')
    .replace(
      /\b(const|let|var|function|return|class|if|else|for|while|switch|case|break|import|export|default|async|await|try|catch|new|extends|interface|type|enum|public|private|protected|static|void|true|false|null|undefined)\b/g,
      '<span class="token-keyword">$1</span>'
    );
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
  const [manualInviteCode, setManualInviteCode] = useState("");
  const [showInviteForm, setShowInviteForm] = useState(false);

  const redeemInvite = useCallback(async (rawCode: string) => {
    const code = rawCode.trim();
    if (!/^[A-Za-z0-9_-]{32}$/.test(code)) {
      setError("Enter a valid 32-character invite code.");
      return;
    }
    setError("");
    setLoading(true);
    try {
      // Invite redemption is a public one-time exchange. Never attach an
      // unrelated stored console session to it.
      const res = await publicFetch(`${baseUrl}/api/auth/redeem-invite?nodeId=${encodeURIComponent(nodeId)}`, {
        method: "POST",
        headers: { "X-Node-Id": nodeId, "Content-Type": "application/json" },
        body: JSON.stringify({ inviteCode: code, displayName: "Guest" }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        setError(res.status === 429 ? "Too many invite attempts. Please wait and try again."
          : res.status === 410 ? "This invite has expired."
          : "This invite is invalid, revoked, or already used.");
        return;
      }
      if (typeof data.token !== "string" || data.token.length < 16 || data.token.length > 4096 ||
        typeof data.role !== "string" || !Array.isArray(data.permissions)) {
        setError("The host returned an invalid invite response.");
        return;
      }
      setToken(data.token);
      onSuccess(data.role, data.permissions);
    } catch {
      setError("Cannot reach the node to redeem this invite.");
    } finally {
      setLoading(false);
    }
  }, [baseUrl, nodeId, onSuccess]);

  useEffect(() => {
    if (inviteCode) void redeemInvite(inviteCode);
  }, [inviteCode, redeemInvite]);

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
        if (data.error === 'LOCAL_OWNER_SETUP_REQUIRED') {
          setPassword('');
          setError('Open the Android app on the host device to establish or recover the local owner, then start the node.');
        } else if (res.status >= 500) {
          setError("Authentication is unavailable. Check the Android host and try again.");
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
      if (typeof data.token !== 'string' || !data.token) {
        setError('The host returned an invalid authentication response.');
        return;
      }
      setPassword('');
      setToken(data.token);
      const roleRes = await consoleFetch(`${baseUrl}/api/auth/me`, { headers: getHeaders() });
      const roleData = roleRes.ok ? await roleRes.json() : {};
      const resolvedRole = roleData.role || data.role || "viewer";
      notifyRoleChanged(resolvedRole);
      if (roleData.username || data.username) sessionStorage.setItem('node_username', roleData.username || data.username);
      onSuccess(resolvedRole, roleData.permissions || data.permissions || []);
    } catch (err) {
      setError("Cannot reach the node. Check your connection.");
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="esc-shell grid min-h-screen place-items-center p-6 bg-[var(--esc-canvas)]">
      <div className="w-full max-w-[480px]">
        <div className="mb-8 text-center">
          <h1 className="esc-display text-4xl font-bold">Easy Storage</h1>
          <p className="mt-2 text-lg text-[var(--esc-muted)]">Access your personal cloud.</p>
          <p className="esc-mono mt-3 text-xs text-[var(--esc-muted)] bg-[var(--esc-surface)] py-1.5 px-3 rounded-full inline-block border border-[var(--esc-border)]">Your Cloud: {nodeId ? `${nodeId.slice(0, 12)}...` : "(unknown)"}</p>
        </div>

        {error && (
          <div role="alert" className="esc-card mb-4 border-[var(--esc-error)] text-[var(--esc-error)] bg-[var(--esc-error)]/5 p-4 rounded-xl text-sm">
            {error}
          </div>
        )}

        <form onSubmit={handleLogin} className="esc-card grid gap-5 p-8 rounded-[24px]">
          <div>
            <h2 className="esc-section-heading text-2xl font-bold">Sign In</h2>
            <p className="text-sm text-[var(--esc-muted)] mt-1">Use the password configured on your phone.</p>
          </div>
          <label className="grid gap-1.5 text-sm font-semibold text-[var(--esc-ink)]">Username
            <input className="esc-input h-12 text-base rounded-xl" value={username} onChange={(e) => setUsername(e.target.value)} autoFocus required disabled={loading} />
          </label>
          <label className="grid gap-1.5 text-sm font-semibold text-[var(--esc-ink)]">Password
            <input type="password" className="esc-input mono h-12 text-base rounded-xl" value={password} onChange={(e) => setPassword(e.target.value)} required disabled={loading} />
          </label>
          <button type="submit" className={loading ? "esc-btn-loading w-full h-12 rounded-xl text-base font-medium" : "esc-btn-primary w-full h-12 rounded-xl text-base font-medium"} disabled={loading}>
            {loading ? "Connecting…" : "Sign In to Your Cloud"}
          </button>
          <div className="flex items-center gap-3 text-xs uppercase tracking-wider text-[var(--esc-muted)]"><span className="h-px flex-1 bg-[var(--esc-divider)]" />or join via Share Link<span className="h-px flex-1 bg-[var(--esc-divider)]" /></div>
           {showInviteForm ? (
             <div className="grid gap-3">
               <label className="grid gap-1.5 text-sm font-semibold text-[var(--esc-ink)]">Share Link code
                 <input className="esc-input mono h-12 text-base rounded-xl" value={manualInviteCode} onChange={(e) => setManualInviteCode(e.target.value)} maxLength={32} disabled={loading} placeholder="Paste 32-character code" />
               </label>
               <button type="button" className="esc-btn-primary w-full h-12 rounded-xl text-base font-medium" disabled={loading} onClick={() => void redeemInvite(manualInviteCode)}>
                 {loading ? "Connecting…" : "Join Cloud"}
               </button>
             </div>
           ) : (
             <button type="button" className="esc-btn-ghost h-11 rounded-xl text-sm" onClick={() => setShowInviteForm(true)}>Enter Share Link code</button>
           )}
         </form>
      </div>
    </div>
  );
};

// ─── File Browser Interface ───────────────────────────────────────────────

const FileBrowserInterface: React.FC<{
  baseUrl: string;
  initialPath?: string;
  userInfo?: UserInfo;
  onTransferLog: (msg: string) => void;
  onActiveTransfer: (name: string, pct: number | null, transferred?: number, total?: number) => void;
}> = ({ baseUrl, initialPath = "/", userInfo, onTransferLog, onActiveTransfer }) => {
  const [path, setPath] = useState(initialPath);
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
  const [previewText, setPreviewText] = useState("");
  const [previewLoading, setPreviewLoading] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const currentOffsetRef = useRef(0);
  const isFetchingRef = useRef(false);
  const observerRef = useRef<IntersectionObserver | null>(null);
  const perms = usePermissions();
  
  // Action Queue state
  const [queuedActions, setQueuedActions] = useState<QueuedAction[]>([]);
  const [isReplaying, setIsReplaying] = useState(false);
  const [replayCount, setReplayCount] = useState(0);
  const [connectionStatus, setConnectionStatus] = useState<ConnectionState['status']>('relay');
  const replayDebounceRef = useRef(0);
  const queueContextRef = useRef<OfflineContext | null>(null);
  const [queueError, setQueueError] = useState('');
  const [legacyCount, setLegacyCount] = useState(0);
  const [oldResumeCount, setOldResumeCount] = useState(0);
  const [finishedResumeCount, setFinishedResumeCount] = useState(0);
  const queueIdentityRef = useRef('');
  queueIdentityRef.current = `${baseUrl}|${_currentNodeId}|${getToken()}`;

  const buildFileUrl = (file: FileEntry, isDownload: boolean = false, mediaToken?: string): string => {
    const params = new URLSearchParams({
      path: cleanPath(file.path),
    });
    if (mediaToken) params.set("token", mediaToken);
    if (_currentNodeId) params.set("nodeId", _currentNodeId);
    if (isDownload) params.set("download", "true");

    return `${baseUrl}/api/file-content?${params.toString()}`;
  };

  const isVaultPath = (value: string) => /(^|\/)SecureVault(?:\/|$)/i.test(value);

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
        let fileList = Array.isArray(data) ? data : (data.items || data.entries || data.files || []);
        if (isVaultPath(p)) {
          const key = await getVaultKey();
          if (!key) throw new Error("VAULT_LOCKED");
          fileList = await Promise.all(fileList.map(async (item: FileEntry) => ({
            ...item,
            storedName: item.name,
            name: await decryptFilename(key, item.name),
          })));
        }
        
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

  useEffect(() => { loadFiles(initialPath); }, [initialPath, loadFiles]);

  // Listen for connection state changes from WebRTC
  useEffect(() => {
    const handleConnectionChange = (e: CustomEvent) => {
      const status = e.detail?.status;
      if (status) {
        setConnectionStatus(status === 'connected' ? 'connected' : 'relay');
      }
    };
    
    const handleAgentStatus = (e: CustomEvent) => {
      const agentOnline = e.detail?.agentOnline;
      if (agentOnline !== undefined) {
        setConnectionStatus(agentOnline ? 'connected' : 'relay');
      }
    };

    const handleTransportState = (e: CustomEvent) => {
      const mode = e.detail?.mode;
      setConnectionStatus(mode === 'p2p' ? 'connected' : mode === 'offline' ? 'error' : 'relay');
    };

    window.addEventListener('p2p-connection-change', handleConnectionChange as EventListener);
    window.addEventListener('agent-status', handleAgentStatus as EventListener);
    window.addEventListener('transport-state', handleTransportState as EventListener);
    
    return () => {
      window.removeEventListener('p2p-connection-change', handleConnectionChange as EventListener);
      window.removeEventListener('agent-status', handleAgentStatus as EventListener);
      window.removeEventListener('transport-state', handleTransportState as EventListener);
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
  }, [baseUrl, userInfo?.profileId]);

  const loadQueuedActions = async () => {
    const identity = queueIdentityRef.current;
    try {
      let context = await cachedOfflineContext(baseUrl, getHeaders);
      if (navigator.onLine) {
        try { context = await captureOfflineContext(baseUrl, getHeaders); }
        catch (error) { if (!context) throw error; }
      }
      const [actions, count] = await Promise.all([getAllActions(context?.scope), quarantineCount()]);
      const [oldResumes, finishedResumes] = await Promise.all([legacyResumeCount(), context ? terminalResumeCount(context.scope) : 0]);
      if (queueIdentityRef.current !== identity) return;
      queueContextRef.current = context;
      setQueuedActions(actions);
      setLegacyCount(count);
      setOldResumeCount(oldResumes); setFinishedResumeCount(finishedResumes);
    } catch (e) {
      if (queueIdentityRef.current !== identity) return;
      queueContextRef.current = null; setQueuedActions([]);
      setQueueError(storageMessage(e));
    }
  };

  const queueOffline = async (action: Omit<QueuedAction, 'scope'>): Promise<boolean> => {
    try {
      const context = await cachedOfflineContext(baseUrl, getHeaders);
      if (!context) throw new Error('Reconnect and verify this host/session before queuing offline work. Nothing was saved.');
      const permission = { upload: 'UPLOAD', mkdir: 'CREATE_FOLDER', rename: 'RENAME', delete: 'DELETE' }[action.type];
      if (!context.permissions.includes(permission)) throw new Error('This session does not permit that operation. Nothing was queued.');
      await enqueue({ ...action, scope: context.scope });
      setQueueError('');
      toast(action.type === 'rename' || action.type === 'delete' ? 'Saved locally — review the current source before replay.' : 'Saved locally — replay requires this same verified host/session.');
      await loadQueuedActions();
      return true;
    } catch (e) { const message = storageMessage(e); setQueueError(message); toast.error(message); return false; }
  };

  const queueOperation = async (operation: () => Promise<void>) => {
    try { await operation(); setQueueError(''); }
    catch (e) { const message = storageMessage(e); setQueueError(message); toast.error(message); }
    finally { await loadQueuedActions(); }
  };

  const triggerReplay = async () => {
    if (isReplaying) return;
    setIsReplaying(true);
    setReplayCount(queuedActions.filter(a => ['PENDING', 'REPLAYING'].includes(a.status)).length);
    
    try {
      const context = await captureOfflineContext(baseUrl, getHeaders);
      const result = await replayAll(baseUrl, getHeaders, context.scope);
      if (result.success > 0) {
        toast.success(`Replayed ${result.success} queued action${result.success > 1 ? 's' : ''}`);
      }
      if (result.failed > 0) {
        toast.error('Replay stopped. Review the recorded result before retrying or requeuing.');
      }
      if (result.blocked) toast('Replay paused for review, source recovery, or another running tab.');
      loadFiles(path);
    } catch (e) {
      setQueueError(storageMessage(e)); toast.error(storageMessage(e));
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
      const total = file.size || 0;
      const blob = await browserTransportController.downloadFile(
        url,
        file.name,
        (loaded) => {
          const pct = total ? Math.min(100, Math.round((loaded / total) * 100)) : 0;
          setDownloadPct(pct);
          setDownloadBytes({ transferred: loaded, total });
        },
        getHeaders(),
      );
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
    if (!navigator.onLine || !['connected', 'relay'].includes(connectionStatus)) {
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
      await queueOffline(action);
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
    const vaultPath = isVaultPath(path);
    const key = vaultPath ? await getVaultKey() : null;
    if (vaultPath && !key) { alert('Vault is locked. Unlock it before creating folders.'); return; }
    const storedName = key ? await encryptFilename(key, name) : name;
    
    // Check connection status - if not connected, enqueue instead
    if (!navigator.onLine || !['connected', 'relay'].includes(connectionStatus)) {
      const action = {
        id: crypto.randomUUID(),
        type: 'mkdir' as const,
        payload: {
          path: path === "/" ? "" : path,
           name: storedName,
        },
        queuedAt: Date.now(),
        status: 'PENDING' as const,
        attempts: 0,
      };
      if (await queueOffline(action)) setNewFolderName("");
      return;
    }
    
    try {
      const params = new URLSearchParams();
      params.append("path", path === "/" ? "" : path);
       params.append("name", storedName);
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
    const vaultPath = isVaultPath(path);
    const key = vaultPath ? await getVaultKey() : null;
    if (vaultPath && !key) { alert('Vault is locked. Unlock it before renaming files.'); return; }
    const storedOldName = renaming.storedName || renaming.name;
    const storedNewName = key ? await encryptFilename(key, renameTo.trim()) : renameTo.trim();
    
    // Check connection status - if not connected, enqueue instead
    if (!navigator.onLine || !['connected', 'relay'].includes(connectionStatus)) {
      const action = {
        id: crypto.randomUUID(),
        type: 'rename' as const,
        payload: {
          path: path === "/" ? "" : path,
          oldName: storedOldName,
          newName: storedNewName,
        },
        queuedAt: Date.now(),
        status: 'PENDING' as const,
        attempts: 0,
      };
      if (await queueOffline(action)) { setRenaming(null); setRenameTo(""); }
      return;
    }
    
    try {
      const params = new URLSearchParams();
      params.append("path", path === "/" ? "" : path);
      params.append("oldName", storedOldName);
      params.append("newName", storedNewName);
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
    const vaultPath = isVaultPath(path);
    const vaultKey = vaultPath ? await getVaultKey() : null;
    if (vaultPath && !vaultKey) { toast.error('Vault is locked. Unlock it before uploading.'); e.target.value = ""; return; }
    if (vaultPath && (selectedFiles.length !== 1 || isFolderUpload)) {
      toast.error('Vault uploads support one file at a time; folder/archive resume is not available.'); e.target.value = ""; return;
    }
    if (vaultPath && selectedFiles[0].size > VAULT_MAX_SINGLE_FILE_BYTES) {
      toast.error('Vault files are limited to 64 MiB in this v1 container.'); e.target.value = ""; return;
    }

    // Check connection status - if not connected, enqueue instead
    if (!vaultPath && (!navigator.onLine || !['connected', 'relay'].includes(connectionStatus))) {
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
      if (await queueOffline(action)) e.target.value = "";
      return;
    }

    setError("");
    setUploadName(displayName);
    setUploadPct(0);
    setUploadBytes({ transferred: 0, total: selectedFiles.reduce((sum, file) => sum + file.size, 0) + (vaultPath ? 34 : 0) });

    try {
      if (isFolderUpload) {
        const archiveEntries = filesToArchiveEntries(selectedFiles);
        validateFolderArchiveEntries(archiveEntries.map((entry) => entry.path));
        setUploadBytes({ transferred: 0, total: selectedFiles.reduce((sum, file) => sum + file.size, 0) });
      }

      const uploadFiles = vaultPath
        ? [new File([await encryptVaultFile(vaultKey!, selectedFiles[0])], await encryptFilename(vaultKey!, selectedFiles[0].name), { type: 'application/octet-stream', lastModified: selectedFiles[0].lastModified })]
        : selectedFiles;
      await uploadManager.enqueue(
        uploadFiles,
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
             onTransferLog(vaultPath ? `Uploaded encrypted: ${displayName}` : `Uploaded: ${displayName}`);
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
    setPreviewName(file.name);
    const ext = file.name.split('.').pop()?.toLowerCase() || '';
    const isTextPreview = ["js", "ts", "tsx", "jsx", "py", "java", "kt", "go", "rs", "c", "cpp", "h", "css", "scss", "html", "htm", "xml", "json", "yaml", "yml", "toml", "md", "txt", "log"].includes(ext);
    if (isVaultPath(path)) {
      const key = await getVaultKey();
      if (!key) { setError('Vault is locked. Unlock it before previewing files.'); return; }
      setPreviewLoading(true);
      try {
        const blob = await browserTransportController.downloadFile(url, file.name, () => {}, getHeaders());
        const objectUrl = URL.createObjectURL(blob);
        setPreviewUrl(objectUrl);
        setPreviewDownloadUrl(objectUrl);
        setPreviewText(isTextPreview ? await blob.text() : '');
      } finally {
        setPreviewLoading(false);
      }
      return;
    }
    setPreviewUrl(url);
    setPreviewDownloadUrl(buildFileUrl(file, true, mediaToken));
    if (isTextPreview) {
      setPreviewLoading(true);
      try {
        const response = await consoleFetch(url);
        setPreviewText(await response.text());
      } finally {
        setPreviewLoading(false);
      }
    } else {
      setPreviewText("");
      setPreviewLoading(false);
    }
  };

  return (
    <div className="relative min-h-[50vh] flex-1 overflow-auto">
      {/* Replay Banner */}
      {isReplaying && replayCount > 0 && (
        <div className="fixed top-16 left-0 right-0 z-40 bg-primary/95 text-primary-foreground px-4 py-2 flex items-center justify-between shadow-lg animate-slide-down">
          <div className="flex items-center gap-2">
            <div className="w-4 h-4 border-2 border-current border-t-transparent rounded-full animate-spin" />
            <span className="font-medium">Replaying {replayCount} queued action{replayCount > 1 ? 's' : ''}…</span>
          </div>
        </div>
      )}

      {queueError && <div role="alert" className="esc-card mb-4 border-destructive text-destructive">{queueError}</div>}
      {legacyCount > 0 && <div className="esc-card mb-4">
        <p>{legacyCount} legacy local record(s) have no verified identity or file bytes and cannot replay. Select originals and queue again.</p>
        <button className="esc-btn-ghost" onClick={() => { if (window.confirm('Discard the unusable legacy local metadata? Host files are unaffected.')) void queueOperation(discardLegacy); }}>Discard legacy metadata</button>
      </div>}
      {oldResumeCount > 0 && <div className="esc-card mb-4">
        <p>{oldResumeCount} legacy resume record(s) cannot be bound to this host/source. Original host partial files are not removed by local cleanup.</p>
        <button className="esc-btn-ghost" onClick={() => { if (window.confirm('Discard unbound legacy resume metadata locally? Inspect the original host for partial files separately.')) void queueOperation(discardLegacyResumes); }}>Discard legacy resumes</button>
      </div>}
      {finishedResumeCount > 0 && <div className="esc-card mb-4">
        <p>{finishedResumeCount} completed/cancelled resume record(s) for this identity can be explicitly discarded after inspecting the original destination.</p>
        <button className="esc-btn-ghost" onClick={() => { if (queueContextRef.current && window.confirm('Clear terminal local resume metadata? This does not undo remote effects. Confirm original destinations were inspected before selecting these files again.')) void queueOperation(() => clearTerminalResumes(queueContextRef.current!.scope)); }}>Clear stopped resume metadata</button>
      </div>}
      <button className="esc-btn-ghost mb-4" onClick={() => {
        if (window.confirm('Discard ALL offline action records and cached file bytes on this browser, including expired/other-node sessions? Sent operations may already have committed; this does not undo remote files. Inspect original destinations before requeuing.')) void queueOperation(discardLocalQueues);
      }}>Discard local offline queues</button>
      {/* Persisted FIFO order is also the displayed order. */}
      {(queuedActions.length > 0) && (
        <div className="mb-4 esc-card overflow-hidden p-0">
          <div className="px-4 py-3 bg-surface-hover/50 border-b border-border flex items-center justify-between">
            <h3 className="text-sm font-semibold text-foreground flex items-center gap-2">
              <svg className="w-4 h-4 text-primary" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 6h16M4 12h16M4 18h16" /></svg>
              Action Queue ({queuedActions.filter(a => !['COMPLETED', 'CANCELLED'].includes(a.status)).length} open)
            </h3>
            <button className="esc-btn-ghost" disabled={isReplaying} onClick={triggerReplay}>Replay / recover</button>
            {queuedActions.some(a => a.status === 'COMPLETED' || a.status === 'CANCELLED') && (
              <button
                onClick={async () => {
                  if (queueContextRef.current) await queueOperation(() => clear(queueContextRef.current!.scope));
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
                      {queuedActionDescription(action)}
                    </p>
                    <p className="text-xs text-muted-foreground font-mono">
                      Queued: {new Date(action.queuedAt).toLocaleTimeString()}
                    </p>
                    {action.error && <p className="text-xs text-destructive" role="status">{action.error}</p>}
                    {action.type === 'upload' && <p className="text-xs text-muted-foreground">{action.completedFiles?.length ?? 0} file(s) acknowledged at the original destination.</p>}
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
                    {action.status === 'NEEDS_REVIEW' && !action.activeUnit && ['delete', 'rename'].includes(action.type) &&
                      <button className="esc-btn-ghost" onClick={() => queueOperation(async () => {
                        const reviewed = await reviewAction(action.id, baseUrl, getHeaders, action.scope);
                        if (window.confirm(`Approve ${action.type} of the current ${reviewed.entry.path} (${formatBytes(reviewed.entry.size)})? Changed sources will be rejected.`)) {
                          await approveReviewedAction(action.id, action.scope, reviewed.revision);
                        }
                      })}>Review source</button>}
                    {action.status === 'NEEDS_REVIEW' && action.activeUnit && <button className="esc-btn-ghost" onClick={() => queueOperation(() => reconcileAction(action.id, baseUrl, getHeaders, action.scope))}>Check receipt</button>}
                    {action.status === 'NEEDS_RESELECTION' && <label className="esc-btn-ghost">Reselect originals
                      <input type="file" multiple className="hidden" {...((action.payload as UploadPayload).isFolderUpload ? { webkitdirectory: '', directory: '' } : {})}
                        onChange={event => { const originals = Array.from(event.target.files ?? []); if (originals.length) void queueOperation(() => reselect(action.id, originals, action.scope)); event.target.value = ''; }} />
                    </label>}
                    {(!['REPLAYING', 'COMPLETED', 'CANCELLED'].includes(action.status)) && (
                      <button
                        onClick={() => queueOperation(() => moveUp(action.id, action.scope))}
                        className="p-1.5 rounded hover:bg-surface-hover transition-colors text-muted-foreground hover:text-foreground"
                        title="Move up"
                        disabled={index === 0}
                      >
                        <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M5 15l7-7 7 7" /></svg>
                      </button>
                    )}
                    {(!['COMPLETED', 'CANCELLED'].includes(action.status)) && (
                      <button
                        onClick={async () => {
                          await queueOperation(() => cancel(action.id, action.scope, baseUrl, getHeaders));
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
        <div className="mb-4 esc-card border-[var(--esc-error)] text-[var(--esc-error)] flex justify-between items-center text-sm">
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
      
      {/* Search Bar Component */}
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

      {/* Advanced Search Results Header */}
      {isSearchActive && (
        <div className="mb-4 esc-card flex items-center justify-between p-4">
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
          <div className="esc-breadcrumb">
            <span className="font-semibold text-foreground">Path:</span>
            {breadcrumbs().map((crumb, i, arr) => (
              <React.Fragment key={crumb.path}>
                <a
                  href="#"
                  onClick={(e) => { e.preventDefault(); navigate(crumb.path); }}
                  className="esc-breadcrumb-pill"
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
      <div className="esc-toolbar esc-card p-4">
        {/* Permission Check for Mutate Buttons */}
        {perms.canUpload && (
          <>
            <button
              onClick={() => fileInputRef.current?.click()}
              className="esc-btn-primary"
            >
              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-8l-4-4m0 0L8 8m4-4v12" /></svg>
              Upload Files
            </button>
            <button
              onClick={() => dirInputRef.current?.click()}
              className="esc-btn-secondary"
            >
              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 7v10a2 2 0 002 2h14a2 2 0 002-2V9a2 2 0 00-2-2h-6l-2-2H5a2 2 0 00-2 2z" /></svg>
              Upload Folder
            </button>
            <div className="h-6 w-px bg-border mx-1"></div>
            <div className="flex-1 min-w-[200px] flex items-center gap-2">
              <div className="relative flex-1">
                <svg className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 6v6m0 0v6m0-6h6m-6 0H6" /></svg>
                <input
                  className="esc-input pl-9"
                  placeholder="New folder name…"
                  value={newFolderName}
                  onChange={(e) => setNewFolderName(e.target.value)}
                  onKeyDown={(e) => { if (e.key === "Enter") handleCreateFolder(); }}
                />
              </div>
              <button
                onClick={handleCreateFolder}
                disabled={!newFolderName.trim()}
                className="esc-btn-secondary disabled:opacity-50 disabled:cursor-not-allowed"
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
          className="esc-icon-button ml-auto"
          title="Refresh"
        >
          <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" /></svg>
        </button>
      </div>

      {error && (
        <div className="mb-4 esc-card border-[var(--esc-error)] p-4 text-[var(--esc-error)] text-sm">
          {error}
        </div>
      )}
      {loading && <div className="mb-4 text-sm text-muted-foreground">Loading…</div>}

      {/* File Table */}
      <div className="esc-table-card mb-6 overflow-x-auto">
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="bg-[var(--esc-divider)] border-b-2 border-[var(--esc-border)]">
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Name</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider hidden sm:table-cell">Type</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Size</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider hidden md:table-cell">Modified</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider text-right">Actions</th>
            </tr>
          </thead>
          <tbody>
            {path !== "/" && !isSearchActive && (
              <tr className="esc-file-row h-12">
                <td colSpan={5} className="py-0 px-4 align-middle">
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
            {loading && files.length === 0 && Array.from({ length: 6 }).map((_, index) => (
              <tr key={`skeleton-${index}`} className="esc-file-row h-12">
                <td className="py-0 px-4 align-middle">
                  <div className="flex items-center gap-3">
                    <div className="esc-shimmer h-8 w-8 rounded-2xl" />
                    <div className="min-w-0 flex-1 space-y-2">
                      <div className="esc-shimmer h-3 w-3/5 rounded-full" />
                      <div className="esc-shimmer h-2 w-2/5 rounded-full" />
                    </div>
                  </div>
                </td>
                <td className="py-0 px-4 align-middle hidden sm:table-cell">
                  <div className="esc-shimmer h-6 w-16 rounded-full" />
                </td>
                <td className="py-0 px-4 align-middle">
                  <div className="esc-shimmer h-3 w-20 rounded-full" />
                </td>
                <td className="py-0 px-4 align-middle hidden md:table-cell">
                  <div className="esc-shimmer h-3 w-24 rounded-full" />
                </td>
                <td className="py-0 px-4 align-middle text-right">
                  <div className="ml-auto flex justify-end gap-1">
                    <div className="esc-shimmer h-10 w-10 rounded-full" />
                    <div className="esc-shimmer h-10 w-10 rounded-full" />
                    <div className="esc-shimmer h-10 w-10 rounded-full" />
                  </div>
                </td>
              </tr>
            ))}
            {files.length === 0 && !loading && (
              <tr>
                <td colSpan={5} className="text-center py-12 bg-[var(--esc-surface)]">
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
              const accent = getFileAccent(file);
              const accentLabel = getFileAccentLabel(file);
              return (
                <tr key={file.path} className="esc-file-row group h-12">
                  <td className="py-0 px-4 align-middle">
                    {file.isDirectory ? (
                      <button
                        onClick={(e) => { e.preventDefault(); navigate(cleanPath(file.path)); }}
                        className="flex items-center gap-3 text-foreground hover:text-primary transition-colors text-sm font-medium w-full text-left"
                      >
                        <span className={`esc-file-icon ${accent} shrink-0`}>{accentLabel}</span>
                        <div className="flex flex-col min-w-0">
                          <div className="flex items-center gap-1.5">
                            <span className="truncate">{file.name}</span>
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
                        <span className={`esc-file-icon ${accent} shrink-0`}>{accentLabel}</span>
                        <div className="flex flex-col min-w-0">
                          <span className="truncate">{file.name}</span>
                          {isSearchActive && (
                            <span className="text-[11px] text-muted-foreground font-mono block truncate">{file.path}</span>
                          )}
                        </div>
                      </div>
                    )}
                  </td>
                  <td className="py-0 px-4 align-middle text-sm text-muted-foreground hidden sm:table-cell">
                    {file.isDirectory ? <span className="px-2 py-0.5 rounded-full bg-surface text-[10px] font-semibold tracking-wider border border-border">DIR</span> : <span className="px-2 py-0.5 rounded-full bg-primary/10 text-[10px] font-semibold tracking-wider text-primary border border-primary/20 truncate max-w-[100px] inline-block">{file.mimeType || "FILE"}</span>}
                  </td>
                  <td className="py-0 px-4 align-middle text-sm font-mono text-muted-foreground">{file.isDirectory ? "—" : formatBytes(file.size)}</td>
                  <td className="py-0 px-4 align-middle text-sm text-muted-foreground hidden md:table-cell">{formatDate(file.modifiedAt)}</td>
                  
                  <td className="py-0 px-4 align-middle text-right">
                    <div className="esc-row-actions flex justify-end items-center gap-1">
                      {file.isDirectory ? (
                        <>
                          <button
                            onClick={() => navigate(cleanPath(file.path))}
                            className="esc-icon-button"
                            title="Open folder"
                          >
                            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 7v10a2 2 0 002 2h14a2 2 0 002-2V9a2 2 0 00-2-2h-6l-2-2H5a2 2 0 00-2 2z" /></svg>
                          </button>
                          {perms.canCreateShareLink && (
                            <button
                              onClick={() => { setShareTarget(file.path); setShareModalOpen(true); }}
                              className="esc-icon-button"
                              title="Share link"
                            >
                              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M8.684 13.342C8.886 12.938 9 12.482 9 12c0-.482-.114-.938-.316-1.342m0 2.684a3 3 0 110-2.684m0 2.684l6.632 3.316m-6.632-6l6.632-3.316m0 0a3 3 0 105.367-2.684 3 3 0 00-5.367 2.684zm0 9.316a3 3 0 105.368 2.684 3 3 0 00-5.368-2.684z" /></svg>
                            </button>
                          )}
                          {perms.canDelete && (
                            <button
                              onClick={() => handleDelete(file)}
                              className="esc-icon-button"
                              title="Delete"
                            >
                              <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" /></svg>
                            </button>
                          )}
                        </>
                      ) : (
                        <>
                          <button onClick={() => handleDownload(file)} className="esc-icon-button" title="Download">
                            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4" /></svg>
                          </button>
                          <button onClick={() => handlePreview(file)} className="esc-icon-button" title="Preview">
                            <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" /><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z" /></svg>
                          </button>
                          {/* Permissions Check for Share and Delete */}
                          {perms.canCreateShareLink && (
                            <>
                              <button
                                onClick={() => { setShareTarget(file.path); setShareModalOpen(true); }}
                                className="esc-icon-button"
                                title="Share link"
                              >
                                <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M8.684 13.342C8.886 12.938 9 12.482 9 12c0-.482-.114-.938-.316-1.342m0 2.684a3 3 0 110-2.684m0 2.684l6.632 3.316m-6.632-6l6.632-3.316m0 0a3 3 0 105.367-2.684 3 3 0 00-5.367 2.684zm0 9.316a3 3 0 105.368 2.684 3 3 0 00-5.368-2.684z" /></svg>
                              </button>
                              {perms.canDelete && (
                              <button
                                onClick={() => handleDelete(file)}
                                className="esc-icon-button"
                                title="Delete"
                              >
                                <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" /></svg>
                              </button>
                              )}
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
        <div className="esc-modal-backdrop">
          <div className="esc-card w-full max-w-xs">
            <h3 className="mb-4 text-lg font-semibold text-foreground">Rename "{renaming.name}"</h3>
            <input
              className="esc-input mb-4"
              value={renameTo}
              onChange={(e) => setRenameTo(e.target.value)}
              autoFocus
              onKeyDown={(e) => { if (e.key === "Enter") handleRename(); if (e.key === "Escape") setRenaming(null); }}
            />
            <div className="flex justify-end gap-2">
              <button onClick={() => setRenaming(null)} className="esc-btn-ghost">
                Cancel
              </button>
              <button onClick={handleRename} className="esc-btn-primary">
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
        <div className="esc-preview-backdrop">
          <div className="esc-card esc-preview-shell p-0 overflow-hidden flex flex-col">
            <div className="flex justify-between items-center gap-4 border-b-2 border-[var(--esc-border)] px-6 py-4">
              <strong className="block min-w-0 flex-1 truncate text-base font-semibold">{previewName}</strong>
              <div className="flex gap-2 shrink-0">
                <a href={previewDownloadUrl || previewUrl} download={previewName} className="esc-btn-primary">Download</a>
                <button
                  onClick={() => { setPreviewUrl(null); setPreviewDownloadUrl(null); }}
                  className="esc-btn-secondary"
                >
                  Close
                </button>
              </div>
            </div>
            <div className="flex-1 overflow-hidden">
              {(() => {
                const ext = previewName.split(".").pop()?.toLowerCase() || "";
                const isImage = ["png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "ico"].includes(ext);
                const isCode = ["js", "ts", "tsx", "jsx", "py", "java", "kt", "go", "rs", "c", "cpp", "h", "css", "scss", "html", "htm", "xml", "json", "yaml", "yml", "toml", "md", "txt", "log"].includes(ext);
                return isImage ? (
                  <div className="esc-checkerboard flex h-full items-center justify-center p-6">
                    <img
                      src={previewUrl}
                      alt={previewName}
                      className="max-h-full max-w-full object-contain rounded-[32px] border-2 border-[var(--esc-border)] bg-[var(--esc-canvas)]"
                    />
                  </div>
                ) : isCode ? (
                  previewLoading ? (
                    <div className="flex h-full items-center justify-center">
                      <div className="esc-shimmer h-4 w-40 rounded-full" />
                    </div>
                  ) : (
                    <pre
                      className="esc-code-view h-full p-6 text-sm leading-6"
                      dangerouslySetInnerHTML={{ __html: highlightCode(previewText || "Preview unavailable.") }}
                    />
                  )
                ) : (
                  <iframe
                    src={previewUrl}
                    className="h-full w-full bg-[var(--esc-canvas)]"
                    title="Preview"
                  />
                );
              })()}
            </div>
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
    <div className="esc-card p-4 mb-4">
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
    <div className="esc-card p-4 mb-4">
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


type ConsoleSection = "Dashboard" | "Files" | "Transfers" | "Shared" | "Activity" | "Vault" | "Profiles" | "Settings";

const roleBadgeClass = (role?: string) => {
  const upper = (role || 'VIEWER').toUpperCase();
  if (upper === 'OWNER') return 'success';
  if (upper === 'MANAGER') return 'warning';
  if (upper === 'EDITOR') return 'editor';
  return 'neutral';
};

const SectionHeader: React.FC<{ title: string; eyebrow: string; children?: React.ReactNode }> = ({ title, eyebrow, children }) => (
  <div className="mb-8 flex flex-wrap items-end justify-between gap-4">
    <div>
      <p className="esc-mono mb-2 text-sm uppercase tracking-[0.25em] text-[var(--esc-muted)]">{eyebrow}</p>
      <h2 className="esc-heading">{title}</h2>
    </div>
    {children}
  </div>
);

export const DashboardScreen: React.FC<{ storage: StorageStats; usedPct: number; activeTransferName: string; activeTransferPct: number | null; transportMode: 'P2P' | 'Relay fallback' | 'Connecting' }> = ({ storage, usedPct, activeTransferName, activeTransferPct, transportMode }) => {
  const used = storage.usedBytes ?? storage.used;
  const total = storage.totalBytes ?? storage.total;
  const storageKnown = typeof used === 'number' && typeof total === 'number' && total > 0;
  const friendlyTransport = transportMode === 'P2P' ? 'Direct Connection (fast)' : transportMode === 'Relay fallback' ? 'Backup Connection' : 'Connecting…';

  return (
    <div>
      <SectionHeader title="Dashboard" eyebrow="Your Cloud overview" />
      <div className="esc-main-grid">
        <div className="grid gap-8">
          <section className="esc-card">
            <h3 className="esc-section-heading mb-6">Storage</h3>
            <div className="esc-display esc-mono mb-2">{storageKnown ? formatBytes(used!).replace(' ', '\u00a0') : 'Not available'}</div>
            <p className="mb-6 text-xl text-[var(--esc-muted)]">of {storageKnown ? formatBytes(total!) : 'Not available'} total</p>
            <div className="esc-progress-track mb-6 h-4">
              <div className="esc-progress-fill" style={{ width: storageKnown ? `${usedPct}%` : '0%' }}></div>
            </div>
            <p className="text-sm text-[var(--esc-muted)]">Storage capacity on your phone.</p>
          </section>
          <section className="esc-card">
            <h3 className="esc-section-heading mb-6">Activity</h3>
            <p className="text-lg text-[var(--esc-muted)]">Recent file uploads, downloads, and changes are recorded in the Activity tab.</p>
            <span className="esc-badge neutral mt-4">Live tracking</span>
          </section>
        </div>
        <div className="grid gap-8">
          <section className="esc-card">
            <h3 className="esc-section-heading mb-6">System Health</h3>
            {[
              ['Your Cloud', 'Connected', 'success'],
              ['Storage', storageKnown ? 'Available' : 'Unavailable', storageKnown ? 'success' : 'error'],
              ['Connection', friendlyTransport, transportMode === 'P2P' ? 'success' : 'warning'],
            ].map(([label, status, variant]) => (
              <div key={label} className="flex items-center justify-between border-b border-[var(--esc-divider)] py-3 last:border-b-0">
                <span className="font-medium text-[var(--esc-ink)]">{label}</span><span className={`esc-badge ${variant}`}>{status}</span>
              </div>
            ))}
          </section>
          <section className="esc-card border-2 border-[var(--esc-secondary)]">
            <h3 className="esc-section-heading mb-6">Transfers</h3>
            <div className="esc-display mb-3 text-[var(--esc-primary)]">{activeTransferPct !== null ? '1 active' : 'None active'}</div>
            <p className="mb-4 text-sm text-[var(--esc-muted)]">Active uploads and downloads between this computer and your phone.</p>
            <p className="esc-mono text-lg font-semibold truncate text-[var(--esc-ink)]">{activeTransferName || 'No active transfer'} {activeTransferPct !== null ? `(${activeTransferPct}%)` : ''}</p>
          </section>
        </div>
      </div>
    </div>
  );
};

const TransfersScreen: React.FC<{ activeTransferName: string; activeTransferPct: number | null; logs: string[] }> = ({ activeTransferName, activeTransferPct, logs }) => (
  <div>
    <SectionHeader title="Transfers" eyebrow="Uploads, downloads, and history" />
    <div className="mb-6 inline-flex gap-2 rounded-full border-2 border-[var(--esc-border)] bg-[var(--esc-divider)] p-1">
      {['Uploads', 'Downloads', 'History'].map((tab, idx) => <button key={tab} className={idx === 0 ? 'esc-badge editor' : 'esc-badge neutral'}>{tab}</button>)}
    </div>
    <div className="grid gap-4">
      <div className="esc-card">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div><strong>{activeTransferName || 'No active transfer'}</strong><p className="esc-mono text-sm text-[var(--esc-muted)]">{activeTransferPct !== null ? `${activeTransferPct}% complete` : 'Files you upload or download will appear here.'}</p></div>
           <span className={`esc-badge ${activeTransferPct !== null ? 'warning' : 'neutral'}`}>{activeTransferPct !== null ? 'Uploading' : 'Not active'}</span>
        </div>
        <div className="esc-progress-track mt-5">
          <div className="esc-progress-fill" style={{ width: `${activeTransferPct ?? 0}%` }}></div>
        </div>
      </div>
      {logs.slice(0, 8).map((line) => <div className="esc-card" key={line}><p className="esc-mono text-sm">{line}</p></div>)}
    </div>
  </div>
);

const PermissionState: React.FC<{ role: string }> = ({ role }) => (
  <div className="esc-empty-state esc-card">
    <div className="esc-file-icon document" aria-hidden="true">!</div>
    <h3 className="esc-heading">Access not permitted.</h3>
    <p className="text-xl">Your role does not have permission for this action.</p>
    <span className={`esc-badge ${roleBadgeClass(role)}`}>{role}</span>
  </div>
);

const SharedScreen: React.FC<{ baseUrl: string; nodeId: string; canManage: boolean; getHeaders: typeof getHeaders; role: string }> = ({ baseUrl, nodeId, canManage, getHeaders, role }) => (
  <div>
    <SectionHeader title="Shared Files" eyebrow="Share link management" />
    {!canManage ? <PermissionState role={role} /> : <div className="grid gap-6"><ShareManager baseUrl={baseUrl} nodeId={nodeId} getHeaders={getHeaders as any} /></div>}
  </div>
);

const ActivityScreen: React.FC<{ baseUrl: string; canView: boolean; getHeaders: typeof getHeaders; role: string }> = ({ baseUrl, canView, getHeaders, role }) => (
  <div>
    <SectionHeader title="Activity" eyebrow="Timeline" />
    {!canView ? <PermissionState role={role} /> : <ActivityDashboard baseUrl={baseUrl} getHeaders={getHeaders} />}
  </div>
);

const VaultUnavailableScreen: React.FC = () => (
  <div>
    <SectionHeader title="Vault" eyebrow="Encrypted storage" />
    <div className="esc-card-dark min-h-[480px] grid place-items-center text-center">
      <div className="max-w-xl">
        <div className="mx-auto mb-8 grid h-24 w-24 place-items-center rounded-full bg-[var(--esc-primary)] text-4xl">🔒</div>
        <h2 style={{ fontFamily: 'var(--font-display)', fontSize: '56px', lineHeight: 1, color: 'var(--esc-canvas)', marginBottom: '16px' }}>Vault unavailable</h2>
        <p className="mb-6 text-lg" style={{ color: 'var(--esc-divider)' }}>The encrypted-vault format, key lifecycle and recovery contract are not available in this release.</p>
        <span className="esc-badge neutral">Locked — implementation pending S14</span>
        <p className="mt-6 text-sm" style={{ color: 'var(--esc-muted)' }}>No vault unlock, protected-file upload or successful vault state is claimed. Standard Files remains available for supported storage operations.</p>
      </div>
    </div>
  </div>
);

export const VaultVisualScreen: React.FC<{ baseUrl: string; role: string; onOpen: () => void }> = ({ baseUrl, role, onOpen }) => {
  const [status, setStatus] = React.useState<'loading' | 'unconfigured' | 'configured' | 'legacy' | 'corrupt' | 'unlocked'>('loading');
  const [metadata, setMetadata] = React.useState<VaultMetadata | null>(null);
  const [password, setPassword] = React.useState('');
  const [error, setError] = React.useState('');
  const [busy, setBusy] = React.useState(false);

  const loadMetadata = React.useCallback(async () => {
    setStatus('loading'); setError('');
    try {
      const response = await consoleFetch(`${baseUrl}/api/vault/metadata`, { headers: getHeaders() });
      const body = await response.json().catch(() => ({}));
      if (!response.ok) { setStatus('corrupt'); setError(body.error || `Vault metadata unavailable (HTTP ${response.status}).`); return; }
      if (body.status === 'UNCONFIGURED') { setStatus('unconfigured'); setMetadata(null); return; }
      if (body.status === 'LEGACY_DATA_PRESENT') { setStatus('legacy'); setMetadata(null); return; }
      if (body.status !== 'CONFIGURED' || !body.metadata) { setStatus('corrupt'); setError('The host returned an invalid vault metadata response.'); return; }
      setMetadata(body.metadata as VaultMetadata); setStatus('configured');
    } catch (failure) { setStatus('corrupt'); setError(failure instanceof Error ? failure.message : 'Cannot reach the vault metadata endpoint.'); }
  }, [baseUrl]);

  React.useEffect(() => { void loadMetadata(); }, [loadMetadata]);

  const create = async () => {
    setBusy(true); setError('');
    try {
      const created = await createVaultMetadata(password);
      const response = await consoleFetch(`${baseUrl}/api/vault/metadata`, { method: 'PUT', headers: { ...getHeaders(), 'Content-Type': 'application/json' }, body: JSON.stringify(created.metadata) });
      const body = await response.json().catch(() => ({}));
      if (!response.ok) { lockVault(); setError(body.error === 'VAULT_MIGRATION_REQUIRED' ? 'Existing vault data requires an explicit migration before encryption can be enabled.' : body.error || `Vault setup failed (HTTP ${response.status}).`); return; }
      setMetadata(created.metadata); setStatus('unlocked'); setPassword('');
    } catch (failure) { lockVault(); setError(failure instanceof Error ? failure.message : 'Vault setup failed.'); }
    finally { setBusy(false); }
  };

  const unlock = async () => {
    if (!metadata) return;
    setBusy(true); setError('');
    try { await unlockVault(password, metadata); setStatus('unlocked'); setPassword(''); }
    catch { lockVault(); setStatus('configured'); setError('Vault unlock failed. The passkey or authenticated metadata is invalid.'); }
    finally { setBusy(false); }
  };

  const card = (title: string, message: string, action?: React.ReactNode) => (
    <div className="esc-card min-h-[440px] grid place-items-center text-center p-8 rounded-[24px]">
      <div className="max-w-xl">
        <div className="mx-auto mb-6 grid h-20 w-20 place-items-center rounded-2xl bg-[var(--esc-secondary)] text-3xl">🔒</div>
        <h2 className="mb-3 font-bold text-3xl text-[var(--esc-ink)]" style={{ fontFamily: 'var(--font-display)' }}>{title}</h2>
        <p className="mb-6 text-base text-[var(--esc-muted)]">{message}</p>
        {error && <p role="alert" className="mb-5 text-sm text-[var(--esc-error)] bg-[var(--esc-error)]/10 py-2 px-4 rounded-xl">{error}</p>}
        {action}
      </div>
    </div>
  );

  let body: React.ReactNode;
  if (status === 'loading') body = card('Checking Private Vault', 'Reading vault security settings from your phone.');
  else if (status === 'legacy') body = card('Migration required', 'Existing vault files were found without modern metadata. They remain protected.', <button className="esc-btn-ghost" onClick={() => void loadMetadata()}>Refresh status</button>);
  else if (status === 'corrupt') body = card('Private Vault unavailable', 'Vault security settings are missing or could not be loaded.', <button className="esc-btn-ghost" onClick={() => void loadMetadata()}>Retry</button>);
  else if (status === 'unconfigured') body = card('Set Up Private Vault', 'Choose a password of at least 12 characters. Your password is never sent to or stored on servers.', <div className="mx-auto grid max-w-sm gap-3 text-left"><input aria-label="Vault password" type="password" className="esc-input h-12 text-base rounded-xl" value={password} onChange={event => setPassword(event.target.value)} disabled={busy} placeholder="At least 12 characters" /><button className="esc-btn-primary w-full h-12 rounded-xl text-base font-medium" disabled={busy} onClick={() => void create()}>{busy ? 'Setting up…' : 'Set Up Private Vault'}</button></div>);
  else if (status === 'configured') body = card('Unlock Private Vault', 'Files are protected with encryption. Unlocking keeps your key safely in memory only.', <div className="mx-auto grid max-w-sm gap-3 text-left"><input aria-label="Vault password" type="password" className="esc-input h-12 text-base rounded-xl" value={password} onChange={event => setPassword(event.target.value)} disabled={busy} placeholder="Vault password" /><button className="esc-btn-primary w-full h-12 rounded-xl text-base font-medium" disabled={busy} onClick={() => void unlock()}>{busy ? 'Unlocking…' : 'Unlock Private Vault'}</button></div>);
  else body = card('Private Vault Unlocked', `Your Private Vault is unlocked and ready for use.`, <div className="flex justify-center gap-3"><button className="esc-btn-primary h-12 px-6 rounded-xl font-medium" onClick={onOpen}>Open Vault Files</button><button className="esc-btn-ghost h-12 px-6 rounded-xl font-medium" onClick={() => { lockVault(); setStatus('configured'); }}>Lock Private Vault</button></div>);

  return <div><SectionHeader title="Private Vault" eyebrow="Protected personal vault"><span className={`esc-badge ${status === 'unlocked' ? 'success' : 'neutral'}`}>{status === 'unlocked' ? 'Unlocked' : 'Locked'}</span></SectionHeader>{body}<p className="mt-4 text-xs text-[var(--esc-muted)]">AES-256-GCM authenticated encryption · Keys stored in memory only</p></div>;
};

interface ProfileView {
  profileId: string;
  displayName: string;
  role: string;
  createdAt: number;
  updatedAt: number;
  isOwner: boolean;
  revision: number;
  canLogin: boolean;
}

const friendlyRoleLabel = (r: string) => {
  switch (r.toUpperCase()) {
    case 'VIEWER': return 'Can view & download';
    case 'EDITOR': return 'Can add files';
    case 'MANAGER': return 'Can organize files';
    case 'OWNER': return 'Full control';
    default: return r;
  }
};

export const ProfilesScreen: React.FC<{ baseUrl: string; canCreate: boolean; role: string }> = ({ baseUrl, canCreate, role }) => {
  const roles = ['MANAGER', 'EDITOR', 'VIEWER'];
  const [profiles, setProfiles] = React.useState<ProfileView[]>([]);
  const [displayName, setDisplayName] = React.useState('');
  const [password, setPassword] = React.useState('');
  const [profileRole, setProfileRole] = React.useState('VIEWER');
  const [editing, setEditing] = React.useState<Record<string, { displayName: string; role: string }>>({});
  const [loading, setLoading] = React.useState(true);
  const [busy, setBusy] = React.useState<string | null>(null);
  const [error, setError] = React.useState('');

  const readError = async (response: Response): Promise<string> => {
    const body = await response.json().catch(() => ({}));
    return body.error || `Profile request failed (HTTP ${response.status}).`;
  };

  const loadProfiles = React.useCallback(async () => {
    setLoading(true); setError('');
    try {
      const response = await consoleFetch(`${baseUrl}/api/profiles`, { headers: getHeaders() });
      if (!response.ok) throw new Error(await readError(response));
      const body = await response.json();
      const next = Array.isArray(body.profiles) ? body.profiles as ProfileView[] : [];
      setProfiles(next);
      setEditing(Object.fromEntries(next.map((profile) => [profile.profileId, { displayName: profile.displayName, role: profile.role }])));
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Cannot load profiles.');
    } finally { setLoading(false); }
  }, [baseUrl]);

  React.useEffect(() => { void loadProfiles(); }, [loadProfiles]);

  const createProfile = async () => {
    setBusy('create'); setError('');
    try {
      const response = await consoleFetch(`${baseUrl}/api/profiles`, {
        method: 'POST', headers: { ...getHeaders(), 'Content-Type': 'application/json' },
        body: JSON.stringify({ displayName, role: profileRole, password }),
      });
      if (!response.ok) throw new Error(await readError(response));
      setDisplayName(''); setPassword(''); setProfileRole('VIEWER'); await loadProfiles();
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Profile creation failed.'); }
    finally { setBusy(null); }
  };

  const updateProfile = async (profile: ProfileView) => {
    const values = editing[profile.profileId];
    if (!values || profile.isOwner) return;
    setBusy(profile.profileId); setError('');
    try {
      const response = await consoleFetch(`${baseUrl}/api/profiles/${encodeURIComponent(profile.profileId)}`, {
        method: 'PATCH', headers: { ...getHeaders(), 'Content-Type': 'application/json' }, body: JSON.stringify({ ...values, revision: profile.revision }),
      });
      if (!response.ok) throw new Error(await readError(response));
      await loadProfiles();
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Profile update failed.'); }
    finally { setBusy(null); }
  };

  const deleteProfile = async (profile: ProfileView) => {
    if (profile.isOwner || !window.confirm(`Delete profile “${profile.displayName}”? Active sessions will be revoked.`)) return;
    setBusy(profile.profileId); setError('');
    try {
      const response = await consoleFetch(`${baseUrl}/api/profiles/${encodeURIComponent(profile.profileId)}?revision=${profile.revision}`, { method: 'DELETE', headers: getHeaders() });
      if (!response.ok) throw new Error(await readError(response));
      await loadProfiles();
    } catch (failure) { setError(failure instanceof Error ? failure.message : 'Profile deletion failed.'); }
    finally { setBusy(null); }
  };

  if (!canCreate && role !== 'MANAGER') return <PermissionState role={role} />;
  return (
    <div>
      <SectionHeader title="People & Access" eyebrow="Manage who has access to your cloud" />
      {error && <p role="alert" className="mb-4 rounded-xl border border-[var(--esc-error)] bg-[var(--esc-error)]/10 p-3 text-sm text-[var(--esc-error)]">{error}</p>}
      {canCreate && <div className="esc-card mb-6 grid gap-4 p-6 rounded-[24px] md:grid-cols-[1fr_1fr_200px_auto] md:items-end">
        <label className="grid gap-1.5 text-sm font-semibold text-[var(--esc-ink)]">Name<input className="esc-input h-11 rounded-xl text-base" value={displayName} onChange={(event) => setDisplayName(event.target.value)} placeholder="e.g. Maya" maxLength={64} /></label>
        <label className="grid gap-1.5 text-sm font-semibold text-[var(--esc-ink)]">Password<input type="password" className="esc-input h-11 rounded-xl text-base" value={password} onChange={(event) => setPassword(event.target.value)} placeholder="At least 12 characters" maxLength={1024} /></label>
        <label className="grid gap-1.5 text-sm font-semibold text-[var(--esc-ink)]">Permission<select className="esc-input h-11 rounded-xl text-sm" value={profileRole} onChange={(event) => setProfileRole(event.target.value)}>{roles.map((profileRoleOption) => <option key={profileRoleOption} value={profileRoleOption}>{friendlyRoleLabel(profileRoleOption)}</option>)}</select></label>
        <button className="esc-btn-primary h-11 rounded-xl px-5 text-sm font-medium active:scale-[0.96] transition-transform" disabled={busy !== null || !displayName.trim() || password.length < 12} onClick={() => void createProfile()}>{busy === 'create' ? 'Adding…' : 'Add Person'}</button>
      </div>}
      {loading ? <div className="esc-card p-6 rounded-[24px]">Loading access list…</div> : <div className="grid gap-4">
        {profiles.map((profile) => {
          const values = editing[profile.profileId] || { displayName: profile.displayName, role: profile.role };
          return <div className="esc-card grid gap-4 p-5 rounded-[24px] md:grid-cols-[auto_1fr_220px_auto] md:items-center" key={profile.profileId}>
            <div className="grid h-12 w-12 place-items-center rounded-2xl bg-[var(--esc-secondary)] text-[var(--esc-primary)] text-lg font-bold">{profile.displayName.slice(0, 1).toUpperCase()}</div>
            <div className="grid gap-1"><input className="esc-input font-medium rounded-xl" value={values.displayName} disabled={profile.isOwner || busy !== null} onChange={(event) => setEditing((current) => ({ ...current, [profile.profileId]: { ...values, displayName: event.target.value } }))} /><span className="esc-mono text-xs text-[var(--esc-muted)]">{profile.profileId.slice(0, 8)}... · added {formatDate(profile.createdAt)}</span></div>
            <select className="esc-input rounded-xl text-sm" value={values.role} disabled={profile.isOwner || busy !== null} onChange={(event) => setEditing((current) => ({ ...current, [profile.profileId]: { ...values, role: event.target.value } }))}>{(profile.isOwner ? ['OWNER'] : roles).map((profileRoleOption) => <option key={profileRoleOption} value={profileRoleOption}>{friendlyRoleLabel(profileRoleOption)}</option>)}</select>
            <div className="flex gap-2"><span className={`esc-badge ${roleBadgeClass(profile.role)}`}>{friendlyRoleLabel(profile.role)}</span>{canCreate && !profile.isOwner && <><button className="esc-btn-secondary px-3 py-1.5 text-xs rounded-xl" disabled={busy !== null} onClick={() => void updateProfile(profile)}>Save</button><button className="esc-btn-ghost px-3 py-1.5 text-xs rounded-xl text-[var(--esc-error)] hover:bg-[var(--esc-error)]/10" disabled={busy !== null} onClick={() => void deleteProfile(profile)}>Remove</button></>}</div>
          </div>;
        })}
        {!profiles.length && <div className="esc-card p-6 rounded-[24px] text-[var(--esc-muted)]">No additional people configured.</div>}
      </div>}
    </div>
  );
};

export const SettingsScreen: React.FC<{ isNodePublic: boolean; canTogglePublic: boolean; onTogglePublic: () => void; onLogout: () => void; transportMode: 'P2P' | 'Relay fallback' | 'Connecting' }> = ({ isNodePublic, canTogglePublic, onTogglePublic, onLogout, transportMode }) => {
  const [activeSettingsTab, setActiveSettingsTab] = React.useState('General');
  const settingsTabs = ['General', 'Security', 'Storage', 'Network', 'About'];

  const SettingsSwitch: React.FC<{ checked: boolean; disabled?: boolean; onChange: () => void }> = ({ checked, disabled, onChange }) => (
    <button
      role="switch" aria-checked={checked} disabled={disabled}
      className="relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border border-[var(--esc-border)] transition-colors active:scale-95"
      style={{ background: checked ? 'var(--esc-success)' : 'var(--esc-border)' }}
      onClick={disabled ? undefined : onChange}
    >
      <span className="pointer-events-none block h-4 w-4 rounded-full shadow-sm transition-transform" style={{ background: '#FFFFFF', transform: checked ? 'translateX(20px) translateY(1px)' : 'translateX(2px) translateY(1px)' }} />
    </button>
  );

  const SettingsRow: React.FC<{ title: string; description: string; tooltip?: string; action: React.ReactNode }> = ({ title, description, tooltip, action }) => (
    <div className="flex items-center justify-between border-b border-[var(--esc-divider)] py-4 last:border-b-0">
      <div className="flex items-center gap-2">
        <div><strong className="text-[var(--esc-ink)]">{title}</strong><p className="text-sm text-[var(--esc-muted)]">{description}</p></div>
        {tooltip && <span className="relative group cursor-help"><span className="inline-flex h-5 w-5 items-center justify-center rounded-full border border-[var(--esc-border)] text-xs text-[var(--esc-muted)]">?</span><span className="absolute left-full top-1/2 -translate-y-1/2 ml-2 hidden group-hover:block w-48 rounded-lg border border-[var(--esc-border)] bg-[var(--esc-surface)] p-2 text-xs text-[var(--esc-text)] shadow-lg z-50">{tooltip}</span></span>}
      </div>
      {action}
    </div>
  );

  const renderContent = () => {
    switch (activeSettingsTab) {
      case 'General': return (
        <>
          <h3 className="esc-section-heading mb-6">General</h3>
          <SettingsRow title="Discoverable Cloud" description="Allow connections using your Connect Code." tooltip="When enabled, your computer can discover and connect to your phone." action={<SettingsSwitch checked={isNodePublic} disabled={!canTogglePublic} onChange={onTogglePublic} />} />
          <SettingsRow title="Session" description="Sign out of this web console." action={<button className="esc-btn-secondary" onClick={onLogout}>Logout</button>} />
        </>
      );
      case 'Security': return (
        <>
          <h3 className="esc-section-heading mb-6">Security</h3>
          <SettingsRow title="Private Vault" description="Protected personal files with authenticated AES-256-GCM encryption." action={<span className="esc-badge neutral">Locked by default</span>} />
          <SettingsRow title="Transfer protection" description="Transfers are encrypted across the active connection." action={<span className="esc-badge success">Encrypted</span>} />
          <SettingsRow title="Stay signed in" description="You'll stay signed in for a day" tooltip="Your session automatically stays valid for 24 hours." action={<span className="esc-mono text-sm">24h</span>} />
        </>
      );
      case 'Storage': return (
        <>
          <h3 className="esc-section-heading mb-6">Storage</h3>
          <SettingsRow title="Storage folder" description="Your chosen folder on your phone." action={<span className="esc-badge neutral">Phone Storage</span>} />
          <SettingsRow title="Auto-cleanup" description="Files are preserved until you choose to delete them." action={<SettingsSwitch checked={false} disabled={true} onChange={() => {}} />} />
        </>
      );
      case 'Network': return (
        <>
          <h3 className="esc-section-heading mb-6">Network</h3>
          <SettingsRow title="Connection service" description="Helps your devices find each other securely." action={<span className="esc-mono text-xs">Connected</span>} />
          <SettingsRow title="Direct Connection" description="High-speed direct transfer between your computer and phone." action={<span className={`esc-badge ${transportMode === 'P2P' ? 'success' : 'neutral'}`}>{transportMode === 'P2P' ? 'Direct Connection (fast)' : 'Connecting…'}</span>} />
          <SettingsRow title="Backup Connection" description="Protected fallback tunnel if direct transfer cannot connect." action={<span className="esc-badge neutral">Available</span>} />
        </>
      );
      case 'About': return (
        <>
          <h3 className="esc-section-heading mb-6">About</h3>
          <SettingsRow title="App" description="Easy Storage Cloud" action={<span className="esc-mono text-sm">v1.10</span>} />
          <SettingsRow title="Device" description="com.pratham.cloudstorage" action={<span className="esc-mono text-xs">com.pratham.cloudstorage</span>} />
          <SettingsRow title="Architecture" description="Phone-hosted personal cloud storage" action={<span className="esc-badge success">Active</span>} />
        </>
      );
      default: return null;
    }
  };

  return (
    <div>
      <SectionHeader title="Settings" eyebrow="General, security, storage, network" />
      <div className="grid gap-6 lg:grid-cols-[220px_1fr]">
        <aside className="esc-card p-4"><nav className="grid gap-2">{settingsTabs.map((item) => <button key={item} className={`esc-nav-item ${activeSettingsTab === item ? 'active' : ''}`} onClick={() => setActiveSettingsTab(item)}>{item}</button>)}</nav></aside>
        <section className="esc-card">{renderContent()}</section>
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
  const perms = usePermissions();
  const [activeTransferName, setActiveTransferName] = useState("");
  const [activeTransferPct, setActiveTransferPct] = useState<number | null>(null);
  const [showHealthPanel, setShowHealthPanel] = useState(false);
  const p2pConnectionState = useWebRTCStore(state => state.connectionState);
  const p2pReady = useWebRTCStore(state => state.isReady);
  useWebRTC({
    relayUrl: baseUrl,
    shareCode: nodeId,
    enabled: Boolean(baseUrl && nodeId && getToken()),
  });

  const transportMode: 'P2P' | 'Relay fallback' | 'Connecting' = p2pReady
    ? 'P2P'
    : ['connecting', 'signaling', 'ice-gathering', 'dc-opening'].includes(p2pConnectionState)
      ? 'Connecting'
      : 'Relay fallback';

  useEffect(() => {
    window.dispatchEvent(new CustomEvent('transport-state', {
      detail: { mode: p2pReady ? 'p2p' : 'relay', connectionState: p2pConnectionState },
    }));
  }, [p2pReady, p2pConnectionState]);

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
     return () => {
       document.head.removeChild(style);
     };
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
  const usedPct = storage.totalBytes && storage.usedBytes 
    ? Math.min(100, Math.round((storage.usedBytes / storage.totalBytes) * 100))
    : storage.total && storage.used 
      ? Math.min(100, Math.round((storage.used / storage.total) * 100))
      : 0;
  const used = storage.usedBytes ?? storage.used;
  const total = storage.totalBytes ?? storage.total;
  const storageKnown = typeof used === 'number' && typeof total === 'number' && total > 0;

  const [activeSection, setActiveSection] = useState<ConsoleSection>('Dashboard');
  const [vaultFilesPath, setVaultFilesPath] = useState('/');
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);

  const role = perms.role;
  const navItems: ConsoleSection[] = ['Dashboard', 'Files', 'Transfers', 'Shared', 'Activity', 'Vault', 'Profiles', 'Settings'];
  const visibleNav = navItems.filter((item) => item !== 'Profiles' || ['OWNER', 'MANAGER'].includes(role));
  const showRightPanel = role !== 'VIEWER' && activeSection === 'Files' && (perms.canViewConnectedUsers || perms.canManageSync || perms.canViewSharedLinks || perms.canViewNodeStatus || perms.canViewActivityFeed || activeTransferPct !== null);

  const content = (() => {
    switch (activeSection) {
      case 'Dashboard': return <DashboardScreen storage={storage} usedPct={usedPct} activeTransferName={activeTransferName} activeTransferPct={activeTransferPct} transportMode={transportMode} />;
      case 'Files': return <FileBrowserInterface key={`${nodeId}:${getToken()}:${vaultFilesPath}`} initialPath={vaultFilesPath} baseUrl={baseUrl} userInfo={userInfo} onTransferLog={addTransferLog} onActiveTransfer={handleActiveTransfer} />;
      case 'Transfers': return <TransfersScreen activeTransferName={activeTransferName} activeTransferPct={activeTransferPct} logs={transferLog} />;
      case 'Shared': return <SharedScreen baseUrl={baseUrl} nodeId={nodeId} canManage={perms.canViewSharedLinks} getHeaders={getHeaders} role={role} />;
      case 'Activity': return <ActivityScreen baseUrl={baseUrl} canView={perms.canViewActivityFeed} getHeaders={getHeaders} role={role} />;
      case 'Vault': return <VaultVisualScreen baseUrl={baseUrl} role={role} onOpen={() => { setVaultFilesPath('SecureVault'); setActiveSection('Files'); }} />;
      case 'Profiles': return <ProfilesScreen baseUrl={baseUrl} canCreate={perms.canCreateProfile} role={role} />;
      case 'Settings': return <SettingsScreen isNodePublic={isNodePublic} canTogglePublic={perms.canTogglePublic} onTogglePublic={toggleNodePublic} onLogout={handleLogout} transportMode={transportMode} />;
      default: return null;
    }
  })();

  return (
    <div className="esc-shell flex h-screen w-full overflow-hidden">
      <aside className={`esc-sidebar ${sidebarCollapsed ? 'collapsed' : ''}`}>
        <div className="esc-logo-area">
          {!sidebarCollapsed && <span className="esc-wordmark">Easy Storage Cloud</span>}
          <button className="esc-icon-button" onClick={() => setSidebarCollapsed((v) => !v)} aria-label="Toggle sidebar">{sidebarCollapsed ? '>' : '<'}</button>
        </div>

        <button className="esc-profile-indicator text-left" onClick={() => notifyRoleChanged(role)} title="Profile switcher">
          <div className="font-semibold">{!sidebarCollapsed ? (sessionStorage.getItem('node_username') || userInfo?.username || userInfo?.displayName || 'Guest') : (sessionStorage.getItem('node_username') || 'G').slice(0, 1)}</div>
          {!sidebarCollapsed && <span className={`esc-badge mt-3 ${roleBadgeClass(role)}`}>{role}</span>}
        </button>

        <nav className="esc-nav">
          {visibleNav.map((item) => (
            <button key={item} className={`esc-nav-item ${activeSection === item ? 'active' : ''}`} onClick={() => setActiveSection(item)}>
              <span className="esc-mono">{item.slice(0, 2).toUpperCase()}</span>
              {!sidebarCollapsed && <span>{item}</span>}
            </button>
          ))}
        </nav>

        <div className="esc-sidebar-bottom">
          {!sidebarCollapsed && (
            <div>
              <div className="mb-2 flex justify-between text-sm">
                <span>Storage</span>
                <span className="esc-mono">{storageKnown ? `${formatBytes(used!)} / ${formatBytes(total!)}` : 'Not available'}</span>
              </div>
              <div className="esc-progress-track">
                <div className="esc-progress-fill" style={{ width: storageKnown ? `${usedPct}%` : '0%' }}></div>
              </div>
            </div>
          )}
          <div className="flex items-center gap-2"><span className={`esc-status-dot ${transportMode === 'P2P' ? 'connected' : 'warning'}`} /><div className="min-w-0">{!sidebarCollapsed && <><p className="text-sm">{transportMode}</p><p className="esc-mono truncate text-xs text-[var(--esc-muted)]">{nodeId || 'local-node'}</p></>}</div></div>
        </div>
      </aside>

      <main className="flex min-w-0 flex-1 flex-col">
        <header className="esc-topbar">
          <div className="esc-breadcrumb">
            <span className="esc-breadcrumb-pill">Console</span><span className="text-[var(--esc-muted)]">/</span><span className="esc-breadcrumb-pill current">{activeSection}</span>
          </div>
          <form className="esc-search-bar" onSubmit={(e) => e.preventDefault()}>
            <span aria-hidden="true">⌕</span><input aria-label="Global search" placeholder="Search files, transfers, settings" /><span className="esc-kbd">/</span>
          </form>
          <div className="flex items-center justify-end gap-3">
            <button className={`esc-badge ${transportMode === 'P2P' ? 'success' : 'neutral'} cursor-pointer hover:opacity-80`} onClick={() => setShowHealthPanel(true)}>
              <span className={`esc-status-dot ${transportMode === 'P2P' ? 'connected' : 'warning'}`} />{transportMode}
            </button>
            <button className="esc-icon-button" aria-label="Notifications">3</button>
            <button className="esc-icon-button" aria-label="User menu">{(sessionStorage.getItem('node_username') || userInfo?.username || 'U').slice(0, 1).toUpperCase()}</button>
          </div>
        </header>

        <div className="flex min-h-0 flex-1 overflow-hidden">
          <section className="esc-content">{content}</section>
          {showRightPanel && (
            <aside className="w-[320px] shrink-0 overflow-y-auto border-l-2 border-[var(--esc-border)] bg-[var(--esc-surface)] p-4">
              {activeTransferPct !== null && (
                <div className="esc-card mb-4 p-4">
                  <div className="flex justify-between gap-3">
                    <div>
                      <p className="esc-mono text-xs uppercase text-[var(--esc-muted)]">Active Transfer</p>
                      <p className="truncate font-semibold">{activeTransferName}</p>
                    </div>
                    <span className="esc-badge warning">{activeTransferPct}%</span>
                  </div>
                  <div className="esc-progress-track mt-4">
                    <div className="esc-progress-fill" style={{ width: `${activeTransferPct}%` }}></div>
                  </div>
                </div>
              )}
              {perms.canViewConnectedUsers && <ConnectedUsersPanel baseUrl={baseUrl} />}
              {perms.canManageSync && <SyncDashboard baseUrl={baseUrl} getHeaders={getHeaders as any} />}
              {perms.canViewSharedLinks && <ShareManager baseUrl={baseUrl} nodeId={nodeId} getHeaders={getHeaders as any} />}
              {perms.canViewNodeStatus && <NodesPanel nodeId={nodeId} />}
              {perms.canViewActivityFeed && <ActivityDashboard baseUrl={baseUrl} getHeaders={getHeaders} />}
            </aside>
          )}
        </div>
      </main>

      {showHealthPanel && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[var(--esc-ink)]/40 backdrop-blur-sm p-4">
          <div className="w-full max-w-lg bg-[var(--esc-canvas)] rounded-[32px] p-8 shadow-2xl overflow-y-auto max-h-[90vh]">
            <ConnectionHealthPanel onClose={() => setShowHealthPanel(false)} transportMode={transportMode} />
          </div>
        </div>
      )}
    </div>
  );
};

// ─── Connect Code Entry ───────────────────────────────────────────────────

const NODE_ID_PATTERN = /^[A-F0-9]{64}$/;

const NodeIdEntry: React.FC<{ onSubmit: (id: string) => void }> = ({ onSubmit }) => {
  const [inputId, setInputId] = useState("");
  const [error, setError] = useState("");

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = inputId.trim();
    if (!NODE_ID_PATTERN.test(trimmed.toUpperCase())) { setError("Enter the 64-character Connect Code from your phone"); return; }
    onSubmit(trimmed.toUpperCase());
  };

  return (
    <div className="esc-shell grid min-h-screen place-items-center p-6 bg-[var(--esc-canvas)]">
      <form onSubmit={handleSubmit} className="esc-card grid w-full max-w-[480px] gap-5 text-center p-8 rounded-[24px]">
        <h1 className="esc-display text-3xl font-bold">Easy Storage</h1>
        <p className="text-base text-[var(--esc-muted)]">Enter the Connect Code shown on your phone to connect.</p>
        <label className="grid gap-2 text-left text-sm font-semibold text-[var(--esc-ink)]">Connect Code
          <input
            className="esc-input mono text-center uppercase tracking-[0.2em] h-12 text-base rounded-xl"
            value={inputId}
            onChange={(e) => setInputId(e.target.value)}
            placeholder="35E2110E7E..."
            autoFocus
            required
          />
        </label>
        {error && <div className="esc-card border-[var(--esc-error)] p-4 text-sm text-[var(--esc-error)] bg-[var(--esc-error)]/5 rounded-xl">{error}</div>}
        <button type="submit" className="esc-btn-primary w-full h-12 text-base font-medium rounded-xl">Connect to Your Cloud</button>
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

  const { shareCode: routeShareCode } = useParams<{ shareCode?: string; subview?: string }>();
  const location = useLocation();

  useEffect(() => {
    const { origin } = window.location;
    const base = origin;
    setBaseUrl(base);

    const params = new URLSearchParams(location.search || window.location.search);
    const resolvedNodeId = (routeShareCode || params.get("nodeId") || "").trim().toUpperCase();
    const rawInvite = params.get("invite");
    const inviteFromQuery = rawInvite
      ? (params.getAll("v").length === 1 && params.get("v") === "1" ? rawInvite : "invalid-invite-version")
      : undefined;
    setNodeId(resolvedNodeId);
    _currentNodeId = resolvedNodeId;
    setInviteCode(inviteFromQuery);

    if (!NODE_ID_PATTERN.test(resolvedNodeId)) {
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
            setUserInfo({
              role: data.role,
              username: data.username,
              displayName: data.displayName,
              profileId: data.profileId,
              permissions: data.permissions
            });
            notifyRoleChanged(data.role || 'viewer');
            if (data.username || data.displayName) sessionStorage.setItem('node_username', data.username || data.displayName);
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
  }, [location.search, routeShareCode]);

  const handleAuthSuccess = (role: string, permissions: string[]) => {
    notifyRoleChanged(role);
    setUserInfo({ role, permissions });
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
