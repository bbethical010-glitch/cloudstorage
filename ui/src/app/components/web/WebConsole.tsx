import React, { useState, useEffect, useCallback, useRef } from "react";
import { useParams } from "react-router";
import { useAuth } from "./components/web/hooks/useAuth";
import { uploadManager } from "../../lib/upload/UploadManager";
import { createTarArchiveStream, filesToArchiveEntries, type ArchiveSourceFile } from "../../lib/upload/tarStream";
import { consoleFetch } from "../../lib/apiUtils";
import SyncDashboard from "./components/SyncDashboard";
import AdvancedSearch from "./AdvancedSearch";
import { useSyncStatus } from "../../hooks/useSyncStatus";
import ShareModal from "./components/ShareModal";
import NodesPanel from "./NodesPanel";
import ShareManager from "./components/ShareManager";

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

// ─── Constants ────────────────────────────────────────────────────────────

const SESSION_KEY = "node_session_token";

// ─── Helpers ────────………………………………………………………………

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

function getToken(): string | null {
  return sessionStorage.getItem(SESSION_KEY);
}

function setToken(t: string) {
  sessionStorage.setItem(SESSION_KEY, t);
  // Record login timestamp to help transient 401 handling elsewhere
  try { sessionStorage.setItem('node_login_timestamp', String(Date.now())); } catch(e) {}
}

