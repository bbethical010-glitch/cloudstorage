import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useParams, useSearchParams, useLocation } from 'react-router';
import { canonicalSharePath, isShareCapability, isShareNodeId } from '../lib/shareApi';
import { ErrorStateV2 } from '../components/states/ErrorStateV2';
import { LoadingSkeletonV2 } from '../components/states/LoadingSkeletonV2';
import { classifyRequestFailure, type RequestState } from '../lib/requestState';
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
  permission: 'READ_ONLY' | 'READ_WRITE';
  isDirectory: boolean;
  items: ShareItem[];
}

/** True when [tail] (the last bytes of a stream) ends with a zip End-Of-Central-Directory record. */
export function zipArchiveComplete(tail: Uint8Array): boolean {
  for (let i = tail.length - 22; i >= 0; i--) {
    if (tail[i] === 0x50 && tail[i + 1] === 0x4b && tail[i + 2] === 0x05 && tail[i + 3] === 0x06) {
      const commentLength = tail[i + 20] | (tail[i + 21] << 8);
      return i + 22 + commentLength === tail.length;
    }
  }
  return false;
}

function parseListing(data: any, requestedPath: string, root: string | null): ShareFolderPayload {
  const invalid = () => new Error('The node returned an invalid or out-of-scope file listing.');
  if (!data || typeof data.path !== 'string' || data.path !== canonicalSharePath(data.path) ||
      !['READ_ONLY', 'READ_WRITE'].includes(data.permission) || typeof data.isDirectory !== 'boolean' || !Array.isArray(data.items)) throw invalid();
  if ((requestedPath && data.path !== requestedPath) || (root !== null && root !== '' && data.path !== root && !data.path.startsWith(`${root}/`))) throw invalid();
  const paths = new Set<string>();
  for (const item of data.items) {
    if (!item || typeof item.name !== 'string' || !item.name || /[\/\\\u0000-\u001f\u007f]/.test(item.name) ||
        item.name === '.' || item.name === '..' || typeof item.path !== 'string' ||
        typeof item.isDirectory !== 'boolean' || !Number.isSafeInteger(item.size) || item.size < 0 || paths.has(item.path)) throw invalid();
    const expected = data.isDirectory ? `${data.path ? `${data.path}/` : ''}${item.name}` : data.path;
    if (item.path !== expected || item.path !== canonicalSharePath(item.path) || (!data.isDirectory && item.isDirectory)) throw invalid();
    paths.add(item.path);
  }
  if (!data.isDirectory && data.items.length !== 1) throw invalid();
  return data;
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
    nodeId = new URLSearchParams(window.location.search).get('nodeId') || '';
  }

  // Identity changes unmount all prior state/requests before a grant can be reused.
  return <PublicShareSession key={`${baseUrl}|${token}|${nodeId}`} baseUrl={baseUrl} token={token} nodeId={nodeId} />;
};

