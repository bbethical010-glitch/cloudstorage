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
import { ServerCrash, ShieldAlert } from "lucide-react";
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
import { fetchJson, ApiError } from "../../lib/apiUtils";
import { useFileBrowser } from "../../hooks/console/useFileBrowser";
import { useFileActions } from "../../hooks/console/useFileActions";
import { useNodeStatus } from "../../hooks/console/useNodeStatus";
import { useUIStore } from "../../stores/useUIStore";
import { useAuthStore } from "../../stores/useAuthStore";
import { useUploadStore } from "../../stores/useUploadStore";
import { useWebRTCStore } from "../../stores/useWebRTCStore";
import { useFileStore } from "../../stores/useFileStore";
import { normalizeVaultRole, useVaultPermissions } from "../../hooks/useVaultPermissions";
import { DeleteConfirmModal, BulkActionModal } from "./console/ConsoleModals";
import { TopBar } from "./layout/TopBar";
import { SideNav } from "./layout/SideNav";
import { AnimatedFolder, SquareLoader } from "../shared/UIUtils";
import { FileTable } from "./console/FileTable";
import { FileGrid } from "./console/FileGrid";
import { Skeleton } from "../ui/skeleton";
import { FileNode } from "./console/types";
import "../../../styles/console.css";
import "../../../styles/animated-inputs.css";
import "./animated-folder.css";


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

