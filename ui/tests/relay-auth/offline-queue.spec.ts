import { expect, test, type Page } from '@playwright/test';
import { createHash } from 'node:crypto';

const fixture = '/tests/relay-auth/fixture.html';
const queueModule = '/src/app/components/web/console/ActionQueue.ts';
const nodeA = 'A'.repeat(64);
const nodeB = 'B'.repeat(64);
const bytes = 'offline bytes: π / Unicode and a nonempty payload\n';
const sessionHash = createHash('sha256').update('synthetic-session-a').digest('base64');

async function open(page: Page) {
  await page.goto(fixture);
  await page.waitForFunction(() => 'mountPanel' in window);
  await page.evaluate(() => sessionStorage.setItem('node_session_token', 'synthetic-session-a'));
  await page.evaluate(({ nodeId, sessionHash }) => {
    (window as any).offlineScope = { origin: location.origin, nodeId, profileId: 'profile-a', sessionHash, storageId: 'root-a' };
    (window as any).offlineHeaders = () => ({ 'X-Node-Id': nodeId, Authorization: 'Bearer synthetic-session-a' });
  }, { nodeId: nodeA, sessionHash });
}

test('real IndexedDB retains exact upload bytes after browser reload', async ({ page }) => {
  await open(page);
  await page.evaluate(async ({ module, text, nodeId }) => {
    const queue = await import(module);
    const file = new File([text], 'note.txt', { type: 'text/plain', lastModified: 123 });
    await queue.enqueue({ id: 'byte-reload', type: 'upload', queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      scope: { origin: location.origin, nodeId, profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' },
      payload: { files: [file], targetPath: 'Common/destination', isFolderUpload: false, displayName: 'note.txt' } });
  }, { module: queueModule, text: bytes, nodeId: nodeA });
  await page.reload();
  const actual = await page.evaluate(async module => {
    const queue = await import(module);
    const action = (await queue.getAllActions({ origin: location.origin, nodeId: 'A'.repeat(64), profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' })).find((item: any) => item.id === 'byte-reload');
    const file = action.payload.files[0];
    // Read the native Blob slice, independent of a forged JavaScript size property.
    const buffer = await file.slice().arrayBuffer();
    const hash = [...new Uint8Array(await crypto.subtle.digest('SHA-256', buffer))].map(value => value.toString(16).padStart(2, '0')).join('');
    return { hash, actualBytes: buffer.byteLength, advertisedBytes: file.size, path: file.webkitRelativePath, destination: action.payload.targetPath };
  }, queueModule);
  expect(actual.hash).toBe(createHash('sha256').update(bytes).digest('hex'));
  expect(actual.actualBytes).toBe(Buffer.byteLength(bytes));
  expect(actual.advertisedBytes).toBe(actual.actualBytes);
  expect(actual.path).toBe('');
  expect(actual.destination).toBe('Common/destination');
});

test('folder source relative paths survive IndexedDB deserialization without a stalled read', async ({ page }) => {
  await open(page);
  const errors: string[] = [];
  page.on('pageerror', error => errors.push(error.message));
  const reading = page.evaluate(async ({ module, nodeId }) => {
    const queue = await import(module);
    const file = new File(['folder contents'], 'note.txt', { lastModified: 123 });
    Object.defineProperty(file, 'webkitRelativePath', { value: 'Folder/子/note.txt' });
    await queue.enqueue({ id: 'folder-source', type: 'upload', queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      scope: { origin: location.origin, nodeId, profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' },
      payload: { files: [file], targetPath: 'Common', isFolderUpload: true, displayName: 'Folder' } });
    const [action] = await queue.getAllActions({ origin: location.origin, nodeId, profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' });
    return action.payload.files[0].webkitRelativePath;
  }, { module: queueModule, nodeId: nodeA });
  await expect.poll(() => errors).toEqual([]);
  // A callback exception must not leave getAllActions unresolved.
  const outcome = await Promise.race([reading.then(path => ({ path })), new Promise<{ errors: string[] }>(resolve => setTimeout(() => resolve({ errors }), 1500))]);
  expect(outcome).toEqual({ path: 'Folder/子/note.txt' });
});

test('queue reads are partitioned by node and principal instead of exposing another queue', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async ({ module, nodeA, nodeB }) => {
    const queue = await import(module);
    const scope = { origin: location.origin, nodeId: nodeA, profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' };
    await queue.enqueue({ id: 'scoped-delete', type: 'delete', scope, queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      payload: { path: 'Common/original.txt', name: 'original.txt' } });
    return {
      own: (await queue.getAllActions(scope)).length,
      otherNode: (await queue.getAllActions({ ...scope, nodeId: nodeB })).length,
      otherPrincipal: (await queue.getAllActions({ ...scope, profileId: 'profile-b', sessionHash: 'session-b' })).length,
    };
  }, { module: queueModule, nodeA, nodeB });
  expect(result.own).toBe(1);
  expect(result.otherNode).toBe(0);
  expect(result.otherPrincipal).toBe(0);
});

test('switching node before replay cannot dispatch the old node mutation', async ({ page }) => {
  await open(page);
  const mutations: string[] = [];
  await page.route(url => url.pathname.startsWith('/api/'), route => {
    if (route.request().method() !== 'GET') mutations.push(route.request().url());
    return route.fulfill({ json: { version: 1, nodeId: nodeB, profileId: 'profile-a', sessionHash, storageId: 'root-a', expiresAt: Date.now() + 3600000, permissions: ['BROWSE', 'CREATE_FOLDER'] } });
  });
  await page.evaluate(async ({ module, nodeA, nodeB }) => {
    const queue = await import(module);
    const scope = { origin: location.origin, nodeId: nodeA, profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' };
    await queue.enqueue({ id: 'wrong-node-mkdir', type: 'mkdir', scope, queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      payload: { path: 'Common', name: 'original-folder' } });
    await queue.replayAll(location.origin, () => ({ 'X-Node-Id': nodeB, Authorization: 'Bearer synthetic-session-a' }),
      { ...(window as any).offlineScope, nodeId: nodeB });
  }, { module: queueModule, nodeA, nodeB });
  expect(mutations).toEqual([]);
});

test('enqueue reports a transaction abort instead of acknowledging an uncommitted action', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async module => {
    const queue = await import(module);
    const original = IDBObjectStore.prototype.put;
    IDBObjectStore.prototype.put = function (...args: any[]) {
      const request = original.apply(this, args as any);
      request.addEventListener('success', () => this.transaction.abort());
      return request;
    };
    let acknowledged = false;
    try {
      await queue.enqueue({ id: 'aborted-write', type: 'mkdir', queuedAt: Date.now(), status: 'PENDING', attempts: 0,
        scope: { origin: location.origin, nodeId: 'A'.repeat(64), profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' },
        payload: { path: 'Common', name: 'must-not-be-queued' } });
      acknowledged = true;
    } catch { /* Expected: the transaction did not commit. */ }
    finally { IDBObjectStore.prototype.put = original; }
    return { acknowledged, stored: (await queue.getAllActions({ origin: location.origin, nodeId: 'A'.repeat(64), profileId: 'profile-a', sessionHash: 'session-a', storageId: 'root-a' })).length };
  }, queueModule);
  expect(result.acknowledged).toBe(false);
  expect(result.stored).toBe(0);
});

test('legacy metadata-only upload is quarantined rather than replayed as a fabricated empty file', async ({ page }) => {
  await open(page);
  await page.evaluate(async () => {
    await new Promise<void>((resolve, reject) => {
      const request = indexedDB.open('action_queue_db', 1);
      request.onupgradeneeded = () => {
        const store = request.result.createObjectStore('actions', { keyPath: 'id' });
        store.createIndex('status', 'status');
        store.createIndex('queuedAt', 'queuedAt');
      };
      request.onsuccess = () => {
        const db = request.result;
        const tx = db.transaction('actions', 'readwrite');
        tx.objectStore('actions').put({ id: 'legacy-upload', type: 'upload', status: 'PENDING', attempts: 0, queuedAt: 1,
          payload: { targetPath: 'Common', isFolderUpload: false, displayName: 'lost.txt',
            files: [{ name: 'lost.txt', size: 100, type: 'text/plain', lastModified: 1, webkitRelativePath: '' }] } });
        tx.oncomplete = () => { db.close(); resolve(); };
        tx.onabort = () => { db.close(); reject(tx.error); };
      };
      request.onerror = () => reject(request.error);
    });
  });
  const state = await page.evaluate(async module => {
    const queue = await import(module);
    return { pending: (await queue.getPendingActions((window as any).offlineScope)).length, quarantined: await queue.quarantineCount() };
  }, queueModule);
  expect(state).toEqual({ pending: 0, quarantined: 1 });
});

async function host(page: Page, options: { storageId?: string; loseResponse?: boolean; conflict?: boolean } = {}) {
  const mutations: Array<{ id: string; path?: string; hash?: string; bytes?: number }> = [];
  const receipts = new Map<string, object>();
  await page.route(url => url.pathname.startsWith('/api/offline/'), async route => {
    const request = route.request(); const url = new URL(request.url());
    if (url.pathname.endsWith('/context')) return route.fulfill({ json: { version: 1, nodeId: nodeA, profileId: 'profile-a', sessionHash,
      storageId: options.storageId ?? 'root-a', expiresAt: Date.now() + 3600000, permissions: ['BROWSE', 'UPLOAD', 'CREATE_FOLDER', 'DELETE', 'RENAME'] } });
    if (url.pathname.endsWith('/inspect')) return route.fulfill({ json: { revision: '1'.repeat(64), entry: { path: url.searchParams.get('path'), size: 5 } } });
    const id = url.pathname.split('/')[4];
    if (request.method() === 'GET') return route.fulfill({ status: receipts.has(id) ? 200 : 404, json: receipts.get(id) ?? { error: 'UNKNOWN_RECEIPT' } });
    if (request.method() === 'DELETE') return route.fulfill({ json: receipts.get(id) ?? { id, state: 'CANCELLED' } });
    if (options.conflict) return route.fulfill({ status: 409, json: { error: 'OFFLINE_CONFLICT' } });
    const body = request.postDataBuffer() ?? Buffer.alloc(0);
    mutations.push({ id, path: url.searchParams.get('path') ?? undefined, hash: createHash('sha256').update(body).digest('hex'), bytes: body.length });
    const receipt = { id, fingerprint: request.headers()['x-offline-fingerprint'], state: 'COMPLETED' };
    receipts.set(id, receipt);
    if (options.loseResponse) return route.abort('failed');
    return route.fulfill({ json: receipt });
  });
  return { mutations, receipts };
}

async function enqueue(page: Page, id: string, type: 'upload' | 'mkdir' | 'delete' = 'mkdir') {
  await page.evaluate(async ({ module, id, type, bytes }) => {
    const queue = await import(module);
    const file = new File([bytes], 'note.txt', { type: 'text/plain', lastModified: 123 });
    await queue.enqueue({ id, type, scope: (window as any).offlineScope, queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      payload: type === 'upload' ? { files: [file], targetPath: 'Common', isFolderUpload: false, displayName: 'note.txt' } :
        type === 'delete' ? { path: 'Common/note.txt', name: 'note.txt' } : { path: 'Common', name: id } });
  }, { module: queueModule, id, type, bytes });
}

async function replay(page: Page) {
  return page.evaluate(async module => (await import(module)).replayAll(location.origin, (window as any).offlineHeaders, (window as any).offlineScope), queueModule);
}
async function rows(page: Page) {
  return page.evaluate(async module => (await (await import(module)).getAllActions((window as any).offlineScope)).map((row: any) => ({ id: row.id, status: row.status, completed: row.completedFiles, activeUnit: row.activeUnit })), queueModule);
}

test('actual queued upload sends original bytes and scoped destination after reload', async ({ page }) => {
  await open(page); const backend = await host(page); await enqueue(page, 'http-bytes', 'upload');
  await page.reload(); await open(page);
  expect(await replay(page)).toEqual({ success: 1, failed: 0, blocked: 0 });
  expect(backend.mutations).toEqual([{ id: 'http-bytes_f0', path: 'Common/note.txt', bytes: Buffer.byteLength(bytes), hash: createHash('sha256').update(bytes).digest('hex') }]);
  expect((await rows(page))[0].status).toBe('COMPLETED');
});

test('lost completion response stops retry and matching receipt recovers without duplicate mutation', async ({ page }) => {
  await open(page); const backend = await host(page, { loseResponse: true }); await enqueue(page, 'lost-response');
  expect((await replay(page)).failed).toBe(1);
  expect((await rows(page))[0].status).toBe('NEEDS_REVIEW');
  expect((await replay(page)).blocked).toBe(1);
  await page.evaluate(async module => (await import(module)).reconcileAction('lost-response', location.origin, (window as any).offlineHeaders, (window as any).offlineScope), queueModule);
  expect((await rows(page))[0].status).toBe('COMPLETED');
  expect(backend.mutations).toHaveLength(1);
});

test('storage incarnation changes conflict without re-targeting old pending work', async ({ page }) => {
  await open(page); const backend = await host(page, { storageId: 'new-root' }); await enqueue(page, 'old-root');
  expect((await replay(page)).blocked).toBe(1);
  expect(backend.mutations).toEqual([]);
  const status = await page.evaluate(async module => (await (await import(module)).getAllActions({ ...(window as any).offlineScope, storageId: 'new-root' }))[0].status, queueModule);
  expect(status).toBe('CONFLICT');
});

test('explicit source review is required for deletion and host conflict stops FIFO', async ({ page }) => {
  await open(page); const backend = await host(page, { conflict: true }); await enqueue(page, 'delete-reviewed', 'delete'); await enqueue(page, 'after-delete');
  expect((await replay(page)).blocked).toBe(1); expect(backend.mutations).toEqual([]);
  await page.evaluate(async module => {
    const queue = await import(module); const scope = (window as any).offlineScope;
    const reviewed = await queue.reviewAction('delete-reviewed', location.origin, (window as any).offlineHeaders, scope);
    await queue.approveReviewedAction('delete-reviewed', scope, reviewed.revision);
  }, queueModule);
  expect((await replay(page)).failed).toBe(1);
  expect((await rows(page)).map((row: { status: string }) => row.status)).toEqual(['CONFLICT', 'PENDING']);
});

test('corrupt cached bytes require exact reselection and reject matching-name different-content files', async ({ page }) => {
  await open(page); await enqueue(page, 'reselect', 'upload');
  await page.evaluate(async () => {
    const db = await new Promise<IDBDatabase>((resolve, reject) => { const request = indexedDB.open('action_queue_db', 2); request.onsuccess = () => resolve(request.result); request.onerror = () => reject(request.error); });
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction('actions', 'readwrite'); const store = tx.objectStore('actions'); const request = store.get('reselect');
      request.onsuccess = () => { const row = request.result; row.sources[0].blob = new Blob(['corrupt']); store.put(row); };
      tx.oncomplete = () => { db.close(); resolve(); }; tx.onabort = () => reject(tx.error);
    });
  });
  expect((await rows(page))[0].status).toBe('NEEDS_RESELECTION');
  const rejected = await page.evaluate(async module => {
    try { await (await import(module)).reselect('reselect', [new File(['wrong bytes'], 'note.txt', { type: 'text/plain', lastModified: 123 })], (window as any).offlineScope); return false; } catch { return true; }
  }, queueModule);
  expect(rejected).toBe(true);
  await page.evaluate(async ({ module, bytes }) => (await import(module)).reselect('reselect', [new File([bytes], 'note.txt', { type: 'text/plain', lastModified: 123 })], (window as any).offlineScope), { module: queueModule, bytes });
  expect((await rows(page))[0].status).toBe('PENDING');
});

test('denied storage open can recover and quota failure never reports queued success', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async module => {
    const queue = await import(module); const originalOpen = IDBFactory.prototype.open; const originalPut = IDBObjectStore.prototype.put;
    const action = { id: 'denied', type: 'mkdir', scope: (window as any).offlineScope, queuedAt: Date.now(), status: 'PENDING', attempts: 0, payload: { path: 'Common', name: 'denied' } };
    let denied = false; let quota = false;
    IDBFactory.prototype.open = function () { throw new DOMException('Synthetic denial', 'SecurityError'); };
    try { await queue.enqueue(action); } catch { denied = true; } finally { IDBFactory.prototype.open = originalOpen; }
    IDBObjectStore.prototype.put = function () { throw new DOMException('Synthetic full storage', 'QuotaExceededError'); };
    try { await queue.enqueue(action); } catch { quota = true; } finally { IDBObjectStore.prototype.put = originalPut; }
    await queue.enqueue(action);
    return { denied, quota, count: (await queue.getAllActions((window as any).offlineScope)).length };
  }, queueModule);
  expect(result).toEqual({ denied: true, quota: true, count: 1 });
});

test('reorder survives reload and cancelling undispatched work removes its bytes before replay', async ({ page }) => {
  await open(page); const backend = await host(page); await enqueue(page, 'first'); await enqueue(page, 'second'); await enqueue(page, 'cancel-before', 'upload');
  await page.evaluate(async module => {
    const queue = await import(module); await queue.moveUp('second', (window as any).offlineScope); await queue.cancel('cancel-before', (window as any).offlineScope);
  }, queueModule);
  await page.reload(); await open(page);
  expect((await rows(page)).map((row: { id: string }) => row.id)).toEqual(['second', 'first']);
  expect((await replay(page)).success).toBe(2);
  expect(backend.mutations.map(row => row.id)).toEqual(['second', 'first']);
});

test('two live tabs without Web Locks cannot treat another active replay as abandoned or dispatch twice', async ({ page, context }) => {
  await open(page); await enqueue(page, 'two-tabs');
  const other = await context.newPage(); await open(other);
  await Promise.all([page, other].map(tab => tab.evaluate(() => Object.defineProperty(navigator, 'locks', { value: undefined, configurable: true }))));
  let release!: () => void; const held = new Promise<void>(resolve => { release = resolve; });
  let arrived!: () => void; const arrivedPromise = new Promise<void>(resolve => { arrived = resolve; });
  let dispatches = 0;
  await context.route(url => url.pathname.startsWith('/api/offline/'), async route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: { version: 1, nodeId: nodeA, profileId: 'profile-a', sessionHash, storageId: 'root-a', expiresAt: Date.now() + 3600000, permissions: ['BROWSE', 'CREATE_FOLDER'] } });
    dispatches++; arrived(); await held;
    return route.fulfill({ json: { id: 'two-tabs', fingerprint: route.request().headers()['x-offline-fingerprint'], state: 'COMPLETED' } });
  });
  const first = replay(page); await arrivedPromise;
  expect((await replay(other)).blocked).toBe(1);
  expect((await rows(other))[0].status).toBe('REPLAYING');
  release(); expect((await first).success).toBe(1);
  expect(dispatches).toBe(1);
});

