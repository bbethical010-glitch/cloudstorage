import { useState, useRef, useEffect, useCallback, useMemo } from "react";
import { useParams, useNavigate, useLocation } from "react-router";
import { useWebRTC, type P2PConnectionState } from '../../hooks/useWebRTC';
import type { P2PResponse } from '../../hooks/p2pTransport';
import { motion, AnimatePresence } from "motion/react";
import {
  HardDrive,
  FolderOpen,
  Share2,
  Activity,
  Settings,
  Search,
  ChevronRight,
  Folder,
  FileText,
  Image as ImageIcon,
  Film,
  Music,
  Archive,
  Download,
  Trash2,
  MoreVertical,
  ChevronUp,
  ChevronDown,
  Eye,
  Clock,
  Star,
  Info,
  Layers,
  Cloud,
  LayoutGrid,
  List,
  Plus,
  Upload,
  User,
  FileEdit,
  Move,
  Home,
  X,
  Check,
  AlertCircle,
  Menu,
  ArrowLeft,
  Sun,
  Moon,
  RefreshCw,
  Github,
  Twitter,
  Linkedin,
  Youtube,
  FolderDown,
  FolderX,
  Eye
} from "lucide-react";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Input } from "../ui/input";
import { Progress } from "../ui/progress";
import { Badge } from "../ui/badge";
import { Separator } from "../ui/separator";
import { ScrollArea } from "../ui/scroll-area";
import { Panel, PanelGroup, PanelResizeHandle, type ImperativePanelHandle } from "react-resizable-panels";
import { toast } from "sonner";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "../ui/dropdown-menu";
import { PreviewModal } from "./PreviewModal";
import { NodeOfflineOverlay } from "./NodeOfflineOverlay";
import { CreateFolderModal, RenameModal } from "./FolderModals";
import { EmptyFolderState, EmptySearchState } from "./EmptyStates";
import { uploadManager, type UploadStatus } from "../../lib/upload/UploadManager";
import "../../../styles/console.css";
import "../../../styles/animated-inputs.css";
import "./animated-folder.css";

// ──────────────────────────────────────────────────────────────────────────────
// STABILITY UTILS
// ──────────────────────────────────────────────────────────────────────────────

const AnimatedFolder = ({ size = "small" }: { size?: "small" | "large" }) => (
  <div className={`folder-3d-wrapper folder-3d-${size}`}>
    <div className="file-v3">
      <div className="work-5"></div>
      <div className="work-4"></div>
      <div className="work-3"></div>
      <div className="work-2"></div>
      <div className="work-1"></div>
    </div>
  </div>
);

/**
 * Enhanced fetch that enforces JSON response and handles common errors.
 * Prevents "JSON Parse error: Unrecognized token '<'" by ensuring Content-Type.
 */
async function fetchJson<T>(url: string, options: RequestInit = {}): Promise<T> {
  const headers = {
    ...options.headers,
    'Accept': 'application/json',
    'X-Requested-With': 'XMLHttpRequest'
  };

  const response = await fetch(url, { ...options, headers });

  if (!response.ok) {
    throw new Error(`HTTP ${response.status}: ${response.statusText}`);
  }

  const contentType = response.headers.get('content-type');
  if (!contentType || !contentType.includes('application/json')) {
    // This is the CRITICAL fix for the route intercept issue
    console.error("EXPECTED JSON, GOT HTML/OTHER. Route likely intercepted by SPA catch-all.", { url });
    throw new Error("Malformed response: Expected JSON but received HTML. Ensure API routes are registered before catch-all.");
  }

  return response.json();
}

/**
 * Hook for intelligent node status polling.
 * Prevents flickering to 'offline' on single-request timeouts.
 */
function useNodeStatus(shareCode: string, intervalMs = 5000) {
  const [isOnline, setIsOnline] = useState(true);
  const [lastCheck, setLastCheck] = useState(Date.now());
  const failureCount = useRef(0);
  const onlineRef = useRef(true);
  const MAX_FAILURES = 2;

  const checkStatus = useCallback(async (forceTimestampUpdate = false) => {
    if (!shareCode) return;
    const checkedAt = Date.now();
    let nextOnline = onlineRef.current;

    try {
      const data = await fetchJson<{ online: boolean }>(`/api/node/${shareCode}/status`);
      if (data.online) {
        nextOnline = true;
        failureCount.current = 0;
      } else {
        failureCount.current++;
        if (failureCount.current >= MAX_FAILURES) {
          nextOnline = false;
        }
      }
    } catch (err) {
      failureCount.current++;
      if (failureCount.current >= MAX_FAILURES) {
        if (onlineRef.current) {
          console.error("Node status check failed repeatedly", err);
        }
        nextOnline = false;
      }
    }

    if (nextOnline !== onlineRef.current) {
      onlineRef.current = nextOnline;
      setIsOnline(nextOnline);
      setLastCheck(checkedAt);
      return;
    }

    if (forceTimestampUpdate || !nextOnline) {
      setLastCheck(checkedAt);
    }
  }, [shareCode]);

  useEffect(() => {
    if (!shareCode) return;
    void checkStatus(true);
    const timer = setInterval(() => {
      void checkStatus();
    }, intervalMs);
    return () => clearInterval(timer);
  }, [checkStatus, intervalMs, shareCode]);

  const forceCheckStatus = useCallback(() => checkStatus(true), [checkStatus]);

  return {
    isOnline,
    checkStatus: forceCheckStatus,
    lastCheck,
  };
}

interface FileNode {
  id: string; // Used as the full uri
  name: string;
  path: string; // Added path property
  isDirectory: boolean;
  size: number;
  lastModified: number;
  mimeType?: string;
}

const SquareLoader = ({ size = "md", color = "var(--accent)" }: { size?: "sm" | "md" | "lg", color?: string }) => {
  const scale = size === "sm" ? 0.3 : size === "lg" ? 1.2 : 0.8;
  return (
    <div className="premium-loader" style={{ transform: `rotate(45deg) scale(${scale})`, opacity: 0.8 }}>
      {[0, 1, 2, 3, 4, 5, 6, 7].map((i) => (
        <div key={i} className="loader-square" style={{ backgroundColor: color }} />
      ))}
    </div>
  );
};

// Detect if the browser supports streaming uploads (fetch body as ReadableStream)
const supportsStreamingUpload = (() => {
  try {
    const request = new Request('', {
      body: new ReadableStream(),
      method: 'POST',
      // @ts-ignore
      duplex: 'half'
    });
    return !!request;
  } catch (e) {
    return false;
  }
})();

