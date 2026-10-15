import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useParams, useSearchParams, useLocation } from 'react-router';
import { Download, Folder, FileText, Lock, RefreshCw, ArrowLeft, ShieldCheck, Upload, AlertCircle } from 'lucide-react';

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

export const ShareLandingPage: React.FC<{ baseUrl?: string }> = ({ baseUrl = '' }) => {
  const params = useParams<{ token?: string }>();
  const [searchParams] = useSearchParams();
  const location = useLocation();

  // Extract token & nodeId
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
  const rootPathRef = useRef<string>('');
  const [folderData, setFolderData] = useState<ShareFolderPayload | null>(null);
  const [accessToken, setAccessToken] = useState<string | null>(null);
  const [passwordRequired, setPasswordRequired] = useState(false);
  const [passwordInput, setPasswordInput] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [uploadStatus, setUploadStatus] = useState<string | null>(null);
  const expiryTimerRef = useRef<any>(null);

  const apiBase = `${baseUrl}/api/share/${token}`;

  useEffect(() => {
    setAccessToken(null);
    setPasswordInput('');
  }, [token, nodeId]);

  const fetchFiles = useCallback(async (pathQuery: string, tokenGrant: string | null) => {
    if (!nodeId) {
      setErrorMsg('This share link is missing its node ID. Please ask the sender for a new link.');
      return;
    }
    setIsLoading(true);
    setErrorMsg((prev) => (prev && prev.includes('expired') ? prev : null));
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
      if (res.status === 429) {
        setErrorMsg('Too many requests. Please wait a moment and try again.');
        return;
      }
      if (!res.ok) {
        setErrorMsg(`Failed to load shared files (HTTP ${res.status}).`);
        setFolderData(null);
        return;
      }

      const data = await res.json();
      const folderPath = data.path || '';
      if (data.items && Array.isArray(data.items)) {
        const prefix = folderPath ? (folderPath.endsWith('/') ? folderPath : `${folderPath}/`) : '';
        const isOutOfScope = data.items.some((it: ShareItem) => {
          if (!it.path) return false;
          if (folderPath && it.path !== folderPath && !it.path.startsWith(prefix)) return true;
          return false;
        });
        if (isOutOfScope) {
          setErrorMsg('out-of-scope file listing rejected');
          setFolderData(null);
          return;
        }
      }

      setFolderData(data);
      setPasswordRequired(false);
      if (!rootPathRef.current && data.path) {
        rootPathRef.current = data.path;
      }
    } catch (err: any) {
      setErrorMsg(err.message || 'Could not connect to the shared phone.');
    } finally {
      setIsLoading(false);
    }
  }, [apiBase, nodeId]);

  useEffect(() => {
    fetchFiles(currentPath, accessToken);
  }, [fetchFiles, currentPath, accessToken]);

  const handleUnlock = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!passwordInput) return;
    setErrorMsg(null);
    try {
      const res = await fetch(`${apiBase}/unlock`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-node-id': nodeId,
        },
        body: JSON.stringify({ password: passwordInput }),
      });

      if (res.status === 429) {
        setErrorMsg('Too many unlock attempts. Please wait a moment and try again.');
        return;
      }

      if (!res.ok) {
        setErrorMsg('Incorrect password. Please verify and try again.');
        return;
      }

      const data = await res.json();
      setAccessToken(data.accessToken);
      setPasswordRequired(false);

      if (data.expiresAt) {
        if (expiryTimerRef.current) clearTimeout(expiryTimerRef.current);
        const delay = Math.max(0, data.expiresAt - Date.now());
        expiryTimerRef.current = setTimeout(() => {
          setAccessToken(null);
          setPasswordRequired(true);
          setFolderData(null);
          setErrorMsg('Your share session has expired. Please unlock again.');
        }, delay);
      }
    } catch (err: any) {
      setErrorMsg(err.message || 'Unlock failed.');
    }
  };

  const handleUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    if (!e.target.files || e.target.files.length === 0) return;
    const file = e.target.files[0];

    // Check size limit: 25 MiB
    if (file.size > 25 * 1024 * 1024) {
      setErrorMsg('Uploads are limited to 25 MiB in file size.');
      return;
    }

    const uploadUrl = new URL(`${apiBase}/upload`, window.location.origin);
    uploadUrl.searchParams.set('filename', file.name);
    uploadUrl.searchParams.set('path', currentPath || folderData?.path || '');
    if (nodeId) uploadUrl.searchParams.set('nodeId', nodeId);

    const headers: Record<string, string> = {
      'x-node-id': nodeId,
      'Content-Type': file.type || 'application/octet-stream',
    };
    if (accessToken) {
      headers['x-share-access'] = accessToken;
    }

    try {
      const bytes = await file.arrayBuffer();
      const res = await fetch(uploadUrl.toString(), {
        method: 'POST',
        headers,
        body: bytes,
      });

      if (res.ok) {
        setUploadStatus('Upload complete');
        fetchFiles(currentPath, accessToken);
      } else {
        setErrorMsg('Upload failed.');
      }
    } catch (err: any) {
      setErrorMsg('Upload failed: ' + err.message);
    }
  };

  const getDownloadUrl = (item: ShareItem) => {
    const url = new URL(`${apiBase}/download`, window.location.origin);
    url.searchParams.set('path', item.path);
    if (nodeId) url.searchParams.set('nodeId', nodeId);
    if (accessToken) url.searchParams.set('shareAccess', accessToken);
    return url.toString();
  };

  const formatSize = (bytes: number): string => {
    if (bytes <= 0) return '0 B';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return `${(bytes / Math.pow(k, i)).toFixed(1)} ${sizes[i]}`;
  };

  const isNested = Boolean(currentPath && rootPathRef.current && currentPath !== rootPathRef.current);

  return (
    <div
      style={{
        minHeight: '100vh',
        backgroundColor: 'var(--esc-canvas, #F5F4EF)',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        padding: '32px 16px',
        fontFamily: "var(--font-body, 'Inter', sans-serif)",
        color: 'var(--esc-ink, #202A35)',
      }}
    >
      <div style={{ width: '100%', maxWidth: '720px' }}>
        {/* Brand header */}
        <div style={{ textAlign: 'center', marginBottom: '28px' }}>
          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: '8px',
              padding: '6px 14px',
              backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
              borderRadius: 'var(--radius-full, 9999px)',
              fontSize: '13px',
              fontWeight: 700,
              color: 'var(--esc-midnight, #254B73)',
              fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
              marginBottom: '12px',
            }}
          >
            <ShieldCheck size={16} />
            <span>Easy Storage Cloud — Shared with You</span>
          </div>
          <h1
            style={{
              fontSize: '26px',
              fontWeight: 700,
              margin: '0 0 6px 0',
              fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
            }}
          >
            {folderData?.path ? folderData.path.split('/').pop() || 'Shared Folder' : 'Shared Folder'}
          </h1>
          <p style={{ margin: 0, fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
            These files are being shared directly from a phone's private storage.
          </p>
        </div>

        {/* Error Alert */}
        {errorMsg && (
          <div
            role="alert"
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: '12px',
              backgroundColor: 'rgba(230, 57, 70, 0.1)',
              border: '1.5px solid rgba(230, 57, 70, 0.3)',
              borderRadius: 'var(--radius-sm, 8px)',
              padding: '12px 16px',
              color: 'var(--esc-alert-red, #E63946)',
              fontSize: '14px',
              marginBottom: '20px',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <AlertCircle size={18} />
              <span>{errorMsg}</span>
            </div>
            <button
              type="button"
              onClick={() => fetchFiles(currentPath, accessToken)}
              style={{
                background: 'none',
                border: 'none',
                color: 'var(--esc-alert-red, #E63946)',
                fontWeight: 700,
                cursor: 'pointer',
                textDecoration: 'underline',
              }}
            >
              Try again
            </button>
          </div>
        )}

        {/* Upload status */}
        {uploadStatus && (
          <div
            role="status"
            style={{
              backgroundColor: 'rgba(46, 196, 182, 0.15)',
              border: '1px solid rgba(46, 196, 182, 0.3)',
              borderRadius: 'var(--radius-sm, 8px)',
              padding: '10px 14px',
              color: '#1A7A70',
              fontSize: '14px',
              fontWeight: 600,
              marginBottom: '16px',
              textAlign: 'center',
            }}
          >
            {uploadStatus}
          </div>
        )}

        {/* Password Required Screen */}
        {passwordRequired ? (
          <div
            style={{
              backgroundColor: 'var(--esc-surface, #FFFFFF)',
              border: '1.5px solid var(--esc-border, #E5E1D8)',
              borderRadius: 'var(--radius-lg, 24px)',
              padding: '32px',
              boxShadow: 'var(--shadow-md)',
              textAlign: 'center',
            }}
          >
            <div
              style={{
                width: '56px',
                height: '56px',
                borderRadius: '50%',
                backgroundColor: 'rgba(37, 75, 115, 0.1)',
                color: 'var(--esc-midnight, #254B73)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                margin: '0 auto 16px auto',
              }}
            >
              <Lock size={28} />
            </div>

            <h2
              style={{
                fontSize: '20px',
                fontWeight: 700,
                margin: '0 0 6px 0',
                fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
              }}
            >
              Password required
            </h2>
            <p style={{ margin: '0 0 24px 0', fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
              The owner of this link protected these files with a password.
            </p>

            <form onSubmit={handleUnlock} style={{ display: 'flex', flexDirection: 'column', gap: '16px', maxWidth: '360px', margin: '0 auto' }}>
              <div style={{ textAlign: 'left' }}>
                <label
                  htmlFor="share-password-input"
                  style={{
                    fontSize: '14px',
                    fontWeight: 600,
                    color: 'var(--esc-ink, #202A35)',
                    display: 'block',
                    marginBottom: '6px',
                  }}
                >
                  Share password
                </label>
                <input
                  id="share-password-input"
                  aria-label="Share password"
                  type="password"
                  value={passwordInput}
                  onChange={(e) => setPasswordInput(e.target.value)}
                  placeholder="Enter password"
                  style={{
                    width: '100%',
                    height: '46px',
                    padding: '0 14px',
                    borderRadius: 'var(--radius-sm, 8px)',
                    border: '1.5px solid var(--esc-border, #E5E1D8)',
                    fontSize: '16px',
                    outline: 'none',
                    backgroundColor: 'var(--esc-surface, #FFFFFF)',
                  }}
                  autoFocus
                />
              </div>

              <button
                type="submit"
                className="pressable"
                style={{
                  height: '46px',
                  backgroundColor: 'var(--esc-midnight, #254B73)',
                  color: '#FFFFFF',
                  borderRadius: 'var(--radius-sm, 8px)',
                  border: 'none',
                  fontSize: '15px',
                  fontWeight: 600,
                  fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                  cursor: 'pointer',
                }}
              >
                Unlock share
              </button>
            </form>
          </div>
        ) : (
          /* Files Container */
          <div
            style={{
              backgroundColor: 'var(--esc-surface, #FFFFFF)',
              border: '1.5px solid var(--esc-border, #E5E1D8)',
              borderRadius: 'var(--radius-lg, 24px)',
              overflow: 'hidden',
              boxShadow: 'var(--shadow-md)',
            }}
          >
            {/* Top Toolbar */}
            <div
              style={{
                padding: '16px 20px',
                borderBottom: '1.5px solid var(--esc-border, #E5E1D8)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                backgroundColor: 'var(--esc-canvas, #F5F4EF)',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                {isNested && (
                  <button
                    type="button"
                    onClick={() => {
                      setCurrentPath(rootPathRef.current);
                    }}
                    className="pressable"
                    style={{
                      background: 'none',
                      border: 'none',
                      display: 'flex',
                      alignItems: 'center',
                      gap: '4px',
                      color: 'var(--esc-midnight, #254B73)',
                      fontWeight: 600,
                      cursor: 'pointer',
                      fontSize: '14px',
                    }}
                  >
                    <ArrowLeft size={16} />
                    <span>Back to shared root</span>
                  </button>
                )}
              </div>

              <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                {folderData?.permission === 'READ_WRITE' && folderData?.isDirectory !== false && (
                  <label
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: '6px',
                      padding: '6px 12px',
                      backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
                      color: 'var(--esc-midnight, #254B73)',
                      borderRadius: 'var(--radius-sm, 8px)',
                      fontSize: '13px',
                      fontWeight: 600,
                      cursor: 'pointer',
                    }}
                  >
                    <Upload size={16} />
                    <span>Upload file</span>
                    <input
                      type="file"
                      aria-label="Upload file"
                      onChange={handleUpload}
                      style={{ display: 'none' }}
                    />
                  </label>
                )}

                <button
                  type="button"
                  onClick={() => fetchFiles(currentPath, accessToken)}
                  className="pressable"
                  style={{
                    background: 'none',
                    border: 'none',
                    padding: '6px',
                    cursor: 'pointer',
                    color: 'var(--esc-ink-muted, #6B7280)',
                    display: 'flex',
                    alignItems: 'center',
                  }}
                  title="Refresh shared files"
                  aria-label="Refresh shared files"
                >
                  <RefreshCw size={18} />
                </button>
              </div>
            </div>

            {/* File List */}
            {isLoading ? (
              <div style={{ padding: '32px', textAlign: 'center', color: 'var(--esc-ink-muted, #6B7280)' }}>
                Loading shared files…
              </div>
            ) : !folderData?.items || folderData.items.length === 0 ? (
              <div style={{ padding: '48px 24px', textAlign: 'center', color: 'var(--esc-ink-muted, #6B7280)' }}>
                <p style={{ margin: 0, fontSize: '15px' }}>This shared folder is empty.</p>
              </div>
            ) : (
              <div>
                {folderData.items.map((item, idx) => (
                  <div
                    key={item.path || idx}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      padding: '14px 20px',
                      borderBottom: idx === folderData.items!.length - 1 ? 'none' : '1px solid var(--esc-divider, #F0EDE6)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: '12px', overflow: 'hidden' }}>
                      <div
                        style={{
                          width: '36px',
                          height: '36px',
                          borderRadius: '8px',
                          backgroundColor: item.isDirectory ? 'var(--esc-ice-blue, #D9EAF7)' : 'rgba(37, 75, 115, 0.08)',
                          color: 'var(--esc-midnight, #254B73)',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          flexShrink: 0,
                        }}
                      >
                        {item.isDirectory ? <Folder size={20} /> : <FileText size={20} />}
                      </div>

                      <div style={{ overflow: 'hidden' }}>
                        <div style={{ fontSize: '15px', fontWeight: 600, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          {item.name}
                        </div>
                        <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                          {item.isDirectory ? 'Folder' : formatSize(item.size)}
                        </div>
                      </div>
                    </div>

                    <div>
                      {item.isDirectory ? (
                        <button
                          type="button"
                          onClick={() => {
                            setCurrentPath(item.path);
                          }}
                          className="pressable"
                          style={{
                            padding: '6px 14px',
                            backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
                            color: 'var(--esc-midnight, #254B73)',
                            border: 'none',
                            borderRadius: 'var(--radius-sm, 8px)',
                            fontSize: '13px',
                            fontWeight: 600,
                            cursor: 'pointer',
                          }}
                        >
                          Open {item.name}
                        </button>
                      ) : (
                        <a
                          href={getDownloadUrl(item)}
                          download={item.name}
                          className="pressable"
                          style={{
                            display: 'inline-flex',
                            alignItems: 'center',
                            gap: '6px',
                            padding: '6px 14px',
                            backgroundColor: 'var(--esc-midnight, #254B73)',
                            color: '#FFFFFF',
                            borderRadius: 'var(--radius-sm, 8px)',
                            fontSize: '13px',
                            fontWeight: 600,
                            textDecoration: 'none',
                            fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                          }}
                          aria-label={`Download ${item.name}`}
                        >
                          <Download size={14} />
                          <span>Download</span>
                        </a>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
};
