import { STORAGE_SILENT_TITLE, storageIsSilent, zipArchiveComplete } from '../lib/consoleFiles';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { AppIcon } from '../components/ui/AppIcon';
import { Button } from '../components/ui/controls';
import { FileTile } from '../components/ui/FileTile';
import { fieldClass } from '../components/ui/overlays';
import { useParams, useSearchParams, useLocation } from 'react-router';
import { canonicalSharePath, isShareCapability, isShareNodeId } from '../lib/shareApi';
import { ErrorStateV2 } from '../components/states/ErrorStateV2';
import { WeatherElement } from '../components/ui/Weather';
import { LoadingSkeletonV2 } from '../components/states/LoadingSkeletonV2';
import { classifyRequestFailure, type RequestState } from '../lib/requestState';
import '../styles/v2-theme.css';
import { formatSize } from '../lib/formatSize';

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

/** What the device takes for one file through a link (NodeShareRoutes); the relay holds to the same. */
const MAX_ADDED_BYTES = 25 * 1024 * 1024;

const ENDED = 'Your access ended. Unlock again to keep going.';
const ENDED_WHILE_DOWNLOADING = 'Your access ended. The download that is running still finishes. Unlock again to open more.';

function parseListing(data: any, requestedPath: string, root: string | null): ShareFolderPayload {
  const invalid = () => new Error("The sender's cloud sent back a list we couldn't read.");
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
  const [adding, setAdding] = useState<string | null>(null);
  const [added, setAdded] = useState<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const rootPath = useRef<string | null>(null);
  const listingRequest = useRef<AbortController | null>(null);
  const actions = useRef(new Set<AbortController>());
  /** The download that is running. It was let in while the share was unlocked, and may finish after that. */
  const running = useRef<AbortController | null>(null);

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
      actions.current.forEach(action => { if (action !== running.current) action.abort(); });
      setAccessToken(null);
      setGrantExpiresAt(null);
      setFolderData(null);
      setListingState({ status: 'idle' });
      setPasswordRequired(true);
      setIsLoading(false);
      setIsVerifyingPassword(false);
      setAdding(null);
      setAdded(null);
      setErrorMsg(running.current ? ENDED_WHILE_DOWNLOADING : ENDED);
    }, Math.max(0, grantExpiresAt - Date.now()));
    return () => clearTimeout(timer);
  }, [grantExpiresAt]);

  const fetchFiles = useCallback(async (pathQuery: string, tokenGrant: string | null) => {
    listingRequest.current?.abort();
    setFolderData(null);
    setAdded(null);
    setListingState({ status: 'idle', path: pathQuery });
    if (!nodeId) {
      const message = "This share link isn't complete. Ask the person who sent it for a new one.";
      setListingState({ status: 'error', path: pathQuery, message, errorKind: 'generic' });
      setErrorMsg(message);
      return;
    }
    if (!isShareNodeId(nodeId) || !isShareCapability(token)) {
      const message = "This share link doesn't work. Ask the person who sent it for a new one.";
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
        const message = await storageIsSilent(res)
          ? "The sender's drive isn't answering. That doesn't mean the folder is empty. Try again in a moment."
          : failureMessage(res.status, 'load shared files');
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
        const message = "The sender's cloud sent back a list we couldn't read.";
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
        const message = "Couldn't reach the sender's cloud to load these files. Try again.";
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
          setErrorMsg("The sender's cloud didn't confirm the password. Unlock again.");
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
      if (!controller.signal.aborted) setErrorMsg("Couldn't reach the sender's cloud to unlock this. Try again.");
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
    running.current = controller;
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
      if (!response.body) throw new Error("The sender's cloud sent back an empty download.");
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
        : "Couldn't reach the sender's cloud to download this folder.");
    } finally {
      const active = !controller.signal.aborted;
      controller.abort();
      await writable?.abort().catch(() => {});
      actions.current.delete(controller);
      if (running.current === controller) running.current = null;
      if (active) {
        setDownloading(false);
        setErrorMsg(message => message === ENDED_WHILE_DOWNLOADING ? ENDED : message);
      }
    }
  };

  const handleDownloadFile = async (item: ShareItem) => {
    if (downloading) return;
    const controller = new AbortController();
    actions.current.add(controller);
    running.current = controller;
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
      if (!response.body) throw new Error("The sender's cloud sent back an empty download.");
      const lengthHeader = response.headers.get('Content-Length');
      const expectedLength = lengthHeader === null ? item.size : Number(lengthHeader);
      if (!Number.isSafeInteger(expectedLength) || expectedLength < 0) throw new Error("The sender's cloud sent back a size we couldn't read.");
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
        : "Couldn't reach the sender's cloud to download this file.");
    } finally {
      const active = !controller.signal.aborted;
      controller.abort();
      await writable?.abort().catch(() => {});
      actions.current.delete(controller);
      if (running.current === controller) running.current = null;
      if (active) {
        setDownloading(false);
        setErrorMsg(message => message === ENDED_WHILE_DOWNLOADING ? ENDED : message);
      }
    }
  };

  /** Adds one file to the folder that is open, for a link that allows it. Only the device's own yes counts as added. */
  const handleAddFile = async (file: File) => {
    if (adding || downloading || !folderData) return;
    setAdded(null);
    if (file.size > MAX_ADDED_BYTES) {
      setErrorMsg('Files added through a link are limited to 25 MiB each.');
      return;
    }
    const folder = folderData.path;
    const controller = new AbortController();
    actions.current.add(controller);
    setAdding(file.name);
    setErrorMsg(null);
    try {
      const url = new URL(urlFor('upload', folder));
      url.searchParams.set('filename', file.name);
      const response = await fetch(url.toString(), {
        method: 'POST', body: file, headers: { ...headersFor(accessToken), 'Content-Type': 'application/octet-stream' },
        signal: controller.signal, credentials: 'omit', cache: 'no-store', referrerPolicy: 'no-referrer', redirect: 'error',
      });
      if (controller.signal.aborted) return;
      if (!response.ok) {
        if (response.status === 401 || response.status === 410) {
          setAccessToken(null); setGrantExpiresAt(null); setFolderData(null);
          setPasswordRequired(response.status === 401);
        }
        setErrorMsg(response.status === 409 ? `This folder already has a file called “${file.name}”. Rename yours and add it again.`
          : response.status === 413 ? 'This file is too large to add through a link.'
          : response.status === 401 ? 'Your access ended, so the file wasn’t added. Unlock again to keep going.'
          : response.status === 403 ? 'This link doesn’t let you add files here.'
          : await storageIsSilent(response) ? "The sender's drive isn't answering, so the file wasn't added. Try again in a moment."
          : failureMessage(response.status, 'add this file'));
        return;
      }
      const answer = await response.json().catch(() => null);
      if (controller.signal.aborted) return;
      if (answer?.success !== true) {
        setErrorMsg("The sender's cloud didn't confirm this file. Refresh to see whether it was added.");
        return;
      }
      await fetchFiles(folder, accessToken);
      if (!controller.signal.aborted) setAdded(file.name);
    } catch {
      if (!controller.signal.aborted) setErrorMsg("Lost the sender's cloud while adding this file. Refresh to see whether it was added.");
    } finally {
      actions.current.delete(controller);
      if (!controller.signal.aborted) setAdding(null);
    }
  };

  const canAdd = folderData?.isDirectory === true && folderData.permission === 'READ_WRITE';

  return (
    <div className="min-h-screen bg-gs-bg font-body text-gs-text flex flex-col">
      {/* Header Bar */}
      <header className="h-16 bg-gs-surface border-b-2 border-gs-outline px-6 flex items-center justify-between select-none">
        <div className="flex items-center gap-2.5">
          <WeatherElement state="on" size={36} decorative still />
          <span className="font-headline text-2xl font-bold tracking-[-0.02em] text-gs-text">Enablit</span>
          <span className="whitespace-nowrap rounded-[4px] border-[1.5px] border-gs-outline bg-gs-tint-blue px-2 py-0.5 font-headline text-[13px] font-semibold text-gs-text">
            Shared with you
          </span>
        </div>
        <div className="flex items-center gap-2">
          <span className="hidden sm:block text-[13px] tabular-nums text-gs-text-2">
            {nodeId ? `Cloud #${nodeId.slice(0, 8)}` : ''}
          </span>
        </div>
      </header>

      {/* Main Container */}
      <main className="flex-1 max-w-4xl w-full mx-auto p-6 md:p-8 flex flex-col gap-6">
        {errorMsg && !['error', 'offline', 'expired', 'disconnected', 'loading'].includes(listingState.status) && (
          <div role="alert" className="rounded-gs-input p-4 bg-gs-error-bg text-gs-error border-2 border-gs-error text-sm font-medium flex items-center gap-2.5">
            <AppIcon name="circle-alert" size={20} />
            <span>{errorMsg}</span>
            <button type="button" disabled={isLoading || isVerifyingPassword} onClick={() => void fetchFiles(currentPath, accessToken)} className="ml-auto underline">Try again</button>
          </div>
        )}

        {['error', 'offline', 'expired', 'disconnected'].includes(listingState.status) && !passwordRequired && (
          <ErrorStateV2
            compact
            kind={listingState.errorKind}
            title={listingState.message?.includes("drive isn't answering") ? STORAGE_SILENT_TITLE : undefined}
            message={listingState.message || errorMsg || 'Shared files are unavailable.'}
            onRetry={() => void fetchFiles(currentPath, accessToken)}
          />
        )}

        {(adding || added) && (
          <div role="status" className="flex items-center gap-2.5 rounded-gs-input border-2 border-gs-outline bg-gs-surface p-4 text-sm font-medium text-gs-text">
            <AppIcon name={adding ? 'upload' : 'check'} size={20} />
            <span className="min-w-0 break-words">{adding ? `Uploading ${adding}…` : `Upload complete: ${added}`}</span>
          </div>
        )}

        {listingState.status === 'loading' && !passwordRequired && (
          <LoadingSkeletonV2
            title="Loading shared files..."
            description="Waiting for the sender’s cloud."
            ariaLabel="Loading shared files"
          />
        )}

        {passwordRequired ? (
          /* Password Card */
          <div className="max-w-md w-full mx-auto my-auto gs-lift-lg rounded-gs-dialog border-2 border-gs-outline bg-gs-surface p-6 flex flex-col gap-5">
            <div className="text-center">
              <div className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-tint-mustard">
                <AppIcon name="lock" size={24} className="text-gs-text" />
              </div>
              <h2 className="text-2xl font-bold text-gs-text">
                Password required
              </h2>
              <p className="mt-1 text-[15px] text-gs-text-2">
                The person who shared this set a password.
              </p>
            </div>

            <form onSubmit={handlePasswordSubmit} className="flex flex-col gap-4">
              <div className="flex flex-col gap-1.5">
                <label htmlFor="share-password" className="font-headline text-sm font-semibold text-gs-text">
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
                  className={fieldClass}
                />
              </div>
              <Button
                type="submit"
                variant="primary"
                aria-label="Unlock share"
                disabled={isVerifyingPassword || !passwordInput}
                className="w-[calc(100%-3px)]"
              >
                {isVerifyingPassword ? 'Checking…' : 'Unlock share'}
              </Button>
            </form>
          </div>
        ) : folderData ? (
          /* Files View */
          <div className="flex flex-col gap-5">
            {/* Folder Header */}
            <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
              <div className="flex items-center gap-3">
                <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-tint-mustard">
                  <AppIcon name="folder-symlink" size={26} className="text-gs-text" />
                </div>
                <div>
                  <h1 className="text-[32px] leading-10 font-bold text-gs-text">
                    {folderData.path.split('/').filter(Boolean).pop() || 'Shared files'}
                  </h1>
                  <span className="text-[15px] tabular-nums text-gs-text-2">
                    {folderData.items.length} shared items
                  </span>
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                {rootPath.current !== null && currentPath !== rootPath.current && <Button size="sm" icon="arrow-left" disabled={adding !== null} onClick={() => void fetchFiles(rootPath.current!, accessToken)}>Back to shared root</Button>}
                <Button size="sm" icon="refresh-cw" aria-label="Refresh shared files" disabled={adding !== null} onClick={() => void fetchFiles(currentPath, accessToken)}>Refresh</Button>
                {canAdd && <>
                  <Button size="sm" icon="upload" loading={adding !== null} disabled={downloading} onClick={() => fileInput.current?.click()}>Add a file</Button>
                  <input ref={fileInput} type="file" className="hidden" aria-label="Upload file" onChange={event => {
                    const file = event.target.files?.[0];
                    event.target.value = ''; // The same file can be chosen again after a problem.
                    if (file) void handleAddFile(file);
                  }} />
                </>}
                {folderData.isDirectory && folderData.items.length > 0 && <Button size="sm" variant="primary" icon="download" disabled={downloading || adding !== null} onClick={() => void handleDownloadArchive()}>{downloading ? 'Downloading...' : 'Download all (.zip)'}</Button>}
                <span className="ml-1 rounded-[4px] border-[1.5px] border-gs-outline bg-gs-surface-2 px-2 py-0.5 font-headline text-[13px] font-semibold">
                  {canAdd ? 'You can look and add files' : 'Look only'}
                </span>
              </div>
            </div>

            {/* Shared Files List */}
            <div className="divide-y divide-gs-border overflow-hidden rounded-gs-card border-2 border-gs-outline bg-gs-surface">
              {listingState.status === 'empty' ? (
                <div data-request-status="empty" className="p-8 text-center text-sm text-gs-text-2">
                  This shared folder is currently empty.
                </div>
              ) : folderData.items && folderData.items.length > 0 ? (
                folderData.items.map((item) => {
                  const formattedSize = formatSize(item.size || 0);

                  return (
                    <div
                      key={item.path}
                      className="px-4 py-3 flex items-center justify-between gap-4 hover:bg-gs-surface-2 transition-colors"
                    >
                      <div className="flex items-center gap-3 min-w-0">
                        <FileTile name={item.name} isDirectory={item.isDirectory} />
                        <div className="min-w-0">
                          <span className="block truncate font-headline text-base font-semibold text-gs-text">
                            {item.name}
                          </span>
                          <span className="text-[13px] tabular-nums text-gs-text-2">
                            {item.isDirectory ? 'Folder' : formattedSize}
                          </span>
                        </div>
                      </div>

                      <Button
                        size="sm"
                        icon={item.isDirectory ? 'folder-open' : 'download'}
                        aria-label={`${item.isDirectory ? 'Open' : 'Download'} ${item.name}`}
                        disabled={downloading || adding !== null}
                        onClick={() => item.isDirectory ? void fetchFiles(item.path, accessToken) : void handleDownloadFile(item)}
                        className="shrink-0"
                      >
                        {item.isDirectory ? 'Open folder' : downloading ? 'Downloading...' : 'Download'}
                      </Button>
                    </div>
                  );
                })
              ) : null}
            </div>
          </div>
        ) : (
          <div role="status" aria-live="polite" className="p-12 text-center text-sm text-gs-text-2">
            {isLoading ? 'Loading shared files...' : errorMsg ? 'Shared files unavailable.' : 'No shared files loaded.'}
          </div>
        )}
      </main>
    </div>
  );
};
