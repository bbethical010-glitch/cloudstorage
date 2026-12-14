import React, { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { AppIcon } from '../components/ui/AppIcon';
import { useParams, useSearchParams } from 'react-router';
import '../styles/v2-theme.css';

import { SideNavV2, NavTabV2 } from '../components/layout/SideNavV2';
import { TopBarV2 } from '../components/layout/TopBarV2';
import { QuickAccessCardsV2 } from '../components/file-browser/QuickAccessCardsV2';
import { FolderGridV2 } from '../components/file-browser/FolderGridV2';
import { FileListV2 } from '../components/file-browser/FileListV2';
import { FloatingActionBarV2 } from '../components/file-browser/FloatingActionBarV2';
import { FileDetailsInspectorV2 } from '../components/file-browser/FileDetailsInspectorV2';
import { NewFolderModalV2 } from '../components/file-browser/NewFolderModalV2';
import { RenameModalV2 } from '../components/file-browser/RenameModalV2';
import { MoveModalV2 } from '../components/file-browser/MoveModalV2';
import { DeleteConfirmModalV2 } from '../components/file-browser/DeleteConfirmModalV2';
import { ShareModalV2 } from '../components/shared/ShareModalV2';
import { FloatingTransferDockV2 } from '../components/transfers/FloatingTransferDockV2';
import { TransfersActivityPageV2 } from '../components/transfers/TransfersActivityPageV2';
import { SettingsViewV2 } from '../components/settings/SettingsViewV2';
import { EmptyStateV2 } from '../components/states/EmptyStateV2';
import { ErrorStateV2 } from '../components/states/ErrorStateV2';
import { LoadingSkeletonV2 } from '../components/states/LoadingSkeletonV2';
import { UnavailableSurfaceV2 } from '../components/states/UnavailableSurfaceV2';
import { ConnectScreenV2 } from '../components/auth/ConnectScreenV2';

import { StorageAdapter } from '../../app/lib/StorageAdapter';
import { useWebRTC } from '../../app/hooks/useWebRTC';
import { useWebRTCStore } from '../../app/stores/useWebRTCStore';
import { browserTransportController, type BrowserTransportMode } from '../../app/lib/p2p/TransportController';
import { useConsoleSession } from '../lib/useConsoleSession';
import { createShare, listShares, revokeShare, type CreateShareParams, type ShareRecord } from '../lib/shareApi';
import { listConsoleFiles, readConsoleDownload } from '../lib/consoleFiles';
import { uploadManager } from '../../app/lib/upload/UploadManager';
import { UploadAmbiguousError, UploadCancelledError } from '../../app/lib/upload/UploadManager';
import { canonicalPath } from '../../app/lib/offline/OfflineContext';
import { tokenDigest } from '../../app/lib/offline/OfflineContext';
import { decryptVaultFile, getVaultKey } from '../../app/lib/crypto';
import { prepareVaultUpload, vaultActionError, type PreparedVaultUpload } from '../lib/vaultUpload';
import { captureOfflineContext, cachedOfflineContext } from '../../app/lib/offline/OfflineContext';
import { getAllActions, enqueue, reviewAction, approveReviewedAction, replayAll, type QueuedAction } from '../../app/components/web/console/ActionQueue';
import { storageMessage } from '../../app/lib/offline/BrowserStore';
import type { FileNode } from '../../app/components/web/console/types';
import { transferStore, useTransferRecords, type TransferScope, type TransferRecord } from '../lib/transferStore';
import { weatherForConsole } from '../lib/weather';
import { classifyRequestFailure, type RequestState } from '../lib/requestState';
import { isTestLogsEnabled, recordTestLog, testLogReport } from '../lib/testDiagnostics';

type V2ConnectionStatus = 'direct' | 'relay' | 'connecting' | 'offline' | 'failed' | 'unknown';
type StorageInfo = { usedBytes: number; freeBytes: number; totalBytes: number };

const unavailableSurfaceLabels: Partial<Record<NavTabV2, string>> = {
  'shared-with-me': 'Shared with Me',
  recent: 'Recent',
  favorites: 'Favorites',
  'bin-trash': 'Bin / Trash',
};

export const WebConsoleV2: React.FC = () => {
  const params = useParams<{ shareCode?: string }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const shareCode = params.shareCode || '';
  const inviteCode = searchParams.get('invite') || new URLSearchParams(window.location.hash.split('?')[1] || '').get('invite') || '';

  const [currentTab, setCurrentTab] = useState<NavTabV2>('my-files');
  const auth = useConsoleSession(shareCode, inviteCode);
  const { session, nodeId, ownerSetupRequired, checkAuthStatus, request } = auth;
  const isAuthenticated = !!session;
  const authenticatedNodeId = session?.nodeId || '';
  const webRtcEnabled = Boolean(session && authenticatedNodeId);
  const { reconnect } = useWebRTC({
    relayUrl: window.location.origin,
    shareCode: authenticatedNodeId,
    enabled: webRtcEnabled,
  });
  const webRtcConnectionState = useWebRTCStore(state => state.connectionState);
  const activeSession = useRef(session);
  activeSession.current = session;
  const nodeLocked = !!nodeId && !auth.checking;
  const [usernameInput, setUsernameInput] = useState<string>('');
  const [passwordInput, setPasswordInput] = useState<string>('');
  const [loginError, setLoginError] = useState<string | null>(null);
  const inviteError = auth.error;

  const useHostLogin = () => {
    const next = new URLSearchParams(searchParams);
    next.delete('invite');
    setPasswordInput('');
    setLoginError(null);
    setSearchParams(next, { replace: true });
  };

  const [queuedActions, setQueuedActions] = useState<QueuedAction[]>([]);
  const [queueError, setQueueError] = useState<string | null>(null);
  const [isReplaying, setIsReplaying] = useState<boolean>(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [connectionStatus, setConnectionStatus] = useState<V2ConnectionStatus>('unknown');
  const connectionStatusRef = useRef<V2ConnectionStatus>('unknown');
  connectionStatusRef.current = connectionStatus;
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [viewMode, setViewMode] = useState<'grid' | 'list'>('grid');
  const testLogsEnabled = isTestLogsEnabled();
  const [testLogsState, setTestLogsState] = useState<'idle' | 'copied' | 'error'>('idle');

  const [storage, setStorage] = useState<StorageInfo>({
    usedBytes: 0,
    freeBytes: 0,
    totalBytes: 0,
  });
  const [storageRequest, setStorageRequest] = useState<RequestState<StorageInfo>>({ status: 'idle' });
  const [shares, setShares] = useState<ShareRecord[]>([]);
  const [sharesRequest, setSharesRequest] = useState<RequestState<readonly ShareRecord[]>>({ status: 'idle' });

  const [files, setFiles] = useState<FileNode[]>([]);
  const filesSnapshot = useRef<FileNode[]>([]);
  const [currentPath, setCurrentPath] = useState<string>('/');
  const [fileRequest, setFileRequest] = useState<RequestState<FileNode[]>>({ status: 'idle', path: '/' });
  const [operationError, setOperationError] = useState<string | null>(null);
  const listingVersion = useRef(0);
  const requestedPath = useRef('/');
  const transferControllers = useRef(new Map<string, AbortController>());
  const transferReasons = useRef(new Map<string, 'cancelled' | 'paused'>());
  const transferSessionId = useMemo(() => crypto.randomUUID(), [session?.token, session?.nodeId]);
  const transfers = useTransferRecords();
  const [browserOnline, setBrowserOnline] = useState(() => typeof navigator === 'undefined' || navigator.onLine);
  useEffect(() => {
    const update = () => setBrowserOnline(navigator.onLine);
    window.addEventListener('online', update);
    window.addEventListener('offline', update);
    return () => { window.removeEventListener('online', update); window.removeEventListener('offline', update); };
  }, []);
  // G2: the console's weather comes only from what the browser verified (connection, its own network,
  // bytes actually moving, and the typed error of the latest file or storage request).
  const consoleWeather = weatherForConsole({
    connection: connectionStatus,
    browserOnline,
    movingFiles: transfers.some((record) => record.status === 'active' || record.status === 'verifying'),
    errorKind: fileRequest.errorKind ?? storageRequest.errorKind ?? null,
  });
  const transferSessionScope = useMemo(() => session ? {
    origin: window.location.origin,
    nodeId: session.nodeId,
    sessionId: transferSessionId,
  } : null, [session, transferSessionId]);
  const transferRequest = useMemo<RequestState<readonly TransferRecord[]>>(() => ({
    status: transferSessionScope ? 'success' : 'idle',
    data: transfers,
  }), [transferSessionScope, transfers]);
  // Typed error screen for the last operation (uploads use host/relay codes; see uploadErrors.ts).
  const operationFailure = useMemo(() => operationError
    ? classifyRequestFailure(new Error(operationError), { connectionStatus: connectionStatusRef.current })
    : null, [operationError]);
  const transferViewRequest = useMemo<RequestState<readonly TransferRecord[]>>(() => {
    if (currentTab !== 'transfers-activity' || !operationError) return transferRequest;
    const failure = classifyRequestFailure(new Error(operationError), { connectionStatus: connectionStatusRef.current });
    return { status: failure.status, message: failure.message, errorKind: failure.kind, data: transfers };
  }, [currentTab, operationError, transferRequest, transfers]);

  useEffect(() => {
    transferStore.setScope(transferSessionScope);
  }, [transferSessionScope]);

  useEffect(() => {
    // A transport result belongs to the authenticated node/session that issued
    // it. Reset the controller before subscribing so a previous console cannot
    // briefly publish direct or relay state for this session.
    browserTransportController.reset();
    if (webRtcEnabled) setConnectionStatus('connecting');
    return browserTransportController.subscribe((mode: BrowserTransportMode) => {
      if (!webRtcEnabled) {
        setConnectionStatus('unknown');
        return;
      }
      if (mode === 'p2p') setConnectionStatus('direct');
      else if (mode === 'relay') setConnectionStatus('relay');
      else if (mode === 'offline') setConnectionStatus('offline');
      else setConnectionStatus('unknown');
    });
  }, [webRtcEnabled, authenticatedNodeId, session?.token]);

  useEffect(() => {
    if (!webRtcEnabled) {
      setConnectionStatus('unknown');
      return;
    }
    if (['connecting', 'signaling', 'ice-gathering', 'dc-opening'].includes(webRtcConnectionState)) {
      setConnectionStatus(previous => previous === 'direct' || previous === 'relay' ? previous : 'connecting');
    } else if (webRtcConnectionState === 'connected') {
      // A WebRTC handshake is only transport readiness. The controller marks
      // direct after a successful P2P request, so do not claim it here.
      setConnectionStatus(previous => previous === 'unknown' ? 'connecting' : previous);
    } else if (webRtcConnectionState === 'fallback' || webRtcConnectionState === 'failed') {
      setConnectionStatus(previous => previous === 'relay' ? 'relay' : 'failed');
    } else if (webRtcConnectionState === 'disconnected') {
      setConnectionStatus(previous => previous === 'unknown' ? 'connecting'
        : previous === 'direct' ? 'offline'
          : previous === 'relay' ? 'relay' : previous === 'failed' ? 'failed' : 'offline');
    }
  }, [webRtcEnabled, webRtcConnectionState]);

  // The controller only publishes mode *changes*. After the phone agent drops and returns, a successful
  // request in an unchanged relay mode emits nothing, so the console stayed on "Connecting to host"
  // while the relay worked (device D6). Probe once and adopt the controller's verified mode.
  const verifyHostPath = useCallback(async () => {
    try {
      const response = await request('/api/storage');
      if (!response.ok) return;
      const mode = browserTransportController.mode;
      if (mode === 'p2p') setConnectionStatus('direct');
      else if (mode === 'relay') setConnectionStatus('relay');
    } catch { /* real transport failures are published by the controller */ }
  }, [request]);

  useEffect(() => {
    const onP2PConnectionChange = (event: Event) => {
      if (!webRtcEnabled) return;
      const status = (event as CustomEvent<{ status?: string }>).detail?.status;
      if (status === 'connected') {
        // The WebRTC event confirms readiness, not that the controller has
        // completed a P2P operation.
        setConnectionStatus(previous => previous === 'direct' || previous === 'relay' ? previous : 'connecting');
      } else if (status === 'disconnected') {
        setConnectionStatus(previous => previous === 'relay' ? 'relay' : 'offline');
      }
    };
    const onAgentStatus = (event: Event) => {
      if (!webRtcEnabled) return;
      const online = (event as CustomEvent<{ agentOnline?: boolean }>).detail?.agentOnline;
      setConnectionStatus(previous => online === false ? 'offline'
        : previous === 'direct' || previous === 'relay' ? previous : 'connecting');
      if (online === true) void verifyHostPath();
    };
    const onConnectionFailed = () => {
      if (webRtcEnabled) setConnectionStatus(previous => previous === 'relay' ? 'relay' : 'failed');
    };
    const onConnectionRestored = () => {
      if (webRtcEnabled) setConnectionStatus(previous => previous === 'direct' || previous === 'relay' ? previous : 'connecting');
    };

    window.addEventListener('p2p-connection-change', onP2PConnectionChange);
    window.addEventListener('agent-status', onAgentStatus);
    window.addEventListener('connection-failed', onConnectionFailed);
    window.addEventListener('connection-restored', onConnectionRestored);
    return () => {
      window.removeEventListener('p2p-connection-change', onP2PConnectionChange);
      window.removeEventListener('agent-status', onAgentStatus);
      window.removeEventListener('connection-failed', onConnectionFailed);
      window.removeEventListener('connection-restored', onConnectionRestored);
    };
  }, [webRtcEnabled, verifyHostPath]);

  // Selection & Modal States
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [activeInspectorFile, setActiveInspectorFile] = useState<FileNode | null>(null);
  const [renameTarget, setRenameTarget] = useState<FileNode | null>(null);
  const [deleteTargets, setDeleteTargets] = useState<FileNode[]>([]);
  const [moveTargets, setMoveTargets] = useState<FileNode[]>([]);
  const [shareTarget, setShareTarget] = useState<FileNode | null>(null);
  const [isNewFolderOpen, setIsNewFolderOpen] = useState<boolean>(false);

  const canUpload = !!session?.permissions.includes('UPLOAD');

  const getHeaders = useCallback((): Record<string, string> => {
    if (!session || sessionStorage.getItem('node_session_token') !== session.token) throw new Error('Sign in to this host again.');
    return { Authorization: `Bearer ${session.token}`, 'X-Node-Id': session.nodeId };
  }, [session]);

  const pauseInFlightTransfers = useCallback((message: string) => {
    for (const [id, controller] of transferControllers.current) {
      transferReasons.current.set(id, 'paused');
      transferStore.update(id, { status: 'paused', error: message });
      controller.abort(new DOMException(message, 'AbortError'));
    }
  }, []);

  useEffect(() => {
    recordTestLog('console.session', { authenticated: isAuthenticated, checking: auth.checking, node: nodeId ? 'present' : 'absent' });
  }, [auth.checking, isAuthenticated, nodeId]);

  useEffect(() => {
    if (auth.error) recordTestLog('auth.error', { kind: 'session-validation' });
  }, [auth.error]);

  useEffect(() => {
    recordTestLog('connection.state', { status: connectionStatus });
  }, [connectionStatus]);

  useEffect(() => {
    if (connectionStatus === 'offline') pauseInFlightTransfers('Host connection lost. Transfer paused; inspect before retrying.');
  }, [connectionStatus, pauseInFlightTransfers]);

  useEffect(() => {
    setUsernameInput('');
    setPasswordInput('');
    setLoginError(null);
  }, [nodeId]);

  const loadQueuedActions = useCallback(async (refreshContext = true) => {
    try {
      let context = await cachedOfflineContext(window.location.origin, getHeaders);
      // The queue is local; only refresh the host context when asked or when the cached one is
      // missing/expired. The 1 s tick used to send /api/offline/context to the phone every second.
      if (navigator.onLine && (refreshContext || !context)) {
        try { context = await captureOfflineContext(window.location.origin, getHeaders); }
        catch { /* ignore */ }
      }
      if (!context) { if (activeSession.current === session) setQueuedActions([]); return; }
      const actions = await getAllActions(context.scope);
      if (activeSession.current === session) setQueuedActions(actions);
    } catch (e) {
      if (activeSession.current === session) setQueueError(storageMessage(e));
    }
  }, [getHeaders, session]);

  const loadStorage = useCallback(async () => {
    if (!session) {
      setStorage({ usedBytes: 0, freeBytes: 0, totalBytes: 0 });
      setStorageRequest({ status: 'idle' });
      return;
    }
    setStorageRequest({ status: 'loading' });
    try {
      const response = await request('/api/storage');
      if (!response.ok) throw new Error(`Storage information unavailable (HTTP ${response.status}).`);
      const value = await response.json();
      if (!['usedBytes', 'freeBytes', 'totalBytes'].every(key => Number.isSafeInteger(value[key]) && value[key] >= 0) ||
          value.totalBytes <= 0 || value.usedBytes > value.totalBytes || value.freeBytes > value.totalBytes) {
        throw new Error('The host returned invalid storage information.');
      }
      setStorage(value);
      setStorageRequest({ status: 'success', data: value });
    } catch (failure) {
      const classified = classifyRequestFailure(failure, { connectionStatus: connectionStatusRef.current });
      setStorage({ usedBytes: 0, freeBytes: 0, totalBytes: 0 });
      setStorageRequest({ status: classified.status, message: classified.message, errorKind: classified.kind });
    }
  }, [request, session]);

  const loadShares = useCallback(async () => {
    if (!session || !['OWNER', 'MANAGER'].includes(session.role)) {
      setShares([]);
      setSharesRequest({ status: 'idle' });
      return;
    }
    setSharesRequest({ status: 'loading' });
    try {
      const value = await listShares({ nodeId: session.nodeId, request, shareOrigin: window.location.origin });
      setShares(value);
      setSharesRequest({ status: value.length === 0 ? 'empty' : 'success', data: value });
    } catch (failure) {
      const classified = classifyRequestFailure(failure, { connectionStatus: connectionStatusRef.current });
      setSharesRequest({ status: classified.status, message: classified.message, errorKind: classified.kind });
    }
  }, [request, session]);

  useEffect(() => { void loadStorage(); }, [loadStorage]);
  useEffect(() => {
    if (currentTab === 'device-settings') void loadShares();
  }, [currentTab, loadShares]);

  useEffect(() => {
    if (isAuthenticated && currentTab === 'my-files') {
      loadQueuedActions();
    }
  }, [isAuthenticated, currentTab, loadQueuedActions]);

  useEffect(() => {
    if (!isAuthenticated) return;
    const interval = setInterval(() => {
      loadQueuedActions(false);
    }, 1000);
    return () => clearInterval(interval);
  }, [isAuthenticated, loadQueuedActions]);

  useEffect(() => {
    if (isAuthenticated && shareCode && currentTab === 'my-files') {
      captureOfflineContext(window.location.origin, getHeaders).catch(() => {});
    }
  }, [isAuthenticated, shareCode, currentTab, getHeaders]);

  const handleUnlockNodeBridge = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoginError(null);
    try {
      await auth.login(usernameInput, passwordInput);
    } catch (err: any) {
      setLoginError(err.message || 'Error verifying credentials.');
    } finally { setPasswordInput(''); }
  };

  // Only host-confirmed metadata is published, and stale folder requests cannot win.
  const loadFiles = useCallback(async (path: string) => {
    const version = ++listingVersion.current;
    requestedPath.current = path;
    setFileRequest({ status: 'loading', path, data: filesSnapshot.current });
    try {
      const items = await listConsoleFiles(path, request);
      if (version !== listingVersion.current) return;
      setFiles(items);
      filesSnapshot.current = items;
      setCurrentPath(path);
      setSelectedIds(new Set());
      setFileRequest({ status: items.length === 0 ? 'empty' : 'success', path, data: items });
      recordTestLog('files.result', { status: items.length === 0 ? 'empty' : 'success', itemCount: items.length });
    } catch (err: any) {
      if (version !== listingVersion.current) return;
      const failure = classifyRequestFailure(err, { connectionStatus: connectionStatusRef.current });
      setFileRequest({ status: failure.status, path, data: filesSnapshot.current, message: failure.message, errorKind: failure.kind });
      recordTestLog('files.error', { status: failure.status, kind: failure.kind });
    } finally {
      // The request state is the source of truth for loading and terminal UI.
    }
  }, [request]);

  const copyTestLogs = useCallback(async () => {
    if (!testLogsEnabled) return;
    try {
      const report = testLogReport({
        authenticated: isAuthenticated,
        connection: connectionStatus,
        transport: browserTransportController.mode,
        viewport: `${window.innerWidth}x${window.innerHeight}`,
        online: navigator.onLine,
      });
      await navigator.clipboard.writeText(report);
      setTestLogsState('copied');
      recordTestLog('diagnostics.copied');
    } catch {
      setTestLogsState('error');
      recordTestLog('diagnostics.copy-failed');
    }
  }, [connectionStatus, isAuthenticated, testLogsEnabled]);

  const retryConnection = useCallback(() => {
    browserTransportController.reset();
    reconnect();
    void loadStorage();
    void loadFiles(requestedPath.current);
  }, [loadFiles, loadStorage, reconnect]);

  useEffect(() => {
    setFiles([]);
    filesSnapshot.current = [];
    setSelectedIds(new Set());
    setActiveInspectorFile(null);
    setRenameTarget(null);
    setDeleteTargets([]);
    setMoveTargets([]);
    setShareTarget(null);
    setIsNewFolderOpen(false);
    setQueuedActions([]);
    setQueueError(null);
    setCurrentPath('/');
    setFileRequest({ status: 'idle', path: '/' });
    setOperationError(null);
    if (isAuthenticated) void loadFiles('/');
    return () => {
      listingVersion.current++;
      transferControllers.current.forEach(controller => controller.abort());
      transferControllers.current.clear();
      transferReasons.current.clear();
    };
  }, [isAuthenticated, loadFiles]);

  // Connect Handler
  const handleConnect = async (code: string, password?: string) => {
    if (!nodeId || !password) throw new Error('A six-digit code cannot authenticate this session. Open the full node link from your Android phone and sign in with your host credentials.');
    await auth.login(usernameInput, password);
  };

  // Toggle Selection
  const handleToggleSelect = (id: string) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const handleSelectAll = (checked: boolean) => {
    if (checked) {
      setSelectedIds(new Set(files.map((f) => f.id)));
    } else {
      setSelectedIds(new Set());
    }
  };

  // File Upload
  const handleUploadFiles = async (selectedFiles: FileList | File[]) => {
    const list = Array.from(selectedFiles);
    if (!canUpload || !session) { setOperationError('This session cannot upload files.'); return; }
    // S14: SecureVault uploads are encrypted in this browser (v1 format) before anything is sent.
    let prepared: PreparedVaultUpload[] = list.map(file => ({ upload: file, displayName: file.name }));
    if (canonicalPath(currentPath).split('/').includes('SecureVault')) {
      if (!navigator.onLine) { setOperationError('Encrypted vault uploads need a live connection to the phone. Nothing was queued.'); return; }
      const key = await getVaultKey();
      if (!key) { setOperationError('Unlock the encrypted vault in Settings before uploading. Nothing was uploaded.'); return; }
      try { prepared = await prepareVaultUpload(list, key); }
      catch (error) { setOperationError(error instanceof Error ? error.message : 'Could not encrypt the files. Nothing was uploaded.'); return; }
    }
    if (!navigator.onLine) {
      try {
        const context = await cachedOfflineContext(window.location.origin, getHeaders);
        if (!context?.permissions.includes('UPLOAD')) throw new Error('Reconnect and verify this host before queuing offline uploads. Nothing was queued.');
        await enqueue({ id: crypto.randomUUID(), type: 'upload', scope: context.scope,
          payload: { files: list, targetPath: currentPath, isFolderUpload: false, displayName: list.map(file => file.name).join(', ') },
          queuedAt: Date.now(), status: 'PENDING', attempts: 0 });
        await loadQueuedActions();
      } catch (error) { setQueueError(storageMessage(error)); }
      return;
    }
    for (const { upload: file, displayName } of prepared) {
      const transferId = crypto.randomUUID();
      const controller = new AbortController();
      transferControllers.current.set(transferId, controller);

      const fail = (error: Error) => {
        if (activeSession.current !== session) return;
        setOperationError(error.message || 'Upload failed; inspect the destination before retrying.');
        const reason = transferReasons.current.get(transferId);
        if (error instanceof UploadAmbiguousError || (error as { ambiguous?: boolean }).ambiguous) {
          transferStore.update(transferId, { status: 'ambiguous', error: error.message });
        } else if (error instanceof UploadCancelledError) {
          transferStore.update(transferId, { status: 'cancelled', error: error.message });
        } else if (reason === 'paused') {
          transferStore.update(transferId, { status: 'paused', error: error.message });
        } else {
          transferStore.update(transferId, { status: 'failed', error: error.message });
        }
      };
      try {
        await uploadManager.enqueue([file], currentPath, session.token, window.location.origin, {
          signal: controller.signal,
          onAccepted: acceptance => {
            const scope: TransferScope = {
              ...transferSessionScope!,
              sourcePath: acceptance.sourcePath,
              destinationPath: acceptance.destinationPath,
              storageId: acceptance.storageId,
              sessionHash: acceptance.sessionHash,
            };
            transferStore.create({ id: transferId, name: displayName, direction: 'upload', progress: 0, bytesTransferred: 0,
              totalBytes: acceptance.totalBytes, status: 'starting', timestamp: Date.now(), updatedAt: Date.now(), scope });
          },
          onProgress: (sent, total, status) => {
            const mapped = status === 'uploading' ? 'active' : status === 'finalizing' || status === 'extracting' || status === 'success' ? 'verifying'
              : status === 'cancelled' ? 'cancelled' : status === 'ambiguous' ? 'ambiguous' : undefined;
            if (mapped) transferStore.update(transferId, { status: mapped, bytesTransferred: sent, totalBytes: total || undefined,
              progress: total ? Math.min(mapped === 'verifying' ? 99 : 100, Math.floor(sent * 100 / total)) : 0 });
          },
          onComplete: result => {
            if (activeSession.current !== session) return;
            if (!result.success || controller.signal.aborted) { fail(new UploadAmbiguousError('Upload publication was not confirmed. Inspect the host before retrying.')); return; }
            transferStore.update(transferId, {
              progress: 100,
              bytesTransferred: result.bytesWritten ?? file.size,
              totalBytes: result.bytesWritten ?? file.size,
              actualHash: result.sha256,
              status: 'completed',
            });
            void loadFiles(currentPath);
          },
          onError: fail,
        }, getHeaders(), (path, init) => request(path, { ...init, signal: controller.signal }));
      } catch (error) { fail(error instanceof Error ? error : new Error('Upload failed.')); }
      finally {
        transferControllers.current.delete(transferId);
        transferReasons.current.delete(transferId);
      }
    }
  };

  const handleFileInputChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const fs = e.target.files;
    if (!fs || fs.length === 0) return;
    const selectedFiles = Array.from(fs);
    e.target.value = '';
    await handleUploadFiles(selectedFiles);
  };

  // Create Folder
  const handleCreateFolder = async (name: string) => {
    // S14: inside SecureVault the adapter stores a fresh encrypted `.vault1` folder name.
    try { await StorageAdapter.createFolder({ name, path: currentPath }, request); }
    catch (error) { throw vaultActionError(error, 'create a folder'); }
    await loadFiles(currentPath);
  };

  // Rename Item
  const handleRenameItem = async (item: FileNode, newName: string) => {
    // Lookup uses the stored (encrypted) path; only the new name is freshly encrypted (S14 contract).
    // The node's /api/rename takes the parent folder as `path` and the stored entry name as `id`
    // (item.id is a SAF content URI, which the node rejects with INVALID_AUTHORIZATION_INPUT).
    const segments = canonicalPath(item.path).split('/');
    const storedName = segments.pop() ?? '';
    try { await StorageAdapter.renameItem({ id: storedName, path: `/${segments.join('/')}`, newName }, request); }
    catch (error) { throw vaultActionError(error, 'rename this item'); }
    setActiveInspectorFile(null);
    await loadFiles(currentPath);
  };

  // Delete Items
  const handleDeleteItems = async (targets: FileNode[]) => {
    try {
      for (const item of targets) await StorageAdapter.deleteItem({ id: item.id, path: item.path }, request);
      setActiveInspectorFile(null);
    } finally { await loadFiles(currentPath); }
  };

  // Move Items
  const handleMoveItems = async (targets: FileNode[], targetFolder: string) => {
    if (targets.some(item => canonicalPath(item.path).split('/').includes('SecureVault')) ||
        canonicalPath(targetFolder).split('/').includes('SecureVault')) throw new Error('Moving encrypted vault items requires a format-aware migration and is unavailable here. Nothing was moved.');
    await StorageAdapter.moveItems({ paths: targets.map(item => item.path), destination: targetFolder }, request);
    await loadFiles(currentPath);
  };

  // Download Item
  const handleDownloadItem = async (item: FileNode) => {
    const transferId = crypto.randomUUID();
    const controller = new AbortController();
    transferControllers.current.set(transferId, controller);

    try {
      if (!session || !transferSessionScope) throw new Error('Session or host changed. Download was not started.');
      const isVault = canonicalPath(item.path).split('/').includes('SecureVault');
      const key = isVault ? await getVaultKey() : null;
      if (isVault && (!key || item.isDirectory)) throw new Error('Encrypted vault download unavailable: unlock the vault and select an individual file.');
      const endpoint = item.isDirectory ? '/api/download-zip' : '/api/file-content';
      const sessionHash = await tokenDigest(session.token);
      const response = await request(`${endpoint}?path=${encodeURIComponent(item.path)}`, { signal: controller.signal });
      if (!response.ok) throw new Error(`Download failed (HTTP ${response.status}). No file was saved.`);
      const contentLength = response.headers.get('Content-Length');
      const totalBytes = contentLength && /^\d+$/.test(contentLength) ? Number(contentLength) : item.size;
      const scope: TransferScope = { ...transferSessionScope, sourcePath: item.path, destinationPath: item.isDirectory ? `${item.name}.zip` : item.name, sessionHash };
      transferStore.create({ id: transferId, name: item.name, direction: 'download', progress: 0, bytesTransferred: 0,
        totalBytes, status: 'starting', timestamp: Date.now(), updatedAt: Date.now(), scope, expectedHash: item.sha256 });
      transferStore.update(transferId, { status: 'active' });
      const received = await readConsoleDownload(response, bytes => {
        transferStore.update(transferId, { bytesTransferred: bytes, totalBytes, progress: totalBytes ? Math.min(99, Math.floor(bytes * 100 / totalBytes)) : 0, status: 'active' });
      }, {
        signal: controller.signal,
        expectedSha256: item.sha256,
        expectedBytes: item.isDirectory ? undefined : item.size,
        onVerifying: () => transferStore.update(transferId, { status: 'verifying' }),
        onVerified: (actualHash, bytes) => transferStore.update(transferId, { actualHash, bytesTransferred: bytes, totalBytes: bytes }),
      });
      const blob = key ? await decryptVaultFile(key, received) : received;
      controller.signal.throwIfAborted();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = item.isDirectory ? `${item.name}.zip` : item.name;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 30_000);
      transferStore.update(transferId, { progress: 100, bytesTransferred: blob.size, totalBytes: blob.size, status: 'completed' });
    } catch (error) {
      setOperationError(error instanceof Error ? error.message : 'Download failed. No file was saved.');
      const reason = transferReasons.current.get(transferId);
      transferStore.update(transferId, { status: reason === 'cancelled' ? 'cancelled' : reason === 'paused' ? 'paused' : 'failed',
        error: error instanceof Error ? error.message : 'Download failed. No file was saved.' });
    } finally {
      transferControllers.current.delete(transferId);
      transferReasons.current.delete(transferId);
    }
  };

  // Create Share Link
  const handleCreateShare = (params: CreateShareParams) => createShare(params, { nodeId, request });

  const handleRevokeShare = useCallback(async (token: string) => {
    await revokeShare(token, { nodeId, request });
    setShares(previous => previous.filter(share => share.token !== token));
    setSharesRequest(previous => ({ ...previous, data: previous.data?.filter(share => share.token !== token) || [] }));
  }, [nodeId, request]);

  // Filtered files & folders
  const filteredFiles = useMemo(() => {
    return files.filter((f) => {
      if (searchQuery.trim() && !f.name.toLowerCase().includes(searchQuery.toLowerCase())) {
        return false;
      }
      return !f.isDirectory;
    });
  }, [files, searchQuery]);

  const folders = useMemo(() => {
    return files.filter((f) => {
      if (searchQuery.trim() && !f.name.toLowerCase().includes(searchQuery.toLowerCase())) {
        return false;
      }
      return f.isDirectory;
    });
  }, [files, searchQuery]);

  const selectedFilesList = useMemo(() => {
    return files.filter((f) => selectedIds.has(f.id));
  }, [files, selectedIds]);

  const isFileSurface = currentTab === 'my-files';
  const isLoadingFiles = fileRequest.status === 'loading';
  const fileRequestFailed = ['error', 'offline', 'expired', 'disconnected'].includes(fileRequest.status);

  if (ownerSetupRequired) {
    return (
      <div className="min-h-screen bg-gs-bg flex flex-col items-center justify-center p-6 select-none font-body">
        <div className="max-w-md w-full bg-gs-surface border-2 border-gs-border p-8 text-center flex flex-col items-center gap-4">
          <div className="w-14 h-14 bg-gs-error-bg border-2 border-gs-border flex items-center justify-center">
            <AppIcon name="key" size={30} className="text-gs-bg" />
          </div>
          <h2 className="font-headline font-black text-xl uppercase tracking-tight text-gs-text">
            Local owner setup required
          </h2>
          <p className="font-body text-sm text-gs-text-2 leading-relaxed">
            Open the Android app on the host device to complete initial setup and set your cloud password.
          </p>
          <button
            onClick={checkAuthStatus}
            className="w-full mt-2 py-3 bg-gs-text text-gs-bg border-2 border-gs-border font-headline font-black text-sm uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all cursor-pointer"
          >
            Check again
          </button>
        </div>
      </div>
    );
  }

  if (!isAuthenticated && nodeLocked) {
    return (
      <div className="min-h-screen bg-gs-bg flex flex-col items-center justify-center p-6 select-none font-body">
        <div className="max-w-md w-full bg-gs-surface border-2 border-gs-border p-8 flex flex-col gap-6">
          <div className="text-center flex flex-col items-center gap-2">
            <div className="w-14 h-14 bg-gs-primary-subtle border-2 border-gs-border flex items-center justify-center mb-1">
              <AppIcon name="lock" size={30} className="text-gs-text" />
            </div>
            <h2 className="font-headline font-black text-2xl uppercase tracking-tight text-gs-text">
              Node Locked
            </h2>
            <p className="font-body text-xs text-gs-text-2">
              {inviteCode ? 'This invitation requires the host owner’s credentials. For your own user account, open the user sign-in link instead.' : 'Enter the username and password created for you in Android Settings → Manage users, or the owner credentials.'}
            </p>
          </div>

          {inviteError && (
            <div role="alert" className="p-3 bg-gs-error-bg text-gs-error border-2 border-gs-error font-headline text-xs font-bold uppercase">
              {inviteError}
            </div>
          )}

          {loginError && (
            <div role="alert" className="p-3 bg-gs-error-bg text-gs-error border-2 border-gs-error font-headline text-xs font-bold uppercase">
              {loginError}
            </div>
          )}

          <form onSubmit={handleUnlockNodeBridge} className="flex flex-col gap-4">
            <div className="flex flex-col gap-1.5">
              <label htmlFor="host-username" className="font-headline font-bold text-xs uppercase text-gs-text">Username</label>
              <input
                id="host-username"
                name="username"
                autoComplete="username"
                autoCapitalize="none"
                spellCheck={false}
                type="text"
                placeholder="Username"
                value={usernameInput}
                onChange={(e) => setUsernameInput(e.target.value)}
                className="w-full bg-gs-bg border-2 border-gs-border py-2.5 px-3.5 font-headline font-bold text-sm text-gs-text focus:outline-none"
              />
            </div>

            <div className="flex flex-col gap-1.5">
              <label htmlFor="host-password" className="font-headline font-bold text-xs uppercase text-gs-text">Password</label>
              <input
                id="host-password"
                name="password"
                autoComplete="current-password"
                type="password"
                placeholder="Password"
                value={passwordInput}
                onChange={(e) => setPasswordInput(e.target.value)}
                className="w-full bg-gs-bg border-2 border-gs-border py-2.5 px-3.5 font-body text-sm text-gs-text focus:outline-none"
              />
            </div>

            <button
              type="submit"
              disabled={auth.canRetryValidation}
              className="w-full mt-2 py-3 bg-gs-text text-gs-bg border-2 border-gs-border font-headline font-black text-sm uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all cursor-pointer"
            >
              Unlock Node Bridge
            </button>
          </form>
          {auth.canRetryValidation && (
            <button type="button" onClick={() => { setLoginError(null); void checkAuthStatus(); }} className="border-2 border-gs-border p-3 font-bold">
              Retry session check
            </button>
          )}
          {inviteCode && (
            <button type="button" onClick={useHostLogin} className="border-2 border-gs-border p-3 font-bold">
              Sign in with host credentials
            </button>
          )}
        </div>
      </div>
    );
  }

  const freeSpaceText = storage.totalBytes > 0 ? `${(storage.freeBytes / 1e9).toFixed(1)} GB Free` : undefined;

  if (auth.checking) return <div role="status" className="p-8">Verifying host session…</div>;

  if (!isAuthenticated) {
    return (
      <div className="relative">
        {(inviteError || auth.error) && (
          <div role="alert" className="fixed top-4 left-1/2 -translate-x-1/2 z-50 p-3 bg-gs-error-bg text-gs-error border-2 border-gs-error font-headline text-xs font-bold uppercase">
            {auth.error || inviteError}
          </div>
        )}
        <ConnectScreenV2
          onConnect={handleConnect}
          defaultConnectCode={undefined}
          storageInfo={freeSpaceText}
        />
      </div>
    );
  }

  return (
    <div className="flex flex-col md:flex-row min-h-screen bg-gs-bg font-body text-gs-text antialiased">
      {canUpload && (
        <input
          type="file"
          ref={fileInputRef}
          style={{ display: 'none' }}
          multiple
          onChange={handleFileInputChange}
        />
      )}

      {/* Side Navigation */}
      <SideNavV2
        currentTab={currentTab}
        onSelectTab={(tab) => {
          setCurrentTab(tab);
          if (tab === 'my-files') {
            loadQueuedActions();
          }
        }}
        onUploadClick={() => fileInputRef.current?.click()}
        phoneName={undefined}
        connectionStatus={connectionStatus}
        weather={consoleWeather}
        storage={storage}
        fileCount={isLoadingFiles || fileRequestFailed || fileRequest.status === 'idle' ? undefined : files.length}
        onDisconnect={() => { void auth.disconnect(); if (inviteCode) useHostLogin(); }}
      />

      {/* Main View Area */}
      <div className="pl-0 md:pl-72 flex flex-col min-h-screen flex-1 min-w-0">
        <TopBarV2
          searchQuery={searchQuery}
          onSearchChange={setSearchQuery}
          viewMode={viewMode}
          onToggleViewMode={setViewMode}
          phoneName={undefined}
          freeSpace={freeSpaceText}
          isOnline={connectionStatus === 'direct' || connectionStatus === 'relay' ? true : connectionStatus === 'offline' || connectionStatus === 'failed' ? false : undefined}
          testLogsEnabled={testLogsEnabled}
          testLogsState={testLogsState}
          onCopyTestLogs={() => { void copyTestLogs(); }}
          onUploadClick={() => fileInputRef.current?.click()}
        />

        <main className="w-full pt-0 md:pt-16 bg-gs-bg flex-1 flex flex-col">
          {['error', 'offline', 'expired', 'disconnected'].includes(storageRequest.status) && (
            <ErrorStateV2
              compact
              kind={storageRequest.errorKind}
              message={storageRequest.message || 'Storage capacity is unavailable. File operations remain scoped to verified host responses.'}
              onRetry={loadStorage}
            />
          )}
          {operationFailure && currentTab !== 'transfers-activity' && (
            <div className="border-2 border-gs-error">
              <ErrorStateV2 compact kind={operationFailure.kind} message={operationFailure.message} onDismiss={() => setOperationError(null)} />
            </div>
          )}
          {queueError && <div role="alert" className="p-4 border-2 border-gs-error text-gs-error">{queueError}</div>}
          {isFileSurface && fileRequestFailed ? (
            <ErrorStateV2 kind={fileRequest.errorKind} message={fileRequest.message} onRetry={retryConnection} />
          ) : isFileSurface && isLoadingFiles ? (
            <LoadingSkeletonV2 />
          ) : currentTab === 'dashboard' ? (
            <div className="p-8 flex flex-col gap-6">
              <QuickAccessCardsV2
                recentFiles={filteredFiles}
                selectedIds={selectedIds}
                onToggleSelect={handleToggleSelect}
                onOpenInspector={setActiveInspectorFile}
              />
            </div>
          ) : currentTab === 'transfers-activity' ? (
            <TransfersActivityPageV2
              transfers={transfers}
              requestState={transferViewRequest}
              onUploadFiles={handleUploadFiles}
              canUpload={canUpload}
              onCancelTransfer={(id) => {
                transferReasons.current.set(id, 'cancelled');
                transferStore.update(id, { status: 'cancelling', error: 'Transfer cancellation requested; waiting for host acknowledgement.' });
                transferControllers.current.get(id)?.abort(new DOMException('Transfer cancelled by the user.', 'AbortError'));
                setOperationError('Transfer cancellation requested. The host will confirm staged-data cleanup when supported.');
              }}
              onClearHistory={() => transferStore.clearHistory()}
              freeSpace={freeSpaceText}
            />
           ) : currentTab === 'device-settings' ? (
             <SettingsViewV2
               requestState={storageRequest}
               onRetry={loadStorage}
               request={request}
               shares={shares}
               sharesState={sharesRequest}
               onRefreshShares={() => { void loadShares(); }}
               onRevokeShare={handleRevokeShare}
               onVaultChanged={() => { void loadFiles(requestedPath.current); }}
               onLogout={() => { void auth.disconnect(); }}
             />
          ) : unavailableSurfaceLabels[currentTab] ? (
            <UnavailableSurfaceV2
              surface={unavailableSurfaceLabels[currentTab]!}
              onBackToFiles={() => setCurrentTab('my-files')}
            />
          ) : (
            <div className="flex flex-col w-full">
              {/* Path & Selection Bar */}
              <div className="px-8 py-5 border-b-2 border-gs-border bg-gs-surface flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div className="flex items-center flex-wrap gap-2 text-xs font-headline font-bold uppercase tracking-wide">
                  <div className="flex items-center gap-1.5 px-2.5 py-1 bg-gs-surface-2 border-2 border-gs-border text-gs-text">
                    <input
                      id="select-all"
                      type="checkbox"
                      checked={files.length > 0 && selectedIds.size === files.length}
                      onChange={(e) => handleSelectAll(e.target.checked)}
                      className="w-4 h-4 rounded-none accent-gs-primary cursor-pointer border-2 border-gs-border"
                    />
                    <label htmlFor="select-all" className="cursor-pointer select-none flex items-center gap-1.5">
                      <span>Select All</span>
                      {selectedIds.size > 0 && (
                        <span className="px-1.5 py-0.2 bg-gs-primary-subtle text-gs-primary-text border border-gs-border text-[10px]">
                          {selectedIds.size} Selected
                        </span>
                      )}
                    </label>
                  </div>
                  <AppIcon name="chevron-right" size={16} className="text-gs-text-3" />
                  <div
                    onClick={() => loadFiles('/')}
                    className="flex items-center gap-1 px-2.5 py-1 bg-gs-surface-2 border-2 border-gs-border text-gs-text hover:bg-gs-primary-subtle cursor-pointer transition-colors"
                  >
                    <span>Storage Root</span>
                  </div>
                  {currentPath !== '/' && (
                    <>
                      <AppIcon name="chevron-right" size={16} className="text-gs-text-3" />
                      <div className="flex items-center gap-1 px-3 py-1 bg-gs-text text-gs-bg border-2 border-gs-border">
                        <AppIcon name="folder" size={16} className="text-gs-bg" />
                        <span>{currentPath.split('/').filter(Boolean).pop()}</span>
                      </div>
                    </>
                  )}
                  <span className="ml-2 text-[11px] font-body text-gs-text-2 lowercase font-medium">
                    / {files.length} items
                  </span>
                </div>

                <div className="flex items-center gap-2">
                  <button
                    onClick={() => loadFiles(currentPath)}
                    aria-label="Refresh Directory"
                    className="p-1.5 bg-gs-bg border-2 border-gs-border text-gs-text hover:bg-gs-primary transition-all"
                    title="Refresh Directory"
                  >
                    <AppIcon name="refresh-cw" size={18} />
                  </button>
                </div>
              </div>

              {/* Drag and Drop Zone — Only for users with upload permission */}
              {canUpload && (
                <div className="px-8 pt-6 pb-2">
                  <div
                    onDragOver={(e) => e.preventDefault()}
                    onDrop={(e) => {
                      e.preventDefault();
                      if (e.dataTransfer.files) handleUploadFiles(e.dataTransfer.files);
                    }}
                    onClick={() => fileInputRef.current?.click()}
                    className="w-full border-2 border-dashed border-gs-border bg-gs-surface/70 hover:bg-gs-primary-subtle/20 hover:border-solid transition-all duration-200 py-3.5 px-6 flex items-center justify-between cursor-pointer group"
                  >
                    <div className="flex items-center gap-3">
                      <div className="w-8 h-8 bg-gs-primary-subtle border-2 border-gs-border flex items-center justify-center text-gs-text group-hover:rotate-12 transition-transform">
                        <AppIcon name="cloud-upload" size={20} />
                      </div>
                      <div>
                        <span className="font-headline font-bold text-xs uppercase tracking-wider block">
                          Drag &amp; drop files anywhere to upload instantly
                        </span>
                        <span className="text-[11px] text-gs-text-2 font-body">
                          Uploads complete only after the host verifies the saved file
                        </span>
                      </div>
                    </div>
                    <div className="flex items-center gap-2">
                      <span className="px-2 py-0.5 border border-gs-border text-[10px] font-headline font-bold uppercase bg-gs-bg">
                        Host-verified uploads
                      </span>
                      <span className="font-headline text-xs font-extrabold uppercase underline decoration-2 group-hover:text-gs-primary-text">
                        Browse PC Files →
                      </span>
                    </div>
                  </div>
                </div>
              )}

              {/* Action Queue */}
              {queuedActions.length > 0 && (
                <div className="px-8 pt-4">
                  <div className="bg-gs-surface border-2 border-gs-border p-5 flex flex-col gap-4">
                    <div className="flex items-center justify-between">
                      <h3 className="font-headline font-black text-sm uppercase tracking-tight text-gs-text">
                        Action Queue ({queuedActions.filter(a => a.status !== 'COMPLETED').length} open)
                      </h3>
                      <button
                        disabled={isReplaying}
                        onClick={async () => {
                          setIsReplaying(true);
                          try {
                            await replayAll(window.location.origin, getHeaders);
                            await loadQueuedActions();
                          } finally {
                            setIsReplaying(false);
                          }
                        }}
                        className="py-1.5 px-3 bg-gs-error-fill border-2 border-gs-border text-gs-on-error font-headline font-bold text-xs uppercase tracking-wider hover:bg-gs-error-bg hover:text-gs-error transition-all cursor-pointer"
                      >
                        Replay / recover
                      </button>
                    </div>

                    <div className="flex flex-col gap-2">
                      {queuedActions.map((action) => (
                        <div
                          key={action.id}
                          className="p-3 bg-gs-bg border border-gs-border flex items-center justify-between gap-4"
                        >
                          <div className="flex flex-col">
                            <span className="font-headline font-bold text-xs text-gs-text">
                              {(action.payload as any)?.displayName || (action.payload as any)?.name || action.id}
                            </span>
                            <span className="font-headline font-extrabold text-[10px] tracking-wider uppercase text-gs-text">
                              {action.status}
                            </span>
                          </div>

                          <div className="flex items-center gap-2">
                            {(action.status === 'NEEDS_REVIEW' || action.status === 'PENDING') && ['delete', 'rename'].includes(action.type) && (
                              <button
                                onClick={async () => {
                                  const reviewed = await reviewAction(action.id, window.location.origin, getHeaders, action.scope);
                                  if (window.confirm(`Approve ${action.type}?`)) {
                                    await approveReviewedAction(action.id, action.scope, reviewed.revision);
                                    await loadQueuedActions();
                                  }
                                }}
                                className="py-1 px-2.5 bg-gs-surface-3 border border-gs-border font-headline font-bold text-xs uppercase hover:bg-gs-text hover:text-gs-bg transition-all cursor-pointer"
                              >
                                Review source
                              </button>
                            )}
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                </div>
              )}

              {/* Main Content */}
              {fileRequest.status === 'empty' ? (
                <EmptyStateV2
                  onCreateFolderClick={() => setIsNewFolderOpen(true)}
                  onUploadClick={() => fileInputRef.current?.click()}
                />
              ) : (
                <div className="px-8 py-6 flex flex-col gap-8">
                  {/* Quick Access Pins */}
                  <QuickAccessCardsV2
                    recentFiles={filteredFiles}
                    selectedIds={selectedIds}
                    onToggleSelect={handleToggleSelect}
                    onOpenInspector={setActiveInspectorFile}
                  />

                  {/* Folders */}
                  <FolderGridV2
                    folders={folders}
                    onOpenFolder={(path) => loadFiles(path)}
                    onCreateFolderClick={() => setIsNewFolderOpen(true)}
                    onOpenOptions={(folder) => setActiveInspectorFile(folder)}
                    hasOptions={(folder) => canonicalPath(folder.path) !== 'SecureVault'}
                  />

                  {/* Files Grid / List */}
                  <FileListV2
                    files={filteredFiles}
                    viewMode={viewMode}
                    selectedIds={selectedIds}
                    onToggleSelect={handleToggleSelect}
                    onDownloadItem={handleDownloadItem}
                    onOpenInspector={setActiveInspectorFile}
                  />
                </div>
              )}
            </div>
          )}
        </main>

        {/* Floating Action Bar */}
        <FloatingActionBarV2
          selectedCount={selectedIds.size}
          onDownload={() => selectedFilesList.forEach(handleDownloadItem)}
          onShare={() => selectedFilesList.length > 0 && setShareTarget(selectedFilesList[0])}
          onMove={() => setMoveTargets(selectedFilesList)}
          onDelete={() => setDeleteTargets(selectedFilesList)}
          onClearSelection={() => setSelectedIds(new Set())}
        />

        {/* Floating Transfer Dock */}
        <FloatingTransferDockV2
          transfers={transfers}
          onExpandTransfers={() => setCurrentTab('transfers-activity')}
        />

        {/* File Inspector Drawer */}
        <FileDetailsInspectorV2
          file={activeInspectorFile}
          isOpen={Boolean(activeInspectorFile)}
          onClose={() => setActiveInspectorFile(null)}
          onDownload={handleDownloadItem}
          onRename={(f) => setRenameTarget(f)}
          onDelete={(f) => setDeleteTargets([f])}
          onShare={(f) => setShareTarget(f)}
        />

        {/* Modals */}
        <NewFolderModalV2
          currentPath={currentPath}
          isOpen={isNewFolderOpen}
          onClose={() => setIsNewFolderOpen(false)}
          onCreateFolder={handleCreateFolder}
        />

        <RenameModalV2
          item={renameTarget}
          isOpen={Boolean(renameTarget)}
          onClose={() => setRenameTarget(null)}
          onRename={handleRenameItem}
        />

        <MoveModalV2
          items={moveTargets}
          currentPath={currentPath}
          isOpen={moveTargets.length > 0}
          onClose={() => setMoveTargets([])}
          onMoveItems={handleMoveItems}
          availableFolders={[{ name: 'Storage Root', path: '/' }, ...folders.map(folder => ({ name: folder.name, path: folder.path }))]}
        />

        <DeleteConfirmModalV2
          items={deleteTargets}
          isOpen={deleteTargets.length > 0}
          onClose={() => setDeleteTargets([])}
          onConfirmDelete={handleDeleteItems}
        />

        <ShareModalV2
          item={shareTarget}
          isOpen={Boolean(shareTarget)}
          onClose={() => setShareTarget(null)}
          onCreateShare={handleCreateShare}
          connectCode={nodeId}
        />
      </div>
    </div>
  );
};
