import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useLocation, useParams } from 'react-router';
import { Cloud, Download, File as FileIcon, Folder, RefreshCw } from 'lucide-react';
import { Card } from '../components/ui/card';
import { Button } from '../components/ui/button';

type ShareItem = { name: string; path: string; isDirectory: boolean; size: number; lastModified: number };
type ShareData = { path: string; permission: 'READ_ONLY' | 'READ_WRITE'; isDirectory: boolean; items: ShareItem[] };
type Grant = { accessToken: string; expiresAt: number };
const MAX_UPLOAD_BYTES = 25 * 1024 * 1024;
const NODE_ID_PATTERN = /^[A-F0-9]{64}$/;
const SHARE_TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

function segments(path: string): string[] | null {
  if (path.length > 4096 || /[\u0000-\u001f\u007f]/.test(path) || /\\/.test(path)) return null;
  const parts = path.split('/').filter(part => part && part !== '.');
  return parts.some(part => part === '..') || /^[a-z][a-z0-9+.-]*:/i.test(parts[0] || '') ? null : parts;
}
function within(path: string, scope: string): boolean {
  const child = segments(path), parent = segments(scope);
  return !!child && !!parent && child.length >= parent.length && parent.every((part, i) => child[i] === part);
}
function validData(data: any): data is ShareData {
  return data && typeof data.path === 'string' && segments(data.path) !== null &&
    ['READ_ONLY', 'READ_WRITE'].includes(data.permission) && typeof data.isDirectory === 'boolean' &&
    Array.isArray(data.items) && (data.isDirectory || data.items.length === 1) &&
    data.items.every((item: any) => item && typeof item.name === 'string' &&
      typeof item.path === 'string' && typeof item.isDirectory === 'boolean' &&
      Number.isFinite(item.size) && item.size >= 0 && Number.isFinite(item.lastModified) &&
      (data.isDirectory ? within(item.path, data.path) && segments(item.path)!.length === segments(data.path)!.length + 1
        : item.path === data.path && !item.isDirectory));
}
function errorMessage(status: number): string {
  if (status === 410 || status === 404) return 'This share link has expired or been revoked, or no longer exists.';
  if (status === 403) return 'This path is outside this share or the operation is not permitted.';
  if (status === 429) return 'Too many attempts or active grants. Please wait a minute and try again.';
  if (status === 503 || status === 504) return 'The host node is currently unavailable. Please try again later.';
  return `The host could not complete this request (HTTP ${status}).`;
}

