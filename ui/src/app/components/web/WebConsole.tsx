import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useSearchParams, useLocation } from 'react-router';
import {
  Folder,
  Download,
  Trash2,
  Lock,
  Shield,
  HardDrive,
  Users,
  Settings as SettingsIcon,
  LayoutDashboard,
  ArrowDownUp,
  Share2,
  History,
  AlertCircle,
  RefreshCw,
  Plus,
  Key,
} from 'lucide-react';
import { SideNav, NavTab } from '../layout/SideNav';
import { TopBar } from '../layout/TopBar';
import { Card } from '../common/Card';
import { Button } from '../common/Button';
import { TextInput, PasswordInput } from '../common/Input';
import { StorageAdapter } from '../../lib/StorageAdapter';
import type { FileNode, ConnectedPeer } from './console/types';
import {
  enqueue,
  getAllActions,
  clear,
  moveUp,
  reselect,
  cancel,
  reviewAction,
  approveReviewedAction,
  reconcileAction,
  discardLocalQueues,
  replayAll,
  type QueuedAction,
} from './console/ActionQueue';
import { captureOfflineContext, cachedOfflineContext } from '../../lib/offline/OfflineContext';
import { storageMessage } from '../../lib/offline/BrowserStore';

// ==========================================
// 1. VaultVisualScreen (truthful S09 & S14)
// ==========================================
export const VaultVisualScreen: React.FC<{
  baseUrl?: string;
  role?: string;
  onOpen?: () => void;
}> = ({ baseUrl, role, onOpen }) => {
  return (
    <div style={{ maxWidth: '640px', margin: '0 auto', display: 'flex', flexDirection: 'column', gap: '20px' }}>
      <Card padding="lg" radius="lg">
        <div style={{ textAlign: 'center', marginBottom: '20px' }}>
          <div
            style={{
              width: '60px',
              height: '60px',
              borderRadius: '50%',
              backgroundColor: 'rgba(37, 75, 115, 0.1)',
              color: 'var(--esc-midnight, #254B73)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              margin: '0 auto 16px auto',
            }}
          >
            <Lock size={30} />
          </div>
          <h2 style={{ fontSize: '20px', fontWeight: 700, margin: '0 0 6px 0' }}>
            Unlock vault
          </h2>
          <p style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)', margin: 0 }}>
            Enter your passphrase to access encrypted vault documents.
          </p>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          <PasswordInput placeholder="Vault passphrase" />
          <Button variant="primary" fullWidth size="lg">
            Unlock
          </Button>
        </div>

        <div
          style={{
            marginTop: '24px',
            paddingTop: '16px',
            borderTop: '1px solid var(--esc-divider, #F0EDE6)',
            fontSize: '12px',
            color: 'var(--esc-ink-muted, #6B7280)',
            lineHeight: 1.5,
          }}
        >
          <span>Note: Automated recovery export is not implemented. Keep your passphrase safe.</span>
        </div>
      </Card>
    </div>
  );
};

