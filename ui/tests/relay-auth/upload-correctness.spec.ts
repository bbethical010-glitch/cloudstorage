import { test, expect, type Page } from '@playwright/test';
import { createHash } from 'node:crypto';

const fixture = '/tests/relay-auth/fixture.html';
const token = 'synthetic';
const digest = (bytes: string | Buffer) => createHash('sha256').update(bytes).digest('hex');

async function host(page: Page, options: { wrongProof?: boolean; verifying?: boolean; lostComplete?: boolean; connectionLost?: boolean; wrongAck?: boolean; wrongInit?: boolean; chunkSizes?: number[]; inFlight?: { current: number; max: number }; failChunk?: number; slowComplete?: 'completed' | 'needs-review' | 'busy-then-completed' } = {}) {
  let statusCalls = 0;
  const requests: string[] = [];
  const sessions = new Map<string, any>();
  await page.route(url => url.pathname.startsWith('/api/'), async route => {
    const request = route.request(); const url = new URL(request.url()); requests.push(url.pathname);
    if (url.pathname.endsWith('/context')) return route.fulfill({ json: { version: 1, nodeId: 'SYNTHETIC', profileId: 'profile-upload',
      sessionHash: createHash('sha256').update(token).digest('base64'), storageId: 'stable-upload-root', expiresAt: Date.now() + 3600000, permissions: ['BROWSE', 'UPLOAD'] } });
    if (url.pathname.endsWith('/init')) {
      const body = request.postDataJSON(); const id = String(sessions.size + 1).padStart(64, '0');
      const row = { ...body, uploadId: id, path: [body.targetPath, body.filename].filter(Boolean).join('/'), state: 'UPLOADING', completedChunks: [], chunkHashes: {} };
      sessions.set(id, row);
      return route.fulfill({ json: options.wrongInit ? { ...row, fingerprint: '0'.repeat(64) } : row });
    }
    const row = sessions.get(url.pathname.split('/')[4]);
    if (!row) return route.fulfill({ status: 404 });
    if (request.method() === 'DELETE') return route.fulfill({ json: { success: true } });
    if (url.pathname.endsWith('/chunk')) {
      const index = Number(url.searchParams.get('chunkIndex')); const bytes = request.postDataBuffer() ?? Buffer.alloc(0);
      if (options.inFlight) {
        options.inFlight.current++; options.inFlight.max = Math.max(options.inFlight.max, options.inFlight.current);
        await new Promise(resolve => setTimeout(resolve, 150));
        options.inFlight.current--;
      }
      if (options.failChunk === index) return route.fulfill({ status: 507, json: { error: 'UPLOAD_STORAGE_FULL' } });
      options.chunkSizes?.push(bytes.length);
      expect(request.headers()['x-chunk-sha256']).toBe(digest(bytes));
      row.completedChunks.push(index); row.chunkHashes[index] = digest(bytes);
      return route.fulfill({ json: { ...row, chunkIndex: options.wrongAck ? index + 1 : index } });
    }
    if (url.pathname.endsWith('/status') && options.slowComplete) {
      statusCalls++;
      if (options.slowComplete === 'busy-then-completed' && statusCalls === 1) return route.fulfill({ status: 504, json: { error: 'LOCAL_NODE_TIMEOUT' } });
      return route.fulfill({ json: row });
    }
    if (url.pathname.endsWith('/complete')) {
      if (options.slowComplete) {
        // The node keeps publishing after the relay deadline answers the browser with 504.
        if (options.slowComplete === 'needs-review') { row.state = 'NEEDS_REVIEW'; row.error = 'PUBLICATION_INTERRUPTED'; }
        else { row.state = 'COMPLETED'; row.bytesWritten = row.totalSize; }
        return route.fulfill({ status: 504, json: { error: 'LOCAL_NODE_TIMEOUT' } });
      }
      if (options.connectionLost) return route.abort('connectionreset');
      if (options.lostComplete) return route.fulfill({ status: 500, body: 'Publication outcome unknown' });
      row.state = options.verifying ? 'VERIFYING' : 'COMPLETED'; row.bytesWritten = row.totalSize;
      return route.fulfill({ json: { ...row, sha256: options.wrongProof ? '0'.repeat(64) : row.sha256 } });
    }
    return route.fulfill({ json: row });
  });
  return requests;
}

async function upload(page: Page, contents = 'original bytes') {
  return page.evaluate(async contents => {
    const { uploadManager } = await import('/src/app/lib/upload/UploadManager.ts');
    let completed = false; let error = ''; const statuses: string[] = [];
    await uploadManager.enqueue([new File([contents], 'exact.txt')], 'Common', 'synthetic', location.origin,
      { onComplete: () => { completed = true; }, onError: value => { error = value.message; }, onProgress: (_sent, _total, status) => statuses.push(status) }, { 'X-Node-Id': 'SYNTHETIC' });
    return { completed, error, statuses };
  }, contents);
}