function clearToken() {
  sessionStorage.removeItem(SESSION_KEY);
  try { sessionStorage.removeItem('node_login_timestamp'); } catch(e) {}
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

// ─── Auth Gate ────────────────────────────────………………………………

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

// ─── File Browser Interface ────────────────………………………………

const FileBrowserInterface: React.FC<{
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
  const [uploadBytes, setUploadBytes] = useState<{ transferred: number; total: number } | null>(null);
  const [uploadName, setUploadName] = useState("");
  const [downloadPct, setDownloadPct] = useState<number | null>(null);
  const [downloadBytes, setDownloadBytes] = useState<{ transferred: number; total: number } | null>(null);
  const [downloadName, setDownloadName] = useState("");
  const [isDragging, setIsDragging] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [debouncedSearchQuery, setDebouncedSearchQuery] = useState("");
  const [totalFilteredCount, setTotalFilteredCount] = useState<number | null>(null);
  const searchQueryRef = useRef("");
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
  const [currentOffset, setCurrentOffset] = useState(0);
  const currentOffsetRef = useRef(0);
  const isFetchingRef = useRef(false);
  const observerRef = useRef<IntersectionObserver | null>(null);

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
      // Token missing — possibly race after login. Retry a few times with delay instead of firing unauthenticated request.
      if (retries > 0) {
        console.warn(`[FileBrowser] loadFiles called without token, retrying in 300ms (retries left=${retries})`);
        setTimeout(() => { isFetchingRef.current = false; loadFiles(p, loadMore, retries - 1); }, 300);
        return;
      } else {
        console.warn('[FileBrowser] loadFiles: no token available, aborting file load');
        setLoading(false);
        isFetchingRef.current = false;
        return;
      }
    }

    const limit = 100;
    const offset = loadMore ? currentOffsetRef.current : 0;
    try {
      const qParam = searchQueryRef.current ? `&q=${encodeURIComponent(searchQueryRef.current)}` : "";
      const res = await consoleFetch(`${baseUrl}/api/files?path=${encodeURIComponent(p)}&limit=${limit}&offset=${offset}${qParam}`, {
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
        setCurrentOffset(newOffset);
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
  
  useEffect(() => {
    const handleRefresh = () => loadFiles(path, false);
    window.addEventListener('refresh-files', handleRefresh);
    return () => window.removeEventListener('refresh-files', handleRefresh);
  }, [loadFiles, path]);

  useEffect(() => {
    const handler = setTimeout(() => {
      setDebouncedSearchQuery(searchQuery);
    }, 300);
    return () => clearTimeout(handler);
  }, [searchQuery]);

  useEffect(() => {
    searchQueryRef.current = debouncedSearchQuery;
    loadFiles(path, false);
  }, [debouncedSearchQuery]);

  useEffect(() => {
    if (uploadPct !== null) {
      onActiveTransfer(uploadName, uploadPct, uploadBytes?.transferred, uploadBytes?.total);
    } else if (downloadPct !== null) {
      onActiveTransfer(downloadName, downloadPct, downloadBytes?.transferred, downloadBytes?.total);
    } else {
      onActiveTransfer("", null);
    }
  }, [uploadPct, uploadName, uploadBytes, downloadPct, downloadName, downloadBytes, onActiveTransfer]);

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

  const handleCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) return;
    const fullPath = path === "/" ? `/${name}` : `${path}/${name}`;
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
    const newPath = path === "/" ? `/${renameTo.trim()}` : `${path}/${renameTo.trim()}`;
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

  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(true);
  };

  const handleDragLeave = (e: React.DragEvent) => {
    e.preventDefault();
    if (!e.currentTarget.contains(e.relatedTarget as Node)) {
      setIsDragging(false);
    }
  };

  const handleDrop = async (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(false);
    const items = e.dataTransfer.items;
    if (!items || items.length === 0) return;

    const filesToUpload: File[] = [];

    const traverseFileTree = async (item: any, prefix: string) => {
      if (item.isFile) {
        return new Promise<void>((resolve) => {
          item.file((file: File) => {
            Object.defineProperty(file, 'webkitRelativePath', {
              value: prefix + file.name,
              writable: false
            });
            filesToUpload.push(file);
            resolve();
          });
        });
      } else if (item.isDirectory) {
        const dirReader = item.createReader();
        return new Promise<void>((resolve) => {
          dirReader.readEntries(async (entries: any[]) => {
            for (const entry of entries) {
              await traverseFileTree(entry, prefix + item.name + '/');
            }
            resolve();
          });
        });
      }
    };

    for (let i = 0; i < items.length; i++) {
      const item = items[i].webkitGetAsEntry();
      if (item) {
        await traverseFileTree(item, '');
      }
    }

    if (filesToUpload.length === 0) return;
    const isFolderUpload = filesToUpload.some((file) => getWebkitRelativePath(file).length > 0);
    const displayName = getUploadDisplayName(filesToUpload, isFolderUpload);

    setError("");
    setUploadName(displayName);
    setUploadPct(0);
    setUploadBytes({ transferred: 0, total: 0 });

    try {
      await uploadManager.enqueue(
        filesToUpload,
        path,
        sessionStorage.getItem("node_session_token"),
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
    }
  };

  return (
    <div
      className={`relative min-h-[50vh] ${isDragging ? "bg-primary/5 rounded-xl border-2 border-dashed border-primary" : ""}`}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
    >
      {isDragging && (
        <div className="absolute inset-0 z-50 flex items-center justify-center bg-background/50 backdrop-blur-sm rounded-xl pointer-events-none">
          <div className="flex flex-col items-center text-primary">
            <svg className="w-12 h-12 mb-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M7 16v4a2 2 0 002 2h6a2 2 0 002-2v-4m-8-4V4a2 2 0 012-2h4a2 2 0 012 2v6m-8 0L10 6 6 10" />
            </svg>
            <span className="text-xl font-medium">Drop files to upload</span>
          </div>
        </div>
      )}

      {/* Storage Warning Banner */}
      {storageWarning && !isWarningDismissed && (
        <div className="mb-4 p-3 bg-red-500/10 border border-red-500/30 rounded-md text-red-500 flex justify-between items-center text-sm shadow-sm" style={{ color: "var(--color-coral-sketch, #ff6b6b)", borderColor: "var(--color-coral-sketch, #ff6b6b)", backgroundColor: "color-mix(in srgb, var(--color-coral-sketch, #ff6b6b) 15%, transparent)" }}>
          <span>
            <strong>Warning:</strong> Device storage is nearly full — {formatBytes(storageWarning.remainingBytes)} remaining. Uploads may fail soon.
          </span>
          <button 
            onClick={() => { setIsWarningDismissed(true); sessionStorage.setItem("storage_warning_dismissed", "true"); }} 
            className="p-1 hover:bg-black/10 rounded ml-4 transition-colors"
            title="Dismiss for this session"
          >
            ✕
          </button>
        </div>
      )}
      
      {/* Search Input */}
      <div className="mb-4">
        <AdvancedSearch baseUrl={baseUrl} tokenHeaders={getHeaders()} onResults={(items, total, hasMore, offset) => {
          // Replace listing with flat search results when items present
          if (items && items.length > 0) {
            setFiles(items.map((it:any) => ({ name: it.name, path: it.path, isDirectory: false, size: it.size, modifiedAt: it.modifiedAt, mimeType: it.mimeType })));
            setTotalFilteredCount(total);
            setHasMore(hasMore);
            setCurrentOffset(offset);
            currentOffsetRef.current = offset;
          } else {
            // if empty and no query, restore folder listing
            if (!searchQueryRef.current) loadFiles(path, false);
            else {
              setFiles([]);
              setTotalFilteredCount(total);
              setHasMore(hasMore);
            }
          }
        }} />
      </div>
      <div className="mb-4 relative max-w-md">
        <input 
          type="text" 
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          placeholder="Search files..."
          className="w-full input input-bordered bg-surface/50 border-divider pr-10"
        />
        {searchQuery && (
          <button 
            onClick={() => setSearchQuery("")} 
            className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground transition-colors"
            title="Clear search"
          >
            ✕
          </button>
        )}
      </div>

      {debouncedSearchQuery && (
        <div className="mb-4 text-sm text-muted-foreground">
          Found {totalFilteredCount ?? 0} results for "{debouncedSearchQuery}"
        </div>
      )}

      {/* Breadcrumb */}
      <div className="mb-2">
        <div className="flex items-center gap-1 text-sm text-muted">
          <span>Path:</span>
          {breadcrumbs().map((crumb, i, arr) => (
            <>
              <span key={crumb.path}>
                <a
                  href="#"
                  onClick={(e) => { e.preventDefault(); navigate(crumb.path); }}
                  className="text-primary hover:underline"
                >
                  {crumb.label}
                </a>
                {i < arr.length - 1 && <span>/</span>}
              </span>
            </>
          ))}
        </div>
      </div>

      {/* Action Bar */}
      <div className="flex flex-wrap items-center gap-3 mb-6 bg-surface p-3 rounded-xl border border-glass-border shadow-sm">
        <button
          onClick={() => fileInputRef.current?.click()}
          className="flex items-center gap-2 px-4 py-2 bg-primary text-primary-foreground rounded-lg font-medium text-sm hover:bg-primary/90 transition-colors shadow-sm"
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
        <div className="h-6 w-px bg-glass-border mx-1"></div>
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
        <button
          onClick={() => loadFiles(path)}
          className="p-2 text-muted-foreground hover:text-foreground hover:bg-surface rounded-lg transition-colors ml-auto"
          title="Refresh"
        >
          <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" /></svg>
        </button>
        
        <input
          ref={fileInputRef}
          type="file"
          multiple
          className="hidden"
          onChange={handleUploadFiles}
        />
        <input
          ref={dirInputRef}
          type="file"
          multiple
          webkitdirectory
          className="hidden"
          onChange={handleUploadFiles}
        />
      </div>

      {error && (
        <div className="mb-4 p-3 bg-destructive/10 border border-destructive/20 rounded-md text-destructive">
          {error}
        </div>
      )}
      {loading && (
        <div className="mb-4 text-sm text-muted">
          Loading…
        </div>
      )}

      {/* File table */}
      <div className="glass-panel overflow-x-auto rounded-xl shadow-sm mb-6">
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="bg-surface-hover border-b border-glass-border">
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Name</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider hidden sm:table-cell">Type</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider">Size</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider hidden md:table-cell">Modified</th>
              <th className="py-3 px-4 text-xs font-semibold text-muted-foreground uppercase tracking-wider text-right">Actions</th>
            </tr>
          </thead>
          <tbody>
            {path !== "/" && (
              <tr className="border-b border-glass-border hover:bg-surface-hover/50 transition-colors">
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
                    <svg className="w-12 h-12 text-muted-foreground/30 mb-3" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1} d="M20 13V6a2 2 0 00-2-2H6a2 2 0 00-2 2v7m16 0v5a2 2 0 01-2 2H6a2 2 0 01-2-2v-5m16 0h-2.586a1 1 0 00-.707.293l-2.414 2.414a1 1 0 01-.707.293h-3.172a1 1 0 01-.707-.293l-2.414-2.414A1 1 0 006.586 13H4" /></svg>
                    <span>This folder is empty</span>
                  </div>
                </td>
              </tr>
            )}
            {files.map((file) => (
              <tr key={file.path} className="border-b border-glass-border/50 hover:bg-surface-hover transition-colors group">
                <td className="py-3 px-4">
                  {file.isDirectory ? (
                    <button
                      onClick={(e) => { e.preventDefault(); navigate(cleanPath(file.path)); }}
                      className="flex items-center gap-3 text-foreground hover:text-primary transition-colors text-sm font-medium w-full text-left"
                    >
                      <svg className="w-5 h-5 text-accent shrink-0" fill="currentColor" viewBox="0 0 20 20"><path d="M2 6a2 2 0 012-2h5l2 2h5a2 2 0 012 2v6a2 2 0 01-2 2H4a2 2 0 01-2-2V6z" /></svg>
                      <span className="truncate">{file.name}</span>
                      {file.isDirectory && entriesMap && entriesMap[file.path] && (
                        <span title={entriesMap[file.path].lastSyncTimestamp ? new Date(entriesMap[file.path].lastSyncTimestamp).toLocaleString() : ''} className={`ml-2 inline-block h-2 w-2 rounded-full ${entriesMap[file.path].status === 'SYNCED' ? 'bg-green-500' : entriesMap[file.path].status === 'SYNCING' ? 'bg-blue-500 animate-spin' : entriesMap[file.path].status === 'ERROR' ? 'bg-red-500' : 'bg-gray-400'}`}></span>
                      )}
                    </button>
                  ) : (
                    <div className="flex items-center gap-3 text-sm font-medium text-foreground">
                      <svg className="w-5 h-5 text-muted-foreground shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.5} d="M7 21h10a2 2 0 002-2V9.414a1 1 0 00-.293-.707l-5.414-5.414A1 1 0 0012.586 3H7a2 2 0 00-2 2v14a2 2 0 002 2z" /></svg>
                      <span className="truncate">{file.name}</span>
                    </div>
                  )}
                </td>
                <td className="py-3 px-4 text-sm text-muted-foreground hidden sm:table-cell">
                  {file.isDirectory ? <span className="px-2 py-0.5 rounded-full bg-surface text-[10px] font-semibold tracking-wider border border-border">DIR</span> : <span className="px-2 py-0.5 rounded-full bg-primary/10 text-[10px] font-semibold tracking-wider text-primary border border-primary/20 truncate max-w-[100px] inline-block">{file.mimeType || "FILE"}</span>}
                </td>
                <td className="py-3 px-4 text-sm font-mono text-muted-foreground">{file.isDirectory ? "—" : formatBytes(file.size)}</td>
                <td className="py-3 px-4 text-sm text-muted-foreground hidden md:table-cell">{formatDate(file.modifiedAt)}</td>
                <td className="py-2 px-4 text-right">
                  <div className="flex justify-end gap-1 opacity-0 group-hover:opacity-100 transition-opacity">
                    {!file.isDirectory && (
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
                      </>
                    )}
                    <button
                      onClick={() => { setRenaming(file); setRenameTo(file.name); }}
                      className="p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-surface transition-colors"
                      title="Rename"
                    >
                      <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15.232 5.232l3.536 3.536m-2.036-5.036a2.5 2.5 0 113.536 3.536L6.5 21.036H3v-3.572L16.732 3.732z" /></svg>
                    </button>
                    <button
                      onClick={() => { setShareTarget(file.path); setShareModalOpen(true); }}
                      className="p-1.5 rounded-md text-muted-foreground hover:text-foreground hover:bg-surface transition-colors"
                      title="Share"
                    >
                      <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M7 8v8M17 8v8M7 8h10" /></svg>
                    </button>
                    <button
                      onClick={() => handleDelete(file)}
                      className="p-1.5 rounded-md text-muted-foreground hover:text-destructive hover:bg-destructive/10 transition-colors"
                      title="Delete"
                    >
                      <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" /></svg>
                    </button>
                  </div>
                </td>
              </tr>
            ))}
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
          <div className="bg-surface/90 backdrop-blur-md rounded-xl p-6 w-full max-w-xs border border-divider">
            <h3 className="mb-4 text-lg font-semibold">Rename "{renaming.name}"</h3>
            <input
              className="mb-4 input input-bordered w-full"
              value={renameTo}
              onChange={(e) => setRenameTo(e.target.value)}
              autoFocus
              onKeyDown={(e) => { if (e.key === "Enter") handleRename(); if (e.key === "Escape") setRenaming(null); }}
            />
            <div className="flex justify-end gap-2">
              <button
                onClick={handleRename}
                className="btn btn-primary"
              >
                Rename
              </button>
              <button
                onClick={() => setRenaming(null)}
                className="btn btn-ghost hover:bg-primary/10"
              >
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Share modal */}
      {shareModalOpen && (
        <ShareModal baseUrl={baseUrl} path={shareTarget} onClose={() => { setShareModalOpen(false); setShareTarget(""); }} getHeaders={(getHeaders as any)} />
      )}

      {/* Preview modal */}
      {previewUrl && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50">
          <div className="bg-surface/90 backdrop-blur-md rounded-xl p-4 max-w-[90vw] max-h-[90vh] overflow-auto">
            <div className="flex justify-between items-start mb-4">
              <div>
                <strong className="block text-lg font-semibold">{previewName}</strong>
                <a
                  href={previewDownloadUrl || previewUrl}
                  download={previewName}
                  className="btn btn-sm btn-ghost mt-2"
                >
                  Download
                </a>
                <button
                  onClick={() => { setPreviewUrl(null); setPreviewDownloadUrl(null); }}
                  className="btn btn-sm btn-ghost ml-2"
                >
                  Close
                </button>
              </div>
            </div>
            <iframe
              src={previewUrl}
              className="w-full h-[70vh] border border-divider rounded-md"
              title="Preview"
            />
          </div>
        </div>
      )}
    </div>
  );
};

