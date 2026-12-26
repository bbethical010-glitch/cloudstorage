import { createHash } from 'node:crypto';
import type { Page, Request, Route } from '@playwright/test';

// Synthetic host data only. Tests navigate through index.html -> mainV2 -> AppV2;
// this fixture replaces HTTP API boundaries, never components or app state.
export const UI_REPAIR_NODE_ID = 'A1'.repeat(32);
export const UI_REPAIR_SESSION = 'ui-repair-authorized-owner-session';
export const UI_REPAIR_CONSOLE = `/#/console/${UI_REPAIR_NODE_ID}`;
export const UI_REPAIR_FILE = 'host-authoritative-note.txt';
export const UI_REPAIR_FOLDER = 'host-authoritative-folder';
/** A real zip holding note.txt. */
export const UI_REPAIR_ZIP = Buffer.from('UEsDBBQAAAAAAAAAIQBTLc0XCwAAAAsAAAAIAAAAbm90ZS50eHRzYWZlIGZvbGRlclBLAQIUAxQAAAAAAAAAIQBTLc0XCwAAAAsAAAAIAAAAAAAAAAAAAACAAQAAAABub3RlLnR4dFBLBQYAAAAAAQABADYAAAAxAAAAAAA=', 'base64');
/** What the phone sends for a file's small picture (a PNG here; browsers go by the bytes). */
export const UI_REPAIR_PICTURE = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==', 'base64');
export const UI_REPAIR_PERMISSIONS = [
  'BROWSE', 'DOWNLOAD', 'UPLOAD', 'CREATE_FOLDER', 'RENAME', 'DELETE', 'CREATE_SHARE_LINK',
];

export interface HostFile {
  id: string;
  name: string;
  path: string;
  isDirectory: boolean;
  size: number;
  lastModified: number;
}

export interface ApiCall {
  method: string;
  url: URL;
  headers: Record<string, string>;
  body: string | null;
  bytes: Buffer | null;
}

interface UploadSession {
  uploadId: string;
  filename: string;
  targetPath: string;
  totalSize: number;
  totalChunks: number;
  sha256: string;
  fingerprint: string;
  chunks: Map<number, Buffer>;
}

export interface UiRepairHost {
  calls: ApiCall[];
  unexpected: string[];
  files: HostFile[];
  /** Starred paths, newest first, as the phone keeps them (storage-relative, no leading slash). */
  favorites: string[];
  /** The phone's Bin, shaped like NodeBinRoutes; null makes the host behave like an older phone app (no Bin). */
  bin: { id: string; name: string; originalPath: string; isDirectory: boolean; size: number; deletedAt: number; expiresAt: number; deletedBy: string | null }[] | null;
  state: {
    filesStatus: number;
    filesError?: string;
    mutationStatus: number;
    mutationError?: string;
    shareStatus: number;
    uploadMode: 'reject-init' | 'reject-complete' | 'invalid-proof' | 'accept';
    loginAllowed: boolean;
    inviteAllowed: boolean;
    role: 'OWNER' | 'VIEWER';
    pageSize: number;
    listingMode: 'valid' | 'malformed' | 'traversal';
    downloadMode: 'deny' | 'success' | 'truncated';
    /**
     * Work in the Bin that takes longer than a request: 'accepted' is this phone app (202 and the work's id), 'timed-out'
     * the same phone when the connection gave up first (504), 'older-phone' a phone app that cannot say it is still busy.
     */
    longWork: 'accepted' | 'timed-out' | 'older-phone' | null;
    /** Whether the phone makes small pictures of files; an app from before 2026-12-23 doesn't, and answers a move with a bare OK. */
    thumbnails: boolean;
  };
  /** Ends the long work that is running, well or not. */
  finishWork(succeeded: boolean): void;
  requests(path: string, method?: string): ApiCall[];
  uploadedBytes(): Buffer;
  holdFiles(): () => void;
  holdValidation(): () => void;
}