test('production online upload requires exact per-file completion proof', async ({ page }) => {
  await host(page);
  await page.goto(fixture);
  expect(await upload(page)).toMatchObject({ completed: true, error: '' });
  await host(page, { wrongProof: true });
  const failed = await upload(page);
  expect(failed.completed).toBe(false);
  expect(failed.statuses).not.toContain('success');
});

test('production online upload never reports extracting as verified completion', async ({ page }) => {
  await host(page, { verifying: true });
  await page.goto(fixture);
  const result = await upload(page);
  expect(result.completed).toBe(false);
  expect(result.error).toMatch(/unconfirmed|proof|completion/i);
  expect(result.statuses).not.toContain('success');
});

test('ambiguous publication failure cannot trigger automatic destructive resend', async ({ page }) => {
  const requests = await host(page, { lostComplete: true });
  await page.goto(fixture);
  expect((await upload(page)).completed).toBe(false);
  expect(requests.filter(path => path.endsWith('/init'))).toHaveLength(1);
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(1);
});

test('connection loss during publication is recorded as ambiguous and is never retried', async ({ page }) => {
  const requests = await host(page, { connectionLost: true });
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { uploadManager } = await import('/src/app/lib/upload/UploadManager.ts');
    let error = '';
    const statuses: string[] = [];
    await uploadManager.enqueue([new File(['connection loss'], 'lost.txt')], 'Common', 'synthetic', location.origin, {
      onError: value => { error = value.message; },
      onProgress: (_sent, _total, status) => statuses.push(status),
    }, { 'X-Node-Id': 'SYNTHETIC' });
    return { error, statuses };
  });
  expect(result.error).toMatch(/unknown|unconfirmed|inspect/i);
  expect(result.statuses).toContain('ambiguous');
  expect(requests.filter(path => path.endsWith('/init'))).toHaveLength(1);
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(1);
});

test('accepted upload cancellation confirms cleanup and remains cancelled', async ({ page }) => {
  const requests = await host(page);
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { uploadManager } = await import('/src/app/lib/upload/UploadManager.ts');
    const controller = new AbortController();
    let error = '';
    const statuses: string[] = [];
    await uploadManager.enqueue([new File(['cancel me'], 'cancel.txt')], 'Common', 'synthetic', location.origin, {
      signal: controller.signal,
      onProgress: (_sent, _total, status) => {
        statuses.push(status);
        if (status === 'uploading') controller.abort();
      },
      onError: value => { error = value.message; },
    }, { 'X-Node-Id': 'SYNTHETIC' });
    return { error, statuses };
  });
  expect(result.error).toMatch(/cancelled|cleanup/i);
  expect(result.statuses).toContain('cancelled');
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(0);
});

test('download rejects a changed declared length or content hash before exposing a file', async ({ page }) => {
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { readConsoleDownload } = await import('/src/app-v2/lib/consoleFiles.ts');
    const mismatch = new Response(new Blob(['abc']), { status: 200, headers: { 'Content-Length': '4' } });
    const wrongHash = new Response(new Blob(['abc']), { status: 200, headers: {
      'Content-Length': '3', 'X-Content-Sha256': '0'.repeat(64),
    } });
    const errors: string[] = [];
    for (const response of [mismatch, wrongHash]) {
      try { await readConsoleDownload(response, () => {}); errors.push(''); }
      catch (error) { errors.push(String(error)); }
    }
    return errors;
  });
  expect(result[0]).toMatch(/incomplete|size/i);
  expect(result[1]).toMatch(/hash/i);
});

test('shared transfer store enforces scoped lifecycle and ignores stale terminal updates', async ({ page }) => {
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { transferStore } = await import('/src/app-v2/lib/transferStore.ts');
    const scope = { origin: location.origin, nodeId: 'SYNTHETIC', sessionId: 'phase3-session' };
    transferStore.setScope(scope);
    transferStore.create({ id: 'phase3-transfer', name: 'phase3.bin', direction: 'upload', status: 'starting', progress: 0,
      bytesTransferred: 0, totalBytes: 10, timestamp: Date.now(), updatedAt: Date.now(), scope });
    transferStore.update('phase3-transfer', { status: 'active', bytesTransferred: 5, progress: 50 });
    transferStore.update('phase3-transfer', { status: 'verifying', bytesTransferred: 10, progress: 99 });
    transferStore.update('phase3-transfer', { status: 'completed', bytesTransferred: 10, progress: 100, actualHash: 'a'.repeat(64) });
    const staleAccepted = transferStore.update('phase3-transfer', { status: 'failed', error: 'stale' });
    return { record: transferStore.getSnapshot()[0], staleAccepted };
  });
  expect(result.record.status).toBe('completed');
  expect(result.record.progress).toBe(100);
  expect(result.staleAccepted).toBe(false);
});