function buildEncodedUploadChunkQuery(params: {
  filename: string;
  chunkIndex: number;
  totalChunks: number;
  totalSize: number;
  path?: string;
  relativePath?: string;
}) {
  const pairs: Array<[string, string]> = [
    ['filename', params.filename],
    ['chunkIndex', String(params.chunkIndex)],
    ['totalChunks', String(params.totalChunks)],
    ['totalSize', String(params.totalSize)],
  ];

  if (params.relativePath) {
    pairs.push(['relativePath', params.relativePath]);
  }
  if (params.path) {
    pairs.push(['path', params.path]);
  }

  return pairs
    .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(value)}`)
    .join('&');
}

function DeleteConfirmModal({
  file,
  onConfirm,
  onCancel,
  skipConfirm,
  setSkipConfirm,
}: {
  file: FileNode;
  onConfirm: () => void;
  onCancel: () => void;
  skipConfirm: boolean;
  setSkipConfirm: (v: boolean) => void;
}) {
  const [confirmed, setConfirmed] = useState(false);

  return (
    <div className="fixed inset-0 z-[130] flex items-center justify-center bg-black/70 backdrop-blur-sm p-4" onClick={onCancel}>
      <div className="w-full max-w-md rounded-lg border border-[#3A1F2A] bg-[#111827] p-6 shadow-2xl" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-lg bg-[#EF4444]/10">
          <AlertCircle className="h-6 w-6 text-[#EF4444]" />
        </div>
        <h2 className="text-xl font-bold text-white">
          {file.isDirectory ? "Delete folder and all contents?" : "Delete this file?"}
        </h2>
        <p className="mt-3 break-all rounded-lg border border-[#1F2937] bg-[#0B1220] px-3 py-2 text-sm text-[#E5E7EB]">
          {file.name}
        </p>
        {file.isDirectory && (
          <p className="mt-4 text-sm leading-relaxed text-[#FCA5A5]">
            This will permanently delete the folder and everything inside it. This action cannot be undone.
          </p>
        )}
        <div className="mt-5 space-y-3">
          <label className="flex items-center gap-3 text-sm text-[#CBD5E1] cursor-pointer">
            <input
              type="checkbox"
              checked={confirmed}
              onChange={(e) => setConfirmed(e.target.checked)}
              className="h-4 w-4 rounded border-[#374151] bg-[#0B1220]"
            />
            I understand this cannot be undone
          </label>
          <label className="flex items-center gap-3 text-sm text-[#9CA3B8] cursor-pointer opacity-70 hover:opacity-100 transition-opacity">
            <input
              type="checkbox"
              checked={skipConfirm}
              onChange={(e) => setSkipConfirm(e.target.checked)}
              className="h-4 w-4 rounded border-[#374151] bg-[#0B1220]"
            />
            Don't show this confirmation again
          </label>
        </div>

        <div className="mt-6 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[#CBD5E1] hover:text-white">
            Cancel
          </Button>
          <Button
            onClick={onConfirm}
            disabled={!confirmed}
            className="rounded-lg bg-[#DC2626] text-white hover:bg-[#B91C1C] disabled:cursor-not-allowed disabled:opacity-50"
          >
            {file.isDirectory ? "Delete Folder" : "Delete File"}
          </Button>
        </div>
      </div>
    </div>
  );
}

function BulkActionModal({
  action,
  items,
  onConfirm,
  onCancel,
}: {
  action: 'move' | 'delete';
  items: FileNode[];
  onConfirm: (dest?: string) => void;
  onCancel: () => void;
}) {
  const [dest, setDest] = useState("");

  return (
    <div className="fixed inset-0 z-[130] flex items-center justify-center bg-black/70 backdrop-blur-sm p-4" onClick={onCancel}>
      <div className="w-full max-w-md rounded-lg border border-[#3A1F2A] bg-[#111827] p-6 shadow-2xl" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-lg bg-blue-500/10">
          {action === 'move' ? <Move className="h-6 w-6 text-blue-500" /> : <Trash2 className="h-6 w-6 text-red-500" />}
        </div>
        <h2 className="text-xl font-bold text-white">
          {action === 'move' ? "Move Items" : "Bulk Delete"}
        </h2>
        <p className="mt-2 text-sm text-[#9CA3B8]">
          {action === 'move'
            ? `Move ${items.length} selected item(s) to a new location.`
            : `Permanently delete ${items.length} selected item(s).`}
        </p>

        {action === 'move' && (
          <div className="mt-6 space-y-2">
            <label className="text-xs font-medium text-[#7A8099] uppercase tracking-wider">Destination Path</label>
            <Input
              placeholder="e.g. Documents/Work"
              value={dest}
              onChange={(e) => setDest(e.target.value)}
              className="bg-[#0B1220] border-[#1F2937] text-white"
            />
          </div>
        )}

        <div className="mt-8 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[#CBD5E1] hover:text-white">
            Cancel
          </Button>
          <Button
            onClick={() => onConfirm(dest)}
            disabled={action === 'move' && !dest}
            className={`rounded-lg text-white ${action === 'move' ? "bg-blue-600 hover:bg-blue-700" : "bg-red-600 hover:bg-red-700"}`}
          >
            {action === 'move' ? "Move Items" : "Delete All"}
          </Button>
        </div>
      </div>
    </div>
  );
}

export function WebConsole() {
  const [files, setFiles] = useState<FileNode[]>([]);
  const [currentPath, setCurrentPath] = useState<string>("");
  const [selectedFile, setSelectedFile] = useState<FileNode | null>(null);
  const [activeTab, setActiveTab] = useState("Drive");
  const [viewMode, setViewMode] = useState<"list" | "grid">("list");
  const [isUploading, setIsUploading] = useState(false);
  const [uploadStatus, setUploadStatus] = useState<'idle' | 'uploading' | 'finalizing' | 'extracting' | 'success' | 'error' | 'partial'>('idle');
  const [uploadProgress, setUploadProgress] = useState(0);
  const [folderProgress, setFolderProgress] = useState({ success: 0, uploading: 0, failed: 0, total: 0 });
  const [failedUploads, setFailedUploads] = useState<{ file: File, error: string }[]>([]);
  const [sanitizedUploads, setSanitizedUploads] = useState<Record<string, string>>({});
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [storageStats, setStorageStats] = useState({ total: 0, used: 0, free: 0 });
  const [driveHealthStatus, setDriveHealthStatus] = useState<"idle" | "loading" | "ready" | "error">("idle");
  const [driveHealthError, setDriveHealthError] = useState("");
  const [filesError, setFilesError] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [sortField, setSortField] = useState<"name" | "size" | "lastModified" | "type">("name");
  const [sortDirection, setSortDirection] = useState<"asc" | "desc">("asc");
  const [selectedFiles, setSelectedFiles] = useState<Set<string>>(new Set());
  const [lastSelectedIndex, setLastSelectedIndex] = useState<number | null>(null);
  const [isDragging, setIsDragging] = useState(false);
  const [isNodeOffline, setIsNodeOffline] = useState(false);
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const [showShareModal, setShowShareModal] = useState(false);
  const [shareConfig, setShareConfig] = useState({ expiry: '24h', readOnly: true });
  const [deleteCandidate, setDeleteCandidate] = useState<FileNode | null>(null);
  const sidebarPanelRef = useRef<ImperativePanelHandle>(null);
  const [skipDeleteConfirm, setSkipDeleteConfirm] = useState(() => localStorage.getItem('cloud_storage_skip_delete_confirm') === 'true');
  const [renameCandidate, setRenameCandidate] = useState<FileNode | null>(null);
  const [isCreateFolderOpen, setIsCreateFolderOpen] = useState(false);
  const [bulkAction, setBulkAction] = useState<{ type: 'move' | 'delete', items: FileNode[] } | null>(null);
  const [terminalLogs, setTerminalLogs] = useState<{ id: string; msg: string; type: 'sys' | 'net' | 'io'; timestamp: string }[]>([]);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const folderInputRef = useRef<HTMLInputElement>(null);

  type LoadPhase = 'intro' | 'password' | 'console';


  useEffect(() => {
    console.log("WEB_CONSOLE_RENDERED");
  }, []);

  const { shareCode: paramShareCode } = useParams<{ shareCode: string }>();

  const navigate = useNavigate();
  const location = useLocation();

  const getShareCode = () => {
    if (paramShareCode) return paramShareCode.toUpperCase();

    // Hash router uses query params after the hash
    const hashStr = window.location.hash;
    const hashParams = new URLSearchParams(hashStr.includes('?') ? hashStr.split('?')[1] : '');
    const queryCode = hashParams.get('code') || hashParams.get('shareCode') || hashParams.get('nodeId');
    if (queryCode) return queryCode.toUpperCase();

    const path = window.location.pathname;
    
    const pattern = /(?:node|console|admin|viewer|manager|contributor)\/([A-Z0-9]{5,20})/i;
    const pathMatch = path.match(pattern);
    const hashMatch = hashStr.match(pattern);

    if (hashMatch) return hashMatch[1].toUpperCase();
    if (pathMatch) return pathMatch[1].toUpperCase();

    return '';
  };

  const getBaseUrl = () => '';
  const getRelayUrl = () => window.location.origin;

  const shareCode = getShareCode();
  const { isOnline: isSignalingOnline, checkStatus: refreshNodeStatus, lastCheck } = useNodeStatus(shareCode);

  const isLocalSession = useMemo(() => {
    const host = window.location.hostname;
    return host === 'localhost' || host === '127.0.0.1' || /^10\./.test(host) || /^172\.(1[6-9]|2[0-9]|3[0-1])\./.test(host) || /^192\.168\./.test(host);
  }, []);

  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(false);
  const [userRole, setUserRole] = useState<string>('viewer');
  const [authMode, setAuthMode] = useState<'login' | 'signup' | 'none'>('none');
  const [authUsername, setAuthUsername] = useState('');
  const [authPassword, setAuthPassword] = useState('');
  const [authError, setAuthError] = useState('');
  const [isFirstHandshake, setIsFirstHandshake] = useState(true);
  const [isCheckingAuth, setIsCheckingAuth] = useState(true);
  const authUsernameRef = useRef('');
  const authPasswordRef = useRef('');
  const relayAuthPromiseRef = useRef<Promise<string> | null>(null);
  const relayAuthNodeRef = useRef<string | null>(null);
  const [theme, setTheme] = useState<"dark" | "light">(() => {
    return (localStorage.getItem("cloud_storage_theme") as "dark" | "light") || "dark";
  });
  const getHeaders = useCallback(() => {
    const token = sessionStorage.getItem('node_session_token') || localStorage.getItem('cloud_storage_token') || localStorage.getItem('cloud_storage_android_token') || '';
    const params = new URLSearchParams(window.location.hash.split('?')[1]);
    const pwd = params.get('pwd') || token;
    return {
      'Authorization': `Bearer ${pwd}`,
      ...(shareCode ? { 'X-Node-Id': shareCode } : {}),
    };
  }, [shareCode]);
  const buildApiUrl = useCallback((endpoint: string) => {
    const url = new URL(`${getBaseUrl()}${endpoint}`, window.location.origin);
    if (shareCode && url.pathname.startsWith('/api/')) {
      const token = sessionStorage.getItem('node_session_token') || localStorage.getItem('cloud_storage_token') || localStorage.getItem('cloud_storage_android_token') || '';
      url.searchParams.set('nodeId', shareCode);
      if (token) url.searchParams.set('token', token);
    }
    return `${url.pathname}${url.search}${url.hash}`;
  }, [shareCode, isLocalSession]);

  const authenticateForRelay = useCallback(async (nodeId: string): Promise<string> => {
    if (!nodeId) {
      console.error('[Relay] Cannot fallback — nodeId is null');
      setIsNodeOffline(true);
      throw new Error('nodeId is required for relay authentication');
    }

    const existingToken = sessionStorage.getItem('node_session_token');
    if (existingToken && relayAuthNodeRef.current === nodeId) return existingToken;
    if (relayAuthPromiseRef.current && relayAuthNodeRef.current === nodeId) return relayAuthPromiseRef.current;

    const username = sessionStorage.getItem('node_username') || authUsernameRef.current.trim().toLowerCase();
    const password = sessionStorage.getItem('node_password_temp') || authPasswordRef.current;
    if (!username || !password) {
      window.dispatchEvent(new CustomEvent('session-expired'));
      throw new Error('No credentials for relay authentication');
    }

    relayAuthNodeRef.current = nodeId;
    relayAuthPromiseRef.current = (async () => {
      const response = await fetch(`/api/auth/verify?nodeId=${encodeURIComponent(nodeId)}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Node-Id': nodeId },
        body: JSON.stringify({ username, password })
      });

      if (!response.ok) throw new Error('Relay authentication failed');

      const data = await response.json();
      if (!data.token) throw new Error('Relay authentication returned no token');
      sessionStorage.setItem('node_username', username);
      sessionStorage.setItem('node_password_temp', password);
      sessionStorage.setItem('node_session_token', data.token);
      localStorage.setItem('cloud_storage_token', data.token);
      return data.token;
    })().finally(() => {
      relayAuthPromiseRef.current = null;
    });

    return relayAuthPromiseRef.current;
  }, []);

  const getAuthenticatedUrl = useCallback((path: string): string => {
    const url = buildApiUrl(path);
    const authList = getHeaders() as Record<string, string>;
    const auth = authList['Authorization'];
    const token = auth?.startsWith('Bearer ') ? auth.substring(7) : auth;
    if (!token) return url;

    // Check if URL already has query params
    const separator = url.includes('?') ? '&' : '?';
    return `${url}${separator}pwd=${encodeURIComponent(token)}`;
  }, [buildApiUrl, getHeaders]);

  const getFileKindLabel = useCallback((file: FileNode) => {
    if (file.isDirectory) return "Folder";
    // Only use extension if the file actually has a dot in the name
    if (file.name.includes('.')) {
      const ext = file.name.split('.').pop()?.toUpperCase();
      if (ext && ext.length <= 5) return ext;
    }
    // No extension — return generic label
    return "FILE";
  }, []);

  const getFileBadgeCategory = useCallback((file: FileNode) => {
    if (file.isDirectory) return "folder";
    const ext = file.name.includes('.') ? file.name.split('.').pop()?.toLowerCase() : null;
    if (ext) {
      if (['png', 'jpg', 'jpeg', 'gif', 'svg', 'webp', 'bmp', 'ico'].includes(ext)) return "image";
      if (['mp4', 'mov', 'avi', 'webm', 'mkv'].includes(ext)) return "video";
      if (ext === 'pdf') return "pdf";
      if (['js', 'ts', 'tsx', 'jsx', 'py', 'java', 'kt', 'go', 'rs', 'c', 'cpp', 'h', 'css', 'scss'].includes(ext)) return "code";
      if (['html', 'htm', 'xml', 'svg'].includes(ext)) return "html";
      if (['txt', 'md', 'log', 'csv', 'json', 'yaml', 'yml', 'toml'].includes(ext)) return "text";
    }
    return "unknown";
  }, []);

  useEffect(() => {
    const root = document.documentElement;
    if (theme === "light") root.classList.add("light");
    else root.classList.remove("light");
    localStorage.setItem("cloud_storage_theme", theme);
  }, [theme]);

  useEffect(() => {
    localStorage.setItem('cloud_storage_skip_delete_confirm', String(skipDeleteConfirm));
  }, [skipDeleteConfirm]);

  useEffect(() => {
    authUsernameRef.current = authUsername;
    authPasswordRef.current = authPassword;
  }, [authPassword, authUsername]);

  /* logic moved below to use webrtc hook status */

  useEffect(() => {
    if (!shareCode) {
      setIsCheckingAuth(false);
      return;
    }

    const checkAuth = async () => {
      setIsCheckingAuth(true);
      try {
        const authStatusUrl = buildApiUrl('/api/auth/status');
        const data = await fetchJson<{ hasAccount: boolean }>(authStatusUrl);

        const token = localStorage.getItem('cloud_storage_token') || localStorage.getItem('cloud_storage_android_token');
        const params = new URLSearchParams(window.location.hash.includes('?') ? window.location.hash.split('?')[1] : '');
        const pwd = params.get('pwd') || token;

        if (pwd) {
          const verify = await fetch(buildApiUrl('/api/storage'), { headers: getHeaders() });
          if (verify.ok) {
            sessionStorage.setItem('node_session_token', pwd);
            relayAuthNodeRef.current = shareCode;
            setIsAuthenticated(true);
            setAuthMode('none');
            try {
              const roleRes = await fetch(buildApiUrl('/api/auth/me'), { headers: getHeaders() });
              if (roleRes.ok) {
                const roleData = await roleRes.json();
                const fetchedRole = roleData.role || 'viewer';
                setUserRole(fetchedRole);
                if (location.pathname.startsWith('/console/')) {
                  navigate(`/${fetchedRole}/${shareCode}`, { replace: true });
                }
              }
            } catch (roleErr) {
              console.error("Failed to fetch user role", roleErr);
            }
            return;
          }
        }
        setIsAuthenticated(false);
        setAuthMode(data.hasAccount ? 'login' : 'signup');
      } catch (e) {
        console.error("Auth check failed:", e);
        setIsAuthenticated(false);
        // If 400/401 occurred, it will be handled by the fact that isAuthenticated remains false
      } finally {
        setIsCheckingAuth(false);
      }
    };
    void checkAuth();
  }, [shareCode, buildApiUrl, getHeaders]);

  const logActivity = useCallback((msg: string, type: 'sys' | 'net' | 'io' = 'sys') => {
    const id = Math.random().toString(36).substring(7);
    const timestamp = new Date().toLocaleTimeString([], { hour12: false, hour: '2-digit', minute: '2-digit', second: '2-digit' });
    setTerminalLogs(prev => [{ id, msg, type, timestamp }, ...prev].slice(0, 15));
  }, []);



  const SidebarContent = () => (
    <div className="sidebar-content-wrapper" style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      {/* Sidebar Header */}
      <div className="sidebar-nav-label" style={{ padding: '24px 20px 12px', fontSize: '11px', color: '#E2E5F0', fontWeight: 800, letterSpacing: '0.1em' }}>
        THE VAULT
      </div>

      {/* Upload buttons */}
      <div className="sidebar-upload-section">
        {userRole !== 'viewer' && (
          <>
            <label className={`sidebar-btn sidebar-btn-primary ${isNodeOffline ? 'opacity-50 cursor-not-allowed' : 'cursor-pointer'} flex items-center justify-center`}>
              <Upload className="w-4 h-4 mr-2" /> Upload File
              <input type="file" style={{ display: 'none' }} disabled={isNodeOffline} multiple onChange={(e) => { handleUpload(e as any); setIsMobileMenuOpen(false); }} />
            </label>
            <label className={`sidebar-btn sidebar-btn-primary ${isNodeOffline ? 'opacity-50 cursor-not-allowed' : 'cursor-pointer'} flex items-center justify-center`}>
              <Folder className="w-4 h-4 mr-2" /> Upload Folder
              <input type="file" style={{ display: 'none' }} disabled={isNodeOffline} multiple {...{ webkitdirectory: "true", directory: "true" } as any} onChange={(e) => { handleUpload(e as any); setIsMobileMenuOpen(false); }} />
            </label>
            <button className="sidebar-btn sidebar-btn-ghost" disabled={isNodeOffline} onClick={() => { setIsCreateFolderOpen(true); setIsMobileMenuOpen(false); }}>
              <Plus className="w-4 h-4" /> New Folder
            </button>
          </>
        )}
      </div>

      <div className="sidebar-divider" />

      {/* Navigation */}
      <div className="sidebar-nav-label">MAIN</div>
      <div className="sidebar-nav-list">
        {[
          { label: "Drive", icon: HardDrive },
          { label: "Recent", icon: Clock },
          { label: "Shared", icon: Share2 },
          { label: "Trash", icon: Trash2 },
        ].map((item) => (
          <button
            key={item.label}
            onClick={() => { setActiveTab(item.label); setCurrentPath(""); setIsMobileMenuOpen(false); }}
            className={`sidebar-nav-item ${activeTab === item.label ? 'active' : ''}`}
          >
            <span className="sidebar-nav-icon"><item.icon className="w-4 h-4" /></span>
            <span>{item.label}</span>
          </button>
        ))}
      </div>

      <div className="sidebar-divider" />

      {/* Drive Health */}
      <div className="sidebar-drive-health">
        <div className="sidebar-drive-health-label">DRIVE HEALTH</div>
        <div className="sidebar-storage-main">
          {driveHealthStatus === "error"
            ? "Storage Error"
            : storageStats.total > 0
              ? `${formatSize(storageStats.used)} / ${formatSize(storageStats.total)}`
              : driveHealthStatus === "loading" ? "Analyzing..." : "Waiting..."}
        </div>
        <div className="sidebar-storage-row">
          <span className="sidebar-storage-free">
            {storageStats.total > 0 ? `${formatSize(storageStats.free)} free` : "—"}
          </span>
          <span className="sidebar-storage-pct">
            {storageStats.total > 0 ? `${Math.round((storageStats.used / storageStats.total) * 100)}%` : "--"}
          </span>
        </div>
        <div className="sidebar-progress-bar">
          <div className="sidebar-progress-fill" style={{ width: `${storageStats.total > 0 ? (storageStats.used / storageStats.total) * 100 : 0}%` }} />
        </div>
        {driveHealthStatus === "error" && (
          <p style={{ fontSize: 11, color: '#EF4444', marginTop: 8 }}>{driveHealthError}</p>
        )}
      </div>
    </div>
  );

  const toggleSort = (field: "name" | "size" | "lastModified" | "type") => {
    if (sortField === field) setSortDirection(prev => prev === "asc" ? "desc" : "asc");
    else { setSortField(field); setSortDirection("asc"); }
  };

  const filteredAndSortedFiles = useMemo(() => files
    .filter(f => f.name.toLowerCase().includes(searchQuery.toLowerCase()))
    .sort((a, b) => {
      // folders first
      if (a.isDirectory && !b.isDirectory) return -1;
      if (!a.isDirectory && b.isDirectory) return 1;

      let val = 0;
      switch (sortField) {
        case "name": val = a.name.localeCompare(b.name); break;
        case "size": val = (a.size || 0) - (b.size || 0); break;
        case "lastModified": val = (a.lastModified || 0) - (b.lastModified || 0); break;
        case "type":
          const getExt = (n: string) => n.split('.').pop()?.toLowerCase() || '';
          val = getExt(a.name).localeCompare(getExt(b.name));
          break;
      }
      return sortDirection === "asc" ? val : -val;
    }), [files, searchQuery, sortDirection, sortField]);

  const webrtc = useWebRTC({
    relayUrl: getRelayUrl(),
    shareCode: shareCode,
    enabled: !!shareCode,
  });

  const { connectionState: p2pState, transport: p2pTransport, relayTransport, isReady: p2pReady, isDataChannelReady, reconnect: p2pReconnect } = webrtc;

  useEffect(() => {
    // We are NOT offline if we are actively connecting or in fallback (Relay) mode
    const isConnecting = (p2pState === 'connecting' || p2pState === 'signaling' || p2pState === 'ice-gathering' || p2pState === 'dc-opening' || (p2pState === 'connected' && !isDataChannelReady));
    const isOnline = isLocalSession || isSignalingOnline || (p2pState === 'connected' && isDataChannelReady) || isConnecting || p2pState === 'fallback';
    setIsNodeOffline(!isOnline);
  }, [isLocalSession, isSignalingOnline, p2pState, isDataChannelReady]);

  // Toast for P2P -> Relay fallback
  useEffect(() => {
    if (p2pState === 'fallback') {
      toast.warning("P2P connection lost. Falling back to Relay mode.", {
        description: "Your session will continue over a secure relay tunnel.",
        duration: 5000,
      });
    }
  }, [p2pState]);

  const canUseNodeApi = isLocalSession || (p2pState === 'connected' && isDataChannelReady) || p2pState === 'fallback';

  /**
   * Unified API fetch — uses P2P DataChannel when connected, falls back to relay.
   * This is the primary replacement for all fetch(getBaseUrl() + endpoint) calls.
   */
  const apiFetch = useCallback(async (endpoint: string, options: RequestInit = {}): Promise<Response | P2PResponse> => {
    const isCredentialAuthEndpoint = /^\/api\/auth\/(status|login|signup|verify)(?:[/?#]|$)/.test(endpoint);

    if (p2pState === 'fallback' && !isCredentialAuthEndpoint) {
      if (shareCode) {
        await authenticateForRelay(shareCode);
      }
    }

    const authHeaders = getHeaders();
    const mergedHeaders = {
      ...(authHeaders as Record<string, string>),
      ...(options.headers as Record<string, string> || {}),
      ...(shareCode ? { 'X-Node-Id': shareCode } : {}),
    };

    if (p2pReady && isDataChannelReady && p2pTransport?.ready) {
      try {
        // Route through the P2P DataChannel — zero relay bandwidth
        return await p2pTransport.fetch(endpoint, {
          method: options.method || 'GET',
          headers: mergedHeaders,
          body: options.body as string | null,
        });
      } catch (p2pError) {
        console.warn('[apiFetch] P2P failed, falling back to relay:', p2pError);
        // Fall through to relay transport if P2P fails mid-request
      }
    }

    if (relayTransport?.ready) {
      try {
        // Use the binary-optimized relay transport
        return await relayTransport.fetch(endpoint, {
          method: options.method || 'GET',
          headers: mergedHeaders,
          body: options.body as string | null,
        });
      } catch (relayError) {
        console.warn('[apiFetch] Relay transport failed, falling back to HTTP:', relayError);
        // Fall through to HTTP relay fallback
      }
    }

    // Fallback: route through the relay server
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 60000); // 60s timeout for HTTP fallback

    try {
        let body = options.body;
        if (body instanceof ReadableStream && !supportsStreamingUpload) {
            console.warn('[apiFetch] Streaming upload not supported, falling back to Blob');
            body = await new Response(body).blob();
        }

        let response;
        try {
            response = await fetch(buildApiUrl(endpoint), {
                ...options,
                body,
                headers: mergedHeaders,
                signal: options.signal || controller.signal,
                ...(body instanceof ReadableStream ? { duplex: 'half' } : {})
            } as any);
        } catch (fetchError: any) {
            if (body instanceof ReadableStream && (fetchError.name === 'NotSupportedError' || fetchError.message?.includes('ReadableStream') || fetchError.message?.includes('uploading is not supported'))) {
                console.warn('[apiFetch] Streaming upload runtime error, falling back to Blob:', fetchError);
                body = await new Response(options.body as ReadableStream).blob();
                response = await fetch(buildApiUrl(endpoint), {
                    ...options,
                    body,
                    headers: mergedHeaders,
                    signal: options.signal || controller.signal
                } as any);
            } else {
                throw fetchError;
            }
        }
        clearTimeout(timeoutId);
        return response;
    } catch (error: any) {
        clearTimeout(timeoutId);
        if (error.name === 'AbortError') {
            throw new Error('Request timed out after 30 seconds');
        }
        throw error;
    }
  }, [authenticateForRelay, buildApiUrl, getHeaders, isDataChannelReady, p2pReady, p2pState, p2pTransport, relayTransport, shareCode]);


  const loadStorageStats = useCallback(async (retryCount = 0) => {
    if (!canUseNodeApi) return;
    try {
      const res = await apiFetch('/api/storage', {
        headers: getHeaders() as any
      });

      if (!res.ok) {
        if (retryCount < 3) {
          setTimeout(() => loadStorageStats(retryCount + 1), 2000 * (retryCount + 1));
          return;
        }
        throw new Error(`Storage stats failed with status ${res.status}`);
      }

      const data = await res.json();
      setStorageStats({
        total: Number(data.total ?? data.totalBytes ?? 0),
        used: Number(data.used ?? data.usedBytes ?? 0),
        free: Number(data.free ?? data.freeBytes ?? 0),
      });
      setDriveHealthStatus("ready");
    } catch (err: any) {
      console.error("Storage stats failed:", err?.message || err);
      if (retryCount >= 3) {
        setDriveHealthStatus("error");
        setDriveHealthError(err?.message || "Unable to load storage stats");
      }
    }
  }, [apiFetch, getHeaders, canUseNodeApi]);

  const clearSelection = () => {
    setSelectedFiles(new Set());
    setLastSelectedIndex(null);
  };

  const toggleSelection = (e: React.MouseEvent, fileId: string, index: number) => {
    e.stopPropagation();
    const newSelection = new Set(selectedFiles);
    if (e.shiftKey && lastSelectedIndex !== null) {
      const start = Math.min(index, lastSelectedIndex);
      const end = Math.max(index, lastSelectedIndex);
      for (let i = start; i <= end; i++) newSelection.add(filteredAndSortedFiles[i].id);
    } else {
      if (newSelection.has(fileId)) newSelection.delete(fileId);
      else newSelection.add(fileId);
    }
    setSelectedFiles(newSelection);
    setLastSelectedIndex(index);
  };

  const loadFiles = useCallback(async (path: string, retryCount = 0) => {
    if (!canUseNodeApi) return;
    setIsRefreshing(true);
    if (retryCount === 0) setFilesError("");

    try {
      const timestamp = Date.now();
      const endpoint = activeTab === "Trash" ? `/api/trash?t=${timestamp}` : `/api/files?path=${encodeURIComponent(path)}&t=${timestamp}`;
      const res = await apiFetch(endpoint, {
        headers: { ...getHeaders(), 'Cache-Control': 'no-cache, no-store, must-revalidate', 'Pragma': 'no-cache' } as any
      });

      if (res.status === 502 || res.status === 503) {
        // Backend/Relay unavailable - potentially transient
        if (retryCount < 3) {
          setTimeout(() => loadFiles(path, retryCount + 1), 1500 * (retryCount + 1));
          return;
        }
        const body = await res.json().catch(() => ({}));
        const reason = body.error === 'agent_offline'
          ? 'Android Node is offline. Open the Easy Storage app on your phone.'
          : 'Relay server is unavailable. Please try again in a moment.';
        toast.error(reason, { duration: 6000 });
        setFilesError(reason);
        return;
      }

      if (res.status === 401) {
        const message = "Unauthorized: please sign in with a valid username and node passkey.";
        toast.error(message);
        setFilesError(message);
        return;
      }

      if (!res.ok) {
        let errMessage = `Failed to load files (${res.status})`;
        try {
          const errData = await res.json();
          if (errData?.error) {
            errMessage = `[API Error] ${errData.error}: ${errData.details || ''}`;
          }
        } catch (_) { }
        throw new Error(errMessage);
      }

      const data = await res.json();
      setFiles(Array.isArray(data) ? data : []);
      // Only clear selection if we actually succeeded in loading a new view
      setSelectedFile(null);
      clearSelection();
    } catch (e: any) {
      const message = e.message || "Failed to load directory";
      console.error("File listing failed:", message);

      if (retryCount < 2) {
        setTimeout(() => loadFiles(path, retryCount + 1), 2000);
      } else {
        setFilesError(message);
        toast.error(message);
        // Note: We intentionally DO NOT call setFiles([]) here to maintain stale data (stale-while-revalidate)
      }
    } finally {
      setIsRefreshing(false);
    }
  }, [activeTab, apiFetch, getHeaders, canUseNodeApi]);

  useEffect(() => {
    if (!canUseNodeApi || !isAuthenticated) return;
    void loadFiles(currentPath);
    void loadStorageStats();
  }, [activeTab, canUseNodeApi, currentPath, isAuthenticated, loadFiles, loadStorageStats]);

  // Listen for real-time push events from the server via P2P DataChannel
  useEffect(() => {
    const handlePush = (e: Event) => {
      const detail = (e as CustomEvent).detail;
      if (detail?.event === 'file_changed') {
        // Auto-refresh file list when any client uploads/modifies files
        loadFiles(currentPath);
        loadStorageStats();
      } else if (detail?.event === 'activity') {
        // Show activity toast for actions by other users
        const actionLabels: Record<string, string> = {
          upload: 'uploaded', delete: 'deleted', rename: 'renamed',
          create_folder: 'created folder', bulk_delete: 'bulk deleted',
        };
        const label = actionLabels[detail.action] || detail.action;
        toast.info(`${detail.actor} ${label} ${detail.fileName}`);
      }
    };
    window.addEventListener('p2p-push', handlePush);
    return () => window.removeEventListener('p2p-push', handlePush);
  }, [currentPath, loadFiles, loadStorageStats]);

  const handleRetryConnection = useCallback(() => {
    refreshNodeStatus();
    p2pReconnect();
  }, [p2pReconnect, refreshNodeStatus]);

  const nodeStatus = useMemo(() => {
    if (isNodeOffline) {
      return {
        label: "Node Offline",
        className: "is-offline",
      };
    }

    if (p2pState === "fallback") {
      return {
        label: "Relay Mode",
        className: "is-relay",
      };
    }

    return {
      label: "Node Online",
      className: "is-online",
    };
  }, [isNodeOffline, p2pState]);

  const getFileIcon = (fileName: string, isDirectory: boolean, className = "w-4 h-4") => {
    if (isDirectory) return <Folder className={`${className} text-[#2563EB] fill-[#2563EB]/10`} />;
    const ext = fileName.split('.').pop()?.toLowerCase() || '';
    if (['png', 'jpg', 'jpeg', 'gif', 'svg'].includes(ext)) return <ImageIcon className={`${className} text-[#A855F7]`} />;
    if (['mp4', 'mov', 'avi'].includes(ext)) return <Film className={`${className} text-[#F59E0B]`} />;
    if (['mp3', 'wav'].includes(ext)) return <Music className={`${className} text-[#EC4899]`} />;
    if (['zip', 'rar', 'tar', 'gz'].includes(ext)) return <Archive className={`${className} text-[#6366F1]`} />;
    return <FileText className={`${className} text-[#9CA3AF]`} />;
  };

  const formatSize = (bytes: number | undefined) => {
    if (bytes === undefined || bytes === null || bytes === 0) return "--";
    const sizes = ['Bytes', 'KB', 'MB', 'GB', 'TB'];
    const i = Math.floor(Math.log(bytes) / Math.log(1024));
    return `${(bytes / Math.pow(1024, i)).toFixed(i === 0 ? 0 : 1)} ${sizes[i]}`;
  };

  const formatDate = (ms: number | undefined) => {
    if (!ms) return "--";
    return new Date(ms).toLocaleDateString([], { month: 'short', day: 'numeric', year: 'numeric' });
  };

  const executeCreateFolder = async (name: string) => {
    if (!name) return;
    const formData = new URLSearchParams();
    formData.append("path", currentPath);
    formData.append("name", name);
    try {
      const res = await apiFetch('/api/folder', {
        method: 'POST',
        headers: { ...getHeaders(), 'Content-Type': 'application/x-www-form-urlencoded' } as any,
        body: formData.toString()
      });
      if (res.ok) {
        toast.success("Folder created!");
        loadFiles(currentPath);
      } else {
        toast.error("Failed to create folder");
      }
    } catch {
      toast.error("Network error");
    }
  };

  const traverseFileTree = async (item: any, path: string = ''): Promise<File[]> => {
    return new Promise((resolve) => {
      if (item.isFile) {
        item.file((file: File) => {
          Object.defineProperty(file, 'webkitRelativePath', {
            value: path + file.name,
            writable: true
          });
          resolve([file]);
        });
      } else if (item.isDirectory) {
        const dirReader = item.createReader();
        const entries: any[] = [];

        const readEntries = () => {
          dirReader.readEntries(async (results: any[]) => {
            if (!results.length) {
              const filesPromises = entries.map(entry => traverseFileTree(entry, path + item.name + '/'));
              const filesArrays = await Promise.all(filesPromises);
              resolve(filesArrays.flat());
            } else {
              entries.push(...results);
              readEntries();
            }
          });
        };
        readEntries();
      } else {
        resolve([]);
      }
    });
  };

  const uploadChunkViaBestPath = useCallback(async (
    chunk: Blob,
    filename: string,
    relativePath: string | undefined,
    chunkIndex: number,
    totalChunks: number,
    fileId: string,
    chunkSize: number,
    fileSize: number,
    fileProgressMap: Record<string, number>,
    updateGlobalProgress: () => void
  ) => {
    const query = buildEncodedUploadChunkQuery({
      filename,
      chunkIndex,
      totalChunks,
      totalSize: fileSize,
      path: currentPath || undefined,
      relativePath,
    });

    if (p2pReady && isDataChannelReady && p2pTransport?.ready) {
      const uploadFile = new File([chunk], filename, {
        type: chunk.type || 'application/octet-stream',
      });

      fileProgressMap[fileId] = chunkIndex * chunkSize;
      updateGlobalProgress();

      const response = await p2pTransport.upload(
        '/api/upload_chunk',
        query,
        uploadFile,
        getHeaders() as Record<string, string>
      );

      let payload: any = {};
      try {
        payload = await response.json();
      } catch (error) {
        throw new Error(response.status >= 500 ? `Server Error (${response.status})` : 'Malformed JSON response');
      }

      if (!response.ok || !payload.success) {
        throw new Error(payload.error || `Server error ${response.status}`);
      }

      fileProgressMap[fileId] = (chunkIndex * chunkSize) + chunk.size;
      updateGlobalProgress();
      return;
    }

    await new Promise<void>((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      let uploadUrl = buildApiUrl(`/api/upload_chunk?${query}`);

      xhr.open("POST", uploadUrl);
      xhr.timeout = 60000;

      const headers = getHeaders();
      if (headers.Authorization) xhr.setRequestHeader('Authorization', headers.Authorization);
      xhr.setRequestHeader("Content-Type", "application/octet-stream");

      xhr.upload.addEventListener("progress", (event) => {
        if (event.lengthComputable) {
          fileProgressMap[fileId] = (chunkIndex * chunkSize) + event.loaded;
          updateGlobalProgress();
        }
      });

      xhr.onload = () => {
        let resp: any;
        try {
          resp = JSON.parse(xhr.responseText);
        } catch (e) {
          resp = {
            success: false,
            error: xhr.status >= 500 ? `Server Error (${xhr.status})` : "Malformed JSON response"
          };
          console.error("Failed to parse chunk response:", xhr.responseText);
        }

        if (xhr.status === 200 && resp.success) {
          fileProgressMap[fileId] = (chunkIndex * chunkSize) + chunk.size;
          updateGlobalProgress();
          resolve();
        } else {
          const errorDetail = resp.error || `Server error ${xhr.status}`;
          console.error(`Chunk failed for ${filename} chunk ${chunkIndex}:`, errorDetail);
          reject(new Error(errorDetail));
        }
      };

      xhr.ontimeout = () => reject(new Error("Chunk upload timed out (60s)"));
      xhr.onerror = () => reject(new Error("Network connection error"));
      xhr.send(chunk);
    });
  }, [buildApiUrl, currentPath, getHeaders, isDataChannelReady, p2pReady, p2pTransport, relayTransport]);

  /**
   * Verify the DataChannel is truly stable before sending large payloads.
   * Sends a small test ping via apiFetch and confirms it returns successfully.
   */
  const waitForStableDataChannel = useCallback(async (): Promise<boolean> => {
    if (!p2pReady || !isDataChannelReady || !p2pTransport?.ready) return false;
    try {
      // Small ping to verify the channel handles a round-trip
      const res = await apiFetch('/api/status', { method: 'GET' });
      if (!res.ok) return false;
      // Brief cooldown to let the channel settle after the test
      await new Promise(r => setTimeout(r, 400));
      return true;
    } catch {
      return false;
    }
  }, [apiFetch, isDataChannelReady, p2pReady, p2pTransport]);

  /**
   * Send a folder manifest batch via apiFetch with retry logic.
   * On failure, retries up to 3 times with exponential backoff.
   */
  const sendManifestBatch = useCallback(async (
    batch: Array<{ relativePath: string; size: number; totalChunks: number }>,
    path: string
  ): Promise<void> => {
    const MAX_RETRIES = 3;
    for (let attempt = 0; attempt < MAX_RETRIES; attempt++) {
      try {
        const res = await apiFetch(`/api/folder_manifest?path=${encodeURIComponent(path)}`, {
          method: 'POST',
          headers: { ...getHeaders(), 'Content-Type': 'application/json' } as any,
          body: JSON.stringify(batch)
        });
        const resp = await res.json().catch(() => ({}));
        if (!res.ok || !resp.success) {
          throw new Error(resp.error || 'Failed to pre-create directory tree');
        }
        return; // Success — exit retry loop
      } catch (err: any) {
        console.warn(`Manifest batch attempt ${attempt + 1} failed: ${err.message}`);
        if (attempt === MAX_RETRIES - 1) throw err;
        // Exponential backoff: 1s, 2s, 4s
        await new Promise(r => setTimeout(r, 1000 * Math.pow(2, attempt)));
        // Re-verify channel stability on P2P path before retrying
        if (p2pReady && isDataChannelReady) {
          await waitForStableDataChannel();
        }
      }
    }
  }, [apiFetch, getHeaders, isDataChannelReady, p2pReady, waitForStableDataChannel]);

  /**
   * Send folder manifest in chunks (batches of BATCH_SIZE) to avoid
   * overwhelming the DataChannel with a single large JSON payload.
   */
  const sendChunkedManifest = useCallback(async (
    manifest: Array<{ relativePath: string; size: number; totalChunks: number }>,
    path: string
  ) => {
    const BATCH_SIZE = 150;

    // For P2P connections, verify DataChannel stability first
    if (p2pReady && isDataChannelReady) {
      const stable = await waitForStableDataChannel();
      if (!stable) {
        console.warn('DataChannel not stable, falling back to relay for manifest');
      }
    }

    if (manifest.length <= BATCH_SIZE) {
      // Small enough to send in one shot
      await sendManifestBatch(manifest, path);
    } else {
      // Send in sequential batches with inter-batch pauses
      for (let i = 0; i < manifest.length; i += BATCH_SIZE) {
        const batch = manifest.slice(i, i + BATCH_SIZE);
        await sendManifestBatch(batch, path);
        // Brief pause between batches to let the channel + SAF operations settle
        if (i + BATCH_SIZE < manifest.length) {
          await new Promise(r => setTimeout(r, 200));
        }
      }
    }
  }, [isDataChannelReady, p2pReady, sendManifestBatch, waitForStableDataChannel]);

  const uploadArchiveViaBestPath = useCallback(async (
    archiveName: string,
    uploadId: string,
    totalBytes: number,
    streamFactory: () => ReadableStream<Uint8Array>,
    retryAttempt: number
  ) => {
    const archivePath = '/api/upload/archive';
    const archiveQuery = currentPath ? `path=${encodeURIComponent(currentPath)}` : '';
    const endpoint = archiveQuery ? `${archivePath}?${archiveQuery}` : archivePath;
    const archiveHeaders = {
      ...getHeaders(),
      'Content-Type': 'application/x-tar',
      'X-Archive-Name': archiveName,
      'X-Upload-Id': uploadId,
      'X-Upload-Restart': retryAttempt > 0 ? 'true' : 'false',
    } as Record<string, string>;

    if (p2pReady && p2pTransport?.ready) {
      const response = await p2pTransport.uploadStream(archivePath, archiveQuery, streamFactory(), {
        headers: archiveHeaders,
        displayName: archiveName,
        size: totalBytes,
        onProgress: (sentBytes) => {
          setUploadProgress(totalBytes > 0 ? Math.min(100, Math.round((sentBytes / totalBytes) * 100)) : 0);
        },
      });
      const payload = await response.json().catch(() => ({}));
      if (!response.ok || !payload.success) {
        throw new Error(payload.error || `Archive upload failed (${response.status})`);
      }
      return payload;
    }

    if (relayTransport?.ready) {
      // Fix 5 — Chunked Relay Upload
      // Use HTTP chunks for relay transport to bypass Render's 30s streaming limit.
      return await relayTransport.uploadArchiveViaRelay(
        archiveName,
        uploadId,
        totalBytes,
        streamFactory,
        currentPath || '',
        (sentBytes) => {
          setUploadProgress(totalBytes > 0 ? Math.min(100, Math.round((sentBytes / totalBytes) * 100)) : 0);
        }
      );
    }

    // Fallback: route through the relay server using fetch
    let sentBytes = 0;
    const sourceReader = streamFactory().getReader();
    const progressStream = new ReadableStream<Uint8Array>({
      async pull(controller) {
        const { done, value } = await sourceReader.read();
        if (done) {
          controller.close();
          return;
        }
        if (value && value.byteLength > 0) {
          sentBytes += value.byteLength;
          setUploadProgress(totalBytes > 0 ? Math.min(100, Math.round((sentBytes / totalBytes) * 100)) : 0);
          controller.enqueue(value);
        }
      },
      async cancel(reason) {
        await sourceReader.cancel(reason);
      },
    });

    // Add 5-minute timeout for archive uploads to accommodate background extraction.
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 300000);

    try {
      let body: BodyInit = progressStream;
      if (!supportsStreamingUpload) {
        console.warn('[WebConsole] Streaming upload not supported, falling back to Blob (in-memory buffering)');
        // Convert stream to blob for browsers that don't support streaming uploads (e.g. Safari)
        body = await new Response(progressStream).blob();
      }

      let response;
      try {
        response = await fetch(buildApiUrl(endpoint), {
          method: 'POST',
          headers: archiveHeaders,
          body: body,
          signal: controller.signal,
          ...(supportsStreamingUpload ? { duplex: 'half' } : {}),
        } as any);
      } catch (fetchError: any) {
        if (body instanceof ReadableStream && fetchError.name !== 'AbortError') {
          console.warn('[WebConsole] Streaming upload failed dynamically, falling back to Blob:', fetchError);
          // The previous progressStream was cancelled/failed, grab a fresh stream from the factory
          body = await new Response(streamFactory()).blob();
          response = await fetch(buildApiUrl(endpoint), {
            method: 'POST',
            headers: archiveHeaders,
            body: body,
            signal: controller.signal
          } as any);
        } else {
          throw fetchError;
        }
      }

      clearTimeout(timeoutId);

      const payload = await response.json().catch(() => ({}));
      if (!response.ok || !payload.success) {
        throw new Error(payload.error || `Archive upload failed (${response.status})`);
      }
      return payload;
    } catch (err) {
      clearTimeout(timeoutId);
      throw err;
    }
  }, [buildApiUrl, currentPath, getHeaders, isDataChannelReady, p2pReady, p2pTransport, relayTransport]);

  const processFiles = async (files: File[]) => {
    if (!files || files.length === 0) return;

    // Immediately show upload progress at 0%
    setIsUploading(true);
    setUploadProgress(0);
    setUploadStatus('uploading');

    try {
      // Patient Channel Readiness: If P2P is expected but connecting, wait for it
      if (p2pReady && p2pTransport) {
        const channel = p2pTransport.dataChannel;
        if (channel && channel.readyState === 'connecting') {
          console.log("[P2P_DEBUG] DataChannel is connecting. Waiting for 'open' event before starting queue...");
          await new Promise<void>((resolve) => {
            const onOpen = () => {
              channel.removeEventListener('open', onOpen);
              resolve();
            };
            channel.addEventListener('open', onOpen);
            // Safety timeout: don't wait forever, let the upload attempt handle it if it still fails
            setTimeout(() => {
              channel.removeEventListener('open', onOpen);
              resolve();
            }, 5000);
          });
        }
      }

      await uploadManager.enqueue(
        files,
        (sent, total, status, errorMessage) => {
          setUploadStatus(status as any);
          if (status === 'uploading' || status === 'extracting') {
            setIsUploading(true);
            const p = total > 0 ? Math.round((sent / total) * 100) : 0;
            setUploadProgress(status === 'extracting' ? 99 : p);
          } else if (status === 'success') {
            setIsUploading(false);
            setUploadProgress(100);
            setFolderProgress({ success: 1, uploading: 0, failed: 0, total: 1 });
            loadFiles(currentPath);
            setTimeout(() => setUploadStatus('idle'), 2500);
          } else if (status === 'error') {
            setIsUploading(false);
            setFolderProgress({ success: 0, uploading: 0, failed: 1, total: 1 });
            if (errorMessage) toast.error(errorMessage);
          } else if (status === 'partial') {
            setIsUploading(false);
            setUploadProgress(100);
            setFolderProgress({ success: 0, uploading: 0, failed: 1, total: 1 });
            toast.warning("Upload sent but confirmation not received. Check your Drive to see if the file arrived.", { duration: 8000 });
          }
        },
        uploadArchiveViaBestPath
      );
    } catch (err) {
      console.error("Upload Queue Failed:", err);
      // Reset UI state on early failure
      setIsUploading(false);
      setUploadStatus('error');
      const message = err instanceof Error ? err.message : "Upload failed to start";
      if (message.includes('Upload sent but confirmation not received')) {
        toast.warning("Upload sent but confirmation not received. Check your Drive to see if the file arrived.", { duration: 8000 });
      } else {
        toast.error(message || "Upload failed to start");
      }
    }
  };

  const handleUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files.length > 0) {
      processFiles(Array.from(e.target.files));
      // Reset input value so the same file can be uploaded again
      e.target.value = '';
    }
  };

  const handleDownload = async (file: FileNode) => {
    const endpoint = file.isDirectory
      ? `/api/download-folder?path=${encodeURIComponent(file.path || file.name)}`
      : `/api/file-content?path=${encodeURIComponent(file.path || file.name)}&download=true`;

    const triggerRelayDownload = () => {
      const url = getAuthenticatedUrl(endpoint);
      const a = document.createElement('a');
      a.href = url;
      a.download = file.isDirectory ? `${file.name}.zip` : file.name;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      toast.info(file.isDirectory ? `Downloading "${file.name}" as ZIP...` : "Download started");
    };

    if (webrtc.isDataChannelReady && webrtc.transport?.ready && !isLocalSession) {
      toast.info(`Downloading "${file.name}" via P2P...`);
      try {
        const blob = await webrtc.transport.downloadFile(endpoint, file.isDirectory ? `${file.name}.zip` : file.name, (bytes) => {
          // Progress can be tracked here
        });
        if (blob) {
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = file.isDirectory ? `${file.name}.zip` : file.name;
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          setTimeout(() => URL.revokeObjectURL(url), 5000);
        }
        toast.success("Download complete");
      } catch (err) {
        console.error('[Download] P2P failed, falling back to relay:', err);
        toast.warning("P2P download failed, trying relay...");
        triggerRelayDownload();
      }
      return;
    }

    triggerRelayDownload();
  };

  const handleDelete = async (file: FileNode) => {
    try {
      const path = file.path || (currentPath ? `${currentPath}/${file.name}` : file.name);
      const res = await apiFetch(`/api/delete?path=${encodeURIComponent(path)}`, {
        method: 'DELETE',
        headers: getHeaders() as any,
      });
      if (res.ok) {
        toast.success(file.isDirectory ? "Folder deleted" : "File deleted");
        if (selectedFile?.id === file.id) setSelectedFile(null);
        loadFiles(currentPath);
        loadStorageStats();
      } else {
        const errData = await res.json().catch(() => ({}));
        toast.error(errData.error || "Failed to delete");
      }
    } catch {
      toast.error("Network error");
    }
  };

  const handleFolderDownload = async (file: FileNode) => {
    if (!file.isDirectory) return;
    const endpoint = `/api/download-folder?path=${encodeURIComponent(file.path || file.name)}`;
    
    if (webrtc.isDataChannelReady && webrtc.transport?.ready && !isLocalSession) {
      toast.info(`Downloading "${file.name}" as ZIP via P2P...`);
      try {
        const blob = await webrtc.transport.downloadFile(endpoint, `${file.name}.zip`, (bytes) => {
          // Progress can be tracked here
        });
        if (blob) {
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = `${file.name}.zip`;
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          setTimeout(() => URL.revokeObjectURL(url), 5000);
        }
        toast.success("Folder download complete");
      } catch (err) {
        toast.error("P2P folder download failed");
        console.error(err);
      }
      return;
    }

    const url = getAuthenticatedUrl(endpoint);

    // Trigger native browser download manager
    const a = document.createElement('a');
    a.href = url;
    a.download = `${file.name}.zip`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    toast.info(`Downloading "${file.name}" as ZIP...`);
  };

  const handleBulkAction = async (action: 'delete' | 'move', destPath = '') => {
    const items = filteredAndSortedFiles
      .filter(f => selectedFiles.has(f.id))
      .map(f => ({ path: currentPath, name: f.name }));

    try {
      const res = await apiFetch('/api/bulk_action', {
        method: 'POST',
        headers: { ...getHeaders(), 'Content-Type': 'application/json' },
        body: JSON.stringify({ action, destinationPath: destPath, items })
      });
      if (res.ok) {
        toast.success(`Items ${action === 'delete' ? 'deleted' : 'moved'}!`);
        clearSelection();
        loadFiles(currentPath);
      } else {
        toast.error(`Bulk ${action} failed`);
      }
    } catch {
      toast.error('Network error');
    }
  };

  const handleBulkDelete = () => {
    const items = filteredAndSortedFiles.filter(f => selectedFiles.has(f.id));
    setBulkAction({ type: 'delete', items });
  };


  const handleBulkMove = () => {
    const items = filteredAndSortedFiles.filter(f => selectedFiles.has(f.id));
    setBulkAction({ type: 'move', items });
  };

  const handleBulkDownload = async () => {
    const items = filteredAndSortedFiles
      .filter(f => selectedFiles.has(f.id))
      .map(f => ({ path: currentPath, name: f.name }));

    const endpoint = `/api/download_bulk?items=${encodeURIComponent(JSON.stringify(items))}`;

    if (webrtc.isDataChannelReady && webrtc.transport?.ready && !isLocalSession) {
      toast.info("Bulk download via P2P started...");
      try {
        const zipName = `archive-${Date.now()}.zip`;
        const blob = await webrtc.transport.downloadFile(endpoint, zipName, (bytes) => {
          // Progress can be tracked here
        });
        if (blob) {
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = zipName;
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          setTimeout(() => URL.revokeObjectURL(url), 5000);
        }
        toast.success("Bulk download complete");
        clearSelection();
      } catch (err) {
        toast.error("P2P bulk download failed");
        console.error(err);
      }
      return;
    }

    const url = buildApiUrl(endpoint);

    const a = document.createElement('a');
    a.href = url;
    a.download = `archive-${Date.now()}.zip`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    toast.info("Bulk download started");
    clearSelection();
  };

  const executeRename = async (file: FileNode, newName: string) => {
    if (!newName || newName === file.name) return;
    const formData = new URLSearchParams();
    formData.append("path", currentPath);
    formData.append("oldName", file.name);
    formData.append("newName", newName);
    try {
      const res = await apiFetch('/api/rename', {
        method: 'POST',
        headers: { ...getHeaders(), 'Content-Type': 'application/x-www-form-urlencoded' } as any,
        body: formData.toString()
      });
      if (res.ok) {
        toast.success("Renamed successfully");
        if (selectedFile?.id === file.id) setSelectedFile({ ...file, name: newName });
        loadFiles(currentPath);
      } else {
        toast.error("Failed to rename");
      }
    } catch {
      toast.error("Network error");
    }
  };

  const navigateTo = (itemPath: string) => {
    setCurrentPath(itemPath);
  };

  const navigateUp = () => {
    if (!currentPath) return;
    const segments = currentPath.split('/');
    segments.pop();
    setCurrentPath(segments.join('/'));
  };


  const handleAuth = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthError('');
    try {
      const endpoint = authMode === 'signup' ? '/api/auth/signup' : '/api/auth/login';
      const res = await apiFetch(endpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' } as any,
        body: JSON.stringify({ username: authUsername.trim().toLowerCase(), password: authPassword })
      });

      const data = await res.json();
      if (res.ok && data.token) {
        const normalizedUsername = authUsername.trim().toLowerCase();
        localStorage.setItem('cloud_storage_token', data.token);
        sessionStorage.setItem('node_session_token', data.token);
        sessionStorage.setItem('node_username', normalizedUsername);
        sessionStorage.setItem('node_password_temp', authPassword);
        relayAuthNodeRef.current = shareCode || relayAuthNodeRef.current;
        setIsAuthenticated(true);
        setAuthMode('none');
        try {
          const roleRes = await apiFetch('/api/auth/me');
          if (roleRes.ok) {
            const roleData = await roleRes.json();
            setUserRole(roleData.role || 'viewer');
          }
        } catch (roleErr) {
          console.error("Failed to fetch role", roleErr);
        }
        loadFiles("");
        loadStorageStats();
        toast.success(authMode === 'signup' ? "Account crafted & secured!" : "Welcome back");
      } else {
        setAuthError(data.error || "Authentication failed");
      }
    } catch {
      setAuthError("Network error. Is the node online?");
    }
  };

  const handleLogout = async () => {
    try {
      await apiFetch('/api/auth/logout', { method: 'POST', headers: getHeaders() as any });
    } catch (e) { }
    localStorage.removeItem('cloud_storage_token');
    localStorage.removeItem('cloud_storage_android_token');
    sessionStorage.removeItem('node_session_token');
    sessionStorage.removeItem('node_username');
    sessionStorage.removeItem('node_password_temp');
    relayAuthNodeRef.current = null;
    relayAuthPromiseRef.current = null;
    setIsAuthenticated(false);
    setAuthMode('login');
    setFiles([]);
    setAuthUsername('');
    setAuthPassword('');
  };


  const loadPhase: LoadPhase = (isCheckingAuth || ((p2pState === 'connecting' || p2pState === 'signaling' || p2pState === 'ice-gathering' || p2pState === 'dc-opening' || (p2pState === 'connected' && !isDataChannelReady)) && !isAuthenticated))
    ? 'intro'
    : (!isAuthenticated && authMode !== 'none' ? 'password' : 'console');

  return (
    <div className="web-console-root">
      <AnimatePresence mode="wait">
        {loadPhase === 'intro' && (
          <motion.div
            key="intro"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="offline-overlay"
            style={{
              position: "absolute",
              inset: 0,
              background: "rgba(11, 18, 32, 0.98)",
              backdropFilter: "blur(20px)",
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
              zIndex: 100,
              textAlign: "center",
              padding: "2rem"
            }}
          >
            <div className="relative mb-8 h-32 flex items-center justify-center">
              <SquareLoader size="lg" color="#22C55E" />
            </div>
            <h1 className="text-3xl font-bold mb-3 tracking-tight text-white">
              {isCheckingAuth ? 'Securing Bridge Connection...' :
                p2pState === 'connecting' ? 'Initializing Node Stack...' :
                  p2pState === 'signaling' ? 'Negotiating Handshake...' :
                    p2pState === 'ice-gathering' ? 'Gathering Network Nodes...' :
                      p2pState === 'dc-opening' ? 'Opening Secure Bridge...' :
                        p2pState === 'connected' ? 'Finalizing Bridge...' :
                          'Establishing Secure Connection...'}
            </h1>
            <p className="text-sm text-[#9CA3AF] max-w-sm mx-auto leading-relaxed">
              {isCheckingAuth
                ? 'Verifying node credentials and establishing a secure signaling channel.'
                : 'Creating a direct peer-to-peer connection for fast, private file transfers.'}
            </p>
            <div className="mt-8 flex items-center gap-2 px-3 py-1 bg-emerald-500/10 border border-emerald-500/20 rounded-full">
              <div className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
              <span className="text-[10px] font-bold text-emerald-500 uppercase tracking-widest">
                {isCheckingAuth ? 'Authenticating' : p2pState}
              </span>
            </div>
          </motion.div>
        )}

        {loadPhase === 'password' && (
          <motion.div
            key="password"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="offline-overlay"
            style={{
              position: "absolute",
              inset: 0,
              background: "rgba(11, 18, 32, 0.98)",
              backdropFilter: "blur(20px)",
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
              zIndex: 60
            }}
          >
            <div className="w-full max-w-sm px-6">
              <div className="flex justify-center mb-8">
                <div className="w-16 h-16 bg-gradient-to-br from-[#2563EB] to-[#A855F7] rounded-2xl flex items-center justify-center shadow-lg shadow-blue-500/20">
                  <Cloud className="w-8 h-8 text-white" />
                </div>
              </div>
              <h2 className="text-2xl font-bold text-center text-white mb-2">
                {authMode === 'signup' ? 'Claim Your Node' : 'Node Locked'}
              </h2>
              <p className="text-center text-[#9CA3AF] mb-8 text-xs leading-relaxed">
                {authMode === 'signup'
                  ? 'Register credentials directly onto your physical Android device to secure this bridge.'
                  : 'Authenticate to access your synchronized files.'}
              </p>

              <form onSubmit={handleAuth} className="space-y-4">
                <div className="form-control">
                  <input
                    type="text"
                    required
                    value={authUsername}
                    onChange={e => setAuthUsername(e.target.value)}
                    autoComplete="username"
                  />
                  <label>
                    {"Username".split('').map((char, index) => (
                      <span key={index} style={{ transitionDelay: `${index * 30}ms` }}>{char}</span>
                    ))}
                  </label>
                </div>

                <div className="form-control">
                  <input
                    type="password"
                    required
                    value={authPassword}
                    onChange={e => setAuthPassword(e.target.value)}
                    autoComplete="current-password"
                  />
                  <label>
                    {(authMode === 'signup' ? "Create Passkey" : "Node Passkey").split('').map((char, index) => (
                      <span key={index} style={{ transitionDelay: `${index * 30}ms` }}>{char}</span>
                    ))}
                  </label>
                </div>

                {authError && <div className="text-red-400 text-xs font-medium text-center bg-red-500/10 py-2 rounded-lg">{authError}</div>}

                <button type="submit" className="w-full launch-node-btn mt-6">
                  <Cloud className="w-5 h-5" />
                  <span>{authMode === 'signup' ? 'Secure Node Bridge' : 'Unlock Node Bridge'}</span>
                </button>
              </form>
            </div>
          </motion.div>
        )}

        {loadPhase === 'console' && (
          <div className="app-shell">
      {/* ═══════════ TOPBAR — spans full width ═══════════ */}
      <header className="topbar">
        <div className="topbar-logo-section">
          <button className="mobile-menu-btn md:hidden" onClick={() => setIsMobileMenuOpen(!isMobileMenuOpen)}>
            <Menu className="w-5 h-5" />
          </button>
          <button className="mobile-menu-btn hidden md:flex" onClick={() => {
            const panel = sidebarPanelRef.current;
            if (panel) {
              if (panel.isExpanded()) panel.collapse();
              else panel.expand();
            }
          }}>
            <Menu className="w-5 h-5" />
          </button>
          <div className="topbar-logo">
            <Cloud className="w-[18px] h-[18px] text-white" />
          </div>
          <span style={{ fontSize: "15px", fontWeight: 600, color: "#E2E5F0" }}>
            Easy Storage
          </span>
        </div>

        <div className="topbar-search-section">
          <div style={{ position: "relative", width: "100%", maxWidth: "400px" }}>
            <Search
              style={{
                position: "absolute",
                left: "10px",
                top: "50%",
                transform: "translateY(-50%)",
                color: "#7A8099",
                width: "16px",
                height: "16px",
              }}
            />
            <input className="topbar-search-input" placeholder="Search files..." value={searchQuery} onChange={(e) => setSearchQuery(e.target.value)} />
          </div>
        </div>

        <div className="topbar-actions-section">
          <div className={`node-status-indicator ${nodeStatus.className}`}>
            <span className="status-dot" />
            <span>{nodeStatus.label}</span>
          </div>
          <button className="topbar-icon-btn" onClick={() => setTheme(theme === "dark" ? "light" : "dark")}>
            {theme === "dark" ? <Sun className="w-[18px] h-[18px]" /> : <Moon className="w-[18px] h-[18px]" />}
          </button>
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <div className="topbar-avatar">
                <User className="w-[18px] h-[18px]" />
              </div>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="bg-[#111827] border-[#1F2937] text-[#E5E7EB] w-48">
              <div className="px-3 py-2 text-xs text-[#9CA3AF] font-mono border-b border-[#1F2937] mb-1">{"Admin Session"}</div>
              <DropdownMenuItem className="gap-2 text-[#EF4444]" onClick={handleLogout}>
                <Trash2 className="w-4 h-4" /> Disconnect
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </header>

        {/* ═══════════ MOBILE SIDEBAR DRAWER ═══════════ */}
        <AnimatePresence>
          {isMobileMenuOpen && (
            <>
              <motion.div
                className="mobile-menu-overlay"
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                onClick={() => setIsMobileMenuOpen(false)}
              />
              <motion.div
                className="mobile-menu-drawer"
                initial={{ x: -280 }}
                animate={{ x: 0 }}
                exit={{ x: -280 }}
                transition={{ type: "spring", damping: 25, stiffness: 300 }}
              >
                <SidebarContent />
              </motion.div>
            </>
          )}
        </AnimatePresence>

        <div className="console-layout" style={{ width: "100%", height: "100%", display: "flex", overflow: "hidden" }}>
          <PanelGroup direction="horizontal" autoSaveId="console-panels">
            {/* ═══════════ LEFT SIDEBAR — resizable ═══════════ */}
            <Panel ref={sidebarPanelRef} collapsible defaultSize={20} minSize={15} maxSize={30} className="hidden md:block">
              <aside className="sidebar" style={{ width: '100%', height: '100%', borderRight: 'none' }}>
                <SidebarContent />
              </aside>
            </Panel>
            
            <PanelResizeHandle className="w-1 bg-transparent hover:bg-[#374151] active:bg-[#3B82F6] transition-colors cursor-col-resize hidden md:block" />

            {/* ═══════════ CENTER FILE PANEL — resizable ═══════════ */}
            <Panel defaultSize={60} minSize={40}>
          <main
            className="file-panel"
            onDragOver={(e) => {
              e.preventDefault();
              if (userRole !== 'viewer') {
                setIsDragging(true);
                e.dataTransfer.dropEffect = "copy";
              }
            }}
            onDragLeave={(e) => {
              e.preventDefault();
              setIsDragging(false);
            }}
            onDrop={async (e) => {
              e.preventDefault();
              setIsDragging(false);
              if (e.dataTransfer.items) {
                const items = Array.from(e.dataTransfer.items);
                const allFiles: File[] = [];
                for (let i = 0; i < items.length; i++) {
                  const item = items[i].webkitGetAsEntry();
                  if (item) {
                    const files = await traverseFileTree(item);
                    allFiles.push(...files);
                  }
                }
                if (allFiles.length > 0) processFiles(allFiles);
              } else if (e.dataTransfer.files?.length) {
                processFiles(Array.from(e.dataTransfer.files));
              }
            }}
            style={{ position: "relative" }}
          >
            {/* Drag overlay */}
            <AnimatePresence>
              {isDragging && (
                <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} className="drag-overlay">
                  <div style={{ width: 56, height: 56, background: "rgba(37,99,235,0.15)", borderRadius: "50%", display: "flex", alignItems: "center", justifyContent: "center", marginBottom: 16 }}>
                    <Upload className="w-7 h-7 text-[#2563EB]" style={{ animation: "bounce 1s infinite" }} />
                  </div>
                  <h2 style={{ fontSize: 22, fontWeight: 700, color: "white" }}>Drop files here</h2>
                  <p style={{ fontSize: 13, color: "#7C8798", marginTop: 6 }}>Upload to {currentPath ? `/${currentPath}` : "Drive root"}</p>
                </motion.div>
              )}
            </AnimatePresence>

            <AnimatePresence>
              {isNodeOffline && (


              <motion.div
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                className="offline-overlay"
                style={{
                  position: "absolute",
                  inset: 0,
                  background: "rgba(11, 18, 32, 0.95)",
                  backdropFilter: "blur(12px)",
                  display: "flex",
                  flexDirection: "column",
                  alignItems: "center",
                  justifyContent: "center",
                  zIndex: 40
                }}
              >
                <div style={{ position: "relative", marginBottom: 32 }}>
                  <div className="absolute inset-0 bg-emerald-500/20 blur-3xl rounded-full scale-150 animate-pulse" />
                  <div style={{
                    width: 100,
                    height: 100,
                    background: "rgba(16, 185, 129, 0.05)",
                    border: "1px solid rgba(16, 185, 129, 0.2)",
                    borderRadius: "24px",
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                    position: "relative",
                    transform: "rotate(-5deg)"
                  }}>
                    <Cloud className="w-12 h-12 text-emerald-500/40" />
                    <div className="absolute top-2 right-2 flex gap-1">
                      <div className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-ping" />
                      <div className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                    </div>
                  </div>
                </div>

                <div style={{ textAlign: "center", maxWidth: 400 }}>
                  <h2 style={{
                    fontSize: 28,
                    fontWeight: 800,
                    color: "white",
                    marginBottom: 12,
                    letterSpacing: "-0.02em",
                    fontFamily: "Inter, sans-serif"
                  }}>
                    AWAITING SECURE UPLINK
                  </h2>
                  <p style={{
                    fontSize: 14,
                    color: "#94A3B8",
                    lineHeight: 1.6,
                    marginBottom: 32,
                    fontFamily: "Inter, sans-serif"
                  }}>
                    The encrypted bridge to node <span className="text-emerald-400 font-mono font-bold">{shareCode}</span> is currently in standby.
                    Launch the <span className="text-white font-semibold">Easy Storage</span> app on your mobile device to establish a direct connection.
                  </p>
                </div>

                <div style={{ display: "flex", gap: 12 }}>
                  <button
                    className="launch-node-btn"
                    onClick={() => refreshNodeStatus()}
                    style={{ background: "#10B981", boxShadow: "0 0 20px rgba(16, 185, 129, 0.2)" }}
                  >
                    <RefreshCw className={`w-4 h-4 ${isRefreshing ? "animate-spin" : ""}`} />
                    <span>Establish Handshake</span>
                  </button>
                  <button
                    className="topbar-icon-btn"
                    onClick={() => window.open(getRelayUrl(), '_blank')}
                    style={{ border: "1px solid #1E293B", background: "#1E293B/50" }}
                  >
                    <Info className="w-4 h-4" />
                  </button>
                </div>

                <div style={{
                  marginTop: 40,
                  display: "flex",
                  alignItems: "center",
                  gap: 12,
                  padding: "8px 16px",
                  background: "rgba(16, 185, 129, 0.05)",
                  border: "1px solid rgba(16, 185, 129, 0.1)",
                  borderRadius: "12px"
                }}>
                  <div className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                  <span style={{
                    fontSize: 10,
                    color: "#10B981",
                    textTransform: "uppercase",
                    letterSpacing: "0.1em",
                    fontWeight: 700
                  }}>
                    Relay Protocol: {getRelayUrl()}
                  </span>
                </div>
              </motion.div>
            )}
          </AnimatePresence>

          {/* File panel header — compact */}
          <div
            style={{
              padding: "0 20px",
              height: "52px",
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              borderBottom: "1px solid #1C2035",
              flexShrink: 0,
            }}
          >
            <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
              <div style={{ display: "flex", alignItems: "center", gap: "8px" }}>
                {currentPath && (
                  <button onClick={navigateUp} style={{ background: "none", border: "none", color: "#7C8798", cursor: "pointer", padding: 4, borderRadius: 4, display: "flex" }}>
                    <ChevronUp className="w-4 h-4" />
                  </button>
                )}
                <h2 style={{ fontSize: "18px", fontWeight: 600, color: "#E2E5F0", fontFamily: "Inter, sans-serif" }}>{activeTab}</h2>
              </div>
              <span
                style={{
                  fontSize: "11px",
                  padding: "2px 8px",
                  background: "#141720",
                  border: "1px solid #1C2035",
                  borderRadius: "12px",
                  color: "#7A8099",
                  fontFamily: "JetBrains Mono, monospace",
                }}
              >
                {files.length} items
              </span>
            </div>
            <div style={{ display: "flex", alignItems: "center", gap: "8px" }}>
              <div className="view-toggle-group">
                <button className={`view-toggle-btn ${viewMode === "list" ? "active" : ""}`} onClick={() => setViewMode("list")}>
                  <List className="w-[14px] h-[14px]" />
                </button>
                <button className={`view-toggle-btn ${viewMode === "grid" ? "active" : ""}`} onClick={() => setViewMode("grid")}>
                  <LayoutGrid className="w-[14px] h-[14px]" />
                </button>
              </div>
              <button
                className="topbar-icon-btn"
                onClick={() => loadFiles(currentPath)}
                disabled={isRefreshing || isNodeOffline}
                style={{ width: "32px", height: "32px", border: "1px solid #1C2035", background: "#161B26", borderRadius: "8px" }}
              >
                <RefreshCw className={`w-3.5 h-3.5 ${isRefreshing ? "animate-spin" : ""}`} />
              </button>
            </div>
          </div>

          {/* Error message */}
          {filesError && <div style={{ margin: "8px 16px", padding: "10px 14px", borderRadius: 8, background: "rgba(239,68,68,0.08)", border: "1px solid rgba(239,68,68,0.2)", fontSize: 13, color: "#f87171" }}>{filesError}</div>}

          {/* File content area */}
          <div className="file-table-body-wrap">
            {isRefreshing && files.length === 0 ? (
              <div style={{ padding: 20, display: "flex", flexDirection: "column", gap: 8 }}>
                {[1, 2, 3, 4, 5].map((i) => (
                  <div key={i} className="skeleton-row" />
                ))}
              </div>
            ) : filteredAndSortedFiles.length === 0 && !isRefreshing ? (
              searchQuery ? (
                <EmptySearchState query={searchQuery} />
              ) : (
                <EmptyFolderState onUpload={userRole !== 'viewer' ? () => fileInputRef.current?.click() : undefined} />
              )
            ) : viewMode === "list" ? (
              <table className="file-table">
                <thead>
                  <tr style={{ borderBottom: "1px solid #1C2035" }}>
                    <th
                      className="col-name"
                      style={{ textAlign: "left", fontSize: "11px", letterSpacing: "0.12em", color: "#3A3F58", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
                      onClick={() => toggleSort("name")}
                    >
                      <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                        <input
                          type="checkbox"
                          className="h-3 w-3 rounded border-[#374151] bg-[#0B1220]"
                          checked={selectedFiles.size > 0 && filteredAndSortedFiles.every(f => selectedFiles.has(f.id))}
                          onChange={(e) => {
                            if (e.target.checked) {
                              setSelectedFiles(new Set(filteredAndSortedFiles.map(f => f.id)));
                            } else {
                              clearSelection();
                            }
                          }}
                          onClick={(e) => e.stopPropagation()}
                        />
                        NAME {sortField === "name" && (sortDirection === "asc" ? "↑" : "↓")}
                      </div>
                    </th>
                    <th
                      className="col-size"
                      style={{ fontSize: "11px", letterSpacing: "0.12em", color: "#3A3F58", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
                      onClick={() => toggleSort("size")}
                    >
                      SIZE {sortField === "size" && (sortDirection === "asc" ? "↑" : "↓")}
                    </th>
                    <th
                      className="col-modified"
                      style={{ fontSize: "11px", letterSpacing: "0.12em", color: "#3A3F58", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
                      onClick={() => toggleSort("lastModified")}
                    >
                      MODIFIED {sortField === "lastModified" && (sortDirection === "asc" ? "↑" : "↓")}
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {filteredAndSortedFiles.map((file, index) => {
                    const category = getFileBadgeCategory(file);
                    const isPreviewable = ['image', 'video', 'pdf'].includes(category);

                    return (
                      <tr
                        key={file.id}
                        className={`file-row ${selectedFile?.id === file.id ? "selected" : ""} ${selectedFiles.has(file.id) ? "selected-bulk" : ""} ${isPreviewable ? "cursor-zoom-in" : ""}`}
                        onClick={(e) => {
                          if (e.ctrlKey || e.metaKey) {
                            toggleSelection(e, file.id, index);
                          } else if (file.isDirectory) {
                            navigateTo(file.path);
                          } else {
                            setSelectedFile(file);
                          }
                        }}
                        onDoubleClick={() => {
                          if (file.isDirectory) navigateTo(file.path);
                          else setSelectedFile(file);
                        }}
                      >
                        <td className="col-name">
                          <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
                            <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                              <input
                                type="checkbox"
                                className="h-3 w-3 rounded border-[#374151] bg-[#0B1220]"
                                checked={selectedFiles.has(file.id)}
                                onChange={(e) => {
                                  const fakeEvent = {
                                    stopPropagation: () => {},
                                    shiftKey: false,
                                    ctrlKey: false,
                                    metaKey: false,
                                  } as any;
                                  toggleSelection(fakeEvent, file.id, index);
                                }}
                                onClick={(e) => e.stopPropagation()}
                              />
                              <div className={`file-icon-wrap ${file.isDirectory ? "folder-icon" : ""}`}>
                                {file.isDirectory ? <AnimatedFolder size="small" /> : getFileIcon(file.name, file.isDirectory, "w-4 h-4")}
                              </div>
                            </div>
                            <span style={{ fontSize: "13px", color: "#E2E5F0", flex: 1 }}>{file.name}</span>
                            <span className={`file-type-badge ${getFileBadgeCategory(file)}`}>{getFileKindLabel(file)}</span>
                            <div className="row-actions">
                              <button
                                className="p-1 rounded hover:bg-[#1F2937] transition-colors"
                                title={file.isDirectory ? "Download folder as ZIP" : "Download file"}
                                onClick={(e: React.MouseEvent) => {
                                  e.stopPropagation();
                                  handleDownload(file);
                                }}
                              >
                                <Download className="w-3.5 h-3.5 text-[#60A5FA]" />
                              </button>
                              <button
                                className="p-1 rounded hover:bg-[#1F2937] transition-colors"
                                title={file.isDirectory ? "Delete folder" : "Delete file"}
                                onClick={(e: React.MouseEvent) => {
                                  e.stopPropagation();
                                  setDeleteCandidate(file);
                                }}
                              >
                                <Trash2 className="w-3.5 h-3.5 text-[#EF4444]" />
                              </button>
                            </div>

                            {/* Per-row action menu */}
                            <DropdownMenu>
                              <DropdownMenuTrigger asChild onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                                <button className="p-1 rounded hover:bg-[#1F2937] transition-colors" style={{ marginLeft: 4 }}>
                                  <MoreVertical className="w-3.5 h-3.5 text-[#6B7280]" />
                                </button>
                              </DropdownMenuTrigger>
                              <DropdownMenuContent align="end" className="bg-[#111827] border-[#1F2937] text-[#E5E7EB] w-52" onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                                <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); setSelectedFile(file); }}>
                                  <Eye className="w-3.5 h-3.5" /> Preview
                                </DropdownMenuItem>
                                {/* Download */}
                                <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); handleDownload(file); }}>
                                  <Download className="w-3.5 h-3.5" /> {file.isDirectory ? "Download as ZIP" : "Download"}
                                </DropdownMenuItem>

                                {userRole !== 'viewer' && (
                                  <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); handleRename(file); }}>
                                    <FileEdit className="w-3.5 h-3.5" /> Rename
                                  </DropdownMenuItem>
                                )}

                                {(userRole === 'manager' || userRole === 'admin') && (
                                  <>
                                    <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => {
                                      e.stopPropagation();
                                      const dest = prompt("Enter destination folder path (e.g. Documents):");
                                      if (dest !== null) {
                                        setSelectedFiles(new Set([file.id]));
                                        handleBulkAction('move', dest);
                                      }
                                    }}>
                                      <Move className="w-3.5 h-3.5" /> Move
                                    </DropdownMenuItem>

                                    <DropdownMenuSeparator className="bg-[#1F2937]" />

                                    {/* Delete */}
                                    <DropdownMenuItem
                                      className="gap-2 text-xs text-[#EF4444]"
                                      onClick={(e: React.MouseEvent) => {
                                        e.stopPropagation();
                                        setDeleteCandidate(file);
                                      }}
                                    >
                                      {file.isDirectory ? <FolderX className="w-3.5 h-3.5" /> : <Trash2 className="w-3.5 h-3.5" />}
                                      {file.isDirectory ? "Delete Folder" : "Delete"}
                                    </DropdownMenuItem>
                                  </>
                                )}
                              </DropdownMenuContent>
                            </DropdownMenu>
                          </div>
                        </td>
                        <td className="col-size">{file.isDirectory ? "—" : formatSize(file.size)}</td>
                        <td className="col-modified">{formatDate(file.lastModified)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            ) : (
              <div className="file-grid">
                {filteredAndSortedFiles.map((file, index) => (
                  <div
                    key={file.id}
                    className={`file-grid-item ${selectedFile?.id === file.id ? "selected" : ""} ${selectedFiles.has(file.id) ? "selected-bulk" : ""}`}
                    onClick={(e) => {
                      if (e.ctrlKey || e.metaKey) {
                        toggleSelection(e, file.id, index);
                      } else if (file.isDirectory) {
                        navigateTo(file.path);
                      } else {
                        setSelectedFile(file);
                      }
                    }}
                  >
                    <div style={{ position: "absolute", top: 8, right: 8, zIndex: 10 }}>
                      <input
                        type="checkbox"
                        className="h-3 w-3 rounded border-[#374151] bg-[#0B1220]"
                        checked={selectedFiles.has(file.id)}
                        onChange={(e) => {
                          const fakeEvent = {
                            stopPropagation: () => {},
                            shiftKey: false,
                            ctrlKey: false,
                            metaKey: false,
                          } as any;
                          toggleSelection(fakeEvent, file.id, index);
                        }}
                        onClick={(e) => e.stopPropagation()}
                      />
                    </div>
                    <div className="file-grid-icon">
                      {file.isDirectory ? <AnimatedFolder size="large" /> : getFileIcon(file.name, file.isDirectory, "w-6 h-6")}
                    </div>
                    <span className="file-grid-name">{file.name}</span>
                    <span className="file-grid-meta">{formatSize(file.size)}</span>
                  </div>
                ))}
              </div>
            )}
          </div>

          {/* Floating Bulk Actions Bar */}
          <AnimatePresence>
            {selectedFiles.size > 0 && (
              <motion.div initial={{ opacity: 0, y: 50, scale: 0.95 }} animate={{ opacity: 1, y: 0, scale: 1 }} exit={{ opacity: 0, y: 50, scale: 0.95 }} className="bulk-bar" onClick={(e) => e.stopPropagation()}>
                <div style={{ display: "flex", alignItems: "center", gap: 8, paddingRight: 8, borderRight: "1px solid #374151" }}>
                  <div
                    style={{
                      width: 24,
                      height: 24,
                      borderRadius: "50%",
                      background: "#2563EB",
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "center",
                      fontSize: 11,
                      fontWeight: 700,
                      color: "white",
                    }}
                  >
                    {selectedFiles.size}
                  </div>
                  <span style={{ fontSize: 13, fontWeight: 500, color: "white" }}>{selectedFiles.size === 1 ? "item" : "items"}</span>
                </div>
                <div style={{ display: "flex", gap: 4 }}>
                  <Button variant="ghost" className="h-9 hover:bg-[#374151] hover:text-white text-[#E5E7EB]" onClick={handleBulkDownload}>
                    <Download className="w-4 h-4 mr-2" /> Download
                  </Button>
                  {(userRole === 'manager' || userRole === 'admin') && (
                    <Button variant="ghost" className="h-9 hover:bg-[#374151] hover:text-white text-[#E5E7EB]" onClick={handleBulkMove}>
                      <Move className="w-4 h-4 mr-2" /> Move
                    </Button>
                  )}
                  {(userRole === 'manager' || userRole === 'admin') && (
                    <Button variant="ghost" className="h-9 hover:bg-red-500/20 hover:text-red-400 text-red-500" onClick={handleBulkDelete}>
                      <Trash2 className="w-4 h-4 mr-2" /> Delete
                    </Button>
                  )}
                </div>
                <Button variant="ghost" size="icon" className="h-9 w-9 hover:bg-[#374151] text-[#9CA3AF]" onClick={clearSelection}>
                  <X className="w-4 h-4" />
                </Button>
              </motion.div>
            )}
          </AnimatePresence>
          </main>
            </Panel>

            <PanelResizeHandle className="w-1 bg-transparent hover:bg-[#374151] active:bg-[#3B82F6] transition-colors cursor-col-resize hidden md:block" />

            {/* ═══════════ RIGHT PREVIEW PANEL — resizable ═══════════ */}
            <Panel defaultSize={20} minSize={15} maxSize={35} className="hidden md:block">
              <aside className="preview-panel" style={{ width: '100%', height: '100%', borderLeft: 'none' }}>
          <PreviewModal
            selectedFile={selectedFile}
            currentPath={currentPath}
            apiFetch={apiFetch}
            onClose={() => setSelectedFile(null)}
            onRename={setRenameCandidate}
            onShare={() => setShowShareModal(true)}
            onMove={(file) => {
              const dest = prompt("Enter destination folder path (e.g. Documents):");
              if (dest !== null) {
                setSelectedFiles(new Set([file.id]));
                handleBulkAction('move', dest);
              }
            }}
            onDelete={(file) => setDeleteCandidate(file)}
            formatSize={formatSize}
            formatDate={formatDate}
            getFileIcon={getFileIcon}
            connectionMode={p2pState === 'fallback' ? 'relay' : isLocalSession ? 'local' : 'p2p'}
            getAuthenticatedUrl={getAuthenticatedUrl}
            userRole={userRole}
            getP2pBlob={async (path, fileName) => {
              if (webrtc.transport) {
                return await webrtc.transport.downloadFile(path, fileName, () => {}, true);
              }
              return null;
            }}
          />
              </aside>
            </Panel>
          </PanelGroup>

          {/* Mobile Preview Overlay */}
          <AnimatePresence>
            {selectedFile && (
              <motion.div
                initial={{ opacity: 0, y: '100%' }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: '100%' }}
                transition={{ type: 'spring', damping: 25, stiffness: 200 }}
                className="fixed inset-0 z-50 bg-[#0B1220] md:hidden"
              >
                <PreviewModal
                  selectedFile={selectedFile}
                  currentPath={currentPath}
                  apiFetch={apiFetch}
                  onClose={() => setSelectedFile(null)}
                  onRename={setRenameCandidate}
                  onShare={() => setShowShareModal(true)}
                  onMove={(file) => {
                    const dest = prompt("Enter destination folder path (e.g. Documents):");
                    if (dest !== null) {
                      setSelectedFiles(new Set([file.id]));
                      handleBulkAction('move', dest);
                    }
                  }}
                  onDelete={(file) => setDeleteCandidate(file)}
                  formatSize={formatSize}
                  formatDate={formatDate}
                  getFileIcon={getFileIcon}
                  connectionMode={p2pState === 'fallback' ? 'relay' : isLocalSession ? 'local' : 'p2p'}
                  getAuthenticatedUrl={getAuthenticatedUrl}
                  userRole={userRole}
                  getP2pBlob={async (path, fileName) => {
                    if (webrtc.transport) {
                      return await webrtc.transport.downloadFile(path, fileName, () => {}, true);
                    }
                    return null;
                  }}
                />
              </motion.div>
            )}
          </AnimatePresence>
        </div>
    </div>
  )}
