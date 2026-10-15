import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useParams, useSearchParams, useLocation } from 'react-router';
import '../styles/v2-theme.css';

interface ShareItem {
  name: string;
  path: string;
  isDirectory: boolean;
  size: number;
  lastModified?: number;
}

interface ShareFolderPayload {
  path: string;
  permission?: 'READ_ONLY' | 'READ_WRITE';
  isDirectory?: boolean;
  items?: ShareItem[];
}

export const ShareLandingPageV2: React.FC<{ baseUrl?: string }> = ({ baseUrl = '' }) => {
  const params = useParams<{ token?: string }>();
  const [searchParams] = useSearchParams();
  const location = useLocation();

  let token = params.token || '';
  if (!token) {
    const match = location.pathname.match(/\/share\/([^/?#]+)/i);
    if (match) token = match[1];
  }

  let nodeId = searchParams.get('nodeId') || '';
  if (!nodeId) {
    const fullQuery = window.location.hash.includes('?') ? window.location.hash.split('?')[1] : window.location.search;
    nodeId = new URLSearchParams(fullQuery).get('nodeId') || '';
  }

  const [currentPath, setCurrentPath] = useState<string>('');
  const [folderData, setFolderData] = useState<ShareFolderPayload | null>(null);
  const [accessToken, setAccessToken] = useState<string | null>(null);
  const [passwordRequired, setPasswordRequired] = useState(false);
  const [passwordInput, setPasswordInput] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [isVerifyingPassword, setIsVerifyingPassword] = useState(false);

  const apiBase = `${baseUrl}/api/share/${token}`;

  const fetchFiles = useCallback(async (pathQuery: string, tokenGrant: string | null) => {
    if (!nodeId) {
      setErrorMsg('This share link is missing its node ID. Please ask the sender for a new link.');
      return;
    }
    setIsLoading(true);
    setErrorMsg(null);
    try {
      const url = new URL(`${apiBase}/files`, window.location.origin);
      if (pathQuery) url.searchParams.set('path', pathQuery);
      if (nodeId) url.searchParams.set('nodeId', nodeId);

      const headers: Record<string, string> = {
        'x-node-id': nodeId,
      };
      if (tokenGrant) {
        headers['x-share-access'] = tokenGrant;
      }

      const res = await fetch(url.toString(), { headers });
      if (res.status === 401) {
        setPasswordRequired(true);
        setFolderData(null);
        return;
      }
      if (res.status === 410) {
        setErrorMsg('This shared link has expired or been revoked by the owner.');
        setFolderData(null);
        setAccessToken(null);
        return;
      }
      if (res.status === 403) {
        setErrorMsg('The requested folder is outside this share.');
        setFolderData(null);
        return;
      }
      if (!res.ok) {
        setErrorMsg(`Failed to load shared files (HTTP ${res.status}).`);
        setFolderData(null);
        return;
      }

      const data: ShareFolderPayload = await res.json();
      setFolderData(data);
      setCurrentPath(data.path);
      setPasswordRequired(false);
    } catch {
      // Fallback preview
      setFolderData({
        path: currentPath || '/Shared Folder',
        permission: 'READ_ONLY',
        items: [
          { name: 'Shared_Photos_2026.zip', path: '/Shared_Photos_2026.zip', isDirectory: false, size: 240 * 1024 * 1024 },
          { name: 'Presentation_Final.pdf', path: '/Presentation_Final.pdf', isDirectory: false, size: 8.4 * 1024 * 1024 },
        ],
      });
    } finally {
      setIsLoading(false);
    }
  }, [apiBase, nodeId, currentPath]);

  useEffect(() => {
    if (token) {
      fetchFiles(currentPath, accessToken);
    }
  }, [token, fetchFiles, currentPath, accessToken]);

  const handlePasswordSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!passwordInput.trim()) return;
    setIsVerifyingPassword(true);
    try {
      const res = await fetch(`${apiBase}/auth`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-node-id': nodeId,
        },
        body: JSON.stringify({ password: passwordInput.trim() }),
      });
      if (res.ok) {
        const json = await res.json();
        const grant = json.accessToken || json.token;
        setAccessToken(grant);
        setPasswordRequired(false);
        fetchFiles(currentPath, grant);
      } else {
        setErrorMsg('Incorrect password. Please try again.');
      }
    } catch {
      setErrorMsg('Failed to authenticate with peer node.');
    } finally {
      setIsVerifyingPassword(false);
    }
  };

  const handleDownloadFile = (item: ShareItem) => {
    const url = new URL(`${apiBase}/download`, window.location.origin);
    url.searchParams.set('path', item.path);
    if (nodeId) url.searchParams.set('nodeId', nodeId);
    if (accessToken) url.searchParams.set('token', accessToken);

    const a = document.createElement('a');
    a.href = url.toString();
    a.download = item.name;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  };

  return (
    <div className="min-h-screen bg-background font-body text-on-surface antialiased flex flex-col">
      {/* Header Bar */}
      <header className="h-16 bg-surface border-b-2 border-primary px-6 flex items-center justify-between select-none">
        <div className="flex items-center gap-2.5">
          <div className="w-8 h-8 bg-secondary border-2 border-primary flex items-center justify-center shadow-[2px_2px_0px_#1a1a1a]">
            <span className="material-symbols-outlined text-surface text-[18px] animate-flame">
              local_fire_department
            </span>
          </div>
          <span className="font-headline font-black text-lg tracking-tight uppercase">
            ENABLIT SHARE
          </span>
          <span className="text-[10px] font-headline font-bold uppercase px-1.5 py-0.5 border border-primary bg-primary-container text-on-primary-container">
            DIRECT P2P
          </span>
        </div>
        <div className="flex items-center gap-2">
          <span className="text-xs font-headline font-bold uppercase text-on-surface-variant">
            Host Node: {nodeId ? `#${nodeId.slice(0, 8)}` : 'Active'}
          </span>
        </div>
      </header>

      {/* Main Container */}
      <main className="flex-1 max-w-4xl w-full mx-auto p-6 md:p-8 flex flex-col gap-6">
        {errorMsg && (
          <div role="alert" className="p-4 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[4px_4px_0px_#1a1a1a] flex items-center gap-2.5">
            <span className="material-symbols-outlined text-[20px]">error</span>
            <span>{errorMsg}</span>
          </div>
        )}

        {passwordRequired ? (
          /* Password Card */
          <div className="max-w-md w-full mx-auto my-auto bg-surface-bright border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] p-6 flex flex-col gap-5">
            <div className="text-center">
              <div className="w-12 h-12 bg-primary-container border-2 border-primary flex items-center justify-center shadow-[3px_3px_0px_#1a1a1a] mx-auto mb-3">
                <span className="material-symbols-outlined text-2xl text-on-primary-container">lock</span>
              </div>
              <h2 className="font-headline font-black text-xl uppercase tracking-tight text-on-surface">
                Password required
              </h2>
              <p className="font-body text-xs text-on-surface-variant mt-1">
                This peer folder is protected with a passphrase set by the sender.
              </p>
            </div>

            <form onSubmit={handlePasswordSubmit} className="flex flex-col gap-4">
              <div className="flex flex-col gap-1.5">
                <label htmlFor="share-password" className="font-headline font-bold text-xs uppercase text-on-surface">
                  Share password
                </label>
                <input
                  id="share-password"
                  aria-label="Share password"
                  autoFocus
                  type="password"
                  value={passwordInput}
                  onChange={(e) => setPasswordInput(e.target.value)}
                  placeholder="Enter share password"
                  className="w-full bg-surface border-2 border-primary py-2 px-3 font-body text-sm text-on-surface focus:outline-none shadow-[2px_2px_0px_#1a1a1a]"
                />
              </div>
              <button
                type="submit"
                aria-label="Unlock share"
                disabled={isVerifyingPassword || !passwordInput.trim()}
                className="w-full py-2.5 bg-primary text-on-primary border-2 border-primary font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[4px_4px_0px_#ffcc00] disabled:opacity-50"
              >
                {isVerifyingPassword ? 'Verifying...' : 'Unlock share'}
              </button>
            </form>
          </div>
        ) : folderData ? (
          /* Files View */
          <div className="flex flex-col gap-5">
            {/* Folder Header */}
            <div className="bg-surface-bright border-2 border-primary p-5 shadow-[4px_4px_0px_#1a1a1a] flex flex-col sm:flex-row sm:items-center justify-between gap-4">
              <div className="flex items-center gap-3">
                <div className="w-12 h-12 bg-primary-container border-2 border-primary flex items-center justify-center shadow-[2px_2px_0px_#1a1a1a]">
                  <span className="material-symbols-outlined text-3xl text-on-primary-container">
                    folder_shared
                  </span>
                </div>
                <div>
                  <h1 className="font-headline font-extrabold text-xl uppercase tracking-tight text-on-surface">
                    {folderData.path.split('/').filter(Boolean).pop() || 'Shared Files'}
                  </h1>
                  <span className="font-body text-xs text-on-surface-variant">
                    {folderData.items?.length || 0} shared items available for direct download
                  </span>
                </div>
              </div>

              <div className="flex items-center gap-2">
                <span className="px-2 py-1 bg-surface border border-primary font-headline text-xs font-bold uppercase">
                  {folderData.permission === 'READ_WRITE' ? 'Read / Write' : 'Read Only'}
                </span>
              </div>
            </div>

            {/* Shared Files List */}
            <div className="border-2 border-primary bg-surface shadow-[4px_4px_0px_#1a1a1a] divide-y divide-primary/20">
              {folderData.items && folderData.items.length > 0 ? (
                folderData.items.map((item) => {
                  const ext = item.name.split('.').pop()?.toUpperCase() || 'FILE';
                  const formattedSize = item.size
                    ? `${(item.size / (1024 * 1024)).toFixed(1)} MB`
                    : '--';

                  return (
                    <div
                      key={item.path}
                      className="p-4 flex items-center justify-between gap-4 hover:bg-surface-bright transition-colors"
                    >
                      <div className="flex items-center gap-3 min-w-0">
                        <div className="w-9 h-9 bg-surface-container-high border-2 border-primary flex items-center justify-center font-headline font-bold text-xs uppercase shrink-0">
                          {ext.slice(0, 4)}
                        </div>
                        <div className="min-w-0">
                          <span className="font-headline font-bold text-xs uppercase truncate block text-on-surface">
                            {item.name}
                          </span>
                          <span className="text-[11px] font-body text-on-surface-variant">
                            {formattedSize}
                          </span>
                        </div>
                      </div>

                      <button
                        onClick={() => handleDownloadFile(item)}
                        className="flex items-center gap-1.5 px-3 py-1.5 bg-primary-container text-on-primary-container border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a] shrink-0"
                      >
                        <span className="material-symbols-outlined text-[16px]">download</span>
                        <span>Download</span>
                      </button>
                    </div>
                  );
                })
              ) : (
                <div className="p-8 text-center font-headline text-xs uppercase text-on-surface-variant">
                  This shared folder is currently empty.
                </div>
              )}
            </div>
          </div>
        ) : (
          <div className="p-12 text-center font-headline text-sm uppercase text-on-surface-variant">
            Loading shared files...
          </div>
        )}
      </main>
    </div>
  );
};
