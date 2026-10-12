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

  if (loading) return <main className="min-h-dvh flex items-center justify-center" aria-busy="true"><p>Accessing shared files…</p></main>;
  if (locked) return <main className="min-h-dvh flex items-center justify-center p-6">
    <Card className="max-w-md w-full p-8"><h1 className="text-2xl font-bold mb-4">Password required</h1>
      <p className="mb-4">Enter the password provided by the sender. Access lasts up to 15 minutes.</p>
      {error && <p role="alert" className="mb-4">{error}</p>}
      <form onSubmit={unlock}><label htmlFor="share-password">Share password</label>
        <input id="share-password" type="password" autoComplete="off" maxLength={1024} value={password}
          onChange={event => setPassword(event.target.value)} className="block w-full border rounded p-2 my-3" />
        <Button type="submit" disabled={busy}>{busy ? 'Unlocking…' : 'Unlock share'}</Button>
      </form>
    </Card>
  </main>;
  if (!shareData) return <main className="min-h-dvh flex items-center justify-center p-6">
    <Card className="max-w-md w-full p-8"><h1 className="text-2xl font-bold mb-4">Link unavailable</h1>
      <p role="alert" className="mb-6">{error || 'This share could not be loaded.'}</p>
      <Button variant="outline" onClick={() => void fetchShareData()}><RefreshCw className="w-4 h-4 mr-2" />Try again</Button>
    </Card>
  </main>;

  const downloadUrl = (path: string) => url('download', { path,
    ...(grant && grant.expiresAt > Date.now() ? { shareAccess: grant.accessToken } : {}) });
  return <div className="min-h-dvh bg-background text-foreground">
    <header className="border-b p-5 flex items-center gap-3"><Cloud aria-hidden="true" /><h1 className="text-lg font-bold">Easy Storage Share</h1></header>
    <main className="max-w-5xl mx-auto p-6">
      <section className="mb-6 flex flex-wrap justify-between gap-4">
        <div><h2 className="text-2xl font-bold">Shared {shareData.isDirectory ? 'folder' : 'file'}</h2>
          <p className="text-muted-foreground">{shareData.path || '/'} · {shareData.permission === 'READ_WRITE' ? 'Read & upload' : 'Read only'}</p>
          {shareData.isDirectory && <p className="text-sm mt-2">Download the complete shared folder as a verified ZIP archive.</p>}
        </div>
        <Button variant="outline" disabled={busy} onClick={() => void fetchShareData(currentPath.current)} aria-label="Refresh shared files"><RefreshCw className="w-4 h-4 mr-2" />Refresh</Button>
      </section>
      {rootPath.current !== shareData.path && <Button variant="outline" onClick={() => void fetchShareData(rootPath.current!)} className="mb-4">Back to shared root</Button>}
      {error && <p role="alert" className="mb-4">{error}</p>}
      {uploadStatus && <p role="status" className="mb-4">{uploadStatus}</p>}
      {shareData.permission === 'READ_WRITE' && shareData.isDirectory && <div className="mb-6">
        <label htmlFor="share-upload">Upload file</label><input id="share-upload" type="file" disabled={busy} onChange={upload} className="block my-2" />
        <p className="text-sm text-muted-foreground">Single file, up to 25 MiB. Existing files cannot be overwritten.</p>
      </div>}
      {shareData.isDirectory && <a href={url('download-archive', {
        ...(grant && grant.expiresAt > Date.now() ? { shareAccess: grant.accessToken } : {}),
        path: shareData.path,
      })} download referrerPolicy="no-referrer" className="inline-flex items-center gap-2 underline mb-4" aria-label="Download All">
        <Download className="w-4 h-4" aria-hidden="true" />Download All
      </a>}
      <ul className="border rounded-xl divide-y">
        {shareData.items.map(item => <li key={item.path} className="flex items-center justify-between gap-4 p-4">
          <div className="flex items-center gap-3 min-w-0">{item.isDirectory ? <Folder aria-hidden="true" /> : <FileIcon aria-hidden="true" />}
            <span className="truncate">{item.name}</span><span className="text-sm text-muted-foreground">{item.isDirectory ? 'Folder' : `${item.size.toLocaleString()} bytes`}</span>
          </div>
          {item.isDirectory ? <Button variant="outline" disabled={busy} aria-label={`Open ${item.name}`} onClick={() => void fetchShareData(item.path)}>Open</Button>
            : <a href={downloadUrl(item.path)} download={item.name} referrerPolicy="no-referrer" aria-label={`Download ${item.name}`} className="inline-flex items-center gap-2 underline"><Download className="w-4 h-4" aria-hidden="true" />Download</a>}
        </li>)}
        {shareData.items.length === 0 && <li className="p-8 text-muted-foreground">This shared folder is empty.</li>}
      </ul>
    </main>
  </div>;
};