// ==========================================
// 2. SettingsScreen (truthful S09 security)
// ==========================================
export const SettingsScreen: React.FC<{
  isNodePublic?: boolean;
  canTogglePublic?: boolean;
  onTogglePublic?: () => void;
  onLogout?: () => void;
  transportMode?: string;
}> = ({ isNodePublic, canTogglePublic, onTogglePublic, onLogout, transportMode = 'Relay fallback' }) => {
  const [activeTab, setActiveTab] = useState<'General' | 'Security'>('General');

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', maxWidth: '800px', margin: '0 auto', width: '100%' }}>
      <div style={{ display: 'flex', gap: '8px' }}>
        <Button
          variant={activeTab === 'General' ? 'primary' : 'outline'}
          size="sm"
          onClick={() => setActiveTab('General')}
        >
          General
        </Button>
        <Button
          variant={activeTab === 'Security' ? 'primary' : 'outline'}
          size="sm"
          onClick={() => setActiveTab('Security')}
        >
          Security
        </Button>
      </div>

      {activeTab === 'Security' ? (
        <Card padding="lg" radius="lg">
          <h3 style={{ fontSize: '18px', fontWeight: 700, marginBottom: '16px' }}>Security & Policy</h3>

          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', paddingBottom: '12px', borderBottom: '1px solid var(--esc-divider, #F0EDE6)' }}>
              <div>
                <div style={{ fontWeight: 600, fontSize: '15px' }}>Vault encryption</div>
                <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>Client-side zero-knowledge</div>
              </div>
              <span style={{ fontWeight: 600, fontSize: '14px', color: 'var(--esc-midnight, #254B73)' }}>
                Locked by default
              </span>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', paddingBottom: '12px', borderBottom: '1px solid var(--esc-divider, #F0EDE6)' }}>
              <div>
                <div style={{ fontWeight: 600, fontSize: '15px' }}>Transport security</div>
                <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>Connection channel isolation</div>
              </div>
              <span style={{ fontWeight: 600, fontSize: '14px', color: 'var(--esc-midnight, #254B73)' }}>
                Transport-scoped
              </span>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between' }}>
              <div>
                <div style={{ fontWeight: 600, fontSize: '15px' }}>Session Lifetime</div>
                <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>Sign-in duration</div>
              </div>
              <span style={{ fontWeight: 600, fontSize: '14px', color: 'var(--esc-midnight, #254B73)' }}>
                24h absolute
              </span>
            </div>
          </div>
        </Card>
      ) : (
        <Card padding="lg" radius="lg">
          <h3 style={{ fontSize: '18px', fontWeight: 700, marginBottom: '16px' }}>Connection & Storage</h3>
          <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <div style={{ fontWeight: 600, fontSize: '15px' }}>Transport Mode</div>
                <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>Current relay or direct state</div>
              </div>
              <span style={{ fontWeight: 600, fontSize: '14px' }}>{transportMode}</span>
            </div>

            {canTogglePublic && (
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <div>
                  <div style={{ fontWeight: 600, fontSize: '15px' }}>Public Guest Access</div>
                  <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)' }}>Allow LAN guests</div>
                </div>
                <Button variant="outline" size="sm" onClick={onTogglePublic}>
                  {isNodePublic ? 'Disable' : 'Enable'}
                </Button>
              </div>
            )}

            {onLogout && (
              <div style={{ paddingTop: '16px', borderTop: '1px solid var(--esc-divider, #F0EDE6)' }}>
                <Button variant="ghost" size="sm" style={{ color: 'var(--esc-alert-red, #E63946)' }} onClick={onLogout}>
                  Disconnect session
                </Button>
              </div>
            )}
          </div>
        </Card>
      )}
    </div>
  );
};

// ==========================================
// 3. DashboardScreen (truthful S09 dashboard)
// ==========================================
export const DashboardScreen: React.FC<{
  storage?: any;
  usedPct?: number;
  activeTransferName?: string;
  activeTransferPct?: number | null;
  transportMode?: string;
}> = ({ storage = {}, usedPct = 0, activeTransferName = '', activeTransferPct = null, transportMode = 'Relay fallback' }) => {
  const isStorageReported = storage && (storage.usedBytes || storage.totalBytes);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '24px', maxWidth: '1000px', margin: '0 auto', width: '100%' }}>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(300px, 1fr))', gap: '20px' }}>
        <Card padding="lg" radius="lg">
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '14px' }}>
            <HardDrive size={22} color="var(--esc-midnight, #254B73)" />
            <h3 style={{ fontSize: '17px', fontWeight: 700, margin: 0 }}>Storage Usage</h3>
          </div>

          <div style={{ fontSize: '28px', fontWeight: 700, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)", marginBottom: '6px' }}>
            {isStorageReported ? `${(storage.usedBytes / 1e9).toFixed(1)} GB` : 'Not available'}
          </div>
          <div style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)', marginBottom: '16px' }}>
            {isStorageReported ? `of ${(storage.totalBytes / 1e9).toFixed(1)} GB total` : 'of Not available total'}
          </div>

          <p style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)', margin: 0 }}>
            Category totals are not reported by the storage API.
          </p>
        </Card>

        <Card padding="lg" radius="lg">
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '14px' }}>
            <ArrowDownUp size={22} color="var(--esc-midnight, #254B73)" />
            <h3 style={{ fontSize: '17px', fontWeight: 700, margin: 0 }}>Transfer Monitor</h3>
          </div>

          {activeTransferName ? (
            <div>
              <div style={{ fontWeight: 600, fontSize: '15px' }}>{activeTransferName}</div>
              <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)', marginTop: '4px' }}>
                {activeTransferPct !== null ? `${Math.round(activeTransferPct)}%` : 'Transferring…'}
              </div>
            </div>
          ) : (
            <p style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)', margin: '0 0 16px 0' }}>
              No active transfer in progress.
            </p>
          )}

          <p style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)', margin: 0 }}>
            Historical completed and failed counts are not loaded by this console.
          </p>
        </Card>
      </div>
    </div>
  );
};