const digest = (bytes: Buffer | string, encoding: 'hex' | 'base64' = 'hex') =>
  createHash('sha256').update(bytes).digest(encoding);

function credential(request: Request): string {
  const headers = request.headers();
  return headers.authorization?.replace(/^Bearer\s+/i, '') || headers['x-session-token'] || '';
}

function json(route: Route, status: number, body: unknown) {
  return route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) });
}

export async function seedConsoleSession(page: Page, token = UI_REPAIR_SESSION) {
  await page.addInitScript(({ token }) => {
    sessionStorage.setItem('node_session_token', token);
    sessionStorage.setItem('node_role', 'OWNER');
  }, { token });
}

export async function installUiRepairHost(page: Page): Promise<UiRepairHost> {
  let filesGate: Promise<void> | null = null;
  let validationGate: Promise<void> | null = null;
  const uploads = new Map<string, UploadSession>();
  const works: { id: string; action: string; name: string; path: string; binId: string | null; state: string; result: string | null; error: string | null }[] = [];
  const pendingWork: { row: (typeof works)[number]; effect: () => void }[] = [];
  /** Answers at once, or starts long work and answers as that phone would. */
  const doWork = (route: Route, action: string, path: string, binId: string | null, effect: () => void, answer: unknown) => {
    if (!host.state.longWork) { effect(); return json(route, 200, answer); }
    const row = { id: `work-${works.length + 1}`, action, name: path, path, binId, state: 'RUNNING', result: action === 'restore' ? path : null, error: null };
    works.push(row); pendingWork.push({ row, effect });
    return host.state.longWork === 'accepted' ? json(route, 202, { working: row.id }) : json(route, 504, { error: 'LOCAL_NODE_TIMEOUT' });
  };
  const host: UiRepairHost = {
    calls: [],
    unexpected: [],
    favorites: [],
    bin: null,
    files: [
      { id: 'host-note', name: UI_REPAIR_FILE, path: `/${UI_REPAIR_FILE}`, isDirectory: false, size: 4, lastModified: 1_700_000_000_000 },
      { id: 'host-folder', name: UI_REPAIR_FOLDER, path: `/${UI_REPAIR_FOLDER}`, isDirectory: true, size: 0, lastModified: 1_700_000_000_000 },
    ],
    state: { filesStatus: 200, mutationStatus: 403, shareStatus: 403, uploadMode: 'reject-init',
      loginAllowed: false, inviteAllowed: false, role: 'OWNER', pageSize: 100, listingMode: 'valid', downloadMode: 'deny', longWork: null, thumbnails: true },
    finishWork(succeeded) { const work = pendingWork.shift(); if (!work) throw new Error('no long work is running'); if (succeeded) work.effect(); work.row.state = succeeded ? 'DONE' : 'FAILED'; },
    requests(path, method) {
      return host.calls.filter(call => call.url.pathname === path && (!method || call.method === method));
    },
    uploadedBytes() {
      return Buffer.concat([...uploads.values()].flatMap(upload => [...upload.chunks.entries()]
        .sort(([left], [right]) => left - right).map(([, bytes]) => bytes)));
    },
    holdFiles() {
      let resolve!: () => void;
      filesGate = new Promise<void>(done => { resolve = done; });
      return () => { filesGate = null; resolve(); };
    },
    holdValidation() {
      let resolve!: () => void;
      validationGate = new Promise<void>(done => { resolve = done; });
      return () => { validationGate = null; resolve(); };
    },
  };

  const context = () => ({
    version: 1, nodeId: UI_REPAIR_NODE_ID, profileId: 'profile-ui-repair-owner',
    sessionHash: digest(UI_REPAIR_SESSION, 'base64'), storageId: 'ui-repair-storage-root',
    expiresAt: Date.now() + 3_600_000, permissions: UI_REPAIR_PERMISSIONS,
  });

  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const request = route.request();
    const url = new URL(request.url());
    const method = request.method();
    host.calls.push({ method, url, headers: request.headers(), body: request.postData(), bytes: request.postDataBuffer() });

    if (url.pathname === '/api/auth/status') {
      return json(route, 200, { hasAccount: true, ownerSetupRequired: false, nodeId: UI_REPAIR_NODE_ID });
    }
    // No login or pairing exchange is allowed to authorize these denial tests.
    if (['/api/auth/verify', '/api/auth/login', '/api/auth/redeem-invite'].includes(url.pathname)) {
      const body = request.postDataJSON() as Record<string, string>;
      if ((host.state.loginAllowed && body.username === 'Contract owner' && body.password === 'fixture-only-password') ||
          (host.state.inviteAllowed && body.inviteCode === 'ab'.repeat(16) &&
            body.username === 'Contract owner' && body.password === 'fixture-only-password')) {
        return json(route, 200, { token: UI_REPAIR_SESSION });
      }
      return json(route, 401, { error: 'AUTH_FAILED' });
    }
    if (credential(request) !== UI_REPAIR_SESSION) {
      return json(route, 401, { error: 'AUTH_FAILED' });
    }
    if (url.pathname === '/api/auth/me') {
      if (validationGate) await validationGate;
      return json(route, 200, { role: host.state.role, displayName: 'Contract owner', profileId: 'profile-ui-repair-owner',
        permissions: host.state.role === 'VIEWER' ? ['BROWSE', 'DOWNLOAD'] : UI_REPAIR_PERMISSIONS });
    }
    if (url.pathname === '/api/auth/logout') return json(route, 200, { success: true });
    if (url.pathname === '/api/offline/context' || url.pathname === '/api/uploads/v1/context') {
      return json(route, 200, context());
    }
    if (url.pathname === '/api/files') {
      if (filesGate) await filesGate;
      if (host.state.filesStatus !== 200) return json(route, host.state.filesStatus, { error: host.state.filesError ?? 'HOST_FILES_UNAVAILABLE' });
      const path = url.searchParams.get('path') || '/';
      if (host.state.listingMode === 'malformed') return json(route, 200, { unrelated: [] });
      if (host.state.listingMode === 'traversal') return json(route, 200, { path, files: [{ ...host.files[0], path: '../private.txt' }], total: 1, hasMore: false });
      // Like the phone: only what is directly inside the folder asked for.
      const folder = path.replace(/^\/+|\/+$/g, '');
      const files = host.files.filter(file => file.path.replace(/^\/+/, '').split('/').slice(0, -1).join('/') === folder);
      const offset = Number(url.searchParams.get('offset') || 0);
      const page = files.slice(offset, offset + host.state.pageSize);
      return json(route, 200, { path, files: page, offset, total: files.length, hasMore: offset + page.length < files.length });
    }
    if (url.pathname === '/api/storage') {
      return json(route, 200, { usedBytes: 4, freeBytes: 1020, totalBytes: 1024, mountPoint: 'Samsung T7', deviceName: ' Maya’s study ', ...(host.state.thumbnails ? { thumbnails: true } : {}) });
    }
    // Favorites and Recent, shaped like NodeLibraryRoutes on the phone.
    const relative = (path: string) => path.replace(/^\/+/, '');
    const libraryItem = (file: HostFile) => ({ path: relative(file.path), name: file.name, isDirectory: file.isDirectory, size: file.size, modifiedAt: file.lastModified });
    if (url.pathname === '/api/favorites') {
      if (method === 'GET') {
        return json(route, 200, { items: host.favorites.map((path, index) => {
          const file = host.files.find(item => relative(item.path) === path);
          return { ...(file ? libraryItem(file) : { path, name: path.split('/').pop(), isDirectory: false, size: 0, modifiedAt: 0 }), exists: Boolean(file), addedAt: 1_700_000_100_000 - index };
        }) });
      }
      const path = relative(url.searchParams.get('path') || '');
      const file = host.files.find(item => relative(item.path) === path);
      if (!path) return json(route, 400, { error: 'PATH_REQUIRED' });
      if (method === 'POST') {
        if (!file) return json(route, 404, { error: 'NOT_FOUND' });
        if (!host.favorites.includes(path)) host.favorites.unshift(path);
        return json(route, 200, { favorite: true, ...libraryItem(file) });
      }
      if (method === 'DELETE') {
        host.favorites = host.favorites.filter(item => item !== path);
        return json(route, 200, { favorite: false, path });
      }
    }
    if (url.pathname === '/api/bin' || url.pathname.startsWith('/api/bin/')) {
      if (!host.bin) return json(route, 404, { error: 'UNKNOWN_API_ROUTE' });
      if (url.pathname === '/api/bin' && method === 'GET') return json(route, 200, { items: host.bin, retentionDays: 30, ...(host.state.longWork === 'older-phone' ? {} : { working: works }) });
      if (url.pathname === '/api/bin/empty' && method === 'POST') { const erased = host.bin.length; host.bin = []; return json(route, 200, { erased }); }
      const match = url.pathname.match(/^\/api\/bin\/([a-f0-9]{32})(\/restore)?$/);
      const item = match && host.bin.find(entry => entry.id === match[1]);
      if (!item) return json(route, 404, { error: 'NOT_IN_BIN' });
      const leaveBin = () => { host.bin = host.bin!.filter(entry => entry !== item); };
      if (match[2] && method === 'POST') {
        return doWork(route, 'restore', item.originalPath, item.id, () => {
          leaveBin();
          host.files.push({ id: `restored-${item.id}`, name: item.name, path: `/${item.originalPath}`, isDirectory: item.isDirectory, size: item.size, lastModified: item.deletedAt });
        }, { restored: true, path: item.originalPath });
      }
      if (!match[2] && method === 'DELETE') return doWork(route, 'erase', item.originalPath, item.id, leaveBin, { erased: true });
    }
    if (url.pathname === '/api/recent' && method === 'GET') {
      const items = host.files.filter(file => !file.isDirectory).sort((a, b) => b.lastModified - a.lastModified).map(libraryItem);
      return json(route, 200, { items });
    }
    if (url.pathname === '/api/status' || url.pathname === `/api/node/${UI_REPAIR_NODE_ID}/status`) {
      return json(route, 200, { online: true, state: 'ONLINE', deviceName: 'Contract Android host' });
    }
    if (['/api/folder', '/api/rename', '/api/delete', '/api/bulk_action'].includes(url.pathname)) {
      if (host.state.mutationStatus === 200) {
        const body = new URLSearchParams(request.postData() || '');
        if (url.pathname === '/api/folder') host.files.push({ id: 'created-folder', name: body.get('name')!, path: `/${body.get('name')}`,
          isDirectory: true, size: 0, lastModified: Date.now() });
        if (url.pathname === '/api/rename') {
          // Mirrors ServerService /rename: `path` is the parent folder, `id` (or `oldName`) the entry name.
          const parent = (body.get('path') || '/').replace(/\/+$/, '');
          const file = host.files.find(file => file.path === `${parent}/${body.get('oldName') ?? body.get('id')}`)!;
          file.name = body.get('newName')!;
          file.path = `/${file.name}`;
          // ServerService /rename answers success with HTTP 200 and an empty body.
          return route.fulfill({ status: 200, body: '' });
        }
        if (url.pathname === '/api/bulk_action') {
          // Like NodeFileRoutes: everything is checked first, then each item moves on its own and the ones that stay are named.
          const move = request.postDataJSON() as { action: string; destinationPath: string; items: { path: string; name: string }[] };
          const find = (path: string) => host.files.find(file => file.path === `/${path}`);
          const joined = (parent: string, name: string) => parent ? `${parent}/${name}` : name;
          if (move.action !== 'move' || (move.destinationPath && !find(move.destinationPath)?.isDirectory) ||
              move.items.some(item => !find(joined(item.path, item.name)))) return route.fulfill({ status: 404, body: '' });
          const outcome = { moved: 0, notMoved: 0, stayed: [] as { path: string; name: string; reason: string }[] };
          const effect = () => {
            for (const item of move.items) {
              const from = joined(item.path, item.name), to = joined(move.destinationPath, item.name);
              const reason = `${move.destinationPath}/`.startsWith(`${from}/`) ? 'INTO_ITSELF' : from === to ? 'ALREADY_THERE' : find(to) ? 'NAME_TAKEN' : null;
              if (reason) { outcome.notMoved++; outcome.stayed.push({ ...item, reason }); continue; }
              for (const file of host.files) if (file.path === `/${from}` || file.path.startsWith(`/${from}/`)) file.path = `/${to}${file.path.slice(from.length + 1)}`;
              outcome.moved++;
            }
            const row = works.find(work => work.action === 'move' && work.state === 'RUNNING');
            if (row) row.result = JSON.stringify(outcome);
          };
          if (!host.state.longWork) { effect(); return host.state.thumbnails ? json(route, 200, outcome) : route.fulfill({ status: 200, body: '' }); }
          return doWork(route, 'move', move.destinationPath, null, effect, null);
        }
        if (url.pathname === '/api/delete') return doWork(route, 'delete', (url.searchParams.get('path') || '').replace(/^\/+/, ''), null, () => {
          const index = host.files.findIndex(file => file.path === url.searchParams.get('path'));
          const [removed] = host.files.splice(index, 1);
          // A phone with a Bin keeps the item there (NodeBinRoutes); an older one erases it.
          if (host.bin && removed) host.bin.unshift({ id: (Date.now().toString(16) + 'a'.repeat(32)).slice(0, 32).replace(/[^a-f0-9]/g, 'a'), name: removed.name,
            originalPath: removed.path.replace(/^\/+/, ''), isDirectory: removed.isDirectory, size: removed.size,
            deletedAt: Date.now(), expiresAt: Date.now() + 30 * 86_400_000, deletedBy: null });
        }, { success: true });
        if (url.pathname === '/api/folder') {
          // Preserve the legacy host response to prove the browser does not
          // turn a successful plain-text mutation into a false failure.
          return route.fulfill({ status: 200, contentType: 'text/plain', body: 'Created' });
        }
        return json(route, 200, { success: true });
      }
      return json(route, host.state.mutationStatus, { error: host.state.mutationError ?? 'PERMISSION_DENIED' });
    }
    if (url.pathname === '/api/share' || url.pathname === '/api/shares') {
      return json(route, host.state.shareStatus, { error: 'SHARE_CREATION_DENIED' });
    }
    // Like the phone: a folder arrives as a zip with no declared size. Any other zip address is a 404 there.
    if (url.pathname === '/api/download-folder' && host.state.downloadMode !== 'deny') {
      return route.fulfill({ status: 200, contentType: 'application/zip',
        body: host.state.downloadMode === 'truncated' ? UI_REPAIR_ZIP.subarray(0, 60) : UI_REPAIR_ZIP });
    }
    // Like NodeStatusRoutes: a short-lived token for one exact path, which /api/file-content then accepts.
    if (url.pathname === '/api/media/token' && host.state.downloadMode !== 'deny') {
      return json(route, 200, { token: `media-${createHash('sha256').update(url.searchParams.get('path') || '').digest('hex').slice(0, 16)}`, path: url.searchParams.get('path') });
    }
    if (url.pathname === '/api/file-content' && url.searchParams.has('thumb')) {
      if (!host.state.thumbnails) return json(route, 500, { error: 'AN_OLDER_PHONE_SENDS_THE_WHOLE_FILE' });
      return /\.(jpe?g|png|mp4|pdf|mp3)$/i.test(url.searchParams.get('path') || '')
        ? route.fulfill({ status: 200, contentType: 'image/jpeg', body: UI_REPAIR_PICTURE }) : json(route, 404, { error: 'NO_THUMBNAIL' });
    }
    if (url.pathname === '/api/media/token' || url.pathname === '/api/file-content' || url.pathname === '/api/download-folder') {
      if (host.state.downloadMode !== 'deny') return route.fulfill({ status: 200, contentType: 'application/octet-stream',
        body: Buffer.from('safe'), headers: { 'Content-Length': host.state.downloadMode === 'truncated' ? '9' : '4' } });
      // Even an attachment-shaped denial must not be handed to the browser as a file.
      return route.fulfill({ status: 403, contentType: 'application/json',
        headers: { 'Content-Disposition': `attachment; filename="${UI_REPAIR_FILE}"` },
        body: JSON.stringify({ error: 'PATH_NOT_ALLOWED' }) });
    }

    // The retained S06 v1 protocol: real source bytes and a final publication
    // proof, with independent rejection at init or completion.
    if (url.pathname === '/api/uploads/v1/init' && method === 'POST') {
      if (host.state.uploadMode === 'reject-init') return json(route, 403, { error: 'UPLOAD_DENIED' });
      const body = request.postDataJSON() as Omit<UploadSession, 'uploadId' | 'chunks'>;
      const uploadId = (uploads.size + 1).toString(16).padStart(64, '0');
      const upload = { ...body, uploadId, chunks: new Map<number, Buffer>() };
      uploads.set(uploadId, upload);
      return json(route, 200, { ...body, uploadId, state: 'UPLOADING', completedChunks: [] });
    }
    const uploadRoute = url.pathname.match(/^\/api\/uploads\/v1\/([a-f0-9]{64})\/(chunk|complete)$/);
    if (uploadRoute) {
      const upload = uploads.get(uploadRoute[1]);
      if (!upload) return json(route, 404, { error: 'UPLOAD_NOT_FOUND' });
      if (uploadRoute[2] === 'chunk' && method === 'PUT') {
        const index = Number(url.searchParams.get('chunkIndex'));
        const bytes = request.postDataBuffer() || Buffer.alloc(0);
        if (!Number.isSafeInteger(index) || index < 0 || index >= upload.totalChunks || request.headers()['x-chunk-sha256'] !== digest(bytes)) {
          return json(route, 400, { error: 'CHUNK_INTEGRITY_FAILED' });
        }
        upload.chunks.set(index, bytes);
        return json(route, 200, { uploadId: upload.uploadId, chunkIndex: index, state: 'UPLOADING' });
      }
      if (uploadRoute[2] === 'complete' && method === 'POST') {
        if (host.state.uploadMode === 'reject-complete') return json(route, 500, { error: 'PUBLICATION_FAILED' });
        const bytes = Buffer.concat([...upload.chunks.entries()].sort(([a], [b]) => a - b).map(([, chunk]) => chunk));
        if (upload.chunks.size !== upload.totalChunks || bytes.length !== upload.totalSize || digest(bytes) !== upload.sha256) {
          return json(route, 409, { error: 'FINAL_INTEGRITY_FAILED' });
        }
        const path = [upload.targetPath.replace(/^\/+|\/+$/g, ''), upload.filename].filter(Boolean).join('/');
        // Like VerifiedUploadStore: missing parent folders are made as the file is saved.
        path.split('/').slice(0, -1).forEach((name, index, parents) => {
          const folderPath = `/${parents.slice(0, index + 1).join('/')}`;
          if (!host.files.some(file => file.path === folderPath)) host.files.push({ id: `folder:${folderPath}`, name, path: folderPath,
            isDirectory: true, size: 0, lastModified: Date.now() });
        });
        if (!host.files.some(file => file.path === `/${path}`)) host.files.push({
          id: upload.uploadId, path: `/${path}`, name: upload.filename, isDirectory: false, size: bytes.length, lastModified: Date.now(),
        });
        return json(route, 200, { uploadId: upload.uploadId, path, state: 'COMPLETED', bytesWritten: bytes.length,
          sha256: host.state.uploadMode === 'invalid-proof' ? '0'.repeat(64) : digest(bytes), fingerprint: upload.fingerprint });
      }
    }
    host.unexpected.push(`${method} ${url.pathname}`);
    return json(route, 501, { error: 'UNEXPECTED_API_CONTRACT' });
  });
  return host;
}