export function WebConsole() {
  const activeTab = useUIStore(state => state.activeTab);
  const setActiveTab = useUIStore(state => state.setActiveTab);
  const viewMode = useUIStore(state => state.viewMode);
  const setViewMode = useUIStore(state => state.setViewMode);
  const isMobileMenuOpen = useUIStore(state => state.isMobileMenuOpen);
  const setIsMobileMenuOpen = useUIStore(state => state.setMobileMenuOpen);

  const {
    isUploading,
    uploadStatus,
    uploadProgress,
    folderProgress,
    setUploadStatus,
    setUploadProgress,
    setFolderProgress,
    setIsUploading,
    startUpload,
    finishUpload,
  } = useUploadStore();

  const [isDragging, setIsDragging] = useState(false);
  const [isNodeOffline, setIsNodeOffline] = useState(false);
  const [isRelayWakingUp, setIsRelayWakingUp] = useState(false);
  const [showShareModal, setShowShareModal] = useState(false);
  const [shareConfig, setShareConfig] = useState({ expiry: '24h', readOnly: true });
  const sidebarPanelRef = useRef<ImperativePanelHandle>(null);
  const [terminalLogs, setTerminalLogs] = useState<{ id: string; msg: string; type: 'sys' | 'net' | 'io'; timestamp: string }[]>([]);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const folderInputRef = useRef<HTMLInputElement>(null);

  type LoadPhase = 'intro' | 'password' | 'invite' | 'console';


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
    const pattern = /(?:node|console|admin|viewer|manager|contributor|owner)\/([A-Z0-9]{5,20})/i;
    const pathMatch = path.match(pattern);
    const hashMatch = hashStr.match(pattern);

    if (hashMatch) return hashMatch[1].toUpperCase();
    if (pathMatch) return pathMatch[1].toUpperCase();

    return '';
  };

  const getBaseUrl = () => '';
  const getRelayUrl = () => window.location.origin;

  const shareCode = getShareCode();
  const { isOnline: isSignalingOnline, checkStatus: refreshNodeStatus, lastCheck, statusState } = useNodeStatus(shareCode);

  const isLocalSession = useMemo(() => {
    const host = window.location.hostname;
    return host === 'app.local.cloud' || host === 'localhost' || host === '127.0.0.1' || /^10\./.test(host) || /^172\.(1[6-9]|2[0-9]|3[0-1])\./.test(host) || /^192\.168\./.test(host);
  }, []);

  const {
    isAuthenticated,
    userRole,
    authMode,
    username: authUsername,
    setIsAuthenticated,
    setUserRole,
    setAuthMode,
    setUsername: setAuthUsername,
    logout: handleLogout,
  } = useAuthStore();
  const [authPassword, setAuthPassword] = useState('');
  const [authError, setAuthError] = useState('');
  const [inviteDisplayName, setInviteDisplayName] = useState('');
  const [inviteError, setInviteError] = useState('');
  const [inviteRolePreview, setInviteRolePreview] = useState('VIEWER');
  const [isFirstHandshake, setIsFirstHandshake] = useState(true);
  const [isCheckingAuth, setIsCheckingAuth] = useState(true);
  const authUsernameRef = useRef('');
  const authPasswordRef = useRef('');
  const relayAuthPromiseRef = useRef<Promise<string> | null>(null);
  const relayAuthNodeRef = useRef<string | null>(null);
  const theme = useUIStore(state => state.theme);
  const toggleTheme = useUIStore(state => state.toggleTheme);
  const permissions = useVaultPermissions();
  const currentRole = normalizeVaultRole(userRole || permissions.role);
  const inviteCode = useMemo(() => {
    const hashParams = new URLSearchParams(window.location.hash.includes('?') ? window.location.hash.split('?')[1] : '');
    return hashParams.get('invite') || new URLSearchParams(window.location.search).get('invite') || '';
  }, [location.search, location.hash]);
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

  const storeRole = useCallback((role?: string | null) => {
    const normalized = normalizeVaultRole(role || 'VIEWER');
    sessionStorage.setItem('node_vault_role', normalized);
    setUserRole(normalized);
    return normalized;
  }, [setUserRole]);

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

    // If no credentials but we have a token, use it directly instead of throwing
    if (!username || !password) {
      const fallbackToken = existingToken || localStorage.getItem('cloud_storage_token') || localStorage.getItem('cloud_storage_android_token');
      if (fallbackToken) {
        console.warn('[Relay] No stored credentials, using existing token for relay auth');
        sessionStorage.setItem('node_session_token', fallbackToken);
        relayAuthNodeRef.current = nodeId;
        return fallbackToken;
      }
      // Truly no credentials and no token — prompt re-login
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
      storeRole(data.role || response.headers.get('X-Vault-Role') || 'OWNER');
      return data.token;
    })().finally(() => {
      relayAuthPromiseRef.current = null;
    });

    return relayAuthPromiseRef.current;
  }, [storeRole]);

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

  // Handle session-expired event — prompt re-login instead of showing broken UI
  useEffect(() => {
    const handleSessionExpired = () => {
      console.warn('[Auth] Session expired, prompting re-login');
      setIsAuthenticated(false);
      setAuthMode('login');
      relayAuthNodeRef.current = null;
      sessionStorage.removeItem('node_session_token');
    };
    window.addEventListener('session-expired', handleSessionExpired);
    return () => window.removeEventListener('session-expired', handleSessionExpired);
  }, [setIsAuthenticated, setAuthMode]);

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

    const checkAuth = async (retryCount = 0) => {
      setIsCheckingAuth(true);
      try {
        if (inviteCode) {
          setIsAuthenticated(false);
          setAuthMode('none');
          try {
            const previewRes = await fetch(buildApiUrl(`/api/auth/invite/${encodeURIComponent(inviteCode)}`));
            const preview = await previewRes.json().catch(() => ({}));
            if (previewRes.ok) {
              setInviteRolePreview(normalizeVaultRole(preview.role));
            } else {
              setInviteError(preview.error === 'INVITE_EXPIRED' ? 'This invitation link has expired.' : 'This invitation link is invalid.');
            }
          } catch {
            setInviteError('Unable to load this invitation.');
          }
          return;
        }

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
                const fetchedRole = storeRole(roleData.role || verify.headers.get('X-Vault-Role') || 'OWNER');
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
        // Retry on 503 — two causes:
        //  1. Render free-tier cold start (relay sleeping): takes 30-60s to wake, need long retry window
        //  2. Android node offline: relay returns 503 node_offline
        // We can't distinguish them, so we retry for up to 60s before declaring offline.
        const isOfflineStatus = (e instanceof ApiError && (e.status === 503 || e.status === 502 || e.status === 504)) || 
                              (e instanceof Error && e.message === 'Failed to fetch');
        const MAX_RETRIES = 12; // 12 × 5s = 60s — enough for Render cold boot
        if (isOfflineStatus && retryCount < MAX_RETRIES) {
          const delayMs = Math.min(5000 * (retryCount + 1), 30000);
          console.warn(`[Auth] Node returned offline status, retrying in ${delayMs / 1000}s (attempt ${retryCount + 1}/${MAX_RETRIES})`);
          // After first failed attempt, show the "waking up" status bar
          if (retryCount === 0) setIsRelayWakingUp(true);
          await new Promise(r => setTimeout(r, delayMs));
          return checkAuth(retryCount + 1);
        }
        // Clear waking-up state regardless of outcome
        setIsRelayWakingUp(false);
        if (isOfflineStatus) {
          console.error("Auth check failed: Node is offline after all retries", e);
          setIsNodeOffline(true);
          // Keep whatever auth mode we were in, or switch to none so the offline overlay shows
          setAuthMode('none');
        } else {
          console.error("Auth check failed:", e);
          setIsAuthenticated(false);
          setAuthMode('login');
        }
      } finally {
        setIsCheckingAuth(false);
      }
    };
    void checkAuth();

    // Attach checkAuth to window so we can call it from the event listener
    (window as any)._triggerAuthCheck = checkAuth;
  }, [shareCode, buildApiUrl, getHeaders, inviteCode, location.pathname, navigate, storeRole]);

  // Re-check auth automatically when the node comes back online
  useEffect(() => {
    if (!isNodeOffline && !isAuthenticated && !isCheckingAuth) {
      if ((window as any)._triggerAuthCheck) {
         (window as any)._triggerAuthCheck();
      }
    }
  }, [isNodeOffline, isAuthenticated, isCheckingAuth]);

  const logActivity = useCallback((msg: string, type: 'sys' | 'net' | 'io' = 'sys') => {
    const id = Math.random().toString(36).substring(7);
    const timestamp = new Date().toLocaleTimeString([], { hour12: false, hour: '2-digit', minute: '2-digit', second: '2-digit' });
    setTerminalLogs(prev => [{ id, msg, type, timestamp }, ...prev].slice(0, 15));
  }, []);



  // SideNav extracted to layout/SideNav.tsx

  const { reconnect: p2pReconnect } = useWebRTC({
    relayUrl: getRelayUrl(),
    shareCode: shareCode,
    enabled: !!shareCode && !isLocalSession && statusState !== 'RELAY_DOWN' && statusState !== 'SESSION_EXPIRED' && statusState !== 'AUTH_FAILED',
  });

  const p2pState = useWebRTCStore(state => state.connectionState);
  const p2pTransport = useWebRTCStore(state => state.transport);
  const relayTransport = useWebRTCStore(state => state.relayTransport);
  const p2pReady = useWebRTCStore(state => state.isReady);
  const isDataChannelReady = useWebRTCStore(state => state.isDataChannelReady);

  useEffect(() => {
    // We are NOT offline if we are actively connecting or in fallback (Relay) mode
    const isConnecting = (p2pState === 'connecting' || p2pState === 'signaling' || p2pState === 'ice-gathering' || p2pState === 'dc-opening' || (p2pState === 'connected' && !isDataChannelReady));
    const isOnline = isLocalSession || (statusState === 'ONLINE' || statusState === 'CONNECTING') || (p2pState === 'connected' && isDataChannelReady) || isConnecting || p2pState === 'fallback';
    setIsNodeOffline(!isOnline);
  }, [isLocalSession, statusState, p2pState, isDataChannelReady]);

  // Toast for P2P -> Relay fallback
  useEffect(() => {
    if (p2pState === 'fallback') {
      toast.warning("P2P connection lost. Falling back to Relay mode.", {
        description: "Your session will continue over a secure relay tunnel.",
        duration: 5000,
      });
    }
  }, [p2pState]);

  const canUseNodeApi = (isLocalSession || (p2pState === 'connected' && isDataChannelReady) || p2pState === 'fallback') && !isNodeOffline;

  /**
   * Unified API fetch — uses P2P DataChannel when connected, falls back to relay.
   * This is the primary replacement for all fetch(getBaseUrl() + endpoint) calls.
   */
  const apiFetch = useCallback(async (endpoint: string, options: RequestInit = {}): Promise<Response | P2PResponse> => {
    const isCredentialAuthEndpoint = /^\/api\/auth\/(status|login|signup|verify|redeem-invite|invite\/[^/?#]+)(?:[/?#]|$)/.test(endpoint);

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

    let attempt = 0;
    const maxAttempts = 3;

    while (attempt < maxAttempts) {
      attempt++;
      try {
        if (p2pReady && isDataChannelReady && p2pTransport?.ready) {
          try {
            // Route through the P2P DataChannel — zero relay bandwidth
            const res = await p2pTransport.fetch(endpoint, {
              method: options.method || 'GET',
              headers: mergedHeaders,
              body: options.body as string | null,
            });
            if (res.status === 503 && attempt < maxAttempts) {
              await new Promise(r => setTimeout(r, 2000 * attempt));
              continue;
            }
            return res;
          } catch (p2pError) {
            console.warn('[apiFetch] P2P failed, falling back to relay:', p2pError);
            // Fall through to relay transport if P2P fails mid-request
          }
        }

        // NOTE: relayTransport (WebSocket /signal/{shareCode}) only handles WebRTC signaling
        // messages (type: "signal"). It does NOT proxy API requests — those must go via HTTP.
        // Intentionally skip relayTransport.fetch() here and fall through to the HTTP path.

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
            
            if (response.status === 503 && attempt < maxAttempts) {
              const delay503 = Math.min(5000 * attempt, 30000);
              console.log(`[apiFetch] HTTP 503 received, retrying in ${delay503 / 1000}s (${attempt}/${maxAttempts})...`);
              await new Promise(r => setTimeout(r, delay503));
              continue;
            }
            return response;
        } catch (error: any) {
            clearTimeout(timeoutId);
            if (error.name === 'AbortError') {
                throw new Error('Request timed out after 60 seconds');
            }
            throw error;
        }
      } catch (err) {
        if (attempt >= maxAttempts) throw err;
        console.warn(`[apiFetch] Network error, retrying (${attempt}/${maxAttempts})...`, err);
        await new Promise(r => setTimeout(r, 2000 * attempt));
      }
    }
    throw new Error('apiFetch failed after retries');
  }, [authenticateForRelay, buildApiUrl, getHeaders, isDataChannelReady, p2pReady, p2pState, p2pTransport, shareCode]);

  const files = useFileStore(state => state.files);
  const currentPath = useFileStore(state => state.currentPath);
  const searchQuery = useFileStore(state => state.searchQuery);
  const sortField = useFileStore(state => state.sortField);
  const sortDirection = useFileStore(state => state.sortDirection);
  const selectedFile = useFileStore(state => state.selectedFile);
  const setSelectedFile = useFileStore(state => state.setSelectedFile);
  const selectedFiles = useFileStore(state => state.selectedFiles);
  const lastSelectedIndex = useFileStore(state => state.lastSelectedIndex);

  const setFiles = useFileStore(state => state.setFiles);
  const setCurrentPath = useFileStore(state => state.setCurrentPath);
  const setSearchQuery = useFileStore(state => state.setSearchQuery);
  const setSort = useFileStore(state => state.setSort);
  const toggleSelection = useFileStore(state => state.toggleSelection);
  const selectAll = useFileStore(state => state.selectAll);
  const clearSelection = useFileStore(state => state.clearSelection);

  const toggleSort = useCallback((field: "name" | "size" | "lastModified" | "type") => {
    if (sortField === field) setSort(field, sortDirection === "asc" ? "desc" : "asc");
    else setSort(field, "asc");
  }, [sortField, sortDirection, setSort]);

  const navigateTo = useCallback((itemPath: string) => setCurrentPath(itemPath), [setCurrentPath]);
  const navigateUp = useCallback(() => {
    if (!currentPath || currentPath === "/") return;
    const segments = currentPath.split("/").filter(Boolean);
    segments.pop();
    setCurrentPath(segments.join("/") || "/");
  }, [currentPath, setCurrentPath]);

  const filteredAndSortedFiles = useMemo(() => 
    files
      .filter((f) => f.name.toLowerCase().includes(searchQuery.toLowerCase()))
      .sort((a, b) => {
        if (a.isDirectory && !b.isDirectory) return -1;
        if (!a.isDirectory && b.isDirectory) return 1;
        let val = 0;
        switch (sortField) {
          case "name": val = a.name.localeCompare(b.name); break;
          case "size": val = (a.size || 0) - (b.size || 0); break;
          case "lastModified": val = (a.lastModified || 0) - (b.lastModified || 0); break;
          case "type":
            const getExt = (n: string) => n.split(".").pop()?.toLowerCase() || "";
            val = getExt(a.name).localeCompare(getExt(b.name));
            break;
        }
        return sortDirection === "asc" ? val : -val;
      }), [files, searchQuery, sortDirection, sortField]);

  const {
    isRefreshing, storageStats, driveHealthStatus, driveHealthError,
    filesError, loadFiles, refreshFiles, loadStorageStats,
  } = useFileBrowser({
    activeTab, canUseNodeApi, apiFetch
  });

  // Bridge object for useFileActions — maps Zustand store values to the shape
  // that the hook's `webrtc` prop expects (isDataChannelReady, transport).
  const webrtc = useMemo(() => ({
    isDataChannelReady,
    transport: p2pTransport,
  }), [isDataChannelReady, p2pTransport]);

  const {
    deleteCandidate, setDeleteCandidate, renameCandidate, setRenameCandidate, isCreateFolderOpen,
    setIsCreateFolderOpen, bulkAction, setBulkAction, skipDeleteConfirm, setSkipDeleteConfirm,
    handleDelete, handleRename, handleCreateFolder, handleBulkAction, handleBulkDelete,
    handleBulkMove, handleFolderDownload, handleBulkDownload, handleDownload
  } = useFileActions({
    apiFetch, currentPath, refreshFiles, loadStorageStats,
    selectedFile, setSelectedFile,
    clearSelection, filteredAndSortedFiles, selectedFiles, webrtc, isLocalSession,
    getAuthenticatedUrl, buildApiUrl
  });

  useEffect(() => {
    localStorage.setItem('cloud_storage_skip_delete_confirm', String(skipDeleteConfirm));
  }, [skipDeleteConfirm]);

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement) {
        return;
      }
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'a') {
        e.preventDefault();
        selectAll();
      } else if (e.key === 'Escape') {
        clearSelection();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [selectAll, clearSelection]);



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
        label: "Platform Offline",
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
      label: "Platform Online",
      className: "is-online",
    };
  }, [isNodeOffline, p2pState]);

  const getFileIcon = (fileName: string, isDirectory: boolean, className = "w-4 h-4") => {
    if (isDirectory) return <Folder className={`${className} text-[var(--color-sky-crayon)] fill-[var(--color-sky-crayon)]/10`} />;
    const ext = fileName.split('.').pop()?.toLowerCase() || '';
    if (['png', 'jpg', 'jpeg', 'gif', 'svg'].includes(ext)) return <ImageIcon className={`${className} text-[var(--color-lilac-sketch)]`} />;
    if (['mp4', 'mov', 'avi'].includes(ext)) return <Film className={`${className} text-[var(--color-duck-bill-orange)]`} />;
    if (['mp3', 'wav'].includes(ext)) return <Music className={`${className} text-[var(--color-coral-sketch)]`} />;
    if (['zip', 'rar', 'tar', 'gz'].includes(ext)) return <Archive className={`${className} text-[var(--color-sky-crayon)]`} />;
    return <FileText className={`${className} text-[var(--muted-foreground)]`} />;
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


  const traverseFileTree = async (item: any, path: string = ''): Promise<File[]> => {
    return new Promise((resolve) => {
      if (item.isFile) {
        item.file((file: File) => {
          Object.defineProperty(file, 'webkitRelativePath', {
            value: path + file.name,
            writable: true
          });
          resolve([file]);
        }, (err: any) => {
          console.warn("Failed to read file entry:", path + item.name, err);
          resolve([]);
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
          }, (err: any) => {
            console.warn("Failed to read directory entry:", path + item.name, err);
            resolve([]);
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

    startUpload();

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
            setIsUploading(true); // Keep this for now as it's part of the broader status
            const p = total > 0 ? Math.round((sent / total) * 100) : 0;
            setUploadProgress(status === 'extracting' ? 99 : p);
          } else if (status === 'success') {
            finishUpload('success');
            setFolderProgress({ success: 1, uploading: 0, failed: 0, total: 1 });
            loadFiles(currentPath);
          } else if (status === 'error') {
            finishUpload('error');
            setFolderProgress({ success: 0, uploading: 0, failed: 1, total: 1 });
            if (errorMessage) toast.error(errorMessage);
          } else if (status === 'partial') {
            finishUpload('partial');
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
        storeRole(data.role || (res as Response).headers?.get?.('X-Vault-Role') || 'OWNER');
        relayAuthNodeRef.current = shareCode || relayAuthNodeRef.current;
        setIsAuthenticated(true);
        setAuthMode('none');
        try {
          const roleRes = await apiFetch('/api/auth/me');
          if (roleRes.ok) {
            const roleData = await roleRes.json();
            storeRole(roleData.role || 'OWNER');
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
      setAuthError("Network error. Is the platform online?");
    }
  };

  const handleInviteRedeem = async (e: React.FormEvent) => {
    e.preventDefault();
    setInviteError('');
    if (!inviteDisplayName.trim()) {
      setInviteError('Enter your name to join this vault.');
      return;
    }

    try {
      const res = await apiFetch('/api/auth/redeem-invite', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' } as any,
        body: JSON.stringify({ inviteCode, displayName: inviteDisplayName.trim() })
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok && data.token) {
        sessionStorage.setItem('node_session_token', data.token);
        sessionStorage.setItem('node_username', inviteDisplayName.trim());
        relayAuthNodeRef.current = shareCode || relayAuthNodeRef.current;
        storeRole(data.role || (res as Response).headers?.get?.('X-Vault-Role') || inviteRolePreview);
        setIsAuthenticated(true);
        setAuthMode('none');
        loadFiles("");
        loadStorageStats();
        toast.success('Joined vault');
      } else {
        const message = data.error === 'INVITE_ALREADY_USED'
          ? 'This invitation link has already been used.'
          : data.error === 'INVITE_EXPIRED'
            ? 'This invitation link has expired.'
            : 'This invitation link is invalid.';
        setInviteError(message);
      }
    } catch {
      setInviteError('Unable to redeem this invitation.');
    }
  };

  const handleLogoutClick = async () => {
    try {
      await apiFetch('/api/auth/logout', { method: 'POST', headers: getHeaders() as any });
    } catch (e) { }
    handleLogout(); // This now comes from the store
    relayAuthNodeRef.current = null;
    relayAuthPromiseRef.current = null;
    setFiles([]);
    setAuthPassword('');
  };


  const loadPhase: LoadPhase = (isCheckingAuth || ((p2pState === 'connecting' || p2pState === 'signaling' || p2pState === 'ice-gathering' || p2pState === 'dc-opening' || (p2pState === 'connected' && !isDataChannelReady)) && !isAuthenticated))
    ? 'intro'
    : (inviteCode && !isAuthenticated ? 'invite' : (!isAuthenticated && authMode !== 'none' ? 'password' : 'console'));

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
              background: "var(--color-cream-paper)",
              // backdropFilter: "blur(20px)", - Removed per MotherDuck guidelines (avoids blur effects)
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
              zIndex: 100,
              textAlign: "center",
              padding: "var(--spacing-32)"
            }}
          >
            <div className="relative mb-8 h-32 flex items-center justify-center">
              <SquareLoader size="lg" color="var(--success)" />
            </div>
            <h1 className="font-[var(--font-weight-bold)] mb-[var(--spacing-6)] tracking-tight text-[var(--text-heading)] text-[var(--color-charcoal-ink)]">
              {isCheckingAuth ? 'Securing Bridge Connection...' :
                p2pState === 'connecting' ? 'Initializing Platform Stack...' :
                  p2pState === 'signaling' ? 'Negotiating Handshake...' :
                    p2pState === 'ice-gathering' ? 'Gathering Network Paths...' :
                      p2pState === 'dc-opening' ? 'Opening Secure Bridge...' :
                        p2pState === 'connected' ? 'Finalizing Bridge...' :
                          'Establishing Secure Connection...'}
            </h1>
            <p className="text-[var(--text-body)] text-[var(--color-pencil-gray)] max-w-sm mx-auto leading-relaxed">
              {isCheckingAuth
                ? 'Verifying platform credentials and establishing a secure signaling channel.'
                : 'Creating a direct peer-to-peer connection for fast, private file transfers.'}
            </p>
            <div className="mt-8 flex items-center gap-2 px-3 py-1 bg-[var(--color-mint-sketch)]/10 border border-emerald-500/20 rounded-full">
              <div style={{ width: "var(--spacing-2)", height: "var(--spacing-2)", borderRadius: "50%", backgroundColor: "var(--color-mint-sketch)", animation: "pulse 2s infinite" }} />
              <span style={{ fontSize: "var(--text-caption)", fontWeight: "var(--font-weight-bold)", textTransform: "uppercase", letterSpacing: "var(--tracking-widest)", color: "var(--color-mint-sketch)" }}>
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
              background: "var(--color-cream-paper)",
              // backdropFilter: "blur(20px)", - Removed per MotherDuck guidelines (avoids blur effects)
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
              zIndex: 60
            }}
          >
            <div className="w-full max-w-sm px-6">
              <div className="flex justify-center mb-[var(--spacing-8)]">
                <div className="w-[var(--spacing-16)] h-[var(--spacing-16)] bg-gradient-to-br from-[var(--color-sky-crayon)] to-[var(--color-lilac-sketch)] rounded-2xl flex items-center justify-center shadow-lg shadow-blue-500/20">
                  <Cloud className="w-[var(--spacing-8)] h-[var(--spacing-8)] text-[var(--color-frost-white)]" />
                </div>
              </div>
              <h2 className="font-[var(--font-weight-bold)] text-center text-[var(--text-heading-sm)] text-[var(--color-charcoal-ink)] mb-[var(--spacing-2)]">
                {authMode === 'signup' ? 'Claim Your Platform' : 'Platform Locked'}
              </h2>
              <p className="text-center text-[var(--color-pencil-gray)] mb-[var(--spacing-8)] text-[var(--text-caption)] leading-relaxed">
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
                    {(authMode === 'signup' ? "Create Passkey" : "Platform Passkey").split('').map((char, index) => (
                      <span key={index} style={{ transitionDelay: `${index * 30}ms` }}>{char}</span>
                    ))}
                  </label>
                </div>

                {authError && <div className="text-red-400 text-xs font-medium text-center bg-red-500/10 py-2 rounded-lg">{authError}</div>}

                <button type="submit" className="w-full launch-node-btn mt-6">
                  <Cloud className="w-5 h-5" />
                  <span>{authMode === 'signup' ? 'Protect Access' : 'Unlock Access'}</span>
                </button>
              </form>
            </div>
          </motion.div>
        )}

        {loadPhase === 'invite' && (
          <motion.div
            key="invite"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="offline-overlay"
            style={{
              position: "absolute",
              inset: 0,
              background: "var(--color-cream-paper)",
              // backdropFilter: "blur(20px)", - Removed per MotherDuck guidelines (avoids blur effects)
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
              zIndex: 60
            }}
          >
            <div className="w-full max-w-sm px-6">
              <div className="flex justify-center mb-[var(--spacing-8)]">
                <div className="w-[var(--spacing-16)] h-[var(--spacing-16)] bg-[var(--color-sky-crayon)] rounded-2xl flex items-center justify-center shadow-lg shadow-blue-500/20">
                  <Cloud className="w-[var(--spacing-8)] h-[var(--spacing-8)] text-[var(--color-frost-white)]" />
                </div>
              </div>
              <h2 className="font-[var(--font-weight-bold)] text-center text-[var(--text-heading-sm)] text-[var(--color-charcoal-ink)] mb-[var(--spacing-2)]">You've been invited to a vault</h2>
              <p className="text-center text-[var(--color-pencil-gray)] mb-[var(--spacing-6)] text-[var(--text-caption)] leading-relaxed">
                This invitation grants you {inviteRolePreview[0] + inviteRolePreview.slice(1).toLowerCase()} access
              </p>

              <div className="rounded-xl border border-[var(--color-charcoal-ink)] bg-[var(--color-frost-white)] p-[var(--spacing-4)] mb-[var(--spacing-5)]">
                <div className="text-[var(--text-caption)] font-[var(--font-weight-bold)] text-[var(--color-charcoal-ink)] mb-[var(--spacing-3)]">{inviteRolePreview} permissions</div>
                <div className="flex flex-wrap gap-2">
                  {['BROWSE', 'DOWNLOAD', 'UPLOAD', 'CREATE_FOLDER', 'RENAME', 'DELETE'].map(permission => {
                    const allowed = {
                      VIEWER: ['BROWSE', 'DOWNLOAD'],
                      EDITOR: ['BROWSE', 'DOWNLOAD', 'UPLOAD', 'CREATE_FOLDER', 'RENAME'],
                      MANAGER: ['BROWSE', 'DOWNLOAD', 'UPLOAD', 'CREATE_FOLDER', 'RENAME', 'DELETE'],
                      OWNER: ['BROWSE', 'DOWNLOAD', 'UPLOAD', 'CREATE_FOLDER', 'RENAME', 'DELETE'],
                    }[normalizeVaultRole(inviteRolePreview)].includes(permission);
                    return (
                      <span
                        key={permission}
                        className={`text-[var(--text-caption)] rounded-full px-2 py-1 ${allowed ? 'bg-[var(--color-sky-crayon)] text-[var(--color-frost-white)]' : 'bg-[var(--color-chalk-gray)] text-[var(--color-pencil-gray)] line-through'}`}
                      >
                        {permission.toLowerCase().replace('_', ' ')}
                      </span>
                    );
                  })}
                </div>
              </div>

              <form onSubmit={handleInviteRedeem} className="space-y-4">
                <Input
                  value={inviteDisplayName}
                  onChange={(e) => setInviteDisplayName(e.target.value)}
                  placeholder="Your name"
                  className="bg-[var(--color-cream-paper)] border-[var(--color-charcoal-ink)] text-[var(--color-charcoal-ink)]"
                />
                {inviteError && <div className="text-[var(--color-coral-sketch)] text-xs font-medium text-center bg-[var(--color-coral-sketch)]/10 py-2 rounded-lg">{inviteError}</div>}
                <button type="submit" className="w-full launch-node-btn mt-2">
                  <Cloud className="w-5 h-5" />
                  <span>Join Vault</span>
                </button>
              </form>
            </div>
          </motion.div>
        )}

        {loadPhase === 'console' && (
          <div className="app-shell" style={{ background: "var(--color-cream-paper)" }}>
      {/* ═══════════ TOPBAR — spans full width ═══════════ */}
      <TopBar
        isMobileMenuOpen={isMobileMenuOpen}
        setIsMobileMenuOpen={setIsMobileMenuOpen}
        sidebarPanelRef={sidebarPanelRef}
        searchQuery={searchQuery}
        setSearchQuery={setSearchQuery}
        nodeStatus={nodeStatus}
        theme={theme}
        toggleTheme={toggleTheme}
        role={currentRole}
        handleLogoutClick={handleLogoutClick}
      />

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
                                <SideNav
                  userRole={currentRole}
                  isNodeOffline={isNodeOffline}
                  handleUpload={handleUpload}
                  setIsMobileMenuOpen={setIsMobileMenuOpen}
                  setIsCreateFolderOpen={setIsCreateFolderOpen}
                  activeTab={activeTab}
                  setActiveTab={setActiveTab}
                  setCurrentPath={setCurrentPath}
                  driveHealthStatus={driveHealthStatus}
                  driveHealthError={driveHealthError}
                  storageStats={storageStats}
                />
              </motion.div>
            </>
          )}
        </AnimatePresence>

        <div className="console-layout" style={{ width: "100%", flex: 1, display: "flex", overflow: "hidden", background: "var(--color-cream-paper)" }}>
          <PanelGroup direction="horizontal" autoSaveId="console-panels">
            {/* ═══════════ LEFT SIDEBAR — resizable ═══════════ */}
            <Panel ref={sidebarPanelRef} collapsible defaultSize={20} minSize={15} maxSize={30} className="hidden md:block">
              <aside className="sidebar" style={{ width: '100%', height: '100%', borderRight: 'none' }}>
                                <SideNav
                  userRole={currentRole}
                  isNodeOffline={isNodeOffline}
                  handleUpload={handleUpload}
                  setIsMobileMenuOpen={setIsMobileMenuOpen}
                  setIsCreateFolderOpen={setIsCreateFolderOpen}
                  activeTab={activeTab}
                  setActiveTab={setActiveTab}
                  setCurrentPath={setCurrentPath}
                  driveHealthStatus={driveHealthStatus}
                  driveHealthError={driveHealthError}
                  storageStats={storageStats}
                />
              </aside>
            </Panel>

            <PanelResizeHandle className="w-1 bg-transparent hover:bg-[var(--muted)] active:bg-[var(--color-sky-crayon)] transition-colors cursor-col-resize hidden md:block" />

            {/* ═══════════ CENTER FILE PANEL — resizable ═══════════ */}
            <Panel defaultSize={60} minSize={40}>
          <main
            className="file-panel"
            style={{ background: "var(--color-cream-paper)", position: "relative" }}
            onDragOver={(e) => {
              e.preventDefault();
              if (permissions.canUpload) {
                setIsDragging(true);
                e.dataTransfer.dropEffect = "copy";
              } else {
                toast.info("You have view-only access. Uploads are not permitted.");
                e.dataTransfer.dropEffect = "none";
              }
            }}
            onDragLeave={(e) => {
              e.preventDefault();
              setIsDragging(false);
              if (!permissions.canUpload) {
                toast.info("You have view-only access. Uploads are not permitted.");
                return;
              }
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
          >
            {/* Drag overlay */}
            <AnimatePresence>
              {isDragging && (
                <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} className="drag-overlay">
                  <div style={{ width: "var(--spacing-56)", height: "var(--spacing-56)", background: "var(--color-ice-wash)", borderRadius: "50%", display: "flex", alignItems: "center", justifyContent: "center", marginBottom: "var(--spacing-16)" }}>
                    <Upload className="w-[var(--spacing-7)] h-[var(--spacing-7)] text-[var(--color-sky-crayon)]" style={{ animation: "bounce 1s infinite" }} />
                  </div>
                  <h2 style={{ fontSize: "var(--text-heading-sm)", fontWeight: "var(--font-weight-bold)", color: "var(--color-frost-white)" }}>Drop files here</h2>
                  <p style={{ fontSize: "var(--text-body)", color: "var(--color-pencil-gray)", marginTop: "var(--spacing-6)" }}>Upload to {currentPath ? `/${currentPath}` : "Drive root"}</p>
                </motion.div>
              )}
            </AnimatePresence>

            <AnimatePresence>
              {/* Relay waking-up status bar — shown during 503 retry window (Render cold start) */}
              {isRelayWakingUp && !isNodeOffline && (
                <motion.div
                  initial={{ opacity: 0, y: -8 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, y: -8 }}
                  style={{
                    position: "absolute",
                    top: 0,
                    left: 0,
                    right: 0,
                    zIndex: 50,
                    background: "linear-gradient(90deg, var(--color-duck-bill-orange)/15, var(--color-duck-bill-orange)/8)",
                    borderBottom: "1px solid var(--color-duck-bill-orange)/25",
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                    gap: "var(--spacing-10)",
                    padding: "var(--spacing-8) var(--spacing-16)",
                  }}
                >
                  <svg className="animate-spin" style={{ width: 14, height: 14, color: "var(--color-duck-bill-orange)", flexShrink: 0 }} viewBox="0 0 24 24" fill="none">
                    <circle cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="3" strokeOpacity="0.25" />
                    <path d="M12 2a10 10 0 0 1 10 10" stroke="currentColor" strokeWidth="3" strokeLinecap="round" />
                  </svg>
                  <span style={{ fontSize: 12, color: "var(--color-duck-bill-orange)", fontWeight: 600, letterSpacing: "0.02em" }}>
                    Relay is starting up — connecting to node {shareCode}… This can take up to 60s on first connect.
                  </span>
                </motion.div>
              )}

              {isNodeOffline && (


              <motion.div
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                className="offline-overlay"
                style={{
                  position: "absolute",
                  inset: 0,
                  background: "var(--color-charcoal-ink)/95",
                  // backdropFilter: "blur(12px)", - Removed per MotherDuck guidelines (avoids blur effects)
                  display: "flex",
                  flexDirection: "column",
                  alignItems: "center",
                  justifyContent: "center",
                  zIndex: 40
                }}
              >
                <div style={{ position: "relative", marginBottom: "var(--spacing-32)" }}>
                  <div className="absolute inset-0 bg-[var(--color-mint-sketch)]/20 blur-3xl rounded-full scale-150 animate-pulse" />
                  <div style={{
                    width: "var(--spacing-100)",
                    height: "var(--spacing-100)",
                    background: "var(--color-mint-sketch)/5",
                    border: "1px solid var(--color-mint-sketch)/20",
                    borderRadius: "var(--radius-xl)",
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                    position: "relative",
                    transform: "rotate(-5deg)"
                  }}>
                    {statusState === 'RELAY_DOWN' ? <ServerCrash className="w-[var(--spacing-12)] h-[var(--spacing-12)] text-[var(--color-mint-sketch)]/40" /> :
                     statusState === 'SESSION_EXPIRED' || statusState === 'AUTH_FAILED' ? <ShieldAlert className="w-[var(--spacing-12)] h-[var(--spacing-12)] text-[var(--color-mint-sketch)]/40" /> :
                     <Cloud className="w-[var(--spacing-12)] h-[var(--spacing-12)] text-[var(--color-mint-sketch)]/40" />}
                    <div className="absolute top-2 right-2 flex gap-1">
                      <div className="w-1.5 h-1.5 rounded-full bg-[var(--color-mint-sketch)] animate-ping" />
                      <div className="w-1.5 h-1.5 rounded-full bg-[var(--color-mint-sketch)]" />
                    </div>
                  </div>
                </div>

                <div style={{ textAlign: "center", maxWidth: 400 }}>
                  <h2 style={{
                    fontSize: 28,
                    fontWeight: 800,
                    color: "var(--color-frost-white)",
                    marginBottom: 12,
                    letterSpacing: "-0.02em",
                    fontFamily: "Inter, sans-serif"
                  }}>
                    {statusState === 'RELAY_DOWN' ? "RELAY UNAVAILABLE" :
                     statusState === 'SESSION_EXPIRED' ? "SESSION EXPIRED" :
                     statusState === 'AUTH_FAILED' ? "AUTHENTICATION FAILED" :
                     "AWAITING SECURE UPLINK"}
                  </h2>
                  <p style={{
                    fontSize: 14,
                    color: "var(--color-pencil-gray)",
                    lineHeight: 1.6,
                    marginBottom: 32,
                    fontFamily: "Inter, sans-serif"
                  }}>
                    {statusState === 'RELAY_DOWN' ? "Relay service unavailable. Node status unknown. Will retry automatically." :
                     statusState === 'SESSION_EXPIRED' ? "Your session has expired. Please log in again to continue accessing this node." :
                     statusState === 'AUTH_FAILED' ? "Your credentials are no longer valid. Please re-authenticate." :
                     <>The encrypted bridge to platform <span className="text-[var(--color-mint-sketch)] font-mono font-bold">{shareCode}</span> is currently in standby. Launch the <span className="text-[var(--color-frost-white)] font-semibold">Easy Storage</span> app on your mobile device to establish a direct connection.</>}
                  </p>
                </div>

                <div style={{ display: "flex", gap: "var(--spacing-12)" }}>
                  <button
                    className="launch-node-btn"
                    onClick={() => {
                      setIsNodeOffline(false);
                      setIsRelayWakingUp(true);
                      void (window as any)._triggerAuthCheck?.();
                      refreshNodeStatus();
                    }}
                    style={{ background: "var(--color-mint-sketch)", boxShadow: "var(--shadow-subtle)" }}
                  >
                    <RefreshCw className={`w-5 h-5 ${isRefreshing ? "animate-spin" : ""}`} />
                    <span>Retry Connection</span>
                  </button>
                  <button
                    className="topbar-icon-btn"
                    onClick={() => window.open(getRelayUrl(), '_blank')}
                    style={{ border: "1px solid var(--color-charcoal-ink)", background: "var(--color-charcoal-ink)/50" }}
                  >
                    <Info className="w-5 h-5" />
                  </button>
                </div>

                <div style={{
                  marginTop: "var(--spacing-40)",
                  display: "flex",
                  alignItems: "center",
                  gap: "var(--spacing-12)",
                  padding: "var(--spacing-8) var(--spacing-16)",
                  background: "var(--color-mint-sketch)/5",
                  border: "1px solid var(--color-mint-sketch)/10",
                  borderRadius: "var(--radius-lg)"
                }}>
                  <div style={{ width: "var(--spacing-6)", height: "var(--spacing-6)", borderRadius: "50%", backgroundColor: "var(--color-mint-sketch)" }} />
                  <span style={{
                    fontSize: "var(--text-caption)",
                    color: "var(--color-mint-sketch)",
                    textTransform: "uppercase",
                    letterSpacing: "var(--tracking-caption)",
                    fontWeight: "var(--font-weight-bold)"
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
              padding: "0 var(--spacing-20)",
              height: "var(--spacing-56)",
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              borderBottom: "1px solid var(--color-charcoal-ink)",
              flexShrink: 0,
            }}
          >
            <div style={{ display: "flex", alignItems: "center", gap: "var(--spacing-10)" }}>
              <div style={{ display: "flex", alignItems: "center", gap: "var(--spacing-8)" }}>
                {currentPath && (
                  <button onClick={navigateUp} style={{ background: "none", border: "none", color: "var(--color-pencil-gray)", cursor: "pointer", padding: "var(--spacing-4)", borderRadius: "var(--radius-xs)", display: "flex" }}>
                    <ChevronUp className="w-4 h-4" />
                  </button>
                )}
                <h2 style={{ fontSize: "var(--text-subheading)", fontWeight: "var(--font-weight-semibold)", color: "var(--color-charcoal-ink)", fontFamily: "var(--font-inter)" }}>{activeTab}</h2>
              </div>
              <span
                style={{
                  fontSize: "var(--text-caption)",
                  padding: "var(--spacing-2) var(--spacing-8)",
                  background: "var(--color-chalk-gray)",
                  border: "1px solid var(--color-charcoal-ink)",
                  borderRadius: "var(--radius-xs)",
                  color: "var(--color-pencil-gray)",
                  fontFamily: "var(--font-aeonik-mono)",
                }}
              >
                {files.length} items
              </span>
            </div>
            <div style={{ display: "flex", alignItems: "center", gap: "var(--spacing-8)" }}>
              <div className="view-toggle-group">
                <button className={`view-toggle-btn ${viewMode === "list" ? "active" : ""}`} onClick={() => setViewMode("list")}>
                  <List className="w-5 h-5" />
                </button>
                <button className={`view-toggle-btn ${viewMode === "grid" ? "active" : ""}`} onClick={() => setViewMode("grid")}>
                  <LayoutGrid className="w-5 h-5" />
                </button>
              </div>
              <button
                className="topbar-icon-btn"
                onClick={() => loadFiles(currentPath)}
                disabled={isRefreshing || isNodeOffline}
                style={{ width: "var(--spacing-44)", height: "var(--spacing-44)", border: "1px solid var(--border)", background: "var(--muted)", borderRadius: "var(--radius-xs)" }}
              >
                <RefreshCw className={`w-5 h-5 ${isRefreshing ? "animate-spin" : ""}`} />
              </button>
            </div>
          </div>

          {/* Error message */}
          {filesError && (
            <div style={{ margin: "var(--spacing-8) var(--spacing-16)", padding: "var(--spacing-12) var(--spacing-16)", borderRadius: "var(--radius-xs)", background: "var(--color-destructive)/8", border: "1px solid var(--color-destructive)/20", display: "flex", alignItems: "center", justifyContent: "space-between" }}>
              <div style={{ display: "flex", alignItems: "center", gap: "var(--spacing-10)", color: "var(--color-destructive)" }}>
                <span style={{ fontSize: "var(--text-body-lg)" }}>⚠</span>
                <span style={{ fontSize: "var(--text-body)", fontWeight: "var(--font-weight-medium)" }}>{filesError}</span>
              </div>
              <button
                onClick={() => loadFiles(currentPath)}
                style={{ padding: "var(--spacing-6) var(--spacing-12)", background: "var(--destructive)", color: "var(--color-frost-white)", borderRadius: "var(--radius-xs)", fontSize: "var(--text-body)", fontWeight: "var(--font-weight-medium)", border: "none", cursor: "pointer" }}
              >
                Retry
              </button>
            </div>
          )}

          {/* File content area */}
          <div className="file-table-body-wrap">
            {isRefreshing && files.length === 0 ? (
              <div style={{ padding: "var(--spacing-20)", display: "flex", flexDirection: "column", gap: "var(--spacing-12)" }}>
                {[1, 2, 3, 4, 5].map((i) => (
                  <Skeleton key={i} className="w-full h-12 rounded-lg" />
                ))}
              </div>
            ) : filesError ? null : filteredAndSortedFiles.length === 0 && !isRefreshing ? (
              searchQuery ? (
                <EmptySearchState query={searchQuery} />
              ) : (
                <EmptyFolderState onUpload={permissions.canUpload ? () => fileInputRef.current?.click() : undefined} />
              )
            ) : viewMode === "list" ? (
              <FileTable
                files={filteredAndSortedFiles}
                selectedFile={selectedFile}
                selectedFiles={selectedFiles}
                toggleSelection={toggleSelection}
                selectAll={selectAll}
                clearSelection={clearSelection}
                navigateTo={navigateTo}
                setSelectedFile={setSelectedFile}
                getFileIcon={getFileIcon}
                formatSize={formatSize}
                formatDate={formatDate}
                getFileBadgeCategory={getFileBadgeCategory}
                getFileKindLabel={getFileKindLabel}
                sortField={sortField}
                sortDirection={sortDirection}
                toggleSort={toggleSort}
                userRole={currentRole}
                handleDownload={handleDownload}
                setDeleteCandidate={setDeleteCandidate}
                handleRename={handleRename}
                handleBulkAction={handleBulkAction}
              />
            ) : (
              <FileGrid
                files={filteredAndSortedFiles}
                selectedFile={selectedFile}
                selectedFiles={selectedFiles}
                toggleSelection={toggleSelection}
                navigateTo={navigateTo}
                setSelectedFile={setSelectedFile}
                getFileIcon={getFileIcon}
                formatSize={formatSize}
              />
            )}
          </div>
          </main>

            </Panel>

            <PanelResizeHandle className="w-1 bg-transparent hover:bg-[var(--muted)] active:bg-[var(--color-sky-crayon)] transition-colors cursor-col-resize hidden md:block" />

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
                selectAll([file.id]);
                handleBulkAction('move', dest);
              }
            }}
            onDelete={(file) => setDeleteCandidate(file)}
            formatSize={formatSize}
            formatDate={formatDate}
            getFileIcon={getFileIcon}
            connectionMode={p2pState === 'fallback' ? 'relay' : isLocalSession ? 'local' : 'p2p'}
            getAuthenticatedUrl={getAuthenticatedUrl}
            userRole={currentRole}
            getP2pBlob={async (path, fileName) => {
              if (p2pTransport?.ready) {
                return await p2pTransport.downloadFile(path, fileName, () => {}, true);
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
                className="fixed inset-0 z-50 bg-[var(--background)] md:hidden"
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
                      selectAll([file.id]);
                      handleBulkAction('move', dest);
                    }
                  }}
                  onDelete={(file) => setDeleteCandidate(file)}
                  formatSize={formatSize}
                  formatDate={formatDate}
                  getFileIcon={getFileIcon}
                  connectionMode={p2pState === 'fallback' ? 'relay' : isLocalSession ? 'local' : 'p2p'}
                  getAuthenticatedUrl={getAuthenticatedUrl}
                  userRole={currentRole}
                  getP2pBlob={async (path, fileName) => {
                    if (p2pTransport?.ready) {
                      return await p2pTransport.downloadFile(path, fileName, () => {}, true);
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

      {/* Floating Bulk Actions Bar */}
      <AnimatePresence>
        {selectedFiles.size > 0 && (
          <motion.div initial={{ opacity: 0, y: 50, scale: 0.95 }} animate={{ opacity: 1, y: 0, scale: 1 }} exit={{ opacity: 0, y: 50, scale: 0.95 }} className="bulk-bar" onClick={(e) => e.stopPropagation()}>
            <div style={{ display: "flex", alignItems: "center", gap: "var(--spacing-8)", paddingRight: "var(--spacing-8)", borderRight: "1px solid var(--muted)" }}>
              <div
                style={{
                  width: 24,
                  height: 24,
                  borderRadius: "50%",
                  background: "var(--color-sky-crayon)",
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "center",
                  fontSize: "var(--text-caption)",
                  fontWeight: "var(--font-weight-bold)",
                  color: "var(--color-frost-white)",
                }}
              >
                {selectedFiles.size}
              </div>
              <span style={{ fontSize: "var(--text-body)", fontWeight: "var(--font-weight-medium)", color: "var(--color-frost-white)" }}>{selectedFiles.size === 1 ? "item" : "items"}</span>
            </div>
            <div style={{ display: "flex", gap: "var(--spacing-4)" }}>
              <Button variant="ghost" className="h-11 hover:bg-[var(--muted)] hover:text-[var(--color-frost-white)] text-[var(--color-charcoal-ink)]" onClick={handleBulkDownload}>
                <Download className="w-5 h-5 mr-2" /> Download
              </Button>
              {permissions.canRename && (
                <Button variant="ghost" className="h-11 hover:bg-[var(--muted)] hover:text-[var(--color-frost-white)] text-[var(--color-charcoal-ink)]" onClick={handleBulkMove}>
                  <Move className="w-5 h-5 mr-2" /> Move
                </Button>
              )}
              {permissions.canDelete && (
                <Button variant="ghost" className="h-11 hover:bg-red-500/20 hover:text-red-400 text-red-500" onClick={handleBulkDelete}>
                  <Trash2 className="w-5 h-5 mr-2" /> Delete
                </Button>
              )}
            </div>
            <Button variant="ghost" size="icon" className="h-11 w-11 hover:bg-[var(--muted)] text-[var(--color-pencil-gray)]" onClick={clearSelection}>
              <X className="w-5 h-5" />
            </Button>
          </motion.div>
        )}
      </AnimatePresence>

      <AnimatePresence>
        {(isUploading || uploadStatus !== "idle") && (
          <motion.div initial={{ opacity: 0, y: 100 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 100 }} className={`upload-toast ${uploadStatus}`}>
            <div
              style={{
                width: 36,
                height: 36,
                borderRadius: "var(--radius-xs)",
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
                flexShrink: 0,
                background: uploadStatus === "success" ? "var(--color-mint-sketch)/10" : uploadStatus === "error" ? "var(--color-destructive)/10" : "var(--color-sky-crayon)/10",
              }}
            >
              {uploadStatus === "success" ? (
                <Check className="w-[var(--spacing-5)] h-[var(--spacing-5)] text-[var(--success)]" />
              ) : uploadStatus === "error" ? (
                <AlertCircle className="w-[var(--spacing-5)] h-[var(--spacing-5)] text-[var(--destructive)]" />
              ) : (
                <Upload className="w-[var(--spacing-5)] h-[var(--spacing-5)] text-[var(--color-sky-crayon)]" style={{ animation: "bounce 1s infinite" }} />
              )}
            </div>
            <div style={{ flex: 1 }}>
              <div style={{ display: "flex", justifyContent: "space-between", marginBottom: "var(--spacing-6)" }}>
                <span style={{ fontSize: "var(--text-caption)", fontWeight: "var(--font-weight-bold)", textTransform: "uppercase", letterSpacing: "0.08em", color: "var(--color-frost-white)" }}>
                  {uploadStatus === "uploading" ? "Uploading..." :
                   uploadStatus === "finalizing" ? "Finalizing..." :
                   uploadStatus === "extracting" ? "Extracting..." :
                   uploadStatus === "success" ? "Complete" :
                   uploadStatus === "error" ? "Failed" :
                   uploadStatus === "partial" ? "Partial" : "Idle"}
                </span>
                <span style={{ fontSize: "var(--text-caption)", fontFamily: "var(--font-aeonik-mono)", fontWeight: "var(--font-weight-bold)", color: "var(--color-frost-white)" }}>
                  {uploadStatus === 'extracting' ? '...' : `${uploadProgress}%`}
                </span>
              </div>
              <Progress value={uploadProgress} className={`h-1 bg-[var(--background)] ${uploadStatus === "success" ? "[&>div]:bg-[var(--success)]" : uploadStatus === "error" ? "[&>div]:bg-[var(--destructive)]" : "[&>div]:bg-[var(--color-sky-crayon)]"}`} />
              {uploadStatus === "success" && (
                <button onClick={() => useUploadStore.getState().resetUpload()} style={{ fontSize: "var(--text-caption)", color: "var(--color-pencil-gray)", marginTop: "var(--spacing-6)", background: "none", border: "none", cursor: "pointer", textDecoration: "underline", padding: "var(--spacing-6) var(--spacing-12)" }}>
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
          <div className="fixed inset-0 z-[100] flex items-center justify-center p-[var(--spacing-16)] bg-[var(--color-charcoal-ink)/60]">
            <motion.div initial={{ opacity: 0, scale: 0.95 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0, scale: 0.95 }}>
              <div className="w-full max-w-sm bg-[var(--surface-frost-white)] border-[var(--muted)] p-[var(--spacing-16)]">
                <h3 className="text-[var(--text-heading-sm)] font-[var(--font-weight-bold)] text-[var(--color-frost-white)] mb-[var(--spacing-8)]">Share Link</h3>
                <p className="text-[var(--text-body)] text-[var(--muted-foreground)] mb-[var(--spacing-6)]">Configure access controls for this link.</p>
                <div className="space-y-[var(--spacing-6)] mb-[var(--spacing-6)]">
                  <div className="flex items-center justify-between">
                    <span className="text-[var(--text-body)] font-[var(--font-weight-medium)] text-[var(--color-frost-white)]">Read-Only</span>
                    <button
                      onClick={() => setShareConfig({ ...shareConfig, readOnly: !shareConfig.readOnly })}
                      className={`w-11 h-11 rounded-full transition-colors ${shareConfig.readOnly ? "bg-[var(--color-sky-crayon)]" : "bg-[var(--muted)]"} relative`}
                    >
                      <span className={`absolute top-2.5 left-2.5 w-6 h-6 bg-[var(--color-frost-white)] rounded-full transition-all ${shareConfig.readOnly ? "left-5.5" : "left-2.5"}`} />
                    </button>
                  </div>
                  <div className="flex items-center justify-between">
                    <span className="text-[var(--text-body)] font-[var(--font-weight-medium)] text-[var(--color-frost-white)]">Link Expiry</span>
                    <select
                      value={shareConfig.expiry}
                      onChange={(e) => setShareConfig({ ...shareConfig, expiry: e.target.value })}
                      className="bg-[var(--surface-cream-paper)] border border-[var(--muted)] rounded-lg text-[var(--text-body)] text-[var(--color-frost-white)] px-[var(--spacing-3)] py-[var(--spacing-1.5)] outline-none"
                    >
                      <option value="1h">1 Hour</option>
                      <option value="24h">24 Hours</option>
                      <option value="7d">7 Days</option>
                      <option value="never">Never</option>
                    </select>
                  </div>
                </div>
                <div className="flex justify-end gap-[var(--spacing-3)] mt-[var(--spacing-6)]">
                  <Button variant="ghost" className="text-[var(--color-pencil-gray)] hover:text-[var(--color-frost-white)]" onClick={() => setShowShareModal(false)}>
                    Cancel
                  </Button>
                  <Button
                    className="bg-[var(--color-sky-crayon)] hover:bg-[var(--color-sky-crayon)/80] text-[var(--color-frost-white)]"
                    onClick={() => {
                      setShowShareModal(false);
                      toast.success("Share link copied!");
                    }}
                  >
                    Copy Link
                  </Button>
                </div>
              </div>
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