test('online caller captures the stable v1 upload context before dispatch', async ({ page }) => {
  const requests = await host(page); await page.goto(fixture);
  expect((await upload(page)).completed).toBe(true);
  expect(requests[0]).toBe('/api/uploads/v1/context');
});

test('mismatched initialization cannot dispatch source bytes', async ({ page }) => {
  const requests = await host(page, { wrongInit: true }); await page.goto(fixture);
  expect((await upload(page)).completed).toBe(false);
  expect(requests.filter(path => path.endsWith('/chunk'))).toHaveLength(0);
});

test('mismatched chunk acknowledgement stops before publication and never reports success', async ({ page }) => {
  const requests = await host(page, { wrongAck: true }); await page.goto(fixture);
  const result = await upload(page);
  expect(result.completed).toBe(false); expect(result.statuses).not.toContain('success');
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(0);
});

test('relay upload partitions a 7 MiB source into bounded 5 MiB requests', async ({ page }) => {
  const chunkSizes: number[] = [];
  await host(page, { chunkSizes });
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { uploadManager } = await import('/src/app/lib/upload/UploadManager.ts');
    let completed = false;
    await uploadManager.enqueue([new File([new Uint8Array(7 * 1024 * 1024 + 17)], 'relay-boundary.bin')], 'Common', 'synthetic', location.origin, {
      onComplete: () => { completed = true; },
      onError: error => { throw error; },
    }, { 'X-Node-Id': 'SYNTHETIC' });
    return completed;
  });
  expect(result).toBe(true);
  // Two chunks travel at once, so arrival order is not fixed; every request stays within 5 MiB.
  expect([...chunkSizes].sort((a, b) => b - a)).toEqual([5 * 1024 * 1024, 2 * 1024 * 1024 + 17]);
});

test('browser transport rejects legacy upload paths before opening a stream', async ({ page }) => {
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { isLegacyUploadPath, assertVersionedUploadPath } = await import('/src/app/lib/upload/uploadContract.ts');
    const legacy = ['/api/upload/archive', '/api/upload/archive/chunk', '/api/upload_chunk', '/api/upload_complete', '/api/uploads/init', '/api/uploads/old/status'];
    const errors = legacy.map(path => { try { assertVersionedUploadPath(path); return ''; } catch (error) { return String(error); } });
    return { legacy: legacy.map(isLegacyUploadPath), errors, v1: isLegacyUploadPath('/api/uploads/v1/context') };
  });
  expect(result.legacy).toEqual([true, true, true, true, true, true]);
  expect(result.errors.every(error => error.includes('UPLOAD_CONTRACT_V1_REQUIRED'))).toBe(true);
  expect(result.v1).toBe(false);
});

test('browser relay transport rejects an out-of-order streamed response instead of resolving bytes', async ({ page }) => {
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { RelayTransport } = await import('/src/app/lib/p2p/RelayTransport.ts');
    const listeners = new Map<string, (event: any) => void>();
    const sent: string[] = [];
    const ws: any = {
      readyState: 1,
      bufferedAmount: 0,
      addEventListener: (type: string, callback: (event: any) => void) => listeners.set(type, callback),
      send: (value: string) => sent.push(value),
      close: () => undefined
    };
    const transport = new RelayTransport();
    transport.attach(ws);
    const pending = transport.fetch('/api/file-content?path=Common%2Fstream.bin', { timeout: 2000 });
    await new Promise(resolve => setTimeout(resolve, 0));
    const request = JSON.parse(sent[0]);
    (transport as any).handleMessage(JSON.stringify({
      type: 'stream-response-start', requestId: request.requestId, status: 200,
      headers: { 'Content-Length': '1' }
    }));
    const hex = request.requestId.replaceAll('-', '');
    const id = new Uint8Array(16);
    for (let i = 0; i < id.length; i++) id[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
    const packet = new Uint8Array(22);
    packet.set(id, 0); packet[16] = 0;
    new DataView(packet.buffer).setUint32(17, 1, false); // expected sequence is zero
    packet[21] = 65;
    (transport as any).handleMessage(packet.buffer);
    try {
      await pending;
      return { resolved: true, error: '' };
    } catch (error) {
      return { resolved: false, error: String(error) };
    }
  });
  expect(result.resolved).toBe(false);
  expect(result.error).toMatch(/integrity|size|sequence/i);
});

