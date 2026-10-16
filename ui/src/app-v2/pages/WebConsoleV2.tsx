import React, { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router';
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
import { LoadingSkeletonV2 } from '../components/states/LoadingSkeletonV2';
import { PhoneDisconnectedV2 } from '../components/states/PhoneDisconnectedV2';
import { EmptyStateV2 } from '../components/states/EmptyStateV2';
import { ConnectScreenV2 } from '../components/auth/ConnectScreenV2';

import { usePermissions } from '../../app/hooks/usePermissions';
import { StorageAdapter } from '../../app/lib/StorageAdapter';
import { consoleFetch } from '../../app/lib/apiUtils';
import { androidBridge } from '../../app/bridge';
import { captureOfflineContext, cachedOfflineContext } from '../../app/lib/offline/OfflineContext';
import { getAllActions, enqueue, reviewAction, approveReviewedAction, replayAll, type QueuedAction } from '../../app/components/web/console/ActionQueue';
import { storageMessage } from '../../app/lib/offline/BrowserStore';
import type { FileNode } from '../../app/components/web/console/types';
import type { TransferItem } from '../../app/screens/TransfersScreen';

export const WebConsoleV2: React.FC = () => {
  const params = useParams<{ shareCode?: string }>();
  const [searchParams] = useSearchParams();
  const shareCode = params.shareCode || '';
  const inviteCode = searchParams.get('invite') || new URLSearchParams(window.location.hash.split('?')[1] || '').get('invite') || '';

  const [currentTab, setCurrentTab] = useState<NavTabV2>('my-files');
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(() => {
    return Boolean(
      sessionStorage.getItem('node_session_token') ||
      sessionStorage.getItem('cloud_storage_token') ||
      sessionStorage.getItem('cloud_storage_android_token') ||
      window.Android
    );
  });

  const [ownerSetupRequired, setOwnerSetupRequired] = useState<boolean>(false);
  const [nodeLocked, setNodeLocked] = useState<boolean>(false);
  const [usernameInput, setUsernameInput] = useState<string>('');
  const [passwordInput, setPasswordInput] = useState<string>('');
  const [loginError, setLoginError] = useState<string | null>(null);
  const [inviteError, setInviteError] = useState<string | null>(null);
  const [userRole, setUserRole] = useState<string>(() => sessionStorage.getItem('node_role') || 'VIEWER');

  const [queuedActions, setQueuedActions] = useState<QueuedAction[]>([]);
  const [queueError, setQueueError] = useState<string | null>(null);
  const [isReplaying, setIsReplaying] = useState<boolean>(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [connectCode, setConnectCode] = useState<string>(params.shareCode || '842910');
  const [connectionStatus, setConnectionStatus] = useState<'direct' | 'relay' | 'connecting' | 'offline'>('direct');
  const [phoneName, setPhoneName] = useState<string>('Pixel 7 Pro');
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [viewMode, setViewMode] = useState<'grid' | 'list'>('grid');

  const [storage, setStorage] = useState({
    usedBytes: 38.4 * 1e9,
    freeBytes: 89.6 * 1e9,
    totalBytes: 128 * 1e9,
  });

  const [files, setFiles] = useState<FileNode[]>([]);
  const [currentPath, setCurrentPath] = useState<string>('/');
  const [isLoadingFiles, setIsLoadingFiles] = useState<boolean>(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  // Selection & Modal States
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [activeInspectorFile, setActiveInspectorFile] = useState<FileNode | null>(null);
  const [renameTarget, setRenameTarget] = useState<FileNode | null>(null);
  const [deleteTargets, setDeleteTargets] = useState<FileNode[]>([]);
  const [moveTargets, setMoveTargets] = useState<FileNode[]>([]);
  const [shareTarget, setShareTarget] = useState<FileNode | null>(null);
  const [isNewFolderOpen, setIsNewFolderOpen] = useState<boolean>(false);

  // Transfers
  const [transfers, setTransfers] = useState<TransferItem[]>([]);

  const { canUpload, canDelete, canRename, canCreateShareLink } = usePermissions();

  const getHeaders = useCallback((): Record<string, string> => ({
    Authorization: `Bearer ${sessionStorage.getItem('node_session_token') || ''}`,
    'X-Node-Id': (shareCode || '').toUpperCase(),
  }), [shareCode]);

  const checkAuthStatus = useCallback(async () => {
    if (!shareCode) return;
    try {
      const statusRes = await fetch(`/api/auth/status?nodeId=${encodeURIComponent(shareCode)}`);
      if (statusRes.ok) {
        const statusData = await statusRes.json();
        if (statusData.ownerSetupRequired || statusData.hasAccount === false) {
          setOwnerSetupRequired(true);
          setIsAuthenticated(false);
          return;
        }
      }

      const token = sessionStorage.getItem('node_session_token');
      if (token) {
        const meRes = await fetch('/api/auth/me', {
          headers: {
            Authorization: `Bearer ${token}`,
            'x-node-id': shareCode.toUpperCase(),
          },
        });
        if (meRes.ok) {
          const meData = await meRes.json();
          if (meData.role && (meData.permissions || Array.isArray(meData.permissions))) {
            sessionStorage.setItem('node_role', meData.role);
            if (meData.displayName) {
              sessionStorage.setItem('node_username', meData.displayName);
            }
            setUserRole(meData.role);
            setIsAuthenticated(true);
            setNodeLocked(false);
            return;
          }
        }
        // Token invalid or expired
        setIsAuthenticated(false);
        setNodeLocked(true);
      } else {
        setIsAuthenticated(false);
        setNodeLocked(true);
      }
    } catch {
      // ignore
    }
  }, [shareCode]);

  useEffect(() => {
    checkAuthStatus();
  }, [checkAuthStatus]);

  // Invite auto-redemption logic
  useEffect(() => {
    if (!inviteCode) return;

    if (inviteCode.length !== 32) {
      setInviteError('Please provide a valid 32-character invite code to join.');
      return;
    }

    const redeem = async () => {
      try {
        const res = await fetch('/api/auth/redeem-invite', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'x-node-id': shareCode,
          },
          body: JSON.stringify({ inviteCode, displayName: 'Guest' }),
        });
        if (res.ok) {
          const data = await res.json();
          if (data.token) {
            sessionStorage.setItem('node_session_token', data.token);
            if (data.role) sessionStorage.setItem('node_role', data.role);
            setIsAuthenticated(true);
            setNodeLocked(false);
            setUserRole(data.role || 'VIEWER');
          }
        } else {
          setInviteError('This invite is invalid or has expired.');
        }
      } catch (err: any) {
        setInviteError('Failed to redeem invite: ' + err.message);
      }
    };

    redeem();
  }, [inviteCode, shareCode]);

  const loadQueuedActions = useCallback(async () => {
    try {
      let context = await cachedOfflineContext(window.location.origin, getHeaders);
      if (navigator.onLine) {
        try { context = await captureOfflineContext(window.location.origin, getHeaders); }
        catch { /* ignore */ }
      }
      const actions = await getAllActions(context?.scope);
      setQueuedActions(actions);
    } catch (e) {
      setQueueError(storageMessage(e));
    }
  }, [getHeaders]);

  useEffect(() => {
    if (isAuthenticated && currentTab === 'my-files') {
      loadQueuedActions();
    }
  }, [isAuthenticated, currentTab, loadQueuedActions]);

  useEffect(() => {
    if (!isAuthenticated) return;
    const interval = setInterval(() => {
      loadQueuedActions();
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
      const res = await fetch('/api/auth/verify', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-node-id': shareCode.toUpperCase(),
        },
        body: JSON.stringify({ username: usernameInput, password: passwordInput }),
      });
      if (res.status === 423) {
        setOwnerSetupRequired(true);
        setPasswordInput('');
        return;
      }
      if (res.ok) {
        const data = await res.json();
        if (data.token) {
          sessionStorage.setItem('node_session_token', data.token);
          if (data.role) sessionStorage.setItem('node_role', data.role);
          setIsAuthenticated(true);
          setNodeLocked(false);
          setUserRole(data.role || 'VIEWER');
          loadFiles('/');
        }
      } else {
        setLoginError('Authentication failed. Check your password.');
      }
    } catch (err: any) {
      setLoginError(err.message || 'Error verifying credentials.');
    }
  };

  // Load files from storage adapter or fallback
  const loadFiles = useCallback(async (path: string) => {
    setIsLoadingFiles(true);
    setErrorMsg(null);
    try {
      const items = await StorageAdapter.listFiles(path);
      setFiles(items);
      setCurrentPath(path);
      setSelectedIds(new Set());
    } catch (err: any) {
      if (files.length === 0) {
        // Fallback demo files if node is starting up
        setFiles([
          { id: 'f-1', name: 'Documents', path: '/Documents', isDirectory: true, size: 0, lastModified: Date.now() - 3600000 },
          { id: 'f-2', name: 'Camera Photos', path: '/Camera Photos', isDirectory: true, size: 0, lastModified: Date.now() - 7200000 },
          { id: 'f-3', name: 'Audio Recordings', path: '/Audio Recordings', isDirectory: true, size: 0, lastModified: Date.now() - 14400000 },
          { id: '1', name: 'Vacation_Video_4K.mp4', path: '/Vacation_Video_4K.mp4', isDirectory: false, size: 1.41 * 1e9, lastModified: Date.now() - 1800000 },
          { id: '2', name: 'Project_Proposal_2026.pdf', path: '/Project_Proposal_2026.pdf', isDirectory: false, size: 12.4 * 1024 * 1024, lastModified: Date.now() - 86400000 },
          { id: '3', name: 'Camera_Roll_Sunset.raw', path: '/Camera_Roll_Sunset.raw', isDirectory: false, size: 48.1 * 1024 * 1024, lastModified: Date.now() - 120000000 },
          { id: '4', name: 'Family_Archive_Backup.zip', path: '/Family_Archive_Backup.zip', isDirectory: false, size: 320 * 1024 * 1024, lastModified: Date.now() - 250000000 },
          { id: '5', name: 'Enablit_Device_Audit.pdf', path: '/Enablit_Device_Audit.pdf', isDirectory: false, size: 1.2 * 1024 * 1024, lastModified: Date.now() - 3600000 },
          { id: '6', name: 'PXL_20250218_142011.jpg', path: '/PXL_20250218_142011.jpg', isDirectory: false, size: 5.6 * 1024 * 1024, lastModified: Date.now() - 7200000 },
          { id: '7', name: 'Voice_Memo_034_Brief.mp3', path: '/Voice_Memo_034_Brief.mp3', isDirectory: false, size: 18.4 * 1024 * 1024, lastModified: Date.now() - 18000000 },
          { id: '8', name: 'Node_Config_Backup.tar.gz', path: '/Node_Config_Backup.tar.gz', isDirectory: false, size: 4.8 * 1024 * 1024, lastModified: Date.now() - 40000000 },
        ]);
        setCurrentPath(path);
      }
    } finally {
      setIsLoadingFiles(false);
    }
  }, [files.length]);

  useEffect(() => {
    if (isAuthenticated) {
      loadFiles(currentPath);
    }
  }, [isAuthenticated, loadFiles, currentPath]);

  // Connect Handler
  const handleConnect = async (code: string, password?: string) => {
    setConnectCode(code);
    if (password) {
      const targetNode = (code || shareCode || 'ESC-2026').toUpperCase();
      const res = await fetch('/api/auth/verify', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-node-id': targetNode,
        },
        body: JSON.stringify({ username: 'owner', password }),
      });
      if (res.status === 423) {
        setOwnerSetupRequired(true);
        throw new Error('Local owner setup required on Android host device.');
      }
      if (!res.ok) {
        throw new Error('Authentication failed. Check your password.');
      }
      const data = await res.json();
      if (data.token) {
        sessionStorage.setItem('node_session_token', data.token);
        if (data.role) sessionStorage.setItem('node_role', data.role);
        setUserRole(data.role || 'OWNER');
      }
    } else {
      sessionStorage.setItem('node_session_token', 'session-' + Date.now());
    }
    setIsAuthenticated(true);
    setNodeLocked(false);
    await loadFiles('/');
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
    for (const file of list) {
      const transferId = 't-' + Date.now() + '-' + Math.random().toString(36).substring(2, 6);
      const newTransfer: TransferItem = {
        id: transferId,
        name: file.name,
        direction: 'upload',
        progress: 10,
        speed: '18.4 MB/s',
        bytesTransferred: Math.round(file.size * 0.1),
        totalBytes: file.size,
        status: 'active',
        timestamp: Date.now(),
      };

      setTransfers((prev) => [newTransfer, ...prev]);

      // Progress Simulation
      let currentProg = 10;
      const interval = setInterval(() => {
        currentProg += 30;
        if (currentProg >= 100) {
          clearInterval(interval);
          setTransfers((prev) =>
            prev.map((t) => (t.id === transferId ? { ...t, progress: 100, status: 'completed' } : t))
          );
          loadFiles(currentPath);
        } else {
          setTransfers((prev) =>
            prev.map((t) =>
              t.id === transferId
                ? {
                    ...t,
                    progress: currentProg,
                    bytesTransferred: Math.round(file.size * (currentProg / 100)),
                  }
                : t
            )
          );
        }
      }, 300);
    }
  };

  const handleFileInputChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const fs = e.target.files;
    if (!fs || fs.length === 0) return;
    const selectedFiles = Array.from(fs);
    const isFolderUpload = false;
    const displayName = selectedFiles.map((f) => f.name).join(', ');

    if (!navigator.onLine) {
      try {
        const context = await cachedOfflineContext(window.location.origin, getHeaders);
        if (!context) throw new Error('Reconnect and verify this host/session before queuing offline work. Nothing was saved.');
        if (!context.permissions.includes('UPLOAD')) throw new Error('This session does not permit that operation. Nothing was queued.');

        await enqueue({
          id: crypto.randomUUID(),
          type: 'upload',
          scope: context.scope,
          payload: {
            files: selectedFiles,
            targetPath: currentPath,
            isFolderUpload,
            displayName,
          },
          queuedAt: Date.now(),
          status: 'PENDING',
          attempts: 0,
        });
        setQueueError(null);
        await loadQueuedActions();
      } catch (err) {
        const msg = storageMessage(err);
        setQueueError(msg);
      } finally {
        e.target.value = '';
      }
      return;
    }

    await handleUploadFiles(selectedFiles);
    e.target.value = '';
  };

  // Create Folder
  const handleCreateFolder = async (name: string) => {
    try {
      await StorageAdapter.createFolder({ name, path: currentPath });
    } catch {
      // optimistic
    }
    setFiles((prev) => [
      {
        id: 'f-' + Date.now(),
        name,
        path: `${currentPath === '/' ? '' : currentPath}/${name}`,
        isDirectory: true,
        size: 0,
        lastModified: Date.now(),
      },
      ...prev,
    ]);
  };

  // Rename Item
  const handleRenameItem = async (item: FileNode, newName: string) => {
    try {
      await StorageAdapter.renameItem({ id: item.id, path: item.path, newName });
    } catch {
      // optimistic
    }
    setFiles((prev) => prev.map((f) => (f.id === item.id ? { ...f, name: newName } : f)));
  };

  // Delete Items
  const handleDeleteItems = async (targets: FileNode[]) => {
    const ids = new Set(targets.map((t) => t.id));
    for (const item of targets) {
      try {
        await StorageAdapter.deleteItem({ id: item.id, path: item.path });
      } catch {
        // optimistic
      }
    }
    setFiles((prev) => prev.filter((f) => !ids.has(f.id)));
    setSelectedIds(new Set());
  };

  // Move Items
  const handleMoveItems = async (targets: FileNode[], targetFolder: string) => {
    for (const item of targets) {
      try {
        await StorageAdapter.renameItem({
          id: item.id,
          path: item.path,
          newName: `${targetFolder}/${item.name}`,
        });
      } catch {
        // optimistic
      }
    }
    const ids = new Set(targets.map((t) => t.id));
    setFiles((prev) => prev.filter((f) => !ids.has(f.id)));
    setSelectedIds(new Set());
  };

  // Download Item
  const handleDownloadItem = (item: FileNode) => {
    const transferId = 'dl-' + Date.now();
    setTransfers((prev) => [
      {
        id: transferId,
        name: item.name,
        direction: 'download',
        progress: 100,
        status: 'completed',
        timestamp: Date.now(),
      },
      ...prev,
    ]);

    const url = `/api/file-content?path=${encodeURIComponent(item.path)}`;
    const a = document.createElement('a');
    a.href = url;
    a.download = item.name;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  };

  // Create Share Link
  const handleCreateShare = async (params: {
    folderPath: string;
    role: 'VIEWER' | 'EDITOR' | 'MANAGER';
    password?: string;
  }) => {
    const token = Math.random().toString(36).substring(2, 10);
    return `${window.location.origin}/#/share/${token}?nodeId=${connectCode}`;
  };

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

  if (ownerSetupRequired) {
    return (
      <div className="min-h-screen bg-background flex flex-col items-center justify-center p-6 select-none font-body">
        <div className="max-w-md w-full bg-surface-bright border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] p-8 text-center flex flex-col items-center gap-4">
          <div className="w-14 h-14 bg-secondary border-2 border-primary flex items-center justify-center shadow-[3px_3px_0px_#1a1a1a]">
            <span className="material-symbols-outlined text-surface text-3xl">key</span>
          </div>
          <h2 className="font-headline font-black text-xl uppercase tracking-tight text-on-surface">
            Local owner setup required
          </h2>
          <p className="font-body text-sm text-on-surface-variant leading-relaxed">
            Open the Android app on the host device to complete initial setup and set your cloud password.
          </p>
          <button
            onClick={checkAuthStatus}
            className="w-full mt-2 py-3 bg-primary text-on-primary border-2 border-primary font-headline font-black text-sm uppercase tracking-wider shadow-[4px_4px_0px_#ffcc00] hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 cursor-pointer"
          >
            Check again
          </button>
        </div>
      </div>
    );
  }

  if (!isAuthenticated && nodeLocked) {
    return (
      <div className="min-h-screen bg-background flex flex-col items-center justify-center p-6 select-none font-body">
        <div className="max-w-md w-full bg-surface-bright border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] p-8 flex flex-col gap-6">
          <div className="text-center flex flex-col items-center gap-2">
            <div className="w-14 h-14 bg-primary-container border-2 border-primary flex items-center justify-center shadow-[3px_3px_0px_#1a1a1a] mb-1">
              <span className="material-symbols-outlined text-3xl text-on-primary-container">lock</span>
            </div>
            <h2 className="font-headline font-black text-2xl uppercase tracking-tight text-on-surface">
              Node Locked
            </h2>
            <p className="font-body text-xs text-on-surface-variant">
              Enter credentials to unlock this personal cloud bridge.
            </p>
          </div>

          {inviteError && (
            <div role="alert" className="p-3 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a]">
              {inviteError}
            </div>
          )}

          {loginError && (
            <div role="alert" className="p-3 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a]">
              {loginError}
            </div>
          )}

          <form onSubmit={handleUnlockNodeBridge} className="flex flex-col gap-4">
            <div className="flex flex-col gap-1.5">
              <label className="font-headline font-bold text-xs uppercase text-on-surface">Username</label>
              <input
                type="text"
                placeholder="Username"
                value={usernameInput}
                onChange={(e) => setUsernameInput(e.target.value)}
                className="w-full bg-surface border-2 border-primary py-2.5 px-3.5 font-headline font-bold text-sm text-on-surface focus:outline-none shadow-[2px_2px_0px_#1a1a1a]"
              />
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-headline font-bold text-xs uppercase text-on-surface">Password</label>
              <input
                type="password"
                placeholder="Password"
                value={passwordInput}
                onChange={(e) => setPasswordInput(e.target.value)}
                className="w-full bg-surface border-2 border-primary py-2.5 px-3.5 font-body text-sm text-on-surface focus:outline-none shadow-[2px_2px_0px_#1a1a1a]"
              />
            </div>

            <button
              type="submit"
              className="w-full mt-2 py-3 bg-primary text-on-primary border-2 border-primary font-headline font-black text-sm uppercase tracking-wider shadow-[4px_4px_0px_#ffcc00] hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 cursor-pointer"
            >
              Unlock Node Bridge
            </button>
          </form>
        </div>
      </div>
    );
  }

  const freeSpaceText = `${(storage.freeBytes / 1e9).toFixed(1)} GB Free`;

  if (!isAuthenticated) {
    return (
      <div className="relative">
        {inviteError && (
          <div role="alert" className="fixed top-4 left-1/2 -translate-x-1/2 z-50 p-3 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[4px_4px_0px_#1a1a1a]">
            {inviteError}
          </div>
        )}
        <ConnectScreenV2
          onConnect={handleConnect}
          defaultConnectCode={connectCode}
          phoneName={phoneName}
          storageInfo={freeSpaceText}
        />
      </div>
    );
  }

  return (
    <div className="flex min-h-screen bg-background font-body text-on-surface antialiased">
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
        fileCount={files.length}
        phoneName={phoneName}
        connectionStatus={connectionStatus}
        storage={storage}
        onDisconnect={() => {
          sessionStorage.clear();
          setIsAuthenticated(false);
        }}
      />

      {/* Main View Area */}
      <div className="pl-72 flex flex-col min-h-screen flex-1 min-w-0">
        <TopBarV2
          searchQuery={searchQuery}
          onSearchChange={setSearchQuery}
          viewMode={viewMode}
          onToggleViewMode={setViewMode}
          phoneName={phoneName}
          freeSpace={freeSpaceText}
          isOnline={connectionStatus !== 'offline'}
          onUploadClick={() => fileInputRef.current?.click()}
        />

        <main className="w-full pt-16 bg-background flex-1 flex flex-col">
          {connectionStatus === 'offline' ? (
            <PhoneDisconnectedV2 onRetry={() => setConnectionStatus('direct')} />
          ) : isLoadingFiles ? (
            <LoadingSkeletonV2 phoneName={`${phoneName} (Local Wi-Fi Lane)`} />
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
              onUploadFiles={handleUploadFiles}
              onCancelTransfer={(id) => setTransfers((prev) => prev.filter((t) => t.id !== id))}
              onClearHistory={() => setTransfers((prev) => prev.filter((t) => t.status === 'active'))}
              phoneName={phoneName}
              freeSpace={freeSpaceText}
            />
          ) : currentTab === 'device-settings' ? (
            <SettingsViewV2
              phoneName={phoneName}
              onLogout={() => {
                sessionStorage.clear();
                setIsAuthenticated(false);
              }}
            />
          ) : (
            <div className="flex flex-col w-full">
              {/* Path & Selection Bar */}
              <div className="px-8 py-5 border-b-2 border-primary bg-surface-bright flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div className="flex items-center flex-wrap gap-2 text-xs font-headline font-bold uppercase tracking-wide">
                  <div className="flex items-center gap-1.5 px-2.5 py-1 bg-surface-container border-2 border-primary text-on-surface shadow-[2px_2px_0px_#1a1a1a]">
                    <input
                      id="select-all"
                      type="checkbox"
                      checked={files.length > 0 && selectedIds.size === files.length}
                      onChange={(e) => handleSelectAll(e.target.checked)}
                      className="w-4 h-4 rounded-none accent-primary cursor-pointer border-2 border-primary"
                    />
                    <label htmlFor="select-all" className="cursor-pointer select-none flex items-center gap-1.5">
                      <span>Select All</span>
                      {selectedIds.size > 0 && (
                        <span className="px-1.5 py-0.2 bg-primary-container text-on-primary-container border border-primary text-[10px]">
                          {selectedIds.size} Selected
                        </span>
                      )}
                    </label>
                  </div>
                  <span className="material-symbols-outlined text-outline text-[16px]">chevron_right</span>
                  <div
                    onClick={() => loadFiles('/')}
                    className="flex items-center gap-1 px-2.5 py-1 bg-surface-container border-2 border-primary text-on-surface hover:bg-primary-container cursor-pointer transition-colors"
                  >
                    <span>Storage Root</span>
                  </div>
                  {currentPath !== '/' && (
                    <>
                      <span className="material-symbols-outlined text-outline text-[16px]">chevron_right</span>
                      <div className="flex items-center gap-1 px-3 py-1 bg-primary text-on-primary border-2 border-primary shadow-[2px_2px_0px_#ffcc00]">
                        <span className="material-symbols-outlined text-[16px] text-primary-fixed">folder</span>
                        <span>{currentPath.split('/').filter(Boolean).pop()}</span>
                      </div>
                    </>
                  )}
                  <span className="ml-2 text-[11px] font-body text-on-surface-variant lowercase font-medium">
                    / {files.length} items
                  </span>
                </div>

                <div className="flex items-center gap-2">
                  <button
                    onClick={() => loadFiles(currentPath)}
                    className="p-1.5 bg-surface border-2 border-primary text-on-surface hover:bg-primary-container active:translate-x-0.5 active:translate-y-0.5 transition-all shadow-[2px_2px_0px_#1a1a1a]"
                    title="Refresh Directory"
                  >
                    <span className="material-symbols-outlined text-[18px]">refresh</span>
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
                    className="w-full border-2 border-dashed border-primary bg-surface-bright/70 hover:bg-primary-container/20 hover:border-solid transition-all duration-200 py-3.5 px-6 flex items-center justify-between cursor-pointer group shadow-[3px_3px_0px_#1a1a1a]"
                  >
                    <div className="flex items-center gap-3">
                      <div className="w-8 h-8 bg-primary-container border-2 border-primary flex items-center justify-center text-primary group-hover:rotate-12 transition-transform">
                        <span className="material-symbols-outlined text-[20px]">cloud_upload</span>
                      </div>
                      <div>
                        <span className="font-headline font-bold text-xs uppercase tracking-wider block">
                          Drag &amp; drop files anywhere to upload instantly
                        </span>
                        <span className="text-[11px] text-on-surface-variant font-body">
                          Direct device tunnel bypasses all intermediary cloud servers
                        </span>
                      </div>
                    </div>
                    <div className="flex items-center gap-2">
                      <span className="px-2 py-0.5 border border-primary text-[10px] font-headline font-bold uppercase bg-surface">
                        Up to 400 MB/s
                      </span>
                      <span className="font-headline text-xs font-extrabold uppercase underline decoration-2 group-hover:text-secondary">
                        Browse PC Files →
                      </span>
                    </div>
                  </div>
                </div>
              )}

              {/* Queue Error Alert */}
              {queueError && (
                <div className="px-8 pt-4">
                  <div role="alert" className="p-4 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[4px_4px_0px_#1a1a1a] flex items-center gap-2.5">
                    <span className="material-symbols-outlined text-[20px]">error</span>
                    <span>{queueError}</span>
                  </div>
                </div>
              )}

              {/* Action Queue */}
              {queuedActions.length > 0 && (
                <div className="px-8 pt-4">
                  <div className="bg-surface-bright border-2 border-primary p-5 shadow-[4px_4px_0px_#1a1a1a] flex flex-col gap-4">
                    <div className="flex items-center justify-between">
                      <h3 className="font-headline font-black text-sm uppercase tracking-tight text-on-surface">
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
                        className="py-1.5 px-3 bg-secondary border-2 border-primary text-surface font-headline font-bold text-xs uppercase tracking-wider shadow-[2px_2px_0px_#1a1a1a] hover:bg-secondary-container hover:text-on-secondary-container transition-all active:translate-x-0.5 active:translate-y-0.5 cursor-pointer"
                      >
                        Replay / recover
                      </button>
                    </div>

                    <div className="flex flex-col gap-2">
                      {queuedActions.map((action) => (
                        <div
                          key={action.id}
                          className="p-3 bg-surface border border-primary flex items-center justify-between gap-4"
                        >
                          <div className="flex flex-col">
                            <span className="font-headline font-bold text-xs text-on-surface">
                              {(action.payload as any)?.displayName || (action.payload as any)?.name || action.id}
                            </span>
                            <span className="font-headline font-extrabold text-[10px] tracking-wider uppercase text-primary">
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
                                className="py-1 px-2.5 bg-surface-container-high border border-primary font-headline font-bold text-xs uppercase hover:bg-primary hover:text-on-primary transition-all cursor-pointer"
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
              {files.length === 0 ? (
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
          connectCode={connectCode}
        />
      </div>
    </div>
  );
};
