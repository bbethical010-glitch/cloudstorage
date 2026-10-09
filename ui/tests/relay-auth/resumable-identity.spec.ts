import { expect, test, type Page } from '@playwright/test';
import { createHash } from 'node:crypto';

const managerModule = '/src/app/lib/upload/ResumableUploadManager.ts';
const nodeId = 'A'.repeat(64);
const token = 'synthetic-resume-session';
const sessionHash = createHash('sha256').update(token).digest('base64');
async function open(page: Page) {
  await page.goto('/tests/relay-auth/fixture.html'); await page.waitForFunction(() => 'mountPanel' in window);
  await page.evaluate(({ nodeId, token }) => {
    (window as any).resumeNode = nodeId; sessionStorage.setItem('node_session_token', token);
    (window as any).resumeHeaders = () => ({ 'X-Node-Id': (window as any).resumeNode, Authorization: `Bearer ${sessionStorage.getItem('node_session_token')}` });
  }, { nodeId, token });
}
async function host(page: Page, options: { invalidStatus?: boolean; missingChunk?: boolean; loseInit?: boolean; loseChunk?: boolean; failCancel?: boolean; complete?: boolean } = {}) {
  const inits: any[] = []; const chunks: Array<{ id: string; index: number; hash: string }> = [];
  const sessions = new Map<string, { body: any; completed: number[] }>();
  const headers: any[] = [];
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const request = route.request(); const url = new URL(request.url()); headers.push(request.headers());
    if (url.pathname === '/api/offline/context') return route.fulfill({ json: { version: 1, nodeId, profileId: 'profile-resume', sessionHash,
      storageId: 'root-resume', expiresAt: Date.now() + 3600000, permissions: ['BROWSE', 'UPLOAD'] } });
    if (url.pathname === '/api/uploads/v1/context') return route.fulfill({ json: { version: 1, nodeId, profileId: 'profile-resume', sessionHash,
      storageId: 'root-resume', expiresAt: Date.now() + 3600000, permissions: ['BROWSE', 'UPLOAD'] } });
    if (url.pathname === '/api/uploads/v1/init') {
      const body = request.postDataJSON(); inits.push(body); const id = `upload-${inits.length}`; sessions.set(id, { body, completed: [] });
      if (options.loseInit) return route.abort('failed');
      return route.fulfill({ json: { uploadId: id, resumeFrom: 0 } });
    }
    const id = url.pathname.split('/')[4]; const session = sessions.get(id)!;
    if (request.method() === 'DELETE') return route.fulfill({ status: options.failCancel ? 503 : 200, json: { success: !options.failCancel } });
    if (url.pathname.endsWith('/complete')) {
      const complete = options.complete && session.completed.length === session.body.totalChunks;
      return route.fulfill({ json: complete ? { state: 'COMPLETED', uploadId: id, fingerprint: session.body.fingerprint,
        path: [session.body.targetPath, session.body.filename].filter(Boolean).join('/'), sha256: session.body.sha256, bytesWritten: session.body.totalSize } : { state: 'UPLOADING', uploadId: id } });
    }
    if (url.pathname.endsWith('/status')) {
      const { body, completed } = session;
      return route.fulfill({ json: { uploadId: id, filename: body.filename, totalChunks: body.totalChunks,
        completedChunks: options.invalidStatus ? [body.totalChunks] : completed,
        ...(options.complete && completed.length === body.totalChunks ? { state: 'COMPLETED', fingerprint: body.fingerprint,
          path: [body.targetPath, body.filename].filter(Boolean).join('/'), sha256: body.sha256, bytesWritten: body.totalSize } : {}) } });
    }
    const index = Number(url.searchParams.get('chunkIndex')); const bytes = request.postDataBuffer() ?? Buffer.alloc(0);
    chunks.push({ id, index, hash: createHash('sha256').update(bytes).digest('hex') });
    if (!options.missingChunk) session.completed.push(index);
    if (options.loseChunk) return route.abort('failed');
    return route.fulfill({ json: { chunkIndex: index, completedCount: session.completed.length } });
  });
  return { inits, chunks, headers };
}
async function upload(page: Page, contents = 'source bytes', destination = 'Common/one') {
  return page.evaluate(async ({ module, contents, destination }) => {
    const { default: Manager } = await import(module); const errors: string[] = []; const states: string[] = []; const percentages: number[] = [];
    const handle = await new Manager({ baseUrl: location.origin, getHeaders: (window as any).resumeHeaders }).upload(
      new File([contents], 'same.txt', { lastModified: 123, type: 'text/plain' }), destination,
      { onError: (message: string) => errors.push(message), onState: (state: string) => states.push(state), onProgress: (percent: number) => percentages.push(percent) });
    (window as any).resumeHandle = handle;
    const state = await handle.settled;
    return { state, errors, states, percentages };
  }, { module: managerModule, contents, destination });
}
test('exact source and destination are separate resume identities and metadata contains no bearer or file bytes', async ({ page }) => {
  await open(page); const backend = await host(page);
  expect((await upload(page, 'first bytes', 'Common/one')).state).toBe('unconfirmed');
  expect((await upload(page, 'first bytes', 'Common/two')).state).toBe('unconfirmed');
  expect((await upload(page, 'other bytes', 'Common/one')).state).toBe('unconfirmed');
  expect(backend.inits).toHaveLength(3);
  expect(new Set(backend.inits.map(row => row.fingerprint)).size).toBe(3);
  expect(backend.chunks.map(row => row.hash)).toEqual(['first bytes', 'first bytes', 'other bytes'].map(value => createHash('sha256').update(value).digest('hex')));
  const records = await page.evaluate(async () => {
    const db = await new Promise<IDBDatabase>(resolve => { const r = indexedDB.open('resumable_uploads_db', 2); r.onsuccess = () => resolve(r.result); });
    return await new Promise<any[]>(resolve => { const r = db.transaction('uploads').objectStore('uploads').getAll(); r.onsuccess = () => { db.close(); resolve(r.result); }; });
  });
  expect(records).toHaveLength(3); expect(JSON.stringify(records)).not.toContain(token); expect(JSON.stringify(records)).not.toContain('first bytes');
  expect(records.every(row => row.scope.nodeId === nodeId && row.scope.storageId === 'root-resume')).toBe(true);
});
test('reload recovers only matching source metadata without reinitializing or reporting chunk-only completion', async ({ page }) => {
  await open(page); const backend = await host(page); const initial = await upload(page);
  expect(initial.state).toBe('unconfirmed'); expect(initial.percentages.every(percent => percent < 100)).toBe(true);
  await page.reload(); await open(page);
  const resumed = await upload(page);
  expect(resumed.state).toBe('unconfirmed'); expect(backend.inits).toHaveLength(1); expect(backend.chunks).toHaveLength(1);
});
test('malformed chunk status cannot send source bytes or fabricate completion', async ({ page }) => {
  await open(page); const backend = await host(page, { invalidStatus: true }); const outcome = await upload(page);
  expect(outcome.state).toBe('unconfirmed'); expect(outcome.errors.join(' ')).toContain('Invalid or mismatched'); expect(backend.chunks).toEqual([]);
});
test('unknown initialization is durably remembered and never automatically recreated after reload', async ({ page }) => {
  await open(page); const backend = await host(page, { loseInit: true }); expect((await upload(page)).state).toBe('unconfirmed');
  await page.reload(); await open(page); const again = await upload(page);
  expect(again.state).toBe('unconfirmed'); expect(again.errors.join(' ')).toContain('no confirmed upload ID'); expect(backend.inits).toHaveLength(1);
});
test('unknown interrupted chunk cannot be blindly resent when the host has no acknowledgement', async ({ page }) => {
  await open(page); const backend = await host(page, { loseChunk: true, missingChunk: true }); expect((await upload(page)).state).toBe('unconfirmed');
  await page.reload(); await open(page); const again = await upload(page);
  expect(again.errors.join(' ')).toContain('Automatic resend is stopped'); expect(backend.chunks).toHaveLength(1);
});
test('identity changes across asynchronous transformation stop dispatch and never substitute current global token', async ({ page }) => {
  await open(page); const backend = await host(page);
  const result = await page.evaluate(async module => {
    const { default: Manager } = await import(module); const errors: string[] = [];
    const handle = await new Manager({ baseUrl: location.origin, getHeaders: (window as any).resumeHeaders, transformationId: 'identity-transform-test' }).upload(
      new File(['source'], 'same.txt', { lastModified: 123 }), 'Common', { onError: (message: string) => errors.push(message) }, async (chunk: Blob) => {
        sessionStorage.setItem('node_session_token', 'replacement-session'); return chunk;
      });
    return { state: await handle.settled, errors };
  }, managerModule);
  expect(result.state).toBe('unconfirmed'); expect(result.errors.join(' ')).toContain('Session or node changed'); expect(backend.chunks).toEqual([]);
  expect(backend.headers.every(row => row.authorization === `Bearer ${token}`)).toBe(true);
});
test('host cleanup failure is explicit and cannot resurrect locally cancelled resume metadata', async ({ page }) => {
  await open(page); await host(page, { failCancel: true }); await upload(page);
  const result = await page.evaluate(async () => { try { await (window as any).resumeHandle.cancel(); return ''; } catch (error) { return String(error); } });
  expect(result).toContain('cleanup on the original host is unconfirmed');
  const again = await page.evaluate(async module => {
    try { await new (await import(module)).default({ baseUrl: location.origin, getHeaders: (window as any).resumeHeaders }).upload(new File(['source bytes'], 'same.txt', { lastModified: 123, type: 'text/plain' }), 'Common/one'); return ''; } catch (error) { return String(error); }
  }, managerModule);
  expect(again).toContain('cancelled');
});
test('only matching final-file proof permits completion', async ({ page }) => {
  await open(page); const backend = await host(page, { complete: true }); const outcome = await upload(page);
  expect(outcome.state).toBe('completed'); expect(outcome.percentages.at(-1)).toBe(100); expect(backend.chunks).toHaveLength(1);
});
test('incremental source hash uses bounded Blob reads and matches independent full-file SHA-256', async ({ page }) => {
  await open(page);
  const actual = await page.evaluate(async () => {
    const { hashSource } = await import('/src/app/lib/offline/SourceHash.ts');
    const blob = new Blob([new Uint8Array(2 * 1024 * 1024 + 71).fill(7)]);
    const original = Blob.prototype.arrayBuffer; let largest = 0;
    Blob.prototype.arrayBuffer = function () { largest = Math.max(largest, this.size); return original.call(this); };
    try { return { hash: await hashSource(blob), largest }; } finally { Blob.prototype.arrayBuffer = original; }
  });
  expect(actual.hash).toBe(createHash('sha256').update(Buffer.alloc(2 * 1024 * 1024 + 71, 7)).digest('hex'));
  expect(actual.largest).toBeLessThanOrEqual(1024 * 1024);
});
test('pause settles even a pending transform without sending bytes or awaiting a never-resolved callback', async ({ page }) => {
  await open(page); const backend = await host(page);
  await page.evaluate(async module => {
    const { default: Manager } = await import(module);
    const handle = await new Manager({ baseUrl: location.origin, getHeaders: (window as any).resumeHeaders, transformationId: 'pause-transform-test' }).upload(
      new File(['source'], 'same.txt'), 'Common', {}, async () => { (window as any).transformStarted = true; return new Promise<Blob>(() => {}); });
    (window as any).resumeHandle = handle;
  }, managerModule);
  await page.waitForFunction(() => (window as any).transformStarted);
  const state = await page.evaluate(async () => { (window as any).resumeHandle.pause(); return await (window as any).resumeHandle.settled; });
  expect(state).toBe('paused'); expect(backend.chunks).toEqual([]);
});
test('legacy unbound resume IDs are quarantined and explicitly discarded without adoption', async ({ page }) => {
  await open(page); const backend = await host(page);
  await page.evaluate(async () => {
    const db = await new Promise<IDBDatabase>(resolve => { const request = indexedDB.open('resumable_uploads_db', 1); request.onupgradeneeded = () => request.result.createObjectStore('uploads', { keyPath: 'fingerprint' }); request.onsuccess = () => resolve(request.result); });
    await new Promise<void>(resolve => { const tx = db.transaction('uploads', 'readwrite'); tx.objectStore('uploads').put({ fingerprint: 'same.txt_12_123', uploadId: 'legacy-other-node-upload' }); tx.oncomplete = () => { db.close(); resolve(); }; });
  });
  await upload(page);
  expect(backend.chunks.map(chunk => chunk.id)).toEqual(['upload-1']);
  const counts = await page.evaluate(async module => { const manager = await import(module); const before = await manager.legacyResumeCount(); await manager.discardLegacyResumes(); return { before, after: await manager.legacyResumeCount() }; }, managerModule);
  expect(counts).toEqual({ before: 1, after: 0 });
});
test('explicit terminal cleanup removes a cancelled settled resume without restoring an expired lease', async ({ page }) => {
  await open(page); await host(page); await upload(page);
  const counts = await page.evaluate(async module => {
    const manager = await import(module); await (window as any).resumeHandle.cancel();
    const db = await new Promise<IDBDatabase>(resolve => { const request = indexedDB.open('resumable_uploads_db', 2); request.onsuccess = () => resolve(request.result); });
    const row = await new Promise<any>(resolve => { const request = db.transaction('uploads').objectStore('uploads').getAll(); request.onsuccess = () => { db.close(); resolve(request.result[0]); }; });
    const scope = row.scope;
    const before = await manager.terminalResumeCount(scope); await manager.clearTerminalResumes(scope);
    return { before, after: await manager.terminalResumeCount(scope) };
  }, managerModule);
  expect(counts).toEqual({ before: 1, after: 0 });
});
