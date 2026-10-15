import React, { useState, useEffect, useCallback } from 'react';
import ReactDOM from 'react-dom/client';
import { HashRouter, Routes, Route, useNavigate, useLocation } from 'react-router';
import '../styles/index.css';

import { SideNav, NavTab } from './components/layout/SideNav';
import { TopBar } from './components/layout/TopBar';
import { ConnectScreen } from './screens/ConnectScreen';
import { DashboardScreen } from './screens/DashboardScreen';
import { FilesScreen } from './screens/FilesScreen';
import { TransfersScreen, TransferItem } from './screens/TransfersScreen';
import { SharesScreen, ShareLinkItem } from './screens/SharesScreen';
import { ActivityScreen } from './screens/ActivityScreen';
import { VaultScreen } from './screens/VaultScreen';
import { ProfilesScreen } from './screens/ProfilesScreen';
import { SettingsScreen } from './screens/SettingsScreen';
import { ShareLandingPage } from './pages/ShareLandingPage';
import { WebConsole } from './components/web/WebConsole';

import { androidBridge, AppState } from './bridge';
import { StorageAdapter } from './lib/StorageAdapter';
import type { FileNode, ConnectedPeer, ActivityEvent } from './components/web/console/types';

function MainApp() {
  const location = useLocation();
  const [currentTab, setCurrentTab] = useState<NavTab>('dashboard');
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(() => {
    return Boolean(
      sessionStorage.getItem('node_session_token') ||
      sessionStorage.getItem('cloud_storage_token') ||
      sessionStorage.getItem('cloud_storage_android_token') ||
      window.Android
    );
  });

  const [connectCode, setConnectCode] = useState<string>('ESC-2026');
  const [connectionStatus, setConnectionStatus] = useState<'direct' | 'relay' | 'connecting' | 'offline'>('direct');
  const [isCloudRunning, setIsCloudRunning] = useState<boolean>(true);
  const [userRole, setUserRole] = useState<string>('OWNER');
  const [phoneName, setPhoneName] = useState<string>('Your Phone');

  const [storage, setStorage] = useState({
    usedBytes: 15 * 1024 * 1024 * 1024,
    freeBytes: 45 * 1024 * 1024 * 1024,
    totalBytes: 60 * 1024 * 1024 * 1024,
  });

  const [files, setFiles] = useState<FileNode[]>([]);
  const [currentPath, setCurrentPath] = useState<string>('/');
  const [isLoadingFiles, setIsLoadingFiles] = useState<boolean>(false);

  const [transfers, setTransfers] = useState<TransferItem[]>([]);
  const [shares, setShares] = useState<ShareLinkItem[]>([]);
  const [peers, setPeers] = useState<ConnectedPeer[]>([]);
  const [activities, setActivities] = useState<ActivityEvent[]>([]);

  // Initial Android bridge state or web storage load
  useEffect(() => {
    const init = async () => {
      if (window.Android) {
        try {
          const rawState = await androidBridge.getInitialState();
          if (rawState) {
            const parsed = JSON.parse(rawState);
            if (parsed.node) {
              setConnectCode(parsed.node.shareCode || 'ESC-2026');
              setIsCloudRunning(parsed.node.isRunning ?? true);
              setConnectionStatus(parsed.node.tunnelConnected ? 'direct' : 'relay');
              if (parsed.node.connectedPeers) setPeers(parsed.node.connectedPeers);
            }
            if (parsed.storage) {
              setStorage(parsed.storage);
            }
          }
        } catch (e) {
          console.error('Error loading initial Android state', e);
        }
      }

      // Load files
      loadFiles(currentPath);
    };

    init();
  }, []);

  // Listen to bridge state updates
  useEffect(() => {
    window.updateWebState = (stateJson: string) => {
      try {
        const state: AppState = JSON.parse(stateJson);
        if (state.node) {
          setIsCloudRunning(state.node.isRunning);
          setConnectionStatus(state.node.tunnelConnected ? 'direct' : 'relay');
          if (state.node.shareCode) setConnectCode(state.node.shareCode);
          if (state.node.connectedPeers) setPeers(state.node.connectedPeers);
        }
        if (state.storage) {
          setStorage(state.storage);
        }
      } catch (err) {
        console.error('Failed to parse web state', err);
      }
    };

    window.onPeerEvent = (eventJson: string) => {
      try {
        const event = JSON.parse(eventJson);
        setActivities((prev) => [
          {
            id: String(Date.now()),
            timestamp: Date.now(),
            action: event.type || 'CONNECT',
            actor: event.displayName || 'Guest',
            detail: event.detail || 'Connected to your cloud',
          },
          ...prev,
        ]);
      } catch {
        // ignore
      }
    };
  }, []);

  const loadFiles = useCallback(async (path: string) => {
    setIsLoadingFiles(true);
    try {
      const items = await StorageAdapter.listFiles(path);
      setFiles(items);
      setCurrentPath(path);
    } catch {
      // Fallback sample files if not connected to live node
      if (files.length === 0) {
        setFiles([
          { id: '1', name: 'Photos', path: '/Photos', isDirectory: true, size: 0, lastModified: Date.now() - 3600000 },
          { id: '2', name: 'Documents', path: '/Documents', isDirectory: true, size: 0, lastModified: Date.now() - 7200000 },
          { id: '3', name: 'welcome_guide.pdf', path: '/welcome_guide.pdf', isDirectory: false, size: 1024 * 512, lastModified: Date.now() - 86400000 },
        ]);
      }
    } finally {
      setIsLoadingFiles(false);
    }
  }, [files.length]);

  const handleConnect = async (code: string, password?: string) => {
    setConnectCode(code);
    setIsAuthenticated(true);
    sessionStorage.setItem('node_session_token', 'session-' + Date.now());
    await loadFiles('/');
  };

  const handleToggleCloud = () => {
    if (window.Android) {
      androidBridge.toggleNode();
    }
    setIsCloudRunning(!isCloudRunning);
  };

  const handleUploadFiles = async (selectedFiles: FileList | File[]) => {
    const list = Array.from(selectedFiles);
    for (const file of list) {
      const transferId = 't-' + Date.now() + '-' + Math.random().toString(36).substring(2, 6);
      const newTransfer: TransferItem = {
        id: transferId,
        name: file.name,
        direction: 'upload',
        progress: 10,
        speed: '3.4 MB/s',
        bytesTransferred: Math.round(file.size * 0.1),
        totalBytes: file.size,
        status: 'active',
        timestamp: Date.now(),
      };

      setTransfers((prev) => [newTransfer, ...prev]);

      // Simulate smooth upload progress
      let currentProg = 10;
      const interval = setInterval(() => {
        currentProg += 25;
        if (currentProg >= 100) {
          clearInterval(interval);
          setTransfers((prev) =>
            prev.map((t) => (t.id === transferId ? { ...t, progress: 100, status: 'completed' } : t))
          );
          setActivities((prev) => [
            {
              id: String(Date.now()),
              timestamp: Date.now(),
              action: 'UPLOAD',
              actor: 'You',
              detail: `Uploaded ${file.name}`,
            },
            ...prev,
          ]);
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

  const handleCreateFolder = async (name: string) => {
    try {
      await StorageAdapter.createFolder({ name, path: currentPath });
    } catch {
      // optimistic fallback
    }
    setFiles((prev) => [
      { id: 'f-' + Date.now(), name, path: `${currentPath === '/' ? '' : currentPath}/${name}`, isDirectory: true, size: 0, lastModified: Date.now() },
      ...prev,
    ]);
  };

  const handleRenameItem = async (item: FileNode, newName: string) => {
    try {
      await StorageAdapter.renameItem({ id: item.id, path: item.path, newName });
    } catch {
      // optimistic fallback
    }
    setFiles((prev) => prev.map((f) => (f.id === item.id ? { ...f, name: newName } : f)));
  };

  const handleDeleteItem = async (item: FileNode) => {
    try {
      await StorageAdapter.deleteItem({ id: item.id, path: item.path });
    } catch {
      // optimistic fallback
    }
    setFiles((prev) => prev.filter((f) => f.id !== item.id));
  };

  const handleDownloadItem = (item: FileNode) => {
    const transferId = 't-dl-' + Date.now();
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

    // Trigger download
    const url = `/api/file-content?path=${encodeURIComponent(item.path)}`;
    const a = document.createElement('a');
    a.href = url;
    a.download = item.name;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  };

  const handleCreateShare = async (params: { folderPath: string; role: any; password?: string }) => {
    const token = Math.random().toString(36).substring(2, 10) + Math.random().toString(36).substring(2, 10);
    const shareUrl = `${window.location.origin}/#/share/${token}?nodeId=${connectCode}`;
    const newShare: ShareLinkItem = {
      id: 's-' + Date.now(),
      token,
      folderPath: params.folderPath,
      role: params.role,
      hasPassword: Boolean(params.password),
      createdAt: Date.now(),
      shareUrl,
    };
    setShares((prev) => [newShare, ...prev]);
    return shareUrl;
  };

  const handleRevokeShare = async (id: string) => {
    setShares((prev) => prev.filter((s) => s.id !== id));
  };

  if (!isAuthenticated) {
    return <ConnectScreen onConnect={handleConnect} defaultConnectCode={connectCode} />;
  }

  const activeTransfersCount = transfers.filter((t) => t.status === 'active').length;

  return (
    <div style={{ display: 'flex', minHeight: '100vh', backgroundColor: 'var(--esc-canvas, #F5F4EF)' }}>
      {/* Side Navigation */}
      <SideNav
        currentTab={currentTab}
        onSelectTab={setCurrentTab}
        activeTransfersCount={activeTransfersCount}
        connectionStatus={connectionStatus}
        phoneName={phoneName}
        onLogout={() => {
          sessionStorage.clear();
          setIsAuthenticated(false);
        }}
      />

      {/* Main Content Area */}
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', minWidth: 0 }}>
        <TopBar
          title={
            currentTab === 'dashboard' ? 'Dashboard' :
            currentTab === 'files' ? 'Your Files' :
            currentTab === 'transfers' ? 'Transfers' :
            currentTab === 'shares' ? 'Shared Links' :
            currentTab === 'activity' ? 'Activity' :
            currentTab === 'vault' ? 'Private Vault' :
            currentTab === 'profiles' ? 'People & Access' : 'Settings'
          }
          subtitle={
            currentTab === 'dashboard' ? 'Overview of your phone’s storage and connections' :
            currentTab === 'files' ? 'Browse, upload and organize files on your phone' : undefined
          }
          userRole={userRole}
        />

        <main style={{ flex: 1, padding: '28px 32px', overflowY: 'auto' }}>
          {currentTab === 'dashboard' && (
            <DashboardScreen
              isRunning={isCloudRunning}
              onToggleCloud={handleToggleCloud}
              connectCode={connectCode}
              connectionStatus={connectionStatus}
              storage={storage}
              onNavigateToTab={(tab) => setCurrentTab(tab as NavTab)}
              onUploadClick={() => setCurrentTab('files')}
            />
          )}

          {currentTab === 'files' && (
            <FilesScreen
              files={files}
              currentPath={currentPath}
              onNavigatePath={loadFiles}
              onUploadFiles={handleUploadFiles}
              onCreateFolder={handleCreateFolder}
              onRenameItem={handleRenameItem}
              onDeleteItem={handleDeleteItem}
              onDownloadItem={handleDownloadItem}
              isLoading={isLoadingFiles}
            />
          )}

          {currentTab === 'transfers' && (
            <TransfersScreen
              transfers={transfers}
              onCancelTransfer={(id) => setTransfers((prev) => prev.filter((t) => t.id !== id))}
              onClearHistory={() => setTransfers((prev) => prev.filter((t) => t.status === 'active'))}
            />
          )}

          {currentTab === 'shares' && (
            <SharesScreen
              shares={shares}
              onCreateShare={handleCreateShare}
              onRevokeShare={handleRevokeShare}
              currentFolderPath={currentPath}
            />
          )}

          {currentTab === 'activity' && (
            <ActivityScreen
              events={activities}
              onClearEvents={() => setActivities([])}
            />
          )}

          {currentTab === 'vault' && (
            <VaultScreen />
          )}

          {currentTab === 'profiles' && (
            <ProfilesScreen
              peers={peers}
              onDisconnectPeer={(id) => setPeers((prev) => prev.filter((p) => p.browserId !== id))}
            />
          )}

          {currentTab === 'settings' && (
            <SettingsScreen
              phoneName={phoneName}
              onResetPassword={() => {
                if (window.Android) androidBridge.resetNodePassword();
                else alert('Password reset requested on your phone.');
              }}
            />
          )}
        </main>
      </div>
    </div>
  );
}

export default function App() {
  return (
    <HashRouter>
      <Routes>
        <Route path="/share/:token" element={<ShareLandingPage />} />
        <Route path="/console/:shareCode" element={<WebConsole />} />
        <Route path="/*" element={<MainApp />} />
      </Routes>
    </HashRouter>
  );
}

const rootEl = document.getElementById('root');
if (rootEl) {
  ReactDOM.createRoot(rootEl).render(
    <React.StrictMode>
      <App />
    </React.StrictMode>
  );
}