test('production TAR preserves a long Unicode filename through a PAX path', async ({ page }) => {
  await page.goto(fixture);
  const result = await page.evaluate(async () => {
    const { createTarArchiveStream, filesToArchiveEntries } = await import('/src/app/lib/upload/tarStream.ts');
    const name = 'ü'.repeat(70) + ' space.txt';
    const archive = createTarArchiveStream(filesToArchiveEntries([new File(['exact'], name)]));
    const bytes = new Uint8Array(await new Response(archive.stream).arrayBuffer());
    return { pathPresent: new TextDecoder().decode(bytes).includes(`path=${name}\n`), declared: archive.byteLength, actual: bytes.length };
  });
  expect(result.pathPresent).toBe(true);
  expect(result.declared).toBe(result.actual);
});

test('production TAR rejects short or overlong sources instead of padding or dropping bytes', async ({ page }) => {
  await page.goto(fixture);
  const errors = await page.evaluate(async () => {
    const { createTarArchiveStream } = await import('/src/app/lib/upload/tarStream.ts');
    const errors: string[] = [];
    for (const size of [2, 4]) {
      try {
        const archive = createTarArchiveStream([{ path: 'exact.txt', size, lastModified: 0, stream: () => new Blob(['abc']).stream() }]);
        const reader = archive.stream.getReader();
        while (!(await reader.read()).done) { /* consume the actual production TAR stream */ }
        errors.push('');
      } catch (error) { errors.push(String(error)); }
    }
    return errors;
  });
  expect(errors).toHaveLength(2);
  errors.forEach(error => expect(error).toMatch(/source|size|length|bytes/i));
});

test('a publication that outlives the relay deadline is confirmed from status instead of reported as failed', async ({ page }) => {
  const requests = await host(page, { slowComplete: 'completed' });
  await page.goto(fixture);
  expect(await upload(page)).toMatchObject({ completed: true, error: '' });
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(1);
  expect(requests.filter(path => path.endsWith('/status')).length).toBeGreaterThanOrEqual(1);
});

test('status polling keeps waiting while the phone is still publishing', async ({ page }) => {
  const requests = await host(page, { slowComplete: 'busy-then-completed' });
  await page.goto(fixture);
  expect(await upload(page)).toMatchObject({ completed: true, error: '' });
  expect(requests.filter(path => path.endsWith('/status'))).toHaveLength(2);
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(1);
});

test('a timed-out publication that the phone could not finish stays unconfirmed and is never resent', async ({ page }) => {
  const requests = await host(page, { slowComplete: 'needs-review' });
  await page.goto(fixture);
  const result = await upload(page);
  expect(result.completed).toBe(false);
  expect(result.error).toMatch(/NEEDS_REVIEW/);
  expect(result.error).toMatch(/inspect the destination/i);
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(1);
  expect(requests.filter(path => path.endsWith('/init'))).toHaveLength(1);
});

async function uploadBytes(page: Page, size: number) {
  return page.evaluate(async size => {
    const { uploadManager } = await import('/src/app/lib/upload/UploadManager.ts');
    let completed = false; let error = '';
    await uploadManager.enqueue([new File([new Uint8Array(size)], 'parallel.bin')], 'Common', 'synthetic', location.origin,
      { onComplete: () => { completed = true; }, onError: value => { error = value.message; } }, { 'X-Node-Id': 'SYNTHETIC' });
    return { completed, error };
  }, size);
}

test('uploads keep two chunks in flight and never more', async ({ page }) => {
  const inFlight = { current: 0, max: 0 };
  const chunkSizes: number[] = [];
  const requests = await host(page, { inFlight, chunkSizes });
  await page.goto(fixture);
  expect(await uploadBytes(page, 4 * 5 * 1024 * 1024 + 9)).toEqual({ completed: true, error: '' });
  expect(inFlight.max).toBe(2);
  expect(chunkSizes).toHaveLength(5);
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(1);
});

test('a failing chunk stops the upload before publication and reports that chunk', async ({ page }) => {
  const inFlight = { current: 0, max: 0 };
  const chunkSizes: number[] = [];
  const requests = await host(page, { inFlight, chunkSizes, failChunk: 1 });
  await page.goto(fixture);
  const result = await uploadBytes(page, 4 * 5 * 1024 * 1024 + 9);
  expect(result.completed).toBe(false);
  expect(result.error).toMatch(/1|storage|full|space/i);
  expect(requests.filter(path => path.endsWith('/complete'))).toHaveLength(0);
  // Chunk 1 failed while chunk 0 or 2 was in flight; no further chunks were started after the failure.
  expect(chunkSizes.length).toBeLessThanOrEqual(3);
});