</AnimatePresence>

      {/* Overlays */}

      <AnimatePresence>
        {(isUploading || uploadStatus !== "idle") && (
          <motion.div initial={{ opacity: 0, y: 100 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 100 }} className={`upload-toast ${uploadStatus}`}>
            <div
              style={{
                width: 36,
                height: 36,
                borderRadius: 8,
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
                flexShrink: 0,
                background: uploadStatus === "success" ? "rgba(16,185,129,0.1)" : uploadStatus === "error" ? "rgba(239,68,68,0.1)" : "rgba(37,99,235,0.1)",
              }}
            >
              {uploadStatus === "success" ? (
                <Check className="w-5 h-5 text-[#10B981]" />
              ) : uploadStatus === "error" ? (
                <AlertCircle className="w-5 h-5 text-[#EF4444]" />
              ) : (
                <Upload className="w-5 h-5 text-[#2563EB]" style={{ animation: "bounce 1s infinite" }} />
              )}
            </div>
            <div style={{ flex: 1 }}>
              <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 6 }}>
                <span style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.08em", color: "white" }}>
                  {uploadStatus === "uploading" ? "Uploading..." : 
                   uploadStatus === "finalizing" ? "Finalizing..." :
                   uploadStatus === "extracting" ? "Extracting..." :
                   uploadStatus === "success" ? "Complete" : 
                   uploadStatus === "error" ? "Failed" : 
                   uploadStatus === "partial" ? "Partial" : "Idle"}
                </span>
                <span style={{ fontSize: 10, fontFamily: "monospace", fontWeight: 700, color: "white" }}>
                  {uploadStatus === 'extracting' ? '...' : `${uploadProgress}%`}
                </span>
              </div>
              <Progress value={uploadProgress} className={`h-1 bg-[#0B1220] ${uploadStatus === "success" ? "[&>div]:bg-[#10B981]" : uploadStatus === "error" ? "[&>div]:bg-[#EF4444]" : "[&>div]:bg-[#2563EB]"}`} />
              {uploadStatus === "success" && (
                <button onClick={() => setUploadStatus("idle")} style={{ fontSize: 10, color: "#7C8798", marginTop: 6, background: "none", border: "none", cursor: "pointer", textDecoration: "underline" }}>
                  Dismiss
                </button>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      <AnimatePresence>
        {bulkAction && (
          <BulkActionModal
            action={bulkAction.type}
            items={bulkAction.items}
            onCancel={() => setBulkAction(null)}
            onConfirm={(dest) => {
              handleBulkAction(bulkAction.type, dest || "");
              setBulkAction(null);
            }}
          />
        )}
      </AnimatePresence>

      <AnimatePresence>
        {deleteCandidate && (
          <DeleteConfirmModal
            file={deleteCandidate}
            onCancel={() => setDeleteCandidate(null)}
            onConfirm={async () => {
              const file = deleteCandidate;
              setDeleteCandidate(null);
              if (!file) return;
              await handleDelete(file);
            }}
            skipConfirm={skipDeleteConfirm}
            setSkipConfirm={setSkipDeleteConfirm}
          />
        )}
      </AnimatePresence>

      <AnimatePresence>
        {showShareModal && (
          <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm">
            <motion.div initial={{ opacity: 0, scale: 0.95 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0, scale: 0.95 }}>
              <Card className="w-full max-w-sm bg-[#111827] border-[#374151] p-6 shadow-2xl">
                <h3 className="text-xl font-bold text-white mb-2">Share Link</h3>
                <p className="text-xs text-[#9CA3AF] mb-6">Configure access controls for this link.</p>
                <div className="space-y-4 mb-6">
                  <div className="flex items-center justify-between">
                    <span className="text-sm font-medium text-white">Read-Only</span>
                    <button
                      onClick={() => setShareConfig({ ...shareConfig, readOnly: !shareConfig.readOnly })}
                      className={`w-10 h-6 rounded-full transition-colors ${shareConfig.readOnly ? "bg-[#2563EB]" : "bg-[#374151]"} relative`}
                    >
                      <span className={`absolute top-1 w-4 h-4 bg-white rounded-full transition-all ${shareConfig.readOnly ? "left-5" : "left-1"}`} />
                    </button>
                  </div>
                  <div className="flex items-center justify-between">
                    <span className="text-sm font-medium text-white">Link Expiry</span>
                    <select
                      value={shareConfig.expiry}
                      onChange={(e) => setShareConfig({ ...shareConfig, expiry: e.target.value })}
                      className="bg-[#0B1220] border border-[#374151] rounded-lg text-sm text-white px-3 py-1.5 outline-none"
                    >
                      <option value="1h">1 Hour</option>
                      <option value="24h">24 Hours</option>
                      <option value="7d">7 Days</option>
                      <option value="never">Never</option>
                    </select>
                  </div>
                </div>
                <div className="flex justify-end gap-3 mt-2">
                  <Button variant="ghost" className="text-gray-400 hover:text-white" onClick={() => setShowShareModal(false)}>
                    Cancel
                  </Button>
                  <Button
                    className="bg-blue-600 hover:bg-blue-700 text-white"
                    onClick={() => {
                      setShowShareModal(false);
                      toast.success("Share link copied!");
                    }}
                  >
                    Copy Link
                  </Button>
                </div>
              </Card>
            </motion.div>
          </div>
        )}
      </AnimatePresence>



      <svg width="0" height="0" style={{ position: "absolute" }}>
        <defs>
          <clipPath id="squircleClip" clipPathUnits="objectBoundingBox">
            <path d="M 0,0.5 C 0,0 0,0 0.5,0 S 1,0 1,0.5 1,1 0.5,1 0,1 0,0.5"></path>
          </clipPath>
        </defs>
      </svg>
    </div>
  );
}