/** Public requests must never use consoleFetch: it injects an unrelated stored session. */
export const ShareLandingPage: React.FC<{ baseUrl?: string }> = ({ baseUrl: suppliedBaseUrl }) => {
  const { token } = useParams<{ token?: string }>();
  const location = useLocation();
  const selectors = [...new URLSearchParams(location.search).getAll('nodeId'),
    ...new URLSearchParams(window.location.search).getAll('nodeId')].map(value => value.trim().toUpperCase());
  const versions = [...new URLSearchParams(location.search).getAll('v'),
    ...new URLSearchParams(window.location.search).getAll('v')];
  const nodeId = selectors[0] || '';
  const validNode = selectors.length > 0 && selectors.every(value => value === nodeId) && NODE_ID_PATTERN.test(nodeId) &&
    versions.length === 1 && versions[0] === '1';
  const baseUrl = suppliedBaseUrl ?? (window.Android ? 'http://127.0.0.1:8080' : '');
  const identity = `${baseUrl}:${token}:${nodeId}`;
  const identityRef = useRef(identity);
  identityRef.current = identity;
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [locked, setLocked] = useState(false);
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [shareData, setShareData] = useState<ShareData | null>(null);
  const [grant, setGrant] = useState<Grant | null>(null);
  const grantRef = useRef<Grant | null>(null);
  const rootPath = useRef<string | null>(null);
  const currentPath = useRef<string | undefined>(undefined);
  const requestRef = useRef<AbortController | null>(null);
  const [uploadStatus, setUploadStatus] = useState('');

  const clearGrant = useCallback(() => { grantRef.current = null; setGrant(null); }, []);
  const url = useCallback((endpoint: string, params?: Record<string, string>) => {
    const query = new URLSearchParams({ nodeId, v: '1', ...params });
    return `${baseUrl}/api/share/${encodeURIComponent(token || '')}/${endpoint}?${query}`;
  }, [baseUrl, nodeId, token]);
  const headers = useCallback((): Record<string, string> => {
    const active = grantRef.current;
    return { 'X-Node-Id': nodeId, ...(active && active.expiresAt > Date.now() ? { 'X-Share-Access': active.accessToken } : {}) };
  }, [nodeId]);

  const fetchShareData = useCallback(async (path?: string) => {
    requestRef.current?.abort();
    const controller = new AbortController();
    requestRef.current = controller;
    const requestIdentity = identity;
    setLoading(true);
    setError('');
    setShareData(null); // A failed refresh cannot leave active stale download links.
    if (!token || !SHARE_TOKEN_PATTERN.test(token) || !validNode) {
      setError(!validNode ? 'This link is missing its node ID or has an invalid node selector. Ask the sender for a new link.' : 'Invalid share link.');
      setLoading(false);
      return;
    }
    currentPath.current = path;
    try {
      const response = await fetch(url('files', path !== undefined ? { path } : undefined), {
        headers: headers(), cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer', signal: controller.signal,
      });
      if (controller.signal.aborted || identityRef.current !== requestIdentity) return;
      if (response.status === 401) {
        clearGrant();
        const body = await response.json().catch(() => ({}));
        if (controller.signal.aborted || identityRef.current !== requestIdentity) return;
        setLocked(body.error === 'SHARE_PASSWORD_REQUIRED' || body.error === 'SHARE_PASSWORD_INVALID');
        setError(body.error === 'SHARE_PASSWORD_REQUIRED' ? '' : 'Share access was denied. Please unlock again.');
        return;
      }
      if (!response.ok) {
        if (response.status === 410 || response.status === 404) { clearGrant(); setLocked(false); }
        setError(errorMessage(response.status));
        return;
      }
      const data: unknown = await response.json();
      if (controller.signal.aborted || identityRef.current !== requestIdentity) return;
      if (!validData(data) || (rootPath.current !== null && !within(data.path, rootPath.current)) ||
        (path !== undefined && segments(data.path)!.join('/') !== segments(path)?.join('/'))) {
        setError('The host returned an invalid or out-of-scope file listing.');
        return;
      }
      rootPath.current ??= data.path;
      setLocked(false);
      setShareData(data);
    } catch (failure) {
      if (!controller.signal.aborted && identityRef.current === requestIdentity) setError('Could not connect to the host. Please try again.');
    } finally {
      if (!controller.signal.aborted && identityRef.current === requestIdentity) setLoading(false);
    }
  }, [clearGrant, headers, identity, token, url, validNode]);

  useEffect(() => {
    clearGrant();
    setPassword('');
    setLocked(false);
    setBusy(false);
    setUploadStatus('');
    rootPath.current = null;
    currentPath.current = undefined;
    void fetchShareData();
    return () => { requestRef.current?.abort(); grantRef.current = null; };
  }, [identity, fetchShareData, clearGrant]);

  useEffect(() => {
    if (!grant) return;
    const timeout = setTimeout(() => {
      requestRef.current?.abort();
      clearGrant();
      setShareData(null);
      setLocked(true);
      setLoading(false);
      setError('Share access expired. Enter the password again.');
    }, Math.max(0, grant.expiresAt - Date.now()));
    return () => clearTimeout(timeout);
  }, [grant, clearGrant]);

  const unlock = async (event: React.FormEvent) => {
    event.preventDefault();
    if (busy) return;
    if (!password.trim() || password.length > 1024) { setError('Enter the share password (up to 1024 characters).'); return; }
    requestRef.current?.abort();
    const controller = new AbortController();
    requestRef.current = controller;
    const requestIdentity = identity;
    setBusy(true);
    setError('');
    try {
      const response = await fetch(url('unlock').split('?')[0], {
        method: 'POST', headers: { 'X-Node-Id': nodeId, 'Content-Type': 'application/json' },
        body: JSON.stringify({ password }), credentials: 'omit', cache: 'no-store', referrerPolicy: 'no-referrer', signal: controller.signal,
      });
      if (controller.signal.aborted || identityRef.current !== requestIdentity) return;
      setPassword('');
      if (!response.ok) {
        if (response.status === 410) { clearGrant(); setLocked(false); }
        setError(response.status === 401 ? 'Incorrect password. Please try again.' : errorMessage(response.status));
        return;
      }
      const result = await response.json();
      if (controller.signal.aborted || identityRef.current !== requestIdentity) return;
      if (typeof result.accessToken !== 'string' || !/^[A-Za-z0-9_-]{43}$/.test(result.accessToken) ||
        !Number.isSafeInteger(result.expiresAt) || result.expiresAt <= Date.now() || result.expiresAt > Date.now() + 15 * 60_000 + 5000) {
        setError('The host returned invalid share access. Please try again.');
        return;
      }
      const next = { accessToken: result.accessToken, expiresAt: result.expiresAt };
      grantRef.current = next;
      setGrant(next);
      await fetchShareData(currentPath.current);
    } catch (failure) {
      if (!controller.signal.aborted && identityRef.current === requestIdentity) setError('Could not unlock this share. Please try again.');
    } finally {
      if (identityRef.current === requestIdentity) setBusy(false);
    }
  };

  const upload = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file || !shareData || shareData.permission !== 'READ_WRITE' || !shareData.isDirectory || busy) return;
    if (file.size > MAX_UPLOAD_BYTES) { setError('Ordinary share uploads are limited to 25 MiB. Ask the owner about larger transfers.'); return; }
    if (!file.name.trim() || /[\\/\u0000-\u001f\u007f]/.test(file.name) || ['.', '..'].includes(file.name)) {
      setError('This filename is not allowed.'); return;
    }
    requestRef.current?.abort();
    const controller = new AbortController();
    requestRef.current = controller;
    const requestIdentity = identity;
    setBusy(true);
    setError('');
    setUploadStatus('Uploading…');
    try {
      const response = await fetch(url('upload', { path: shareData.path, filename: file.name }), {
        method: 'POST', headers: { ...headers(), 'Content-Type': 'application/octet-stream' }, body: file,
        credentials: 'omit', cache: 'no-store', referrerPolicy: 'no-referrer', signal: controller.signal,
      });
      if (controller.signal.aborted || identityRef.current !== requestIdentity) return;
      if (!response.ok) {
        if (response.status === 401) { clearGrant(); setLocked(true); setShareData(null); }
        if (response.status === 410) { clearGrant(); setShareData(null); }
        setError(errorMessage(response.status));
        setUploadStatus('');
        return;
      }
      const result = await response.json();
      if (controller.signal.aborted || identityRef.current !== requestIdentity) return;
      if (result.success !== true) { setError('The host did not confirm a completed upload.'); setUploadStatus(''); return; }
      await fetchShareData(shareData.path);
      if (identityRef.current === requestIdentity) setUploadStatus('Upload complete.');
    } catch (failure) {
      if (!controller.signal.aborted && identityRef.current === requestIdentity) { setError('Upload failed. Please try again.'); setUploadStatus(''); }
    } finally { if (identityRef.current === requestIdentity) setBusy(false); }
  };

  if (loading) {
    return (
      <main className="min-h-dvh bg-background flex flex-col items-center justify-center p-6 text-foreground font-body" aria-busy="true">
        <div className="w-14 h-14 bg-ice-blue rounded-2xl flex items-center justify-center mb-4 border border-ice-blue-dark animate-pulse">
          <Cloud className="w-7 h-7 text-primary" />
        </div>
        <p className="text-base font-medium text-foreground">Loading shared files…</p>
      </main>
    );
  }

  if (locked) {
    return (
      <main className="min-h-dvh bg-background flex items-center justify-center p-6 text-foreground font-body">
        <Card className="max-w-md w-full p-8 bg-surface border-border shadow-md rounded-[24px]">
          <div className="w-14 h-14 bg-ice-blue rounded-2xl flex items-center justify-center mb-5 border border-ice-blue-dark">
            <Cloud className="w-7 h-7 text-primary" />
          </div>
          <h1 className="text-2xl font-bold mb-2 font-display text-foreground">Password Required</h1>
          <p className="text-sm text-muted-foreground mb-6 font-body">
            This shared link is protected. Enter the password given by the sender.
          </p>
          {error && <p role="alert" className="text-sm font-medium text-destructive mb-4">{error}</p>}
          <form onSubmit={unlock} className="space-y-4">
            <div>
              <label htmlFor="share-password" className="block text-sm font-medium mb-1.5 text-foreground">Password</label>
              <input 
                id="share-password" 
                type="password" 
                autoComplete="off" 
                maxLength={1024} 
                value={password}
                onChange={event => setPassword(event.target.value)} 
                className="w-full h-12 bg-surface border border-border rounded-xl px-4 text-base focus:outline-none focus:ring-2 focus:ring-primary text-foreground" 
                placeholder="Enter password"
              />
            </div>
            <Button 
              type="submit" 
              disabled={busy} 
              className="w-full h-12 bg-primary hover:bg-primary/90 text-primary-foreground font-semibold rounded-xl active:scale-[0.96] transition-transform"
            >
              {busy ? 'Unlocking…' : 'Unlock Files'}
            </Button>
          </form>
        </Card>
      </main>
    );
  }

  if (!shareData) {
    return (
      <main className="min-h-dvh bg-background flex items-center justify-center p-6 text-foreground font-body">
        <Card className="max-w-md w-full p-8 bg-surface border-border shadow-md rounded-[24px] text-center">
          <div className="w-14 h-14 bg-ice-blue rounded-2xl flex items-center justify-center mb-5 mx-auto border border-ice-blue-dark">
            <Cloud className="w-7 h-7 text-primary" />
          </div>
          <h1 className="text-2xl font-bold mb-2 font-display text-foreground">Link Unavailable</h1>
          <p role="alert" className="text-sm text-muted-foreground mb-6 font-body">
            {error || 'This link has expired or is no longer available.'}
          </p>
          <Button 
            variant="outline" 
            onClick={() => void fetchShareData()} 
            className="w-full h-12 border-border text-foreground font-medium rounded-xl hover:bg-ice-blue/40"
          >
            <RefreshCw className="w-4 h-4 mr-2" />Try Again
          </Button>
        </Card>
      </main>
    );
  }

  const downloadUrl = (path: string) => url('download', { path,
    ...(grant && grant.expiresAt > Date.now() ? { shareAccess: grant.accessToken } : {}) });

  return (
    <div className="min-h-dvh bg-background text-foreground font-body flex flex-col">
      <header className="bg-surface border-b border-border px-6 py-4 flex items-center justify-between sticky top-0 z-10">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 bg-ice-blue rounded-xl flex items-center justify-center border border-ice-blue-dark">
            <Cloud className="w-5 h-5 text-primary" />
          </div>
          <span className="font-display font-bold text-lg text-foreground">Easy Storage Cloud</span>
        </div>
        <Button 
          variant="outline" 
          disabled={busy} 
          onClick={() => void fetchShareData(currentPath.current)} 
          aria-label="Refresh shared files"
          className="h-10 px-4 border-border rounded-xl text-sm font-medium hover:bg-ice-blue/30"
        >
          <RefreshCw className="w-4 h-4 mr-2" />Refresh
        </Button>
      </header>

      <main className="max-w-4xl w-full mx-auto p-6 flex-1 flex flex-col gap-6">
        <section className="bg-surface border border-border rounded-[24px] p-6 shadow-sm flex flex-wrap justify-between items-center gap-4">
          <div>
            <h2 className="text-2xl font-bold font-display text-foreground">
              Shared {shareData.isDirectory ? 'Folder' : 'File'}
            </h2>
            <p className="text-sm text-muted-foreground mt-1">
              {shareData.path || '/'} · {shareData.permission === 'READ_WRITE' ? 'Can view & add files' : 'Can view & download'}
            </p>
          </div>
          {shareData.isDirectory && (
            <a 
              href={url('download-archive', {
                ...(grant && grant.expiresAt > Date.now() ? { shareAccess: grant.accessToken } : {}),
                path: shareData.path,
              })} 
              download 
              referrerPolicy="no-referrer" 
              className="inline-flex items-center gap-2 px-5 py-2.5 bg-primary hover:bg-primary/90 text-primary-foreground rounded-xl text-sm font-semibold active:scale-[0.96] transition-transform" 
              aria-label="Download All Files"
            >
              <Download className="w-4 h-4" aria-hidden="true" />Download All
            </a>
          )}
        </section>

        {rootPath.current !== shareData.path && (
          <Button 
            variant="outline" 
            onClick={() => void fetchShareData(rootPath.current!)} 
            className="self-start rounded-xl border-border"
          >
            ← Back to main folder
          </Button>
        )}

        {error && <p role="alert" className="p-4 rounded-xl bg-destructive/10 text-destructive text-sm font-medium">{error}</p>}
        {uploadStatus && <p role="status" className="p-4 rounded-xl bg-success/10 text-success text-sm font-medium">{uploadStatus}</p>}

        {shareData.permission === 'READ_WRITE' && shareData.isDirectory && (
          <div className="bg-surface border border-border rounded-[20px] p-5">
            <label htmlFor="share-upload" className="block text-sm font-semibold text-foreground mb-1">Add a file</label>
            <input 
              id="share-upload" 
              type="file" 
              disabled={busy} 
              onChange={upload} 
              className="block w-full text-sm text-muted-foreground file:mr-4 file:py-2 file:px-4 file:rounded-xl file:border-0 file:text-sm file:font-semibold file:bg-ice-blue file:text-primary hover:file:bg-ice-blue/80 cursor-pointer" 
            />
            <p className="text-xs text-muted-foreground mt-2">Up to 25 MiB. Existing files cannot be replaced.</p>
          </div>
        )}

        <div className="bg-surface border border-border rounded-[24px] overflow-hidden shadow-sm">
          <ul className="divide-y divide-border">
            {shareData.items.map(item => (
              <li key={item.path} className="flex items-center justify-between gap-4 p-4 hover:bg-ice-blue/15 transition-colors">
                <div className="flex items-center gap-3.5 min-w-0">
                  <div className="w-10 h-10 rounded-xl bg-ice-blue flex items-center justify-center text-primary flex-shrink-0">
                    {item.isDirectory ? <Folder className="w-5 h-5" aria-hidden="true" /> : <FileIcon className="w-5 h-5" aria-hidden="true" />}
                  </div>
                  <div className="min-w-0">
                    <p className="truncate text-base font-medium text-foreground">{item.name}</p>
                    <p className="text-xs text-muted-foreground">{item.isDirectory ? 'Folder' : `${item.size.toLocaleString()} bytes`}</p>
                  </div>
                </div>
                {item.isDirectory ? (
                  <Button 
                    variant="outline" 
                    disabled={busy} 
                    aria-label={`Open ${item.name}`} 
                    onClick={() => void fetchShareData(item.path)}
                    className="rounded-xl border-border h-9 px-4 text-sm font-medium"
                  >
                    Open
                  </Button>
                ) : (
                  <a 
                    href={downloadUrl(item.path)} 
                    download={item.name} 
                    referrerPolicy="no-referrer" 
                    aria-label={`Download ${item.name}`} 
                    className="inline-flex items-center gap-1.5 px-4 py-2 bg-ice-blue text-primary rounded-xl text-sm font-medium hover:bg-ice-blue/80 active:scale-[0.96] transition-transform"
                  >
                    <Download className="w-4 h-4" aria-hidden="true" />Download
                  </a>
                )}
              </li>
            ))}
            {shareData.items.length === 0 && (
              <li className="p-12 text-center text-muted-foreground text-sm">
                This shared folder is empty.
              </li>
            )}
          </ul>
        </div>
      </main>
    </div>
  );
};