// ─── Connected Users Panel ───────────────────────────────────────────────────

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

  const relativeTime = (ts: number) => {
    const diff = Math.floor((Date.now() - ts) / 1000);
    if (diff < 60) return 'just now';
    if (diff < 3600) return `${Math.floor(diff / 60)} min ago`;
    return `${Math.floor(diff / 3600)} hr ago`;
  };

  return (
    <div className="flex h-1/2 flex-col overflow-hidden glass-panel mb-4 mx-4">
      <div className="flex items-center px-4 py-3 border-b border-glass-border bg-surface-hover shrink-0">
        <h3 className="text-sm font-medium text-muted-foreground">
          Connected Users ({peers.length})
        </h3>
      </div>
      <div className="flex-1 overflow-auto p-2 space-y-2">
        {peers.length === 0 && <p className="text-xs text-muted px-2 py-2">No connected users.</p>}
        {peers.map((p, i) => (
          <div key={i} className="flex justify-between items-center text-xs px-2 py-1.5 bg-surface/50 rounded border border-divider/50">
            <div>
              <span className="font-mono font-medium">{p.browserId.substring(0, 8)}</span>
              <span className="ml-2 px-1.5 py-0.5 bg-primary/20 text-primary rounded-sm text-[10px] uppercase font-semibold">
                {p.role}
              </span>
            </div>
            <span className="text-muted text-[10px] whitespace-nowrap ml-2">{relativeTime(p.connectedAt)}</span>
          </div>
        ))}
      </div>
    </div>
  );
};