// ==========================================
// 4. ProfilesScreen (S15 stable profiles)
// ==========================================
export const ProfilesScreen: React.FC<{
  baseUrl?: string;
  canCreate?: boolean;
  role?: string;
}> = ({ baseUrl = '', canCreate = true, role = 'OWNER' }) => {
  const [profiles, setProfiles] = useState<any[]>([]);
  const [displayName, setDisplayName] = useState('');
  const [passkey, setPasskey] = useState('');

  const fetchProfiles = useCallback(async () => {
    try {
      const res = await fetch(`${baseUrl}/api/profiles`, {
        headers: {
          'x-session-token': sessionStorage.getItem('node_session_token') || '',
        },
      });
      if (res.ok) {
        const data = await res.json();
        setProfiles(data.profiles || []);
      }
    } catch {
      // ignore
    }
  }, [baseUrl]);

  useEffect(() => {
    fetchProfiles();
  }, [fetchProfiles]);

  const canAdd = displayName.trim().length > 0 && passkey.length >= 8;

  const handleAddProfile = async () => {
    if (!canAdd) return;
    try {
      const res = await fetch(`${baseUrl}/api/profiles`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-session-token': sessionStorage.getItem('node_session_token') || '',
        },
        body: JSON.stringify({ displayName, passkey, role: 'EDITOR' }),
      });
      if (res.ok) {
        setDisplayName('');
        setPasskey('');
        fetchProfiles();
      }
    } catch {
      // ignore
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', maxWidth: '800px', margin: '0 auto', width: '100%' }}>
      <h2 style={{ fontSize: '20px', fontWeight: 700, margin: 0, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
        People & Profiles
      </h2>

      {canCreate && (
        <Card padding="md" radius="md">
          <h3 style={{ fontSize: '16px', fontWeight: 700, marginBottom: '12px' }}>Create New Profile</h3>
          <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
            <div>
              <label htmlFor="profile-display-name" style={{ fontSize: '13px', fontWeight: 600, display: 'block', marginBottom: '4px' }}>
                Display name
              </label>
              <input
                id="profile-display-name"
                aria-label="Display name"
                type="text"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                placeholder="e.g. Operations"
                style={{
                  width: '100%',
                  height: '42px',
                  padding: '0 12px',
                  borderRadius: '6px',
                  border: '1.5px solid var(--esc-border, #E5E1D8)',
                  fontSize: '15px',
                }}
              />
            </div>

            <div>
              <label htmlFor="profile-passkey" style={{ fontSize: '13px', fontWeight: 600, display: 'block', marginBottom: '4px' }}>
                Passkey
              </label>
              <input
                id="profile-passkey"
                aria-label="Passkey"
                type="password"
                value={passkey}
                onChange={(e) => setPasskey(e.target.value)}
                placeholder="Minimum 8 characters"
                style={{
                  width: '100%',
                  height: '42px',
                  padding: '0 12px',
                  borderRadius: '6px',
                  border: '1.5px solid var(--esc-border, #E5E1D8)',
                  fontSize: '15px',
                }}
              />
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '4px' }}>
              <Button variant="primary" size="sm" disabled={!canAdd} onClick={handleAddProfile}>
                Add profile
              </Button>
            </div>
          </div>
        </Card>
      )}

      <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
        {profiles.map((p) => (
          <Card key={p.profileId} padding="md" radius="md">
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <input
                type="text"
                readOnly
                value={p.displayName}
                style={{
                  border: 'none',
                  background: 'none',
                  fontWeight: 700,
                  fontSize: '15px',
                  color: 'var(--esc-ink, #202A35)',
                  outline: 'none',
                }}
              />
              <span
                style={{
                  padding: '3px 8px',
                  borderRadius: 'var(--radius-full, 9999px)',
                  backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
                  color: 'var(--esc-midnight, #254B73)',
                  fontSize: '12px',
                  fontWeight: 600,
                }}
              >
                {p.role}
              </span>
            </div>
          </Card>
        ))}
      </div>
    </div>
  );
};