const PublicShareSession: React.FC<{ baseUrl: string; token: string; nodeId: string }> = ({ baseUrl, token, nodeId }) => {

  const [currentPath, setCurrentPath] = useState<string>('');
  const [folderData, setFolderData] = useState<ShareFolderPayload | null>(null);
  const [listingState, setListingState] = useState<RequestState<ShareFolderPayload>>({ status: 'idle' });
  const [accessToken, setAccessToken] = useState<string | null>(null);
  const [passwordRequired, setPasswordRequired] = useState(false);
  const [passwordInput, setPasswordInput] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [isVerifyingPassword, setIsVerifyingPassword] = useState(false);
  const [grantExpiresAt, setGrantExpiresAt] = useState<number | null>(null);
  const [downloading, setDownloading] = useState(false);
  const rootPath = useRef<string | null>(null);
  const listingRequest = useRef<AbortController | null>(null);
  const actions = useRef(new Set<AbortController>());

  const apiBase = `${baseUrl.replace(/\/$/, '')}/api/share/${encodeURIComponent(token)}`;
  const urlFor = (operation: string, path?: string) => {
    const url = new URL(`${apiBase}/${operation}`, window.location.origin);
    url.searchParams.set('nodeId', nodeId);
    if (path !== undefined) url.searchParams.set('path', path);
    return url.toString();
  };
  const headersFor = (grant: string | null): Record<string, string> => ({
    'X-Node-Id': nodeId, ...(grant ? { 'X-Share-Access': grant } : {}),
  });
  const failureMessage = (status: number, operation: string) => status === 410
    ? 'This shared link has expired or been revoked by the owner.'
    : status === 403 ? 'The requested file or folder is outside this share.'
    : status === 429 ? 'Too many requests. Please wait a moment and try again.'
    : `Failed to ${operation} (HTTP ${status}).`;

  useEffect(() => () => {
    listingRequest.current?.abort();
    actions.current.forEach(action => action.abort());
  }, []);
  useEffect(() => {
    if (grantExpiresAt === null) return;
    const timer = setTimeout(() => {
      listingRequest.current?.abort();
      actions.current.forEach(action => action.abort());
      setAccessToken(null);
      setGrantExpiresAt(null);
      setFolderData(null);
      setListingState({ status: 'idle' });
      setPasswordRequired(true);
      setIsLoading(false);
      setIsVerifyingPassword(false);
      setDownloading(false);
      setErrorMsg('Your share session expired. Please unlock again.');
    }, Math.max(0, grantExpiresAt - Date.now()));
    return () => clearTimeout(timer);
  }, [grantExpiresAt]);

  const fetchFiles = useCallback(async (pathQuery: string, tokenGrant: string | null) => {
    listingRequest.current?.abort();
    setFolderData(null);
    setListingState({ status: 'idle', path: pathQuery });
    if (!nodeId) {
      const message = 'This share link is missing its node ID. Please ask the sender for a new link.';
      setListingState({ status: 'error', path: pathQuery, message, errorKind: 'generic' });
      setErrorMsg(message);
      return;
    }
    if (!isShareNodeId(nodeId) || !isShareCapability(token)) {
      const message = 'This share link is invalid. Please ask the sender for a new link.';
      setListingState({ status: 'error', path: pathQuery, message, errorKind: 'generic' });
      setErrorMsg(message);
      return;
    }
    const controller = new AbortController();
    listingRequest.current = controller;
    setIsLoading(true);
    setListingState({ status: 'loading', path: pathQuery });
    setErrorMsg(null);
    try {
      const url = new URL(`${apiBase}/files`, window.location.origin);
      url.searchParams.set('nodeId', nodeId);
      if (pathQuery) url.searchParams.set('path', pathQuery);
      const res = await fetch(url.toString(), { headers: headersFor(tokenGrant), signal: controller.signal, cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer', redirect: 'error' });
      if (controller.signal.aborted) return;
      if (res.status === 401) {
        setAccessToken(null);
        setGrantExpiresAt(null);
        setPasswordRequired(true);
        setFolderData(null);
        setListingState({ status: 'idle', path: pathQuery });
        return;
      }
      if (!res.ok) {
        const message = failureMessage(res.status, 'load shared files');
        const failure = classifyRequestFailure(new Error(message), { online: navigator.onLine });
        setListingState({ status: failure.status, path: pathQuery, message, errorKind: failure.kind });
        setErrorMsg(message);
        if (res.status === 410) { setAccessToken(null); setGrantExpiresAt(null); setPasswordRequired(false); }
        return;
      }

      const raw = await res.json();
      if (controller.signal.aborted) return;
      let data: ShareFolderPayload;
      try { data = parseListing(raw, pathQuery, rootPath.current); }
      catch {
        const message = 'The node returned an invalid or out-of-scope file listing.';
        setListingState({ status: 'error', path: pathQuery, message, errorKind: 'generic' });
        setErrorMsg(message);
        return;
      }
      if (rootPath.current === null) rootPath.current = data.path;
      setFolderData(data);
      setListingState({ status: data.items.length === 0 ? 'empty' : 'success', path: data.path, data });
      setCurrentPath(data.path);
      setPasswordRequired(false);
    } catch (failure) {
      if (!controller.signal.aborted) {
        const message = 'Could not connect to the node to load shared files. Please try again.';
        const classified = classifyRequestFailure(failure, { online: navigator.onLine });
        setListingState({ status: classified.status, path: pathQuery, message, errorKind: classified.kind });
        setErrorMsg(message);
      }
    } finally {
      if (!controller.signal.aborted) setIsLoading(false);
    }
  }, [apiBase, nodeId, token]);

  useEffect(() => {
    void fetchFiles('', null);
  }, [fetchFiles]);

  const handlePasswordSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!passwordInput || isVerifyingPassword) return;
    const controller = new AbortController();
    actions.current.add(controller);
    setIsVerifyingPassword(true);
    setErrorMsg(null);
    try {
      const res = await fetch(urlFor('unlock'), {
        method: 'POST',
        signal: controller.signal, credentials: 'omit', cache: 'no-store', referrerPolicy: 'no-referrer', redirect: 'error',
        headers: {
          'Content-Type': 'application/json',
          'x-node-id': nodeId,
        },
        body: JSON.stringify({ password: passwordInput }),
      });
      if (controller.signal.aborted) return;
      if (res.ok) {
        const json = await res.json();
        if (controller.signal.aborted) return;
        if (!isShareCapability(json.accessToken) || !Number.isSafeInteger(json.expiresAt) ||
            json.expiresAt <= Date.now() || json.expiresAt > Date.now() + 15 * 60_000 + 60_000) {
          setErrorMsg('The node returned an invalid share access grant. Please unlock again.');
          return;
        }
        const grant = json.accessToken;
        setPasswordInput('');
        setAccessToken(grant);
        setGrantExpiresAt(json.expiresAt);
        setPasswordRequired(false);
        await fetchFiles(currentPath, grant);
      } else {
        setErrorMsg(res.status === 401 ? 'Incorrect password. Please try again.' : failureMessage(res.status, 'unlock share'));
      }
    } catch {
      if (!controller.signal.aborted) setErrorMsg('Could not connect to the node to unlock the share.');
    } finally {
      actions.current.delete(controller);
      if (!controller.signal.aborted) setIsVerifyingPassword(false);
    }
  };

  /**
   * S13: "Download all" for a shared folder via the node's streamed zip (GET download-archive).
   * The archive has no Content-Length, so completeness is proven by the zip End-Of-Central-Directory
   * record at the end of the stream; a truncated archive is rejected and never saved.
   */
  const handleDownloadArchive = async () => {
    if (downloading || !folderData) return;
    const controller = new AbortController();
    actions.current.add(controller);
    setDownloading(true);
    setErrorMsg(null);
    const memoryLimit = 50 * 1024 * 1024;
    const name = `${(folderData.path.split('/').filter(Boolean).pop() || 'shared-folder').replace(/[\\/:*?"<>|]/g, '_')}.zip`;
    let writable: FileSystemWritableFileStream | undefined;
    try {
      const picker = (window as any).showSaveFilePicker;
      if (picker) writable = await (await picker.call(window, { suggestedName: name })).createWritable();
      const response = await fetch(urlFor('download-archive', currentPath), {
        headers: headersFor(accessToken), signal: controller.signal, credentials: 'omit', cache: 'no-store', referrerPolicy: 'no-referrer', redirect: 'error',
      });
      if (!response.ok) {
        if (response.status === 401 || response.status === 410) {
          setAccessToken(null); setGrantExpiresAt(null); setFolderData(null);
          setPasswordRequired(response.status === 401);
        }
        await response.body?.cancel().catch(() => {});
        throw new Error(failureMessage(response.status, 'download the shared folder'));
      }
      if (!response.body) throw new Error('The node returned an empty archive response.');
      const reader = response.body.getReader();
      const chunks: Uint8Array<ArrayBuffer>[] = [];
      let tail = new Uint8Array(0);
      let count = 0;
      try {
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          count += value.byteLength;
          if (!writable && count > memoryLimit) throw new Error('This folder is larger than 50 MiB. Use a browser with Save File support (Chrome or Edge) to download it.');
          if (writable) await writable.write(value);
          else chunks.push(new Uint8Array(value));
          const joined = new Uint8Array(tail.length + value.byteLength);
          joined.set(tail); joined.set(value, tail.length);
          tail = joined.slice(-65_558); // EOCD (22 B) plus the longest zip comment (65 535 B)
        }
      } finally { await reader.cancel().catch(() => {}); reader.releaseLock(); }
      if (!zipArchiveComplete(tail)) throw new Error('The shared folder download was incomplete. Please try again.');
      if (controller.signal.aborted) return;
      if (writable) { await writable.close(); writable = undefined; }
      else {
        const objectUrl = URL.createObjectURL(new Blob(chunks, { type: 'application/zip' }));
        const a = document.createElement('a');
        a.href = objectUrl; a.download = name;
        document.body.appendChild(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
      }
    } catch (failure) {
      if (!controller.signal.aborted) setErrorMsg(failure instanceof Error && failure.name !== 'TypeError'
        ? failure.name === 'AbortError' ? 'Download cancelled.' : failure.message
        : 'Could not connect to the node to download the shared folder.');
    } finally {
      const active = !controller.signal.aborted;
      controller.abort();
      await writable?.abort().catch(() => {});
      actions.current.delete(controller);
      if (active) setDownloading(false);
    }
  };

  const handleDownloadFile = async (item: ShareItem) => {
    if (downloading) return;
    const controller = new AbortController();
    actions.current.add(controller);
    setDownloading(true);
    setErrorMsg(null);
    const memoryLimit = 50 * 1024 * 1024;
    let writable: FileSystemWritableFileStream | undefined;
    try {
      // Large downloads stream to a transactional file sink. Other browsers get
      // an explicit bounded fallback instead of buffering unbounded file bytes.
      if (item.size > memoryLimit) {
        const picker = (window as any).showSaveFilePicker;
        if (!picker) throw new Error('Large shared downloads require a browser with Save File support. This browser is limited to 50 MiB.');
        const handle = await picker.call(window, { suggestedName: item.name });
        writable = await handle.createWritable();
      }
      const response = await fetch(urlFor('download', item.path), {
        headers: headersFor(accessToken), signal: controller.signal, credentials: 'omit', cache: 'no-store', referrerPolicy: 'no-referrer', redirect: 'error',
      });
      if (!response.ok) {
        if (response.status === 401 || response.status === 410) {
          setAccessToken(null); setGrantExpiresAt(null); setFolderData(null);
          setPasswordRequired(response.status === 401);
        }
        await response.body?.cancel().catch(() => {});
        throw new Error(failureMessage(response.status, 'download the shared file'));
      }
      if (!response.body) throw new Error('The node returned an empty download response.');
      const lengthHeader = response.headers.get('Content-Length');
      const expectedLength = lengthHeader === null ? item.size : Number(lengthHeader);
      if (!Number.isSafeInteger(expectedLength) || expectedLength < 0) throw new Error('The node returned an invalid download size.');
      if (!writable && expectedLength > memoryLimit) throw new Error('This browser is limited to 50 MiB shared downloads.');
      const reader = response.body.getReader();
      const chunks: Uint8Array<ArrayBuffer>[] = [];
      let count = 0;
      try {
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          count += value.byteLength;
          if (count > expectedLength || (!writable && count > memoryLimit)) throw new Error('The shared download exceeded its confirmed size.');
          if (writable) await writable.write(value);
          else chunks.push(new Uint8Array(value));
        }
      } finally { await reader.cancel().catch(() => {}); reader.releaseLock(); }
      if (count !== expectedLength) throw new Error('The shared download was incomplete. Please try again.');
      if (controller.signal.aborted) return;
      if (writable) { await writable.close(); writable = undefined; }
      else {
        const objectUrl = URL.createObjectURL(new Blob(chunks, { type: 'application/octet-stream' }));
        const a = document.createElement('a');
        a.href = objectUrl; a.download = item.name;
        document.body.appendChild(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
      }
    } catch (failure) {
      if (!controller.signal.aborted) setErrorMsg(failure instanceof Error && failure.name !== 'TypeError'
        ? failure.name === 'AbortError' ? 'Download cancelled.' : failure.message
        : 'Could not connect to the node to download the shared file.');
    } finally {
      const active = !controller.signal.aborted;
      controller.abort();
      await writable?.abort().catch(() => {});
      actions.current.delete(controller);
      if (active) setDownloading(false);
    }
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
            PUBLIC SHARE
          </span>
        </div>
        <div className="flex items-center gap-2">
          <span className="text-xs font-headline font-bold uppercase text-on-surface-variant">
            Host Node: {nodeId ? `#${nodeId.slice(0, 8)}` : 'Not specified'}
          </span>
        </div>
      </header>

      {/* Main Container */}
      <main className="flex-1 max-w-4xl w-full mx-auto p-6 md:p-8 flex flex-col gap-6">
        {errorMsg && !['error', 'offline', 'expired', 'disconnected', 'loading'].includes(listingState.status) && (
          <div role="alert" className="p-4 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[4px_4px_0px_#1a1a1a] flex items-center gap-2.5">
            <span className="material-symbols-outlined text-[20px]">error</span>
            <span>{errorMsg}</span>
            <button type="button" disabled={isLoading || isVerifyingPassword} onClick={() => void fetchFiles(currentPath, accessToken)} className="ml-auto underline">Try again</button>
          </div>
        )}

        {['error', 'offline', 'expired', 'disconnected'].includes(listingState.status) && !passwordRequired && (
          <ErrorStateV2
            compact
            kind={listingState.errorKind}
            message={listingState.message || errorMsg || 'Shared files are unavailable.'}
            onRetry={() => void fetchFiles(currentPath, accessToken)}
          />
        )}

        {listingState.status === 'loading' && !passwordRequired && (
          <LoadingSkeletonV2
            title="Loading shared files..."
            description="Waiting for the node to confirm the shared listing."
            identityLabel={nodeId ? `Node #${nodeId.slice(0, 8)}` : 'Node identity unavailable'}
            ariaLabel="Loading shared files"
          />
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
                  // A share password is not the visitor's account password: never autofill one.
                  autoComplete="off"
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
                disabled={isVerifyingPassword || !passwordInput}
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
                    {folderData.items.length} shared items
                  </span>
                </div>
              </div>

              <div className="flex items-center gap-2">
                {rootPath.current !== null && currentPath !== rootPath.current && <button type="button" onClick={() => void fetchFiles(rootPath.current!, accessToken)} className="px-2 py-1 border border-primary text-xs font-bold">Back to shared root</button>}
                <button type="button" aria-label="Refresh shared files" onClick={() => void fetchFiles(currentPath, accessToken)} className="px-2 py-1 border border-primary text-xs font-bold">Refresh</button>
                {folderData.items.length > 0 && <button type="button" disabled={downloading} onClick={() => void handleDownloadArchive()} className="px-2 py-1 border border-primary text-xs font-bold disabled:opacity-50">{downloading ? 'Downloading...' : 'Download all (.zip)'}</button>}
                <span className="px-2 py-1 bg-surface border border-primary font-headline text-xs font-bold uppercase">
                  {folderData.permission === 'READ_WRITE' ? 'Read / Upload permission' : 'Read Only'}
                </span>
              </div>
            </div>

            {/* Shared Files List */}
            <div className="border-2 border-primary bg-surface shadow-[4px_4px_0px_#1a1a1a] divide-y divide-primary/20">
              {listingState.status === 'empty' ? (
                <div data-request-status="empty" className="p-8 text-center font-headline text-xs uppercase text-on-surface-variant">
                  This shared folder is currently empty.
                </div>
              ) : folderData.items && folderData.items.length > 0 ? (
                folderData.items.map((item) => {
                  const ext = item.name.split('.').pop()?.toUpperCase() || 'FILE';
                  const formattedSize = item.size
                    ? `${(item.size / (1024 * 1024)).toFixed(1)} MB`
                    : '0 B';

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
                            {item.isDirectory ? 'Folder' : formattedSize}
                          </span>
                        </div>
                      </div>

                      <button
                        aria-label={`${item.isDirectory ? 'Open' : 'Download'} ${item.name}`}
                        disabled={downloading}
                        onClick={() => item.isDirectory ? void fetchFiles(item.path, accessToken) : void handleDownloadFile(item)}
                        className="flex items-center gap-1.5 px-3 py-1.5 bg-primary-container text-on-primary-container border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a] shrink-0"
                      >
                        <span className="material-symbols-outlined text-[16px]">download</span>
                        <span>{item.isDirectory ? 'Open folder' : downloading ? 'Downloading...' : 'Download'}</span>
                      </button>
                    </div>
                  );
                })
              ) : null}
            </div>
          </div>
        ) : (
          <div role="status" aria-live="polite" className="p-12 text-center font-headline text-sm uppercase text-on-surface-variant">
            {isLoading ? 'Loading shared files...' : errorMsg ? 'Shared files unavailable.' : 'No shared files loaded.'}
          </div>
        )}
      </main>
    </div>
  );
};