// ─── Activity Feed Panel ─────────────────────────────────────────────────────

const ActivityFeedPanel: React.FC<{ baseUrl: string }> = ({ baseUrl }) => {
  const [events, setEvents] = useState<any[]>([]);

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
      default: return '➡️';
    }
  };

  return (
    <div className="flex h-1/2 flex-col overflow-hidden glass-panel mx-4 mb-4">
      <div className="flex items-center px-4 py-3 border-b border-glass-border bg-surface-hover shrink-0">
        <h3 className="text-sm font-medium text-muted-foreground">
          Activity Feed
        </h3>
      </div>
      <div className="flex-1 overflow-auto p-2 space-y-2">
        {events.length === 0 && <p className="text-xs text-muted px-2 py-2">No activity yet.</p>}
        {events.map((ev, i) => (
          <div key={i} className="flex gap-2 text-xs px-2 py-1 items-start bg-surface/30 rounded border border-divider/30">
            <span className="shrink-0 leading-5">{getActionIcon(ev.action)}</span>
            <div className="flex flex-col min-w-0 flex-1">
              <span className="truncate leading-5 font-medium" title={ev.fileName}>{ev.fileName || 'Unknown File'}</span>
              <div className="flex justify-between items-center mt-0.5">
                <span className="text-[10px] text-muted truncate pr-2">{ev.actor || 'Unknown'}</span>
                <span className="text-[10px] text-muted shrink-0">{new Date(ev.timestamp).toLocaleTimeString()}</span>
              </div>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

// ─── Main Console ────────────────…………………………………………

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

  const handleActiveTransfer = useCallback((name: string, pct: number | null, transferred?: number, total?: number) => {
    setActiveTransferName(name);
    setActiveTransferPct(pct);
  }, []);

  // Load storage stats on mount
  useEffect(() => {
    (async () => {
      try {
        const res = await consoleFetch(`${baseUrl}/api/status`, { headers: getHeaders() });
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
      await consoleFetch(`${baseUrl}/api/auth/logout`, { method: "POST", headers: getHeaders() as any });
    } catch {}
    clearToken();
    onLogout();
  };

  return (
    <div className="flex h-screen w-full flex-col bg-background text-foreground bg-[radial-gradient(ellipse_at_top_right,_var(--tw-gradient-stops))] from-primary/5 via-background to-background">
      <header className="glass-header flex h-16 items-center justify-between px-6 z-10">
         <div className="flex items-center gap-3">
           <div className="bg-primary/10 p-1.5 rounded-lg border border-primary/20 shadow-sm">
             <svg className="w-5 h-5 text-primary" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M3 15a4 4 0 004 4h9a5 5 0 10-.1-9.999 5.002 5.002 0 10-9.78 2.096A4.001 4.001 0 003 15z" /></svg>
           </div>
           <h1 className="font-bold text-lg tracking-tight hidden sm:block text-foreground">Easy Storage Cloud</h1>
           <span className="text-[10px] px-2 py-0.5 rounded-full bg-surface-hover border border-glass-border font-mono tracking-widest uppercase ml-2 text-muted-foreground shadow-sm">NODE: {nodeId}</span>
         </div>
         <div className="flex items-center gap-5 text-sm">
           {storage && (
             <div className="hidden md:flex items-center gap-2">
                <div className="w-24 h-1.5 bg-muted rounded-full overflow-hidden">
                  <div className="h-full bg-accent transition-all" style={{ width: `${storage.total ? (storage.used || 0) / storage.total * 100 : 0}%` }} />
                </div>
                <span className="text-muted-foreground text-xs font-medium">
                  {storage.free} GB free
                </span>
             </div>
           )}
           <div className="h-4 w-px bg-glass-border hidden sm:block"></div>
           <div className="flex items-center gap-2 px-3 py-1 rounded-full bg-surface-hover border border-glass-border shadow-sm">
             <div className="w-2 h-2 rounded-full bg-primary animate-pulse"></div>
             <span className="font-semibold text-xs">{userInfo?.username}</span>
           </div>
           <button onClick={handleLogout} className="text-muted-foreground hover:text-destructive text-sm font-medium transition-colors">Logout</button>
         </div>
      </header>
      <div className="flex flex-1 overflow-hidden pt-4 pb-0">
        <div className="flex-1 overflow-hidden flex flex-col">
          <FileBrowserInterface
            baseUrl={baseUrl}
            onTransferLog={addTransferLog}
            onActiveTransfer={handleActiveTransfer}
          />
        </div>

        {/* Side Panels */}
        <div className="flex-shrink-0 w-[300px] flex flex-col h-full overflow-hidden">
          {activeTransferPct !== null && (
            <div className="px-4 mb-4 shrink-0">
              <div className="glass-panel p-3 border-l-2 border-l-primary flex items-center gap-3 relative overflow-hidden group">
                <div className="absolute top-0 left-0 h-full bg-primary/10 transition-all duration-300" style={{ width: `${activeTransferPct}%` }}></div>
                <div className="relative flex-1 flex flex-col min-w-0">
                  <span className="text-[10px] font-bold text-primary tracking-wider uppercase mb-0.5">Active Transfer</span>
                  <span className="text-sm font-medium truncate w-full text-foreground" title={activeTransferName}>{activeTransferName}</span>
                </div>
                <span className="relative text-xs font-mono font-bold bg-background/50 px-2 py-1 rounded-md">{activeTransferPct}%</span>
              </div>
            </div>
          )}
          <ConnectedUsersPanel baseUrl={baseUrl} />
          <SyncDashboard baseUrl={baseUrl} getHeaders={(getHeaders as any)} />
          <ShareManager baseUrl={baseUrl} getHeaders={(getHeaders as any)} />
          <NodesPanel />
          <ActivityFeedPanel baseUrl={baseUrl} />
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

// ─── Root ────────────────……………………………………………………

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
          const res = await consoleFetch(`${base}/api/auth/me`, {
            headers: getHeaders({ Authorization: `Bearer ${token}` }),
          });
          if (res.ok) {
            const data = await res.json();
            setUserInfo({
              role: data.role,
              username: data.username,
              permissions: data.permissions
            });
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