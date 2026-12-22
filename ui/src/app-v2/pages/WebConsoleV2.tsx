import React, { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { AppIcon } from '../components/ui/AppIcon';
import { IconButton } from '../components/ui/controls';
import { useParams, useSearchParams } from 'react-router';
import '../styles/v2-theme.css';

import { SideNavV2, NavTabV2 } from '../components/layout/SideNavV2';
import { TopBarV2 } from '../components/layout/TopBarV2';
import { QuickAccessCardsV2 } from '../components/file-browser/QuickAccessCardsV2';
import { FolderGridV2 } from '../components/file-browser/FolderGridV2';
import { FileListV2 } from '../components/file-browser/FileListV2';
import { FloatingActionBarV2 } from '../components/file-browser/FloatingActionBarV2';
import { FileDetailsInspectorV2 } from '../components/file-browser/FileDetailsInspectorV2';
import { FilePreviewV2 } from '../components/file-browser/FilePreviewV2';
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
import { BinViewV2, type BinState } from '../components/trash/BinViewV2';
import { BinError, emptyBin, eraseBinItem, fetchBin, followBinWork, restoreBinItem, type BinItem } from '../lib/binApi';
import { LibraryViewV2, type LibraryState } from '../components/library/LibraryViewV2';
import { SharedLinksViewV2 } from '../components/shared/SharedLinksViewV2';
import { addFavorite, fetchFavorites, fetchRecent, parentOf, removeFavorite, type LibraryItem } from '../lib/libraryApi';
import { ConnectScreenV2 } from '../components/auth/ConnectScreenV2';
import { CheckingSignInV2, OwnerSetupRequiredV2, SignInV2 } from '../components/auth/SignInScreensV2';

import { StillWorkingError, StorageAdapter } from '../../app/lib/StorageAdapter';
import { useWebRTC } from '../../app/hooks/useWebRTC';
import { useWebRTCStore } from '../../app/stores/useWebRTCStore';
import { browserTransportController, type BrowserTransportMode } from '../../app/lib/p2p/TransportController';
import { useConsoleSession } from '../lib/useConsoleSession';
import { createShare, listShares, revokeShare, type CreateShareParams, type ShareRecord } from '../lib/shareApi';
import { assertWholeZip, listConsoleFiles, readConsoleDownload, STORAGE_SILENT, STORAGE_SILENT_TITLE } from '../lib/consoleFiles';
import { uploadManager, type SharedUploadContext } from '../../app/lib/upload/UploadManager';
import { UploadAmbiguousError, UploadCancelledError } from '../../app/lib/upload/UploadManager';
import { canonicalPath } from '../../app/lib/offline/OfflineContext';
import { tokenDigest } from '../../app/lib/offline/OfflineContext';
import { decryptVaultFile, getVaultKey } from '../../app/lib/crypto';
import { prepareVaultUpload, vaultActionError, type PreparedVaultUpload } from '../lib/vaultUpload';
import { captureOfflineContext, cachedOfflineContext } from '../../app/lib/offline/OfflineContext';
import { getAllActions, enqueue, reviewAction, approveReviewedAction, replayAll, type QueuedAction } from '../../app/components/web/console/ActionQueue';
import { storageMessage } from '../../app/lib/offline/BrowserStore';
import type { FileNode } from '../../app/components/web/console/types';
import { transferStore, useTransferBatches, useTransferRecords, type TransferScope, type TransferRecord } from '../lib/transferStore';
import { useSideNavLayout } from '../lib/sideNavLayout';
import { filesFromDrop, folderPathOf } from '../lib/folderUpload';
import { useTransferSpeed } from '../lib/transferSpeed';
import { weatherForConsole } from '../lib/weather';
import { connectionHoldMs, useSteadyValue, weatherHoldMs } from '../lib/steadyState';
import { classifyRequestFailure, plainTransportError, type RequestState } from '../lib/requestState';
import { isTestLogsEnabled, recordTestLog, testLogReport } from '../lib/testDiagnostics';

type V2ConnectionStatus = 'direct' | 'relay' | 'connecting' | 'offline' | 'failed' | 'unknown';
type StorageInfo = { usedBytes: number; freeBytes: number; totalBytes: number };

/** Files of one batch being read and sent at the same time: one more than the upload manager sends, so none waits on hashing. */
const FILES_PREPARED_AT_ONCE = 4;
/** How long the delete dialog waits for the phone before it closes and the work goes on in the background. */
const DELETE_DIALOG_MS = 1_500;

/** Plain words for each queued action's state (the stored values stay as they are). */
const queueStatusLabel: Record<string, string> = {
  PENDING: 'Waiting to send',
  REPLAYING: 'Sending…',
  COMPLETED: 'Sent',
  NEEDS_RESELECTION: 'Choose the files again',
  NEEDS_REVIEW: 'Check before sending',
  CONFLICT: 'The folder changed. Add it again.',
  CANCELLED: 'Cancelled',
};


export const WebConsoleV2: React.FC = () => {
  const params = useParams<{ shareCode?: string }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const shareCode = params.shareCode || '';
  const inviteCode = searchParams.get('invite') || new URLSearchParams(window.location.hash.split('?')[1] || '').get('invite') || '';

  const [currentTab, setCurrentTab] = useState<NavTabV2>('my-files');
  // Favorites (kept on the phone, per person) and Recent (newest files from the phone's index).
  const [favoritesState, setFavoritesState] = useState<LibraryState>({ status: 'loading' });
  const [recentState, setRecentState] = useState<LibraryState>({ status: 'loading' });
  const [favoritePaths, setFavoritePaths] = useState<ReadonlySet<string>>(new Set());
  const [pendingFavorites, setPendingFavorites] = useState<ReadonlySet<string>>(new Set());
  // The Bin: deleted items wait on the phone for 30 days. binSupported is true once the phone answered /api/bin,
  // false for older phone apps (they erase on delete), null before we know.
  const [binState, setBinState] = useState<BinState>({ status: 'loading' });
  const [binSupported, setBinSupported] = useState<boolean | null>(null);
  const [binBusy, setBinBusy] = useState<ReadonlySet<string>>(new Set());
  const [binEmptying, setBinEmptying] = useState(false);
  const [binNotice, setBinNotice] = useState<string | null>(null);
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
  const folderInputRef = useRef<HTMLInputElement | null>(null);

  const [connectionStatus, setConnectionStatus] = useState<V2ConnectionStatus>('unknown');
  // What the phone card shows: a drop must last before it shows, so one slow request mid-transfer does not
  // flip the card to "offline" and back (raw status still drives error wording and the test log).
  const steadyConnection = useSteadyValue(connectionStatus, connectionHoldMs);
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

  const [listedFiles, setFiles] = useState<FileNode[]>([]);
  // Items on their way to the Bin: out of the list at once, back in it if the phone can't move them.
  const [leaving, setLeaving] = useState<readonly { path: string; name: string }[]>([]);
  const files = useMemo(() => {
    if (leaving.length === 0) return listedFiles;
    const paths = new Set(leaving.map(item => item.path));
    return listedFiles.filter(file => !paths.has(file.path));
  }, [listedFiles, leaving]);
  const filesSnapshot = useRef<FileNode[]>([]);
  const [currentPath, setCurrentPath] = useState<string>('/');
  const [fileRequest, setFileRequest] = useState<RequestState<FileNode[]>>({ status: 'idle', path: '/' });
  // While a large folder's later pages arrive after its first one is on screen.
  const [listingProgress, setListingProgress] = useState<{ loaded: number; total: number } | null>(null);
  const [operationError, setOperationError] = useState<string | null>(null);
  const listingVersion = useRef(0);
  const requestedPath = useRef('/');
  const transferControllers = useRef(new Map<string, AbortController>());
  const transferReasons = useRef(new Map<string, 'cancelled' | 'paused'>());
  const transferSessionId = useMemo(() => crypto.randomUUID(), [session?.token, session?.nodeId]);
  const transfers = useTransferRecords();
  const transferBatches = useTransferBatches();
  const transferSpeed = useTransferSpeed(transfers, transferBatches);
  const sideNav = useSideNavLayout();
  const [browserOnline, setBrowserOnline] = useState(() => typeof navigator === 'undefined' || navigator.onLine);
  useEffect(() => {
    const update = () => setBrowserOnline(navigator.onLine);
    window.addEventListener('online', update);
    window.addEventListener('offline', update);
    return () => { window.removeEventListener('online', update); window.removeEventListener('offline', update); };
  }, []);
  // G2: the console's weather comes only from what the browser verified (connection, its own network,
  // bytes actually moving, and the typed error of the latest file or storage request).
  const rawConsoleWeather = weatherForConsole({
    connection: steadyConnection,
    browserOnline,
    movingFiles: transfers.some((record) => record.status === 'active' || record.status === 'verifying'),
    errorKind: fileRequest.errorKind ?? storageRequest.errorKind ?? null,
  });
  // "Moving files" holds between two files, and a drop to waiting/off holds until it has lasted.
  const consoleWeather = useSteadyValue(rawConsoleWeather, weatherHoldMs);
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
  const canDelete = !!session?.permissions.includes('DELETE');

  const getHeaders = useCallback((): Record<string, string> => {
    if (!session || sessionStorage.getItem('node_session_token') !== session.token) throw new Error('Please sign in again.');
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
    // Only a loss that has lasted pauses transfers; one failed request during a busy transfer does not.
    if (steadyConnection === 'offline') pauseInFlightTransfers('Host connection lost. Transfer paused; inspect before retrying.');
  }, [steadyConnection, pauseInFlightTransfers]);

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
    if (currentTab === 'device-settings' || currentTab === 'shared-with-me') void loadShares();
  }, [currentTab, loadShares]);

  const loadFavorites = useCallback(async () => {
    if (!session) return;
    setFavoritesState(current => current.status === 'ready' ? current : { status: 'loading' });
    try {
      const items = await fetchFavorites(request);
      setFavoritesState({ status: 'ready', items });
      setFavoritePaths(new Set(items.map(item => item.path)));
    } catch (failure) {
      setFavoritesState({ status: 'error', message: failure instanceof Error ? failure.message : 'Couldn’t load your favorites. Try again.' });
    }
  }, [request, session]);

  const loadRecent = useCallback(async () => {
    if (!session) return;
    setRecentState({ status: 'loading' });
    try {
      setRecentState({ status: 'ready', items: await fetchRecent(request, 50) });
    } catch (failure) {
      setRecentState({ status: 'error', message: failure instanceof Error ? failure.message : 'Couldn’t load recent files. Try again.' });
    }
  }, [request, session]);

  // Favorites load once after the first folder listing arrives (so they never race the connection check), so stars
  // show everywhere; each list refreshes when its page opens.
  const favoritesPrimed = useRef<string | null>(null);
  useEffect(() => {
    const key = session ? `${session.nodeId}:${session.role}` : null;
    if (!key || favoritesPrimed.current === key || !['success', 'empty'].includes(fileRequest.status)) return;
    favoritesPrimed.current = key;
    void loadFavorites();
  }, [session, fileRequest.status, loadFavorites]);
  useEffect(() => {
    if (currentTab === 'favorites') void loadFavorites();
    if (currentTab === 'recent') void loadRecent();
  }, [currentTab, loadFavorites, loadRecent]);

  const toggleFavorite = useCallback(async (path: string) => {
    let canonical: string;
    try { canonical = canonicalPath(path); } catch { return; }
    if (!canonical || pendingFavorites.has(canonical)) return;
    const starred = favoritePaths.has(canonical);
    setPendingFavorites(current => new Set(current).add(canonical));
    try {
      await (starred ? removeFavorite(request, canonical) : addFavorite(request, canonical));
      setFavoritePaths(current => {
        const next = new Set(current);
        if (starred) next.delete(canonical); else next.add(canonical);
        return next;
      });
      if (starred) setFavoritesState(current => current.status === 'ready' ? { status: 'ready', items: current.items.filter(item => item.path !== canonical) } : current);
      else if (currentTab === 'favorites') void loadFavorites();
    } catch (failure) {
      setOperationError(failure instanceof Error ? failure.message : 'Couldn’t change that favorite. Try again.');
    } finally {
      setPendingFavorites(current => { const next = new Set(current); next.delete(canonical); return next; });
    }
  }, [currentTab, favoritePaths, loadFavorites, pendingFavorites, request]);

  const loadBin = useCallback(async () => {
    if (!session) return;
    // Viewers can't delete, so they have no Bin; don't ask the phone.
    if (!canDelete) { setBinState({ status: 'error', kind: 'not-allowed', message: 'Only people who can delete files have a Bin.' }); return; }
    setBinState(current => current.status === 'ready' ? current : { status: 'loading' });
    try {
      const list = await fetchBin(request);
      setBinSupported(true);
      setBinState({ status: 'ready', items: list.items, retentionDays: list.retentionDays });
    } catch (failure) {
      const kind = failure instanceof BinError ? failure.kind : 'failed';
      if (kind === 'unsupported') setBinSupported(false);
      setBinState({ status: 'error', kind, message: failure instanceof Error ? failure.message : 'Couldn’t load the Bin. Try again.' });
    }
  }, [canDelete, request, session]);

  // Learn once (after the first listing, like favorites) whether the phone has a Bin, so the delete dialog can say
  // "Move to Bin" only when it is true. People who can't delete never need it.
  const binPrimed = useRef<string | null>(null);
  useEffect(() => {
    const key = session && canDelete ? `${session.nodeId}:${session.role}` : null;
    if (!key || binPrimed.current === key || !['success', 'empty'].includes(fileRequest.status)) return;
    binPrimed.current = key;
    void loadBin();
  }, [session, canDelete, fileRequest.status, loadBin]);
  useEffect(() => {
    if (currentTab === 'bin-trash') { setBinNotice(null); void loadBin(); }
  }, [currentTab, loadBin]);

  const markBinBusy = (id: string, busy: boolean) => setBinBusy(current => {
    const next = new Set(current);
    if (busy) next.add(id); else next.delete(id);
    return next;
  });

  const eraseFromBin = useCallback(async (item: BinItem) => {
    markBinBusy(item.id, true);
    setBinNotice(null);
    try {
      await eraseBinItem(request, item.id);
      setBinNotice(`Erased ${item.name}.`);
      setBinState(current => current.status === 'ready' ? { ...current, items: current.items.filter(entry => entry.id !== item.id) } : current);
    } catch (failure) {
      setBinNotice(failure instanceof Error ? failure.message : 'Couldn’t erase that. Try again.');
    } finally { markBinBusy(item.id, false); }
  }, [request]);

  const emptyTheBin = useCallback(async () => {
    setBinEmptying(true);
    setBinNotice(null);
    try {
      const erased = await emptyBin(request);
      setBinNotice(erased === null ? 'Emptied the Bin.' : erased === 1 ? 'Erased 1 item.' : `Erased ${erased} items.`);
      await loadBin();
    } catch (failure) {
      setBinNotice(failure instanceof Error ? failure.message : 'Couldn’t empty the Bin. Try again.');
    } finally { setBinEmptying(false); }
  }, [loadBin, request]);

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
  // `quiet` refreshes the folder being looked at after a change (an upload, a new folder, a rename…) without the
  // loading screen and without clearing the selection. It does nothing once the person has gone to another folder.
  const loadFiles = useCallback(async (path: string, options: { quiet?: boolean } = {}) => {
    const quiet = options.quiet === true;
    if (quiet && path !== requestedPath.current) return;
    const version = ++listingVersion.current;
    requestedPath.current = path;
    if (!quiet) { setFileRequest({ status: 'loading', path, data: filesSnapshot.current }); setListingProgress(null); }
    // A folder opening shows its first page at once and fills in as the rest arrives. A background refresh swaps the
    // list only when complete, so a large folder never shrinks to its first page for a moment.
    const showPage = quiet ? undefined : (soFar: readonly FileNode[], total: number) => {
      if (version !== listingVersion.current) return;
      const partial = [...soFar];
      setFiles(partial);
      filesSnapshot.current = partial;
      setCurrentPath(path);
      setSelectedIds(new Set());
      setFileRequest({ status: 'success', path, data: partial });
      setListingProgress({ loaded: partial.length, total });
    };
    try {
      const items = await listConsoleFiles(path, request, showPage);
      if (version !== listingVersion.current) return;
      setListingProgress(null);
      setFiles(items);
      filesSnapshot.current = items;
      setCurrentPath(path);
      if (quiet) setSelectedIds(previous => new Set([...previous].filter(id => items.some(item => item.id === id))));
      else setSelectedIds(new Set());
      setFileRequest({ status: items.length === 0 ? 'empty' : 'success', path, data: items });
      recordTestLog('files.result', { status: items.length === 0 ? 'empty' : 'success', itemCount: items.length, quiet });
    } catch (err: any) {
      if (version !== listingVersion.current) return;
      setListingProgress(null);
      // A failed background refresh keeps what is on screen; the next refresh or action tries again.
      if (quiet) { recordTestLog('files.refresh-failed', {}); return; }
      const failure = classifyRequestFailure(err, { connectionStatus: connectionStatusRef.current });
      setFileRequest({ status: failure.status, path, data: filesSnapshot.current, message: failure.message, errorKind: failure.kind });
      recordTestLog('files.error', { status: failure.status, kind: failure.kind });
    } finally {
      // The request state is the source of truth for loading and terminal UI.
    }
  }, [request]);

  const restoreFromBin = useCallback(async (item: BinItem) => {
    markBinBusy(item.id, true);
    setBinNotice(null);
    try {
      const path = await restoreBinItem(request, item);
      const name = path.split('/').pop() || item.name;
      const parent = path.includes('/') ? path.slice(0, path.lastIndexOf('/')) : '';
      setBinNotice(`Put back ${name} ${parent ? `in ${parent}` : 'in your main folder'}.`);
      setBinState(current => current.status === 'ready' ? { ...current, items: current.items.filter(entry => entry.id !== item.id) } : current);
      // The folder open under "All files" may be the one it went back to.
      void loadFiles(requestedPath.current, { quiet: true });
    } catch (failure) {
      setBinNotice(failure instanceof Error ? failure.message : 'Couldn’t put that back. Try again.');
      if (failure instanceof BinError && failure.kind === 'gone') void loadBin();
    } finally { markBinBusy(item.id, false); }
  }, [loadBin, loadFiles, request]);

  // Recent and Favorites open an item where it lives: a folder opens in All files; a file opens its folder with
  // its details panel showing.
  const openLibraryItem = useCallback(async (item: LibraryItem) => {
    setCurrentTab('my-files');
    if (item.isDirectory) { await loadFiles(item.path); return; }
    await loadFiles(parentOf(item.path));
    const match = filesSnapshot.current.find(file => { try { return canonicalPath(file.path) === item.path; } catch { return false; } });
    if (match) setActiveInspectorFile(match);
    else setOperationError('That file isn’t in its folder any more. It may have been moved or deleted on the phone.');
  }, [loadFiles]);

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
    setLeaving([]);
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
    if (!nodeId || !password) throw new Error('Open the full link from the Enablit app on your phone, then sign in.');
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

  // While files are being sent, the open folder follows along every few seconds, and once more after the last one. A
  // refresh per file kept asking the phone for a list that was out of date before it arrived.
  const sendingRefresh = useRef<{ busy: boolean; again: boolean; last: boolean; quietUntil: number; wake?: () => void }>({ busy: false, again: false, last: false, quietUntil: 0 });
  const refreshWhileSending = useCallback((path: string, last = false) => {
    const state = sendingRefresh.current;
    // After the last file there is nothing to wait for.
    if (last) { state.last = true; state.wake?.(); }
    if (state.busy) { state.again = true; return; }
    state.busy = true;
    void (async () => {
      do {
        const wait = state.quietUntil - Date.now();
        if (wait > 0 && !state.last) await new Promise<void>(resolve => { state.wake = resolve; setTimeout(resolve, wait); });
        state.wake = undefined;
        state.again = false;
        state.last = false;
        const started = Date.now();
        await loadFiles(path, { quiet: true });
        // A large folder takes longer to list, so it is asked for less often.
        state.quietUntil = Date.now() + Math.max(3_000, 3 * (Date.now() - started));
      } while (state.again);
      state.busy = false;
    })();
  }, [loadFiles]);

  // File Upload
  const handleUploadFiles = async (selectedFiles: FileList | File[]) => {
    const list = Array.from(selectedFiles);
    if (!canUpload || !session) { setOperationError('This session cannot upload files.'); return; }
    // S14: SecureVault uploads are encrypted in this browser (v1 format) before anything is sent.
    // A file from an uploaded folder shows where it goes inside that folder (e.g. "Trip/day1/a.jpg").
    let prepared: PreparedVaultUpload[] = list.map(file => ({ upload: file, displayName: folderPathOf(file) || file.name }));
    const isFolderUpload = list.some(file => folderPathOf(file) !== '');
    if (canonicalPath(currentPath).split('/').includes('SecureVault')) {
      if (isFolderUpload) { setOperationError('Folders can’t be sent into SecureVault. Nothing was uploaded.'); return; }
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
          payload: { files: list, targetPath: currentPath, isFolderUpload, displayName: list.map(file => folderPathOf(file) || file.name).join(', ') },
          queuedAt: Date.now(), status: 'PENDING', attempts: 0 });
        await loadQueuedActions();
      } catch (error) { setQueueError(storageMessage(error)); }
      return;
    }
    // Everything picked or dropped at once is one batch, so the dock's bar covers all of it.
    const targetPath = currentPath;
    const batchId = crypto.randomUUID();
    transferStore.createBatch({ id: batchId, direction: 'upload', fileCount: prepared.length,
      totalBytes: prepared.reduce((sum, { upload }) => sum + upload.size, 0) });
    try {
      const shared: SharedUploadContext = {};
      let arrived = false;
      const sendOne = async ({ upload: file, displayName }: PreparedVaultUpload) => {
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
          await uploadManager.enqueue([file], targetPath, session.token, window.location.origin, {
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
                totalBytes: acceptance.totalBytes, status: 'starting', timestamp: Date.now(), updatedAt: Date.now(), scope, batchId });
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
              // The new file appears in place; the folder is not reloaded in front of the person.
              arrived = true;
              refreshWhileSending(targetPath);
            },
            onError: fail,
          }, getHeaders(), (path, init) => request(path, { ...init, signal: controller.signal }), shared);
        } catch (error) { fail(error instanceof Error ? error : new Error('Upload failed.')); }
        finally {
          transferControllers.current.delete(transferId);
          transferReasons.current.delete(transferId);
        }
      };
      // A few files are prepared at once; the upload manager decides how many are sent at once.
      let next = 0;
      const worker = async () => {
        while (next < prepared.length && activeSession.current === session) await sendOne(prepared[next++]);
      };
      await Promise.all(Array.from({ length: Math.min(FILES_PREPARED_AT_ONCE, prepared.length) }, worker));
      if (arrived && activeSession.current === session) refreshWhileSending(targetPath, true);
    } finally { transferStore.endBatch(batchId); }
  };

  const handleFileInputChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const fs = e.target.files;
    if (!fs || fs.length === 0) return;
    const selectedFiles = Array.from(fs);
    e.target.value = '';
    await handleUploadFiles(selectedFiles);
  };

  // Create Folder
  // After a change the folder refreshes in the background: a dialog closes as soon as the phone confirms the change,
  // never waiting for the new listing (a slow listing used to leave "Deleting…" on screen for minutes).
  const refreshInBackground = useCallback((path: string) => { void loadFiles(path, { quiet: true }); }, [loadFiles]);

  // Items the phone confirmed are gone (deleted or moved away) leave this folder's view at once.
  const removeFromView = useCallback((path: string, ids: ReadonlySet<string>) => {
    if (ids.size === 0 || requestedPath.current !== path) return;
    const next = filesSnapshot.current.filter(file => !ids.has(file.id));
    filesSnapshot.current = next;
    setFiles(next);
    setSelectedIds(previous => new Set([...previous].filter(id => !ids.has(id))));
    setFileRequest(previous => previous.path === path && (previous.status === 'success' || previous.status === 'empty')
      ? { ...previous, status: next.length === 0 ? 'empty' : 'success', data: next } : previous);
  }, []);

  const handleCreateFolder = async (name: string) => {
    // S14: inside SecureVault the adapter stores a fresh encrypted `.vault1` folder name.
    try { await StorageAdapter.createFolder({ name, path: currentPath }, request); }
    catch (error) { throw vaultActionError(error, 'create a folder'); }
    refreshInBackground(currentPath);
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
    refreshInBackground(currentPath);
  };

  // Delete Items (to the Bin when the phone has one)
  const deleteOne = async (item: FileNode) => {
    const itemPath = canonicalPath(item.path);
    let working: string | null = null;
    try {
      const answer = await StorageAdapter.deleteItem({ id: item.id, path: item.path }, request) as { working?: unknown } | null;
      if (typeof answer?.working !== 'string') return;
      working = answer.working;
    } catch (error) { if (!(error instanceof StillWorkingError)) throw error; }
    // A large folder: the phone goes on moving it after the request ended. Wait for how it turns out.
    await followBinWork(request, {
      id: working,
      matches: work => work.action === 'delete' && work.path === itemPath,
      isDone: async () => !(await listConsoleFiles(`/${itemPath.split('/').slice(0, -1).join('/')}`, request))
        .some(file => canonicalPath(file.path) === itemPath),
      failed: `Your phone couldn’t move ${item.name} to the Bin. It is still where it was.`,
      abandoned: () => activeSession.current !== session,
    });
  };

  const handleDeleteItems = async (targets: FileNode[]) => {
    const path = currentPath;
    const work = (async () => {
      const gone = new Set<string>();
      try {
        for (const item of targets) {
          await deleteOne(item);
          gone.add(item.id);
        }
        setActiveInspectorFile(null);
      } finally {
        if (activeSession.current === session) {
          removeFromView(path, gone);
          refreshInBackground(path);
        }
      }
    })();
    // The dialog shows a quick refusal itself. Anything longer goes on without it, so the page is never held up.
    const outcome = await Promise.race([
      work.then(() => 'done' as const),
      new Promise<'later'>(resolve => setTimeout(() => resolve('later'), DELETE_DIALOG_MS)),
    ]);
    if (outcome === 'done') return;
    const moving = targets.map(item => ({ path: item.path, name: item.name }));
    setActiveInspectorFile(null);
    setSelectedIds(new Set());
    setLeaving(current => [...current, ...moving]);
    void work
      .catch(error => { if (activeSession.current === session) setOperationError(error instanceof Error ? error.message : 'Couldn’t delete everything. Refresh to see what’s left.'); })
      .finally(() => setLeaving(current => current.filter(item => !moving.includes(item))));
  };

  // Move Items
  const handleMoveItems = async (targets: FileNode[], targetFolder: string) => {
    if (targets.some(item => canonicalPath(item.path).split('/').includes('SecureVault')) ||
        canonicalPath(targetFolder).split('/').includes('SecureVault')) throw new Error('Moving encrypted vault items requires a format-aware migration and is unavailable here. Nothing was moved.');
    const path = currentPath;
    await StorageAdapter.moveItems({ paths: targets.map(item => item.path), destination: targetFolder }, request);
    if (canonicalPath(targetFolder) !== canonicalPath(path)) removeFromView(path, new Set(targets.map(item => item.id)));
    refreshInBackground(path);
  };

  // Download Item (batchId: set when it is one of several downloaded together)
  const downloadOne = async (item: FileNode, batchId?: string) => {
    const transferId = crypto.randomUUID();
    const controller = new AbortController();
    transferControllers.current.set(transferId, controller);

    try {
      if (!session || !transferSessionScope) throw new Error('Session or host changed. Download was not started.');
      const isVault = canonicalPath(item.path).split('/').includes('SecureVault');
      const key = isVault ? await getVaultKey() : null;
      if (isVault && (!key || item.isDirectory)) throw new Error('Encrypted vault download unavailable: unlock the vault and select an individual file.');
      const endpoint = item.isDirectory ? '/api/download-folder' : '/api/file-content';
      const sessionHash = await tokenDigest(session.token);
      const response = await request(`${endpoint}?path=${encodeURIComponent(item.path)}`, { signal: controller.signal });
      if (!response.ok) throw new Error(`Download failed (HTTP ${response.status}). No file was saved.`);
      const contentLength = response.headers.get('Content-Length');
      const totalBytes = contentLength && /^\d+$/.test(contentLength) ? Number(contentLength) : item.size;
      const scope: TransferScope = { ...transferSessionScope, sourcePath: item.path, destinationPath: item.isDirectory ? `${item.name}.zip` : item.name, sessionHash };
      transferStore.create({ id: transferId, name: item.name, direction: 'download', progress: 0, bytesTransferred: 0,
        totalBytes, status: 'starting', timestamp: Date.now(), updatedAt: Date.now(), scope, expectedHash: item.sha256, batchId });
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
      if (item.isDirectory) await assertWholeZip(received);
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

  const handleDownloadItem = (item: FileNode) => downloadOne(item);

  // Several selected items download side by side as one batch.
  const handleDownloadItems = async (items: readonly FileNode[]) => {
    if (items.length === 0) return;
    if (items.length === 1) { await downloadOne(items[0]); return; }
    const batchId = crypto.randomUUID();
    transferStore.createBatch({ id: batchId, direction: 'download', fileCount: items.length,
      totalBytes: items.reduce((sum, item) => sum + (item.isDirectory ? 0 : item.size || 0), 0) });
    try { await Promise.allSettled(items.map(item => downloadOne(item, batchId))); }
    finally { transferStore.endBatch(batchId); }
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

  if (ownerSetupRequired) return <OwnerSetupRequiredV2 onCheckAgain={checkAuthStatus} />;

  if (!isAuthenticated && nodeLocked) {
    return (
      <SignInV2
        inviteCode={inviteCode}
        username={usernameInput}
        password={passwordInput}
        onUsernameChange={setUsernameInput}
        onPasswordChange={setPasswordInput}
        onSubmit={handleUnlockNodeBridge}
        canRetryValidation={auth.canRetryValidation}
        onRetryValidation={() => { setLoginError(null); void checkAuthStatus(); }}
        onDropInvite={useHostLogin}
        errors={[inviteError, loginError]}
      />
    );
  }

  const freeSpaceText = storage.totalBytes > 0 ? `${(storage.freeBytes / 1e9).toFixed(1)} GB free` : undefined;

  if (auth.checking) return <CheckingSignInV2 />;

  if (!isAuthenticated) {
    return (
      <div className="relative">
        {(inviteError || auth.error) && (
          <div role="alert" className="fixed top-4 left-1/2 -translate-x-1/2 z-50 max-w-md rounded-gs-input border-2 border-gs-error bg-gs-error-bg p-3 text-sm text-gs-error">
            {plainTransportError(auth.error || inviteError || '')}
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
    <div
      className="flex flex-col md:flex-row min-h-screen bg-gs-bg font-body text-gs-text"
      style={{ '--gs-nav-w': sideNav.hidden ? '0px' : `${sideNav.width}px` } as React.CSSProperties}
    >
      {canUpload && (
        <input
          type="file"
          ref={fileInputRef}
          style={{ display: 'none' }}
          multiple
          onChange={handleFileInputChange}
        />
      )}
      {canUpload && (
        // The folder picker: every file inside comes with its place in the folder.
        <input
          type="file"
          ref={folderInputRef}
          style={{ display: 'none' }}
          multiple
          data-testid="folder-input"
          {...({ webkitdirectory: '', directory: '' } as Record<string, string>)}
          onChange={handleFileInputChange}
        />
      )}

      {/* Side Navigation: resizable by its right edge, and hidden entirely when the person chooses */}
      {!sideNav.hidden && <SideNavV2
        currentTab={currentTab}
        onSelectTab={(tab) => {
          setCurrentTab(tab);
          if (tab === 'my-files') {
            loadQueuedActions();
          }
        }}
        onUploadClick={() => fileInputRef.current?.click()}
        phoneName={undefined}
        connectionStatus={steadyConnection}
        weather={consoleWeather}
        storage={storage}
        transferSpeed={transferSpeed}
        fileCount={isLoadingFiles || fileRequestFailed || fileRequest.status === 'idle' ? undefined : files.length}
        onDisconnect={() => { void auth.disconnect(); if (inviteCode) useHostLogin(); }}
        width={sideNav.width}
        onResize={sideNav.setWidth}
        onResetWidth={sideNav.resetWidth}
        onHide={() => sideNav.setHidden(true)}
      />}

      {/* Main View Area */}
      <div className="gs-nav-ease pl-0 md:pl-[var(--gs-nav-w,18rem)] flex flex-col min-h-screen flex-1 min-w-0">
        <TopBarV2
          searchQuery={searchQuery}
          onSearchChange={setSearchQuery}
          viewMode={viewMode}
          onToggleViewMode={setViewMode}
          phoneName={undefined}
          freeSpace={freeSpaceText}
          isOnline={steadyConnection === 'direct' || steadyConnection === 'relay' ? true : steadyConnection === 'offline' || steadyConnection === 'failed' ? false : undefined}
          testLogsEnabled={testLogsEnabled}
          testLogsState={testLogsState}
          onCopyTestLogs={() => { void copyTestLogs(); }}
          onUploadClick={() => fileInputRef.current?.click()}
          onUploadFolderClick={() => folderInputRef.current?.click()}
          onShowSidebar={sideNav.hidden ? () => sideNav.setHidden(false) : undefined}
        />

        <main className="w-full pt-0 md:pt-16 bg-gs-bg flex-1 flex flex-col">
          {['error', 'offline', 'expired', 'disconnected'].includes(storageRequest.status) && (
            <ErrorStateV2
              compact
              kind={storageRequest.errorKind}
              message={storageRequest.message || "Couldn't read how much space your drive has. Your files still work."}
              onRetry={loadStorage}
            />
          )}
          {operationFailure && currentTab !== 'transfers-activity' && (
            <div className="rounded-gs-card border-2 border-gs-error">
              <ErrorStateV2 compact kind={operationFailure.kind} message={operationFailure.message} onDismiss={() => setOperationError(null)} />
            </div>
          )}
          {leaving.length > 0 && (
            <div role="status" className="rounded-gs-card border-2 border-gs-outline bg-gs-tint-blue p-4 text-[15px] text-gs-text">
              {binSupported === false ? 'Deleting' : 'Moving'} {leaving.length === 1 ? leaving[0].name : `${leaving.length} items`}{binSupported === false ? '' : ' to the Bin'}… You can carry on meanwhile.
            </div>
          )}
          {queueError && <div role="alert" className="rounded-gs-card border-2 border-gs-error p-4 text-gs-error">{queueError}</div>}
          {/* Each section, and each folder, rises in when it opens. A background refresh of the same folder does not. */}
          <div key={currentTab === 'my-files' ? `my-files:${currentPath}` : currentTab} className="gs-screen-in flex flex-1 flex-col">
            {isFileSurface && fileRequestFailed ? (
              <ErrorStateV2 kind={fileRequest.errorKind} message={fileRequest.message} onRetry={retryConnection}
                title={fileRequest.message === STORAGE_SILENT ? STORAGE_SILENT_TITLE : undefined} />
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
                activeSpeed={transferSpeed}
                hasOpenBatch={transferBatches.some(batch => !batch.ended)}
                requestState={transferViewRequest}
                onUploadFiles={handleUploadFiles}
                canUpload={canUpload}
                onCancelTransfer={(id) => {
                  transferReasons.current.set(id, 'cancelled');
                  transferStore.update(id, { status: 'cancelling', error: 'Stopping… waiting for your phone to confirm.' });
                  transferControllers.current.get(id)?.abort(new DOMException('Transfer cancelled by the user.', 'AbortError'));
                  setOperationError('Stopping that transfer. Your phone will tidy up the part that already arrived.');
                }}
                onClearHistory={() => transferStore.clearHistory()}
                freeSpace={freeSpaceText}
              />
             ) : currentTab === 'device-settings' ? (
               <SettingsViewV2
                 requestState={storageRequest}
                 onRetry={loadStorage}
                 shares={shares}
                 sharesState={sharesRequest}
                 onRefreshShares={() => { void loadShares(); }}
                 onRevokeShare={handleRevokeShare}
                 onLogout={() => { void auth.disconnect(); }}
               />
            ) : currentTab === 'recent' || currentTab === 'favorites' ? (
              <LibraryViewV2
                kind={currentTab}
                state={currentTab === 'recent' ? recentState : favoritesState}
                favoritePaths={favoritePaths}
                pendingPaths={pendingFavorites}
                onRefresh={() => { void (currentTab === 'recent' ? loadRecent() : loadFavorites()); }}
                onOpen={(item) => { void openLibraryItem(item); }}
                onToggleFavorite={(item) => { void toggleFavorite(item.path); }}
              />
            ) : currentTab === 'shared-with-me' ? (
              <SharedLinksViewV2
                canManage={Boolean(session && ['OWNER', 'MANAGER'].includes(session.role))}
                shares={shares}
                sharesState={sharesRequest}
                onRefresh={() => { void loadShares(); }}
                onRevoke={handleRevokeShare}
              />
            ) : currentTab === 'bin-trash' ? (
              <BinViewV2
                state={binState}
                busyIds={binBusy}
                emptying={binEmptying}
                notice={binNotice}
                onRefresh={() => { setBinNotice(null); void loadBin(); }}
                onRestore={(item) => { void restoreFromBin(item); }}
                onErase={eraseFromBin}
                onEmpty={emptyTheBin}
              />
            ) : (
              <div className="flex flex-col w-full">
                {/* Where you are, how much is here, and selection */}
                <div className="flex flex-col gap-4 px-7 pt-7 md:flex-row md:items-end md:justify-between">
                  <div className="min-w-0">
                    {currentPath !== '/' && (
                      <button
                        type="button"
                        onClick={() => loadFiles('/')}
                        className="mb-1 inline-flex items-center gap-1 rounded-gs-button text-[15px] font-semibold text-gs-text underline decoration-2 underline-offset-4 hover:text-gs-primary-text focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus"
                      >
                        <AppIcon name="arrow-left" size={16} />
                        <span>Your files</span>
                      </button>
                    )}
                    <h1 className="truncate text-[40px] leading-[48px] font-bold text-gs-text">
                      {currentPath === '/' ? 'Your files' : currentPath.split('/').filter(Boolean).pop()}
                    </h1>
                    <p className="mt-1 flex flex-wrap items-center gap-x-2 text-[15px] leading-[22px] tabular-nums text-gs-text-2">
                      <span>
                        <span>{files.length.toLocaleString()} {files.length === 1 ? 'item' : 'items'}</span>
                        {selectedIds.size > 0 && <span>, {selectedIds.size} selected</span>}
                      </span>
                      {listingProgress && (
                        <span role="status" className="inline-flex items-center gap-1.5">
                          <AppIcon name="loader-circle" size={14} className="animate-spin" />
                          Loading {listingProgress.loaded.toLocaleString()} of {listingProgress.total.toLocaleString()}…
                        </span>
                      )}
                    </p>
                  </div>

                  <div className="flex shrink-0 items-center gap-2">
                    <label htmlFor="select-all" className="flex h-11 cursor-pointer items-center gap-2 rounded-gs-button border-2 border-gs-outline bg-gs-surface px-3.5 font-headline text-[15px] font-semibold text-gs-text select-none hover:bg-gs-surface-2">
                      <input
                        id="select-all"
                        type="checkbox"
                        checked={files.length > 0 && selectedIds.size === files.length}
                        onChange={(e) => handleSelectAll(e.target.checked)}
                        className="h-[18px] w-[18px] cursor-pointer accent-gs-primary"
                      />
                      Select all
                    </label>
                    <IconButton icon="refresh-cw" label="Refresh this folder" onClick={() => loadFiles(currentPath)} className="h-11! w-11! border-2 border-gs-outline bg-gs-surface" />
                  </div>
                </div>

                {/* Drag and Drop Zone — Only for users with upload permission */}
                {canUpload && (
                  <div className="px-7 pt-7">
                    <div
                      onDragOver={(e) => e.preventDefault()}
                      onDrop={(e) => {
                        e.preventDefault();
                        // Folders are walked to every file inside them (read now: the drop's data is gone afterwards).
                        filesFromDrop(e.dataTransfer)
                          .then(files => { if (files.length > 0) void handleUploadFiles(files); })
                          .catch(error => setOperationError(error instanceof Error ? error.message : 'Couldn’t read what was dropped. Nothing was sent.'));
                      }}
                      onClick={() => fileInputRef.current?.click()}
                      className="group flex w-full cursor-pointer flex-wrap items-center justify-between gap-x-6 gap-y-3 rounded-gs-card border-2 border-dashed border-gs-outline bg-gs-surface px-[18px] py-4 transition-colors hover:bg-gs-tint-mustard"
                    >
                      <div className="flex flex-[1_1_240px] items-center gap-3.5">
                        <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-secondary text-gs-on-secondary">
                          <AppIcon name="cloud-upload" size={22} />
                        </div>
                        <div>
                          <span className="block font-headline text-[17px] font-semibold text-gs-text">
                            Drop files or folders here to send them to your phone
                          </span>
                          <span className="block text-sm text-gs-text">
                            A file counts as sent only once your phone confirms it’s saved.
                          </span>
                        </div>
                      </div>
                      <div className="flex items-center gap-5">
                        <span className="font-headline text-[15px] font-semibold text-gs-text underline decoration-2 underline-offset-4">
                          Choose files
                        </span>
                        <button
                          type="button"
                          onClick={(e) => { e.stopPropagation(); folderInputRef.current?.click(); }}
                          className="text-[15px] font-semibold text-gs-text underline decoration-2 underline-offset-4"
                        >
                          Choose a folder
                        </button>
                      </div>
                    </div>
                  </div>
                )}

                {/* Action Queue */}
                {queuedActions.length > 0 && (
                  <div className="px-7 pt-7">
                    <div className="flex flex-col gap-4 rounded-gs-card border-2 border-gs-outline bg-gs-surface p-5">
                      <div className="flex items-center justify-between">
                        <h3 className="text-lg font-semibold text-gs-text">
                          Waiting to send ({queuedActions.filter(a => a.status !== 'COMPLETED').length})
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
                          className="rounded-gs-button border-2 border-gs-outline bg-gs-surface px-3 py-1.5 text-sm font-semibold text-gs-text hover:bg-gs-surface-2 transition-colors"
                        >
                          Send now
                        </button>
                      </div>

                      <div className="flex flex-col gap-2">
                        {queuedActions.map((action) => (
                          <div
                            key={action.id}
                            className="rounded-gs-input bg-gs-surface-2 p-3 flex items-center justify-between gap-4"
                          >
                            <div className="flex flex-col">
                              <span className="font-headline text-[15px] font-semibold text-gs-text">
                                {(action.payload as any)?.displayName || (action.payload as any)?.name || action.id}
                              </span>
                              <span className="text-xs text-gs-text-2">
                                {queueStatusLabel[action.status] ?? action.status}
                              </span>
                            </div>

                            <div className="flex items-center gap-2">
                              {(action.status === 'NEEDS_REVIEW' || action.status === 'PENDING') && ['delete', 'rename'].includes(action.type) && (
                                <button
                                  onClick={async () => {
                                    const reviewed = await reviewAction(action.id, window.location.origin, getHeaders, action.scope);
                                    if (window.confirm(`Go ahead and ${action.type === 'delete' ? 'delete' : 'rename'} it?`)) {
                                      await approveReviewedAction(action.id, action.scope, reviewed.revision);
                                      await loadQueuedActions();
                                    }
                                  }}
                                  className="rounded-gs-button border-2 border-gs-outline bg-gs-surface px-3 py-1 text-sm font-semibold text-gs-text hover:bg-gs-surface-2"
                                >
                                  Check it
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
                {fileRequest.status === 'empty' || (leaving.length > 0 && files.length === 0) ? (
                  <EmptyStateV2
                    onCreateFolderClick={() => setIsNewFolderOpen(true)}
                    onUploadClick={() => fileInputRef.current?.click()}
                  />
                ) : (
                  <div className="flex flex-col gap-7 px-7 pt-7 pb-24">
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
          </div>
        </main>

        {/* Floating Action Bar */}
        <FloatingActionBarV2
          selectedCount={selectedIds.size}
          onDownload={() => { void handleDownloadItems(selectedFilesList); }}
          onShare={() => selectedFilesList.length > 0 && setShareTarget(selectedFilesList[0])}
          onMove={() => setMoveTargets(selectedFilesList)}
          onDelete={() => setDeleteTargets(selectedFilesList)}
          onClearSelection={() => setSelectedIds(new Set())}
        />

        {/* Floating Transfer Dock */}
        <FloatingTransferDockV2
          transfers={transfers}
          batches={transferBatches}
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
          isFavorite={(() => { try { return activeInspectorFile ? favoritePaths.has(canonicalPath(activeInspectorFile.path)) : false; } catch { return false; } })()}
          favoriteBusy={(() => { try { return activeInspectorFile ? pendingFavorites.has(canonicalPath(activeInspectorFile.path)) : false; } catch { return false; } })()}
          onToggleFavorite={(f) => { void toggleFavorite(f.path); }}
          preview={activeInspectorFile && !activeInspectorFile.isDirectory
            ? <FilePreviewV2 key={activeInspectorFile.path} file={activeInspectorFile} request={request} nodeId={authenticatedNodeId} />
            : undefined}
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
          availableFolders={[{ name: 'Your files', path: '/' }, ...folders.map(folder => ({ name: folder.name, path: folder.path }))]}
        />

        <DeleteConfirmModalV2
          items={deleteTargets}
          isOpen={deleteTargets.length > 0}
          onClose={() => setDeleteTargets([])}
          onConfirmDelete={handleDeleteItems}
          toBin={binSupported === true}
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