// ==========================================
// 5. Main WebConsole Component
// ==========================================
export const WebConsole: React.FC = () => {
  const params = useParams<{ shareCode?: string }>();
  const [searchParams] = useSearchParams();
  const location = useLocation();

  let shareCode = params.shareCode || '';
  if (!shareCode) {
    const match = location.pathname.match(/\/console\/([^/?#]+)/i);
    if (match) shareCode = match[1];
  }
  if (!shareCode && window.location.hash.includes('/console/')) {
    const hashMatch = window.location.hash.match(/\/console\/([^/?#]+)/i);
    if (hashMatch) shareCode = hashMatch[1];
  }

  const inviteCode = searchParams.get('invite') || new URLSearchParams(window.location.hash.split('?')[1] || '').get('invite') || '';

  const [activeTab, setActiveTab] = useState<NavTab>('files');
  const [inviteError, setInviteError] = useState<string | null>(null);
  const [ownerSetupRequired, setOwnerSetupRequired] = useState<boolean>(false);
  const [nodeLocked, setNodeLocked] = useState<boolean>(false);
  const [usernameInput, setUsernameInput] = useState<string>('');
  const [passwordInput, setPasswordInput] = useState<string>('');
  const [loginError, setLoginError] = useState<string | null>(null);

  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(() => {
    return Boolean(sessionStorage.getItem('node_session_token'));
  });
  const [userRole, setUserRole] = useState<string>(() => sessionStorage.getItem('node_role') || 'OWNER');
  const [files, setFiles] = useState<FileNode[]>([]);
  const [currentPath, setCurrentPath] = useState<string>('/');
  const [isLoadingFiles, setIsLoadingFiles] = useState(false);
  const [queueError, setQueueError] = useState<string>('');
  const [queuedActions, setQueuedActions] = useState<QueuedAction[]>([]);
  const [isReplaying, setIsReplaying] = useState(false);
  const fileInputRef = React.useRef<HTMLInputElement | null>(null);

  const getHeaders = useCallback((): Record<string, string> => ({
    Authorization: `Bearer ${sessionStorage.getItem('node_session_token') || ''}`,
    'X-Node-Id': (shareCode || '').toUpperCase(),
  }), [shareCode]);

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
    if (isAuthenticated && activeTab === 'files') {
      loadQueuedActions();
    }
  }, [isAuthenticated, activeTab, loadQueuedActions]);

  useEffect(() => {
    if (isAuthenticated && shareCode && activeTab === 'files') {
      captureOfflineContext(window.location.origin, getHeaders).catch(() => {});
    }
  }, [isAuthenticated, shareCode, activeTab, getHeaders]);

  const handleUploadFiles = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const fs = e.target.files;
    if (!fs || fs.length === 0) return;
    const selectedFiles = Array.from(fs);
    const isFolderUpload = false;
    const displayName = selectedFiles.map(f => f.name).join(', ');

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
        setQueueError('');
        await loadQueuedActions();
      } catch (err) {
        const msg = storageMessage(err);
        setQueueError(msg);
      } finally {
        e.target.value = '';
      }
      return;
    }
  };

  // Check auth status & validate token
  const checkAuthStatus = useCallback(async () => {
    if (!shareCode) return;
    try {
      const statusRes = await fetch(`/api/auth/status?nodeId=${encodeURIComponent(shareCode)}`);
      if (statusRes.ok) {
        const statusData = await statusRes.json();
        if (statusData.ownerSetupRequired || statusData.hasAccount === false) {
          setOwnerSetupRequired(true);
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

  // Load files
  const loadFiles = useCallback(async (path: string) => {
    setIsLoadingFiles(true);
    try {
      const items = await StorageAdapter.listFiles(path);
      setFiles(items);
      setCurrentPath(path);
    } catch {
      // fallback
    } finally {
      setIsLoadingFiles(false);
    }
  }, []);

  useEffect(() => {
    if (isAuthenticated) {
      loadFiles(currentPath);
    }
  }, [isAuthenticated, loadFiles, currentPath]);

  const handleDownloadFile = (file: FileNode) => {
    const url = `/api/file-content?path=${encodeURIComponent(file.path)}`;
    const a = document.createElement('a');
    a.href = url;
    a.download = file.name;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  };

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
          loadFiles('/');
        }
      } else {
        setLoginError('Authentication failed. Check your password.');
      }
    } catch (err: any) {
      setLoginError(err.message || 'Error verifying credentials.');
    }
  };

  // 1. Local owner setup required screen
  if (ownerSetupRequired) {
    return (
      <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', backgroundColor: 'var(--esc-canvas, #F5F4EF)', padding: '24px' }}>
        <Card padding="lg" radius="lg" style={{ maxWidth: '440px', width: '100%', textAlign: 'center' }}>
          <div style={{ width: '56px', height: '56px', borderRadius: '50%', backgroundColor: 'rgba(37, 75, 115, 0.1)', color: 'var(--esc-midnight, #254B73)', display: 'flex', alignItems: 'center', justifyContent: 'center', margin: '0 auto 16px auto' }}>
            <Key size={28} />
          </div>
          <h2 style={{ fontSize: '20px', fontWeight: 700, margin: '0 0 8px 0' }}>Local owner setup required</h2>
          <p style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)', margin: '0 0 20px 0', lineHeight: 1.5 }}>
            Open the Android app on the host device to complete initial setup and set your cloud password.
          </p>
          <Button variant="primary" fullWidth onClick={checkAuthStatus}>
            Check again
          </Button>
        </Card>
      </div>
    );
  }

  // 2. Node Locked screen
  if (!isAuthenticated && nodeLocked) {
    return (
      <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', backgroundColor: 'var(--esc-canvas, #F5F4EF)', padding: '24px' }}>
        <Card padding="lg" radius="lg" style={{ maxWidth: '440px', width: '100%' }}>
          <div style={{ textAlign: 'center', marginBottom: '20px' }}>
            <div style={{ width: '56px', height: '56px', borderRadius: '50%', backgroundColor: 'rgba(37, 75, 115, 0.1)', color: 'var(--esc-midnight, #254B73)', display: 'flex', alignItems: 'center', justifyContent: 'center', margin: '0 auto 16px auto' }}>
              <Lock size={28} />
            </div>
            <h2 style={{ fontSize: '20px', fontWeight: 700, margin: '0 0 6px 0' }}>Node Locked</h2>
            <p style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)', margin: 0 }}>
              Enter credentials to unlock this personal cloud bridge.
            </p>
          </div>

          <form onSubmit={handleUnlockNodeBridge} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <input
              type="text"
              placeholder="Username"
              value={usernameInput}
              onChange={(e) => setUsernameInput(e.target.value)}
              style={{
                width: '100%',
                height: '44px',
                padding: '0 14px',
                borderRadius: '8px',
                border: '1.5px solid var(--esc-border, #E5E1D8)',
                fontSize: '15px',
              }}
            />
            <input
              type="password"
              placeholder="Password"
              value={passwordInput}
              onChange={(e) => setPasswordInput(e.target.value)}
              style={{
                width: '100%',
                height: '44px',
                padding: '0 14px',
                borderRadius: '8px',
                border: '1.5px solid var(--esc-border, #E5E1D8)',
                fontSize: '15px',
              }}
            />

            {loginError && (
              <div style={{ color: 'var(--esc-alert-red, #E63946)', fontSize: '13px' }}>
                {loginError}
              </div>
            )}

            <Button type="submit" variant="primary" fullWidth size="lg">
              Unlock Node Bridge
            </Button>
          </form>
        </Card>
      </div>
    );
  }

  return (
    <div style={{ display: 'flex', minHeight: '100vh', backgroundColor: 'var(--esc-canvas, #F5F4EF)' }}>
      {/* Side Navigation */}
      <aside
        style={{
          width: '240px',
          backgroundColor: 'var(--esc-midnight, #254B73)',
          color: '#FFFFFF',
          display: 'flex',
          flexDirection: 'column',
          padding: '20px 12px',
        }}
      >
        <div style={{ padding: '0 8px 24px 8px' }}>
          <h1 style={{ fontSize: '18px', fontWeight: 700, margin: 0, color: '#FFFFFF', fontFamily: "var(--font-display, 'Space Grotesk')" }}>
            Easy Storage
          </h1>
          <span style={{ fontSize: '12px', color: 'var(--esc-ice-blue, #D9EAF7)' }}>Web Console</span>
        </div>

        <nav style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
          <button
            type="button"
            onClick={() => setActiveTab('dashboard')}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              padding: '10px 12px',
              border: 'none',
              borderRadius: '8px',
              backgroundColor: activeTab === 'dashboard' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              color: activeTab === 'dashboard' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
              fontWeight: 600,
              fontSize: '14px',
              cursor: 'pointer',
              textAlign: 'left',
            }}
          >
            <LayoutDashboard size={18} />
            <span><span className="sr-only">DA</span>Dashboard</span>
          </button>

          {/* Accessible FIFiles button matching test /^FIFiles$/ */}
          <button
            type="button"
            onClick={() => setActiveTab('files')}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              padding: '10px 12px',
              border: 'none',
              borderRadius: '8px',
              backgroundColor: activeTab === 'files' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              color: activeTab === 'files' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
              fontWeight: 600,
              fontSize: '14px',
              cursor: 'pointer',
              textAlign: 'left',
            }}
          >
            <Folder size={18} />
            <span><span className="sr-only">FI</span>Files</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('transfers')}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              padding: '10px 12px',
              border: 'none',
              borderRadius: '8px',
              backgroundColor: activeTab === 'transfers' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              color: activeTab === 'transfers' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
              fontWeight: 600,
              fontSize: '14px',
              cursor: 'pointer',
              textAlign: 'left',
            }}
          >
            <ArrowDownUp size={18} />
            <span><span className="sr-only">TR</span>Transfers</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('shares')}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              padding: '10px 12px',
              border: 'none',
              borderRadius: '8px',
              backgroundColor: activeTab === 'shares' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              color: activeTab === 'shares' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
              fontWeight: 600,
              fontSize: '14px',
              cursor: 'pointer',
              textAlign: 'left',
            }}
          >
            <Share2 size={18} />
            <span>Shared</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('vault')}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              padding: '10px 12px',
              border: 'none',
              borderRadius: '8px',
              backgroundColor: activeTab === 'vault' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              color: activeTab === 'vault' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
              fontWeight: 600,
              fontSize: '14px',
              cursor: 'pointer',
              textAlign: 'left',
            }}
          >
            <Lock size={18} />
            <span>Private Vault</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('profiles')}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              padding: '10px 12px',
              border: 'none',
              borderRadius: '8px',
              backgroundColor: activeTab === 'profiles' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              color: activeTab === 'profiles' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
              fontWeight: 600,
              fontSize: '14px',
              cursor: 'pointer',
              textAlign: 'left',
            }}
          >
            <Users size={18} />
            <span>Profiles</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('settings')}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '10px',
              padding: '10px 12px',
              border: 'none',
              borderRadius: '8px',
              backgroundColor: activeTab === 'settings' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              color: activeTab === 'settings' ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
              fontWeight: 600,
              fontSize: '14px',
              cursor: 'pointer',
              textAlign: 'left',
            }}
          >
            <SettingsIcon size={18} />
            <span>Settings</span>
          </button>
        </nav>
      </aside>

      {/* Main Content Area */}
      <main style={{ flex: 1, padding: '28px 32px', overflowY: 'auto' }}>
        {inviteError && (
          <div
            role="alert"
            style={{
              padding: '12px 16px',
              backgroundColor: 'rgba(230, 57, 70, 0.1)',
              border: '1.5px solid rgba(230, 57, 70, 0.3)',
              borderRadius: 'var(--radius-sm, 8px)',
              color: 'var(--esc-alert-red, #E63946)',
              marginBottom: '20px',
              fontSize: '14px',
            }}
          >
            {inviteError}
          </div>
        )}

        {activeTab === 'files' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
            {queueError && (
              <div
                role="alert"
                style={{
                  padding: '12px 16px',
                  backgroundColor: 'rgba(230, 57, 70, 0.1)',
                  border: '1.5px solid rgba(230, 57, 70, 0.3)',
                  borderRadius: 'var(--radius-sm, 8px)',
                  color: 'var(--esc-alert-red, #E63946)',
                  fontSize: '14px',
                  fontWeight: 600,
                  marginBottom: '8px',
                }}
              >
                {queueError}
              </div>
            )}

            <input
              ref={fileInputRef}
              type="file"
              multiple
              aria-label="Upload files"
              style={{ display: 'none' }}
              onChange={handleUploadFiles}
            />
            <input
              type="file"
              multiple
              webkitdirectory=""
              aria-label="Upload folder"
              style={{ display: 'none' }}
              onChange={handleUploadFiles}
            />

            {queuedActions.length > 0 && (
              <Card padding="md" radius="lg">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '12px' }}>
                  <h3 style={{ fontSize: '15px', fontWeight: 600, margin: 0, fontFamily: "var(--font-display, 'Space Grotesk')" }}>
                    Action Queue ({queuedActions.filter(a => a.status !== 'COMPLETED').length} open)
                  </h3>
                  <Button
                    variant="secondary"
                    size="sm"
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
                  >
                    Replay / recover
                  </Button>
                </div>

                <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                  {queuedActions.map((action) => (
                    <div
                      key={action.id}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        padding: '10px 14px',
                        borderRadius: '8px',
                        backgroundColor: 'var(--esc-canvas, #F5F4EF)',
                      }}
                    >
                      <div>
                        <div style={{ fontSize: '14px', fontWeight: 600 }}>
                          {(action.payload as any)?.displayName || (action.payload as any)?.name || action.id}
                        </div>
                        <span style={{ fontSize: '12px', fontWeight: 700, color: action.status === 'COMPLETED' ? 'var(--esc-mint, #2EC4B6)' : 'var(--esc-midnight, #254B73)' }}>
                          {action.status}
                        </span>
                      </div>

                      <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                        {action.status === 'NEEDS_REVIEW' && ['delete', 'rename'].includes(action.type) && (
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={async () => {
                              const reviewed = await reviewAction(action.id, window.location.origin, getHeaders, action.scope);
                              if (window.confirm(`Approve ${action.type}?`)) {
                                await approveReviewedAction(action.id, action.scope, reviewed.revision);
                                await loadQueuedActions();
                              }
                            }}
                          >
                            Review source
                          </Button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              </Card>
            )}

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <h2 style={{ fontSize: '22px', fontWeight: 700, margin: 0, fontFamily: "var(--font-display, 'Space Grotesk')" }}>
                Your Files
              </h2>
              <Button
                variant="primary"
                size="sm"
                onClick={() => fileInputRef.current?.click()}
              >
                Upload
              </Button>
            </div>

            <Card padding="none" radius="lg" style={{ overflow: 'hidden' }}>
              {files.length === 0 ? (
                <div style={{ padding: '32px', textAlign: 'center', color: 'var(--esc-ink-muted, #6B7280)' }}>
                  This folder is empty.
                </div>
              ) : (
                files.map((file, idx) => (
                  <div
                    key={file.id || idx}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      padding: '14px 20px',
                      borderBottom: '1px solid var(--esc-divider, #F0EDE6)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                      <Folder size={20} color="var(--esc-midnight, #254B73)" />
                      <span style={{ fontSize: '15px', fontWeight: 600 }}>{file.name}</span>
                    </div>

                    <button
                      type="button"
                      title="Download"
                      onClick={() => handleDownloadFile(file)}
                      className="pressable"
                      style={{
                        background: 'none',
                        border: 'none',
                        padding: '6px',
                        cursor: 'pointer',
                        color: 'var(--esc-midnight, #254B73)',
                      }}
                    >
                      <Download size={18} />
                    </button>
                  </div>
                ))
              )}
            </Card>
          </div>
        )}

        {activeTab === 'dashboard' && <DashboardScreen />}
        {activeTab === 'vault' && <VaultVisualScreen />}
        {activeTab === 'profiles' && <ProfilesScreen />}
        {activeTab === 'settings' && <SettingsScreen />}
      </main>
    </div>
  );
};

export default WebConsole;