test('partial folder batches keep per-file receipts and never resend an uncertain later file', async ({ page }) => {
  await open(page); const backend = await host(page);
  await page.route('**/api/offline/actions/folder-batch_f1/file?*', route => route.abort('failed'));
  await page.evaluate(async module => {
    const queue = await import(module);
    const files = ['one.txt', 'two.txt'].map(name => { const file = new File([name], name, { lastModified: 123 }); Object.defineProperty(file, 'webkitRelativePath', { value: `Folder/sub/${name}` }); return file; });
    await queue.enqueue({ id: 'folder-batch', type: 'upload', scope: (window as any).offlineScope, queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      payload: { files, targetPath: 'Common', isFolderUpload: true, displayName: 'Folder' } });
  }, queueModule);
  expect((await replay(page)).failed).toBe(1);
  expect((await rows(page))[0]).toMatchObject({ status: 'NEEDS_REVIEW', completed: [0], activeUnit: 'folder-batch_f1' });
  expect((await replay(page)).blocked).toBe(1);
  expect(backend.mutations).toHaveLength(1);
  expect(backend.mutations[0].path).toBe('Common/Folder/sub/one.txt');
});

test('cancellation while awaiting a sent request cannot be resurrected by its late completed response', async ({ page }) => {
  await open(page); await host(page); await enqueue(page, 'cancel-late');
  let release!: () => void; const held = new Promise<void>(resolve => { release = resolve; });
  let arrived!: () => void; const arrivedPromise = new Promise<void>(resolve => { arrived = resolve; });
  await page.route('**/api/offline/actions/cancel-late', async route => {
    if (route.request().method() === 'DELETE') return route.fulfill({ json: { id: 'cancel-late', state: 'COMPLETED' } });
    arrived(); await held;
    await route.fulfill({ json: { id: 'cancel-late', fingerprint: route.request().headers()['x-offline-fingerprint'], state: 'COMPLETED' } });
  });
  const running = replay(page); await arrivedPromise;
  await page.evaluate(async module => (await import(module)).cancel('cancel-late', (window as any).offlineScope, location.origin, (window as any).offlineHeaders), queueModule);
  release(); await running;
  expect((await rows(page))[0].status).toBe('CANCELLED');
});

