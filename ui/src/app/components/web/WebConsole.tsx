import React, { useState, useEffect, useCallback, useRef } from "react";
import { useParams } from "react-router";
import { useAuth } from "./components/web/hooks/useAuth";
import { uploadManager } from "../../lib/upload/UploadManager";
import { createTarArchiveStream, filesToArchiveEntries, type ArchiveSourceFile } from "../../lib/upload/tarStream";
import { consoleFetch } from "../../lib/apiUtils";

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

const SESSION_KEY = "web_console_session_token";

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

  const loadFiles = useCallback(async (p: string, loadMore: boolean = false) => {
    if (isFetchingRef.current) return;
    isFetchingRef.current = true;
    if (!loadMore) setLoading(true);
    setError("");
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

      {/* Upload controls */}
      <div className="flex flex-wrap gap-2 mb-4">
        <button
          onClick={() => fileInputRef.current?.click()}
          className="btn btn-ghost hover:bg-primary/10"
        >
          Upload Files
        </button>
        <button
          onClick={() => dirInputRef.current?.click()}
          className="btn btn-ghost hover:bg-primary/10"
        >
          Upload Folder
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
        {uploadPct !== null && (
          <span className="text-sm text-muted">
            Uploading {uploadName}…
          </span>
        )}
        <button
          onClick={() => loadFiles(path)}
          className="btn btn-ghost hover:bg-primary/10"
        >
          Refresh
        </button>
      </div>

      {/* Create folder */}
      <div className="flex gap-2 mb-4">
        <input
          className="flex-1 input input-bordered w-full"
          placeholder="New folder name…"
          value={newFolderName}
          onChange={(e) => setNewFolderName(e.target.value)}
          onKeyDown={(e) => { if (e.key === "Enter") handleCreateFolder(); }}
        />
        <button
          onClick={handleCreateFolder}
          className="btn btn-primary"
        >
          Create Folder
        </button>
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
      <div className="overflow-x-auto">
        <table className="table w-full">
          <thead>
            <tr>
              <th>Name</th>
              <th>Type</th>
              <th>Size</th>
              <th>Modified</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            {path !== "/" && (
              <tr>
                <td colSpan={5}>
                  <a
                    href="#"
                    onClick={(e) => { e.preventDefault(); const parent = path.substring(0, path.lastIndexOf("/")) || "/"; navigate(parent); }}
                    className="text-primary hover:underline"
                  >
                    .. (up)
                  </a>
                </td>
              </tr>
            )}
            {files.length === 0 && !loading && (
              <tr>
                <td colSpan={5} className="text-center py-4 text-muted">
                  Empty directory
                </td>
              </tr>
            )}
            {files.map((file) => (
              <tr key={file.path}>
                <td>
                  {file.isDirectory ? (
                    <a
                      href="#"
                      onClick={(e) => { e.preventDefault(); navigate(cleanPath(file.path)); }}
                      className="text-primary hover:underline"
                    >
                      📁 {file.name}
                    </a>
                  ) : (
                    <span>📄 {file.name}</span>
                  )}
                </td>
                <td>{file.isDirectory ? "folder" : (file.mimeType || "file")}</td>
                <td>{file.isDirectory ? "—" : formatBytes(file.size)}</td>
                <td>{formatDate(file.modifiedAt)}</td>
                <td className="flex gap-2">
                  {!file.isDirectory && (
                    <>
                      <button
                        onClick={() => handleDownload(file)}
                        className="btn btn-sm btn-ghost hover:bg-primary/10"
                      >
                        Download
                      </button>
                      <button
                        onClick={() => handlePreview(file)}
                        className="btn btn-sm btn-ghost hover:bg-primary/10"
                      >
                        Preview
                      </button>
                    </>
                  )}
                  <button
                    onClick={() => { setRenaming(file); setRenameTo(file.name); }}
                    className="btn btn-sm btn-ghost hover:bg-primary/10"
                  >
                    Rename
                  </button>
                  <button
                    onClick={() => handleDelete(file)}
                    className="btn btn-sm btn-destructive hover:bg-destructive/10"
                  >
                    Delete
                  </button>
                </td>
              </tr>
            ))}
            {hasMore && (
              <tr ref={lastElementRef}>
                <td colSpan={5} className="text-center py-4 text-muted">
                  Loading more...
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
    <div className="flex h-1/2 flex-col overflow-hidden border-b border-divider">
      <div className="flex items-center px-4 py-2 border-b border-divider shrink-0">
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
    <div className="flex h-1/2 flex-col overflow-hidden">
      <div className="flex items-center px-4 py-2 border-b border-divider shrink-0">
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
    <div className="flex h-screen w-full flex-col bg-background text-foreground">
      <header className="flex h-14 items-center justify-between border-b border-divider px-4 bg-surface">
         <div className="flex items-center gap-2">
           <h1 className="font-semibold text-lg">Easy Storage Cloud</h1>
           <span className="text-xs px-2 py-0.5 rounded bg-primary/10 text-primary font-mono tracking-wider">NODE: {nodeId}</span>
         </div>
         <div className="flex items-center gap-4 text-sm">
           {storage && (
             <span className="text-muted-foreground hidden sm:inline-block">
               {storage.free} GB free of {storage.total} GB
             </span>
           )}
           <span className="font-medium text-foreground">{userInfo?.username}</span>
           <button onClick={handleLogout} className="text-primary hover:underline transition-all">Logout</button>
         </div>
      </header>
      <div className="flex flex-1 overflow-hidden">
        <div className="flex-1 overflow-hidden flex flex-col">
          <FileBrowserInterface
            baseUrl={baseUrl}
            onTransferLog={addTransferLog}
            onActiveTransfer={handleActiveTransfer}
          />
        </div>

        {/* Side Panels */}
        <div className="flex-shrink-0 border-l border-divider w-[280px] flex flex-col h-full bg-surface/50">
          {activeTransferPct !== null && (
            <div className="p-2 border-b border-divider shrink-0">
              <div className="flex items-center gap-2 text-xs px-2 py-2 bg-primary/10 rounded border border-primary/20">
                <span className="text-primary font-bold tracking-wider uppercase shrink-0">Active</span>
                <span className="truncate flex-1" title={activeTransferName}>{activeTransferName}</span>
                <span className="shrink-0 font-mono font-medium">{activeTransferPct}%</span>
              </div>
            </div>
          )}
          <ConnectedUsersPanel baseUrl={baseUrl} />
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