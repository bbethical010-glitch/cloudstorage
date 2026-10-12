import React, { useState, useEffect, createContext, useCallback } from "react";
import ReactDOM from "react-dom/client";
import { RouterProvider } from "react-router";
import { router } from "./routes";
import { LoadingScreen } from "./components/LoadingScreen";
import "../styles/index.css";
import { Cloud } from "lucide-react";
import { Card } from "./components/ui/card";
import { Button } from "./components/ui/button";
import { Input } from "./components/ui/input";
import { motion } from "motion/react";
import { toast } from "sonner";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import { WelcomeScreen } from "./components/android/WelcomeScreen";
import { AndroidOnboarding } from "./components/android/AndroidOnboarding";
import { androidBridge, AppState, GlobalContextType } from "./bridge";

const queryClient = new QueryClient();

import { ActivityEvent, AppStateContext, ActivityFeedContext } from "./contexts";
import { consoleFetch } from "./lib/apiUtils";
import { LOCAL_NODE_ORIGIN } from "./lib/endpointContract";

function localNodeApi(endpoint: string) {
  // Android loads the bundle from https://app.local.cloud. Calling the local
  // node through the same origin lets MainActivity proxy GET requests and keeps
  // WebView out of CORS/mixed-content territory.
  return window.Android ? endpoint : `${LOCAL_NODE_ORIGIN}${endpoint}`;
}

function Main() {
  const [appStateRaw, setAppStateRaw] = useState<AppState | null>(null);
  const [step, setStep] = useState<"loading" | "welcome" | "tutorial" | "auth" | "app" | "connect">("loading");
  const [activityFeed, setActivityFeed] = useState<ActivityEvent[]>([]);

  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(false);
  const [authMode, setAuthMode] = useState<'login' | 'setup' | 'none'>('none');
  const [authCheckAttempt, setAuthCheckAttempt] = useState(0);
  const [authUsername, setAuthUsername] = useState('');
  const [authPassword, setAuthPassword] = useState('');
  const [authError, setAuthError] = useState('');
  const [authChecked, setAuthChecked] = useState(false);

  useEffect(() => {
    const handleSessionExpired = () => {
      setIsAuthenticated(false);
      setAuthChecked(true);
      setAuthMode('login');
      setStep('auth');
    };
    window.addEventListener('session-expired', handleSessionExpired);
    return () => window.removeEventListener('session-expired', handleSessionExpired);
  }, []);

  const setAppState = useCallback((newState: Partial<AppState> | ((prev: AppState | null) => AppState | null)) => {
    setAppStateRaw(prev => {
      const computedNext = typeof newState === 'function' ? newState(prev) : { ...(prev || {} as AppState), ...newState };
      if (!computedNext) return null;
      
      const s = computedNext.storage;
      if (s) {
        // Allow totalBytes === 0 for initial state or unselected folders
        if (s.totalBytes < 0 || s.freeBytes < 0 || s.freeBytes > s.totalBytes) {
          console.error("[API_DEBUG] Invalid storage payload", JSON.stringify(s));
          if (prev && prev.storage && prev.storage.totalBytes >= 0 && prev.storage.freeBytes >= 0 && prev.storage.freeBytes <= prev.storage.totalBytes) {
             computedNext.storage = prev.storage;
          } else {
             computedNext.storage = { totalBytes: 0, freeBytes: 0, usedBytes: 0 };
          }
        }
      }
      return computedNext as AppState;
    });
  }, []);

  const refreshStorage = useCallback(async () => {
     const token = sessionStorage.getItem('cloud_storage_android_token') || sessionStorage.getItem('node_session_token');
     if (step !== 'app' || !token || token.trim() === '') return;
     if (!window.Android || !appStateRaw?.node?.isRunning) return;
     try {
       const token = sessionStorage.getItem('cloud_storage_android_token') || sessionStorage.getItem('node_session_token');
       if (!token) return;
       const res = await consoleFetch(localNodeApi(`/api/storage?t=${Date.now()}`), { headers: { Authorization: `Bearer ${token}`, 'X-Session-Token': token }, cache: 'no-store' });
       if (res.ok) {
          const data = await res.json();
          setAppState(prev => prev ? { ...prev, storage: { totalBytes: data.total || data.totalBytes, freeBytes: data.free || data.freeBytes, usedBytes: data.used || data.usedBytes } } : prev);
       }
     } catch (e) { console.error("[API_DEBUG] Storage fetch failed", e); }
  }, [appStateRaw?.node.shareCode, appStateRaw?.node.isRunning, setAppState]);

  const refreshActivityFeed = useCallback(async () => {
     if (!window.Android || !appStateRaw?.node?.isRunning) return;
     try {
       const token = sessionStorage.getItem('cloud_storage_android_token') || sessionStorage.getItem('node_session_token');
       if (!token) return;
       const res = await consoleFetch(localNodeApi(`/api/activity?t=${Date.now()}`), { headers: { Authorization: `Bearer ${token}`, 'X-Session-Token': token }, cache: 'no-store' });
       if (res.ok) {
          const data = await res.json();
          setActivityFeed(Array.isArray(data) ? data : (data.events || []));
       }
     } catch (e) { console.error("[API_DEBUG] Activity fetch failed", e); }
  }, [appStateRaw?.node.shareCode, appStateRaw?.node.isRunning]);

  // refreshNodeStatus: Only used for on-demand checks (e.g. retry button).
  // Does NOT override isRunning on failure — native updateWebState is the
  // authoritative source for toggle state. This prevents the feedback loop
  // where a slow-starting server causes on/off/on flapping.
  const refreshNodeStatus = useCallback(async () => {
     if (!window.Android) return;
     try {
       const res = await consoleFetch(localNodeApi(`/api/status?t=${Date.now()}`), { cache: 'no-store' });
       if (res.ok) {
         // Only confirm "online" — never force offline from here.
         // The native side handles offline transitions via updateWebState.
         setAppState(prev => prev ? { ...prev, node: { ...prev.node, isRunning: true } } : prev);
       }
       // If !res.ok, do nothing — don't override native state
     } catch {
       // Network error — don't override native state, just log
       console.warn('[API_DEBUG] refreshNodeStatus fetch failed, deferring to native state');
     }
  }, [appStateRaw?.node.shareCode, setAppState]);

  const refreshFiles = useCallback(async (path: string) => {
     if (!window.Android || !appStateRaw?.node?.isRunning) return;
     try {
       const token = sessionStorage.getItem("cloud_storage_android_token") || '';
       const res = await consoleFetch(localNodeApi(`/api/files?path=${encodeURIComponent(path)}&t=${Date.now()}`), { 
         headers: { Authorization: `Bearer ${token}`, 'X-Session-Token': token, 'Cache-Control': 'no-store' } 
       });
       if (res.ok) {
         const items = await res.json();
         console.log("[JS_DEBUG] Network returned items length: " + items.length);
         setAppState(prev => prev ? { ...prev, files: { currentPath: path, items } } : prev);
       } else {
         console.log("[JS_DEBUG] Network returned NOT OK: " + res.status);
       }
     } catch (e: any) {
       console.error("[JS_DEBUG] Files fetch failed", e.message || e);
     }
  }, [appStateRaw?.node?.isRunning, setAppState]);

  useEffect(() => {
    // Web Console (non-Android): check auth immediately
    if (!window.Android) {
      // Determine the API base URL from the current page URL
      const checkRemoteAuth = async () => {
        try {
          // If the user is on a share page, bypass the auth checks entirely
          if (window.location.hash.startsWith('#/share/')) {
            console.log('[AUTH] Share route detected, bypassing standard auth check');
            setAuthChecked(true);
            setAuthMode('none');
            setIsAuthenticated(false); // Public-share access is not a console session.
            setStep('app');
            return;
          }

          // Invite redemption is a public exchange owned by WebConsole. The
          // outer app gate must not turn a fresh invite into a password prompt
          // or attach an unrelated stored session before that exchange runs.
          const hashString = window.location.hash.includes('?') ? window.location.hash.split('?')[1] : '';
          if (new URLSearchParams(hashString).has('invite')) {
            setAuthChecked(true);
            setAuthMode('none');
            setIsAuthenticated(false);
            setStep('app');
            return;
          }

          // Check if we have a stored session token
          const storedToken = sessionStorage.getItem('node_session_token') || 
                              sessionStorage.getItem("cloud_storage_token") || 
                              sessionStorage.getItem("cloud_storage_android_token") || '';
          // Get nodeId from URL hash if present
          let nodeId = new URLSearchParams(hashString).get('nodeId') || new URLSearchParams(hashString).get('code') || new URLSearchParams(hashString).get('shareCode') || '';
          
          if (!nodeId) {
            const match = window.location.hash.match(/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i);
            if (match) {
              nodeId = match[1];
            }
          }
          
          if (nodeId) {
            nodeId = nodeId.trim().toUpperCase();
          }
          
          if (!nodeId) {
            console.log('[AUTH] No nodeId in URL hash, skipping remote auth check');
            setAuthChecked(true);
            if (!window.Android) {
              setStep('connect');
            } else {
              setStep('app');
            }
            return;
          }

          // Check auth status from the node
          const authRes = await consoleFetch(`/api/auth/status?nodeId=${encodeURIComponent(nodeId)}&t=${Date.now()}`, {
            headers: { 'X-Node-Id': nodeId }
          });
          if (authRes.ok) {
            const { hasAccount, ownerSetupRequired } = await authRes.json();
            
            if (hasAccount && !ownerSetupRequired && storedToken) {
              // Verify the stored token is still valid
              let verify: Response | null = null;
              if (storedToken) {
                verify = await consoleFetch(`/api/auth/me?nodeId=${encodeURIComponent(nodeId)}`, {
                  headers: { 
                    Authorization: `Bearer ${storedToken}`,
                    'X-Node-Id': nodeId
                  } 
                });
              }
              if (verify?.ok) {
                const identity = await verify.json();
                const currentToken = sessionStorage.getItem('node_session_token') || sessionStorage.getItem('cloud_storage_token') || sessionStorage.getItem('cloud_storage_android_token') || '';
                if (currentToken === storedToken && ['OWNER', 'MANAGER', 'EDITOR', 'VIEWER'].includes(identity.role) &&
                    Array.isArray(identity.permissions) && identity.permissions.includes('BROWSE')) {
                  sessionStorage.setItem('node_role', identity.role);
                  sessionStorage.setItem('node_username', identity.displayName || identity.username || '');
                  setIsAuthenticated(true);
                  setAuthMode('none');
                  setAuthChecked(true);
                  setStep('app');
                  return;
                }
              }
            }
            
            // Need authentication
            setIsAuthenticated(false);
            setAuthPassword('');
            setAuthMode(!hasAccount || ownerSetupRequired ? 'setup' : 'login');
            setAuthChecked(true);
            setStep('auth');
          } else {
            // Auth endpoint not available — require login rather than bypassing
            setAuthChecked(true);
            setAuthMode('login');
            setStep('auth');
          }
        } catch (e) {
          console.error('[AUTH] Remote auth check failed', e);
          setAuthChecked(true);
          setStep('auth');
          setAuthMode('login');
        }
      };
      checkRemoteAuth();
      return;
    }

    const loadInitialState = async () => {
      let resolved = false;
      
      // Safety timeout in case bridge hangs
      const timeout = setTimeout(() => {
        if (!resolved) {
          console.warn("[API_DEBUG] Bridge load timed out. Falling back to defaults.");
          setAppState({
            node: { isRunning: false, tunnelConnected: false, folderName: null, shareCode: '', relayBaseUrl: '' },
            storage: { totalBytes: 0, freeBytes: 0, usedBytes: 0 },
            files: { currentPath: '', items: [] }
          });
        }
      }, 2000);

      try {
        const stateStr = await androidBridge.getInitialState();
        resolved = true;
        clearTimeout(timeout);
        
        if (stateStr) {
           const parsed = JSON.parse(stateStr);
           setAppState({
              node: parsed.node || { isRunning: false, tunnelConnected: false, folderName: null, shareCode: '', relayBaseUrl: '' },
              storage: parsed.storage || { totalBytes: 0, freeBytes: 0, usedBytes: 0 },
              files: { currentPath: '', items: [] }
           });
        } else {
           // Bridge returned empty, still need to set an app state to unblock UI
           setAppState({
              node: { isRunning: false, tunnelConnected: false, folderName: null, shareCode: '', relayBaseUrl: '' },
              storage: { totalBytes: 0, freeBytes: 0, usedBytes: 0 },
              files: { currentPath: '', items: [] }
           });
        }
      } catch (e) {
        resolved = true;
        clearTimeout(timeout);
        console.error("[API_DEBUG] Failed to load or parse initial state", e);
        setAppState({
          node: { isRunning: false, tunnelConnected: false, folderName: null, shareCode: '', relayBaseUrl: '' },
          storage: { totalBytes: 0, freeBytes: 0, usedBytes: 0 },
          files: { currentPath: '', items: [] }
        });
      }
    };
    loadInitialState();
    
    // Apply Startup Theme
    const savedSettings = localStorage.getItem('appSettings');
    if (savedSettings) {
      try {
        const parsedTheme = JSON.parse(savedSettings).theme;
        if (parsedTheme === 'Light') {
          document.documentElement.classList.add('light');
        }
      } catch(e) {}
    }
  }, [setAppState, authCheckAttempt]);

  useEffect(() => {
    // Only log transitions for API_DEBUG, but don't force transitions if we are already in the app
    console.log("[API_DEBUG] Current Step Transitions: ", step);
    
    // We only enforce "welcome" if the state is evaluated and we were somehow disconnected completely,
    // but we NEVER force out of 'app' or 'loading' automatically if the node is locally mounted.
    if (appStateRaw && step === "auth" && appStateRaw.node.folderName) {
      // If auth passes and folder is there, ensure we go to app eventually.
      // Handled by Auth Guard below.
    }
  }, [appStateRaw, step]);

  useEffect(() => {
    if (step === "app" && window.Android) {
      androidBridge.onWebAppReady();
    }
  }, [step]);

  // Auth Guard — for Android WebView only
  useEffect(() => {
    if (!window.Android || !appStateRaw?.node?.isRunning) return;
    const checkAuth = async () => {
      try {
        const token = sessionStorage.getItem("cloud_storage_android_token");
        
        const nodeId = appStateRaw?.node.shareCode || '';
        if (!nodeId) return;
        const authStat = await consoleFetch(localNodeApi(`/api/auth/status?nodeId=${encodeURIComponent(nodeId)}&t=${Date.now()}`));
        if (authStat.ok) {
           const { hasAccount, ownerSetupRequired } = await authStat.json();
           if (hasAccount && !ownerSetupRequired && token) {
             const identity = await consoleFetch(localNodeApi('/api/auth/me'), { headers: { Authorization: `Bearer ${token}` } });
             const data = identity.ok ? await identity.json() : null;
             if (data && ['OWNER', 'MANAGER', 'EDITOR', 'VIEWER'].includes(data.role) && Array.isArray(data.permissions) && data.permissions.includes('BROWSE') && sessionStorage.getItem('cloud_storage_android_token') === token) {
               setIsAuthenticated(true);
               setAuthMode('none');
               if (step === 'auth') {
                 const hasTut = localStorage.getItem("hasSeenTutorial");
                 setStep(hasTut ? "app" : "welcome");
               }
               return;
             }
           }
           setIsAuthenticated(false);
           setAuthMode(!hasAccount || ownerSetupRequired ? 'setup' : 'login');
           setStep('auth');
        }
      } catch (e) {}
    };
    checkAuth();
  }, [appStateRaw?.node?.isRunning, step, authCheckAttempt]);

  useEffect(() => {
    if (!window.Android) return;
    refreshActivityFeed();
    // Only poll storage + activity. Node status is pushed by native
    // via updateWebState() every ~3s — polling it here caused toggle flapping
    // due to race conditions during server startup.
    const interval = setInterval(() => {
      refreshStorage();
      refreshActivityFeed();
    }, 5000);
    return () => clearInterval(interval);
  }, [refreshStorage, refreshActivityFeed]);

  useEffect(() => {
    window.updateWebState = (stateJson: string) => {
      try {
        const parsed = JSON.parse(stateJson);
        setAppState(prev => {
           if (!prev) return prev;
           return {
              ...prev,
              node: { ...prev.node, ...(parsed.node || {}) },
              storage: parsed.storage ? { ...prev.storage, ...parsed.storage } : prev.storage
           };
        });
      } catch (e) {
        console.error("[API_DEBUG] Native state update failed", e);
      }
    };

    window.setAppTheme = (theme: 'Dark' | 'Light') => {
      console.log("[THEME_BRIDGE] Received theme from native:", theme);
      const root = document.documentElement;
      if (theme === 'Light') {
        root.classList.remove('dark');
        root.classList.add('light');
      } else {
        root.classList.add('dark');
        root.classList.remove('light');
      }
      
      // Update local storage settings
      const saved = localStorage.getItem('appSettings');
      try {
        const settings = saved ? JSON.parse(saved) : {};
        settings.theme = theme;
        localStorage.setItem('appSettings', JSON.stringify(settings));
      } catch (e) {}
    };

    // Peer lifecycle event handler — triggered by Android native bridge
    window.onPeerEvent = (eventJson: string) => {
      try {
        const event = JSON.parse(eventJson);
        if (event.type === 'joined') {
          toast.info(`${event.displayName} connected`, {
            description: 'New peer joined your node',
            duration: 4000,
          });
        } else if (event.type === 'left') {
          toast(`${event.displayName} disconnected`, {
            duration: 3000,
          });
        }
      } catch (e) {
        console.error("[PEER_EVENT] Failed to parse peer event", e);
      }
    };

    // Activity event handler — triggered by Android native bridge
    window.onActivityEvent = (eventJson: string) => {
      try {
        const event = JSON.parse(eventJson) as ActivityEvent;
        setActivityFeed(prev => [event, ...prev].slice(0, 50));

        // Show toast for activity events (not from Admin to avoid self-notifications)
        const actionLabels: Record<string, string> = {
          upload: '📤 uploaded',
          upload_complete: '✅ finished uploading',
          upload_failed: '❌ failed to upload',
          download: '📥 downloaded',
          delete: '🗑️ deleted',
          rename: '✏️ renamed',
          create_folder: '📁 created folder',
          folder_deleted: '🗑️ deleted folder',
          bulk_delete: '🗑️ bulk deleted',
          bulk_move: '📦 bulk moved',
          role_change: '🔑 role changed for',
          login: '🔓 logged in',
          signup: '🔐 created account',
          guest_access_changed: '👥 guest access changed',
        };
        const label = actionLabels[event.action] || event.action;
        const detail = event.details ? ` (${event.details})` : '';
        toast.info(`${event.actor} ${label} ${event.fileName}${detail}`, {
          duration: 4000,
        });
      } catch (e) {
        console.error("[ACTIVITY_EVENT] Failed to parse activity event", e);
      }
    };

    // Fix 2: Listen for real-time activity events via P2P DataChannel push
    const handleP2PPush = (e: Event) => {
      try {
        const detail = (e as CustomEvent).detail;
        if (detail?.event === 'activity') {
          const activityEvent: ActivityEvent = {
            action: detail.action || 'unknown',
            fileName: detail.fileName || '',
            actor: detail.actor || 'Unknown',
            timestamp: detail.timestamp || Date.now(),
            details: detail.details || '',
          };
          setActivityFeed(prev => [activityEvent, ...prev].slice(0, 50));
          
          const actionLabels: Record<string, string> = {
            upload: '📤 uploaded', upload_complete: '✅ finished uploading',
            upload_failed: '❌ failed to upload', download: '📥 downloaded',
            delete: '🗑️ deleted', rename: '✏️ renamed',
            create_folder: '📁 created folder', folder_deleted: '🗑️ deleted folder',
            bulk_delete: '🗑️ bulk deleted', bulk_move: '📦 bulk moved',
            role_change: '🔑 role changed for', login: '🔓 logged in',
            signup: '🔐 created account', guest_access_changed: '👥 guest access changed',
          };
          const label = actionLabels[activityEvent.action] || activityEvent.action;
          toast.info(`${activityEvent.actor} ${label} ${activityEvent.fileName}`, { duration: 4000 });

          // Refresh storage and files when a file operation completes
          if (['upload', 'upload_complete', 'delete', 'rename', 'create_folder', 'folder_deleted', 'bulk_delete', 'bulk_move'].includes(activityEvent.action)) {
            refreshStorage();
            // We use state functional update to get current path safely since closure might be stale
            setAppStateRaw(current => {
              if (current && current.files && current.files.currentPath !== undefined) {
                // Call refreshFiles asynchronously
                setTimeout(() => refreshFiles(current.files.currentPath), 50);
              }
              return current;
            });
          }
        }
      } catch (e) {
        console.error('[P2P_PUSH] Failed to handle activity push', e);
      }
    };
    window.addEventListener('p2p-push', handleP2PPush);

    // Fix 4: Listen for agent online status — auto-retry auth when agent comes online
    const handleAgentStatus = (e: Event) => {
      const detail = (e as CustomEvent).detail;
      if (detail?.agentOnline) {
        console.log('[AGENT_STATUS] Agent is online, refreshing state');
        toast.success('Node is online', { duration: 3000 });
      } else {
        console.log('[AGENT_STATUS] Agent went offline');
        toast.error('Node went offline', { duration: 3000 });
      }
    };
    window.addEventListener('agent-status', handleAgentStatus);

    return () => {
      window.onPeerEvent = undefined;
      window.onActivityEvent = undefined;
      window.removeEventListener('p2p-push', handleP2PPush);
      window.removeEventListener('agent-status', handleAgentStatus);
    };
  }, [setAppState]);

  const performAuth = async (e: React.FormEvent) => {
    e.preventDefault();
    if (authMode !== 'login') return; // Owner establishment is native-only.
    setAuthError('');
    try {
      const isRemote = !window.Android;
      const baseUrl = isRemote ? '' : 'http://127.0.0.1:8080';
      const endpoint = '/api/auth/verify';
      
      let nodeId = '';
      if (isRemote) {
        const hashString = window.location.hash.includes('?') ? window.location.hash.split('?')[1] : '';
        nodeId = new URLSearchParams(hashString).get('nodeId') || '';
        if (!nodeId) {
          const match = window.location.hash.match(/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i);
          if (match) {
            nodeId = match[1];
          }
        }
        if (nodeId) {
          nodeId = nodeId.trim().toUpperCase();
        }
      }

      const headers: Record<string, string> = { 'Content-Type': 'application/json' };
      if (isRemote && nodeId) {
        headers['X-Node-Id'] = nodeId;
      }

      const url = isRemote 
        ? `${endpoint}?nodeId=${encodeURIComponent(nodeId)}` 
        : `${baseUrl}${endpoint}`;

      const res = await consoleFetch(url, {
        method: 'POST',
        headers: headers,
        body: JSON.stringify({ 
          username: authUsername,
          password: authPassword 
        })
      });

      // Handle non-JSON error responses gracefully
      let data: any = {};
      try {
        data = await res.json();
      } catch {
        // Response body was empty or not JSON
        data = {};
      }

      if (res.ok && typeof data.token === 'string' && data.token && ['OWNER', 'MANAGER', 'EDITOR', 'VIEWER'].includes(data.role)) {
        if (isRemote) {
          sessionStorage.setItem('node_session_token', data.token);
          sessionStorage.setItem('node_role', data.role || 'VIEWER');
          sessionStorage.setItem('node_username', data.username || authUsername.trim().toLowerCase());
        // Also set a canonical login timestamp used by components for transient-401 handling
        try { sessionStorage.setItem('node_login_timestamp', String(Date.now())); } catch(e) {}
        sessionStorage.setItem("cloud_storage_token", data.token);
        // Store credentials for relay re-authentication
        sessionStorage.setItem('can_reauth', 'true');
        sessionStorage.removeItem('node_password_temp');
      } else {
        sessionStorage.setItem("cloud_storage_android_token", data.token);
        sessionStorage.setItem('node_role', data.role || 'VIEWER');
        sessionStorage.setItem('node_username', data.username || authUsername.trim().toLowerCase());
        try { sessionStorage.setItem('node_login_timestamp', String(Date.now())); } catch(e) {}
      }
      // Ensure token is persisted before causing re-render transitions
      // (sessionStorage.setItem is synchronous, but we maintain explicit order)
      setAuthPassword('');
      setIsAuthenticated(true);
      setAuthMode('none');
      toast.success("Signed in");
      if (isRemote) {
        setStep('app');
      } else {
        const hasTut = localStorage.getItem("hasSeenTutorial");
        setStep(hasTut ? "app" : "welcome");
      }
      } else if (data.error === 'LOCAL_OWNER_SETUP_REQUIRED') {
        setAuthPassword('');
        setIsAuthenticated(false);
        setAuthMode('setup');
      } else if (res.status >= 500) {
        setAuthError("Authentication is unavailable. Check the Android host and try again.");
      } else if (res.status === 401) {
        setAuthError("Incorrect username or password.");
      } else if (res.status === 404) {
        setAuthError("No account configured on this node. Set up credentials in the Android app first.");
      } else {
        setAuthError(data.error || `Authentication failed (${res.status})`);
      }
    } catch {
      setAuthError("Cannot reach the node. Check your connection.");
    }
  };

  const contextValue: GlobalContextType = {
    state: appStateRaw,
    refreshStorage,
    refreshNodeStatus,
    refreshFiles
  };

  const isWebConsole = !window.Android;

  return (
    <QueryClientProvider client={queryClient}>
    <AppStateContext.Provider value={contextValue}>
    <ActivityFeedContext.Provider value={activityFeed}>
      <div className={isWebConsole
        ? "w-full h-dvh min-h-dvh overflow-hidden bg-background text-foreground"
        : "w-full h-dvh min-h-dvh overflow-y-auto overflow-x-hidden overscroll-y-contain bg-background text-foreground shadow-2xl shadow-blue-900/5"
      }>
        {step === "loading" && (
          <LoadingScreen onComplete={() => {
            if (!window.Android) {
              // Web console: checkRemoteAuth handles all step transitions.
              // Do NOT override to 'app' here — that causes a race condition
              // where the loading animation fires after checkRemoteAuth set
              // step to 'auth', bypassing authentication entirely.
              return;
            } else {
              if (authMode !== 'none') return;
              const hasSeenTutorial = localStorage.getItem("hasSeenTutorial");
              setStep(hasSeenTutorial ? "app" : "welcome");
            }
          }} />
        )}

        {step === "connect" && (
          <div className="h-full w-full bg-background flex flex-col items-center justify-center p-6 text-foreground relative overflow-hidden">
            <div className="absolute top-[-20%] left-[-10%] w-[50%] h-[50%] bg-primary/20 blur-[120px] rounded-full pointer-events-none" />
            <div className="absolute bottom-[-20%] right-[-10%] w-[50%] h-[50%] bg-purple-500/20 blur-[120px] rounded-full pointer-events-none" />
            
            <div className="z-10 w-full max-w-sm">
              <Card className="bg-card/80 backdrop-blur-xl border-border p-8 shadow-2xl rounded-3xl mx-auto">
                <div className="flex flex-col items-center justify-center pt-8 pb-4">
                  <div className="w-16 h-16 bg-primary/20 rounded-2xl flex items-center justify-center mb-6 shadow-2xl shadow-primary/20">
                    <div className="w-12 h-12 bg-primary rounded-xl flex items-center justify-center">
                      <Cloud className="w-8 h-8 text-primary-foreground" />
                    </div>
                  </div>
                </div>
                <h2 className="text-2xl font-bold text-center text-foreground mb-2">
                  Connect to Node
                </h2>
                <p className="text-xs text-muted-foreground text-center mb-6">
                  Enter a Node ID or Share Link to connect to your storage.
                </p>
                <div className="space-y-4">
                  <Input 
                    name="code"
                    type="text" 
                    id="connect-code-input"
                    placeholder="E.g. 1A2B-3C4D" 
                    className="bg-input-background border-input text-foreground h-12 rounded-xl text-center font-mono tracking-widest" 
                  />
                  <Button 
                    onClick={() => {
                      const input = document.getElementById("connect-code-input") as HTMLInputElement;
                      let code = input?.value?.trim();
                      if (!code) {
                        toast.error("Please enter a Node ID or Share Link");
                        return;
                      }
                      if (code.includes('http')) {
                        try {
                          const url = new URL(code);
                          window.location.href = url.href;
                          window.location.reload();
                          return;
                        } catch(err) {}
                      }
                      const match = code.match(/\/(?:console|node)\/([^/?#]+)/);
                      if (match) {
                        code = match[1];
                      }
                      window.location.hash = `/console/${encodeURIComponent(code)}`;
                      window.location.reload();
                    }}
                    className="w-full h-12 bg-primary hover:bg-primary/90 text-primary-foreground font-bold rounded-xl"
                  >
                    Connect Device
                  </Button>
                </div>
              </Card>
            </div>
          </div>
        )}

        {step === "auth" && (
          <div className="h-full w-full bg-background flex flex-col items-center justify-center p-6 text-foreground relative overflow-hidden">
            
            <div className="z-10 w-full max-w-sm">
              <Card className="bg-card border-border p-8 shadow-2xl rounded-none border-[3px] mx-auto shadow-[8px_8px_0px_0px_rgba(23,23,23,1)]">
                <div className="flex justify-center mb-6">
                  <div className="w-16 h-16 bg-primary rounded-none border-2 border-border flex items-center justify-center shadow-[4px_4px_0px_0px_rgba(23,23,23,1)]">
                    <Cloud className="w-8 h-8 text-primary-foreground" />
                  </div>
                </div>
                <h2 className="text-2xl font-bold text-center text-foreground mb-2">
                  {authMode === 'setup' ? 'Local owner setup required' : 'Node Locked'}
                </h2>
                <p className="text-sm font-medium text-muted-foreground text-center mb-6">
                  {authMode === 'setup'
                    ? 'Open the Android app on the host device to establish or recover its owner, then start the node. Browser signup is disabled.'
                    : 'Enter your node password to continue.'}
                </p>
                {authMode === 'setup' ? (
                  <Button className="w-full" onClick={() => { setAuthError(''); setAuthCheckAttempt(attempt => attempt + 1); }}>Check again</Button>
                ) : <div className="space-y-4">
                  <Input 
                    type="text" 
                    placeholder="Username" 
                    value={authUsername} 
                    onChange={e => setAuthUsername(e.target.value)}
                    className="bg-background border-border border-2 text-foreground h-12 rounded-none shadow-[4px_4px_0px_0px_rgba(23,23,23,1)] focus:translate-x-[2px] focus:translate-y-[2px] focus:shadow-[2px_2px_0px_0px_rgba(23,23,23,1)] transition-all font-bold" 
                  />
                  <Input 
                    type="password" 
                    placeholder="Password" 
                    value={authPassword} 
                    onChange={e => setAuthPassword(e.target.value)}
                    className="bg-background border-border border-2 text-foreground h-12 rounded-none shadow-[4px_4px_0px_0px_rgba(23,23,23,1)] focus:translate-x-[2px] focus:translate-y-[2px] focus:shadow-[2px_2px_0px_0px_rgba(23,23,23,1)] transition-all font-bold" 
                  />
                  {authError && <div className="text-destructive text-sm font-bold text-center">{authError}</div>}
                  <Button 
                    onClick={(e) => {
                      if (!authUsername || !authPassword) {
                        toast.error("Please fill in both username and password");
                        return;
                      }
                      performAuth(e as any);
                    }}
                    className="w-full h-12 bg-primary hover:bg-primary/90 text-primary-foreground font-bold border-2 border-border rounded-none shadow-[4px_4px_0px_0px_rgba(23,23,23,1)] active:translate-x-[4px] active:translate-y-[4px] active:shadow-none transition-all"
                  >
                    Unlock Node Bridge
                  </Button>
                </div>}
              </Card>
            </div>
          </div>
        )}

        {step === "welcome" && (
          <WelcomeScreen 
            onStart={() => setStep("tutorial")} 
            onSkip={() => {
              localStorage.setItem("hasSeenTutorial", "true");
              setStep("app");
            }} 
          />
        )}

        {step === "tutorial" && (
          <AndroidOnboarding 
            onComplete={() => {
              localStorage.setItem("hasSeenTutorial", "true");
              setStep("app");
            }} 
          />
        )}

        {step === "app" && <RouterProvider router={router} />}
      </div>
    </ActivityFeedContext.Provider>
    </AppStateContext.Provider>
    </QueryClientProvider>
  );
}

// === Client-Side Hardening ===
window.addEventListener('unhandledrejection', (event) => {
  console.error("Resource or Promise failed to load:", event.reason);
  // Prevent the app from freezing entirely
  event.preventDefault();
});

window.addEventListener('error', (event) => {
  console.error("Global crash caught:", event.error);
});
// =============================

const rootElement = document.getElementById("root");
if (rootElement) {
  ReactDOM.createRoot(rootElement).render(
    <React.StrictMode>
      <Main />
    </React.StrictMode>
  );
}