test('offline capacity rejects a large selection before any queued success', async ({ page }) => {
  await open(page);
  const outcome = await page.evaluate(async module => {
    const queue = await import(module);
    try { await queue.enqueue({ id: 'too-large', type: 'upload', scope: (window as any).offlineScope, queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      payload: { files: [new File([new Uint8Array(25 * 1024 * 1024 + 1)], 'large')], targetPath: 'Common', isFolderUpload: false, displayName: 'large' } }); return ''; }
    catch (error) { return String(error); }
  }, queueModule);
  expect(outcome).toContain('25 MiB'); expect(await rows(page)).toEqual([]);
});

test('actual console reports storage failure and offers explicit source review instead of silent queue success', async ({ page }) => {
  await page.addInitScript(() => { sessionStorage.setItem('node_session_token', 'synthetic-session-a'); sessionStorage.setItem('node_role', 'OWNER'); });
  await page.route(url => url.pathname.startsWith('/api/'), route => route.fulfill({ json: [] }));
  await host(page);
  await page.route('**/api/files*', route => route.fulfill({ json: { items: [], total: 0, offset: 0, hasMore: false } }));
  await page.route('**/api/auth/status?*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  await page.route('**/api/auth/me*', route => route.fulfill({ json: { role: 'OWNER', displayName: 'owner', profileId: 'profile-a', permissions: ['BROWSE', 'UPLOAD', 'DOWNLOAD', 'CREATE_FOLDER', 'RENAME', 'DELETE'] } }));
  await page.goto(`/#/console/${nodeA}`);
  await page.getByRole('button', { name: 'All files', exact: true }).click();
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('offline_verified_context_v1'))).not.toBeNull();
  await page.context().setOffline(true);
  await page.evaluate(() => { IDBObjectStore.prototype.put = function () { throw new DOMException('Synthetic quota', 'QuotaExceededError'); }; });
  await page.locator('input[type="file"][multiple]:not([webkitdirectory])').setInputFiles({ name: 'note.txt', mimeType: 'text/plain', buffer: Buffer.from(bytes) });
  await expect(page.getByRole('alert').filter({ hasText: 'Nothing was queued' })).toBeVisible();
  await expect(page.getByText(/Upload note.txt to/)).toHaveCount(0);
  await page.context().setOffline(false);
  await page.reload();
  await page.getByRole('button', { name: 'All files', exact: true }).click();
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('offline_verified_context_v1'))).not.toBeNull();
  await page.evaluate(async module => {
    const queue = await import(module); const scope = JSON.parse(sessionStorage.getItem('offline_verified_context_v1')!).scope;
    await queue.enqueue({ id: 'ui-reviewed-delete', type: 'delete', scope, queuedAt: Date.now(), status: 'PENDING', attempts: 0, payload: { path: 'Common/note.txt', name: 'note.txt' } });
  }, queueModule);
  await page.getByRole('button', { name: 'Dashboard', exact: true }).click();
  await page.getByRole('button', { name: 'All files', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Review source', exact: true })).toBeVisible();
  page.on('dialog', dialog => dialog.accept());
  await page.getByRole('button', { name: 'Review source', exact: true }).click();
  await expect(page.getByText('PENDING', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Replay / recover', exact: true }).click();
  await expect(page.getByText('COMPLETED', { exact: true })).toBeVisible();
});
test('explicit local discard releases expired foreign queue bytes without issuing a foreign host mutation', async ({ page }) => {
  await open(page); const backend = await host(page); await enqueue(page, 'old-session-upload', 'upload');
  await page.evaluate(async module => (await import(module)).discardLocalQueues(), queueModule);
  expect(await rows(page)).toEqual([]); expect(backend.mutations).toEqual([]);
});
test('source review limit is explicit and leaves destructive work unapproved', async ({ page }) => {
  await open(page); const backend = await host(page); await enqueue(page, 'bounded-review', 'delete');
  await page.route('**/api/offline/inspect?*', route => route.fulfill({ status: 413, json: { error: 'SOURCE_REVIEW_LIMIT' } }));
  const message = await page.evaluate(async module => { try { await (await import(module)).reviewAction('bounded-review', location.origin, (window as any).offlineHeaders, (window as any).offlineScope); return ''; } catch (error) { return String(error); } }, queueModule);
  expect(message).toContain('100 MiB'); expect((await rows(page))[0].status).toBe('NEEDS_REVIEW'); expect(backend.mutations).toEqual([]);
});
test('browser crash after host dispatch recovers the persisted running unit by receipt without resend', async ({ page }) => {
  await open(page); const backend = await host(page); await enqueue(page, 'crash-recovery');
  let arrived!: () => void; const dispatched = new Promise<void>(resolve => { arrived = resolve; });
  let release!: () => void; const held = new Promise<void>(resolve => { release = resolve; });
  await page.route('**/api/offline/actions/crash-recovery', async route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: backend.receipts.get('crash-recovery') });
    backend.mutations.push({ id: 'crash-recovery' });
    backend.receipts.set('crash-recovery', { id: 'crash-recovery', fingerprint: route.request().headers()['x-offline-fingerprint'], state: 'COMPLETED' });
    arrived(); await held;
    await route.abort('failed');
  });
  await page.evaluate(async module => { (window as any).unacknowledgedReplay = (await import(module)).replayAll(location.origin, (window as any).offlineHeaders, (window as any).offlineScope); }, queueModule);
  await dispatched;
  await page.reload(); release(); await open(page);
  await page.clock.install(); await page.clock.fastForward(31000); // Expire only the crashed realm's durable lease.
  expect((await rows(page))[0].status).toBe('REPLAYING');
  expect((await replay(page)).success).toBe(1);
  expect((await rows(page))[0].status).toBe('COMPLETED'); expect(backend.mutations).toHaveLength(1);
});
test('reselection must still respect global byte capacity after other work fills the queue', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async module => {
    const queue = await import(module); const scope = (window as any).offlineScope;
    const source = new File([new Uint8Array(25 * 1024 * 1024)], 'source.bin', { lastModified: 123 });
    const add = async (id: string) => queue.enqueue({ id, type: 'upload', scope, queuedAt: Date.now(), status: 'PENDING', attempts: 0,
      payload: { files: [source], targetPath: 'Common', isFolderUpload: false, displayName: 'source.bin' } });
    await add('evicted');
    const db = await new Promise<IDBDatabase>(resolve => { const r = indexedDB.open('action_queue_db', 2); r.onsuccess = () => resolve(r.result); });
    await new Promise<void>(resolve => { const tx = db.transaction('actions', 'readwrite'); const store = tx.objectStore('actions'); const r = store.get('evicted'); r.onsuccess = () => { const row = r.result; delete row.sources[0].blob; store.put(row); }; tx.oncomplete = () => { db.close(); resolve(); }; });
    await queue.getAllActions(scope);
    for (let index = 0; index < 4; index++) await add(`fill-${index}`);
    let rejected = false;
    try { await queue.reselect('evicted', [source], scope); } catch { rejected = true; }
    return { rejected, status: (await queue.getAllActions(scope)).find((row: any) => row.id === 'evicted').status };
  }, queueModule);
  expect(result).toEqual({ rejected: true, status: 'NEEDS_RESELECTION' });
});
