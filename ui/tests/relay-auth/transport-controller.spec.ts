import { expect, test } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';

test.describe('authoritative browser transport controller', () => {
  test('starts unknown, not relay, and ignores a stale operation after reset', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      let release!: (response: Response) => void;
      const events: string[] = [];
      const controller = new BrowserTransportController({
        httpFetch: () => new Promise<Response>(resolve => { release = resolve; }),
      });
      controller.subscribe(mode => events.push(mode));
      const pending = controller.fetch(`${location.origin}/api/files`);
      controller.reset();
      release(new Response('stale response'));
      await pending;
      return { initialMode: events[0], finalMode: controller.mode, events };
    });

    expect(result).toEqual({ initialMode: 'unknown', finalMode: 'unknown', events: ['unknown'] });
  });

  test('prefers P2P control requests and preserves the authenticated route headers', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      const p2pCalls: any[] = [];
      let relayCalls = 0;
      const p2p = {
        ready: true,
        async fetch(path: string, options: any) {
          p2pCalls.push({ path, options });
          const body = new TextEncoder().encode(JSON.stringify({ source: 'p2p' }));
          return { ok: true, status: 200, headers: { 'Content-Type': 'application/json' }, async arrayBuffer() { return body.buffer; } };
        },
        async downloadFile() { return new Blob(['unused']); },
      };
      const controller = new BrowserTransportController({
        getP2PTransport: () => p2p,
        httpFetch: async () => { relayCalls++; return new Response('relay'); },
      });
      const response = await controller.fetch(`${location.origin}/api/files?nodeId=NODE_A&path=%2F`, {
        headers: { Authorization: 'Bearer session-a', 'X-Session-Token': 'session-a', 'X-Node-Id': 'NODE_A' },
      });
      return { body: await response.json(), p2pCalls, relayCalls };
    });

    expect(result.body).toEqual({ source: 'p2p' });
    expect(result.relayCalls).toBe(0);
    expect(result.p2pCalls[0].path).toBe('/api/files?path=%2F');
    expect(result.p2pCalls[0].options.headers).toMatchObject({
      authorization: 'Bearer session-a',
      'x-session-token': 'session-a',
      'x-node-id': 'NODE_A',
    });
  });

  test('falls back a failed idempotent read to relay HTTP', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      let relayCalls = 0;
      const p2p = {
        ready: true,
        async fetch() { throw new Error('data channel closed'); },
        async downloadFile() { return new Blob(); },
      };
      const controller = new BrowserTransportController({
        getP2PTransport: () => p2p,
        httpFetch: async () => { relayCalls++; return new Response(JSON.stringify({ source: 'relay' }), { status: 200 }); },
      });
      const response = await controller.fetch(`${location.origin}/api/storage`);
      return { body: await response.json(), relayCalls, mode: controller.mode };
    });

    expect(result.body).toEqual({ source: 'relay' });
    expect(result.relayCalls).toBe(1);
    expect(result.mode).toBe('relay');
  });

  test('falls back a P2P transport status failure without falling back a real authorization denial', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      let relayCalls = 0;
      let p2pStatus = 503;
      const p2p = {
        ready: true,
        async fetch() {
          const body = new TextEncoder().encode(JSON.stringify({ error: p2pStatus === 503 ? 'P2P_PROXY_UNAVAILABLE' : 'forbidden' }));
          return { ok: false, status: p2pStatus, headers: { 'Content-Type': 'application/json' }, async arrayBuffer() { return body.buffer; } };
        },
        async downloadFile() { return new Blob(); },
      };
      const controller = new BrowserTransportController({
        getP2PTransport: () => p2p,
        httpFetch: async () => { relayCalls++; return new Response(JSON.stringify({ source: 'relay' }), { status: 200 }); },
      });
      const fallback = await controller.fetch(`${location.origin}/api/files`);
      p2pStatus = 403;
      const denied = await controller.fetch(`${location.origin}/api/files`);
      return { fallback: await fallback.json(), deniedStatus: denied.status, relayCalls };
    });

    expect(result).toEqual({ fallback: { source: 'relay' }, deniedStatus: 403, relayCalls: 1 });
  });

  test('does not retry an ambiguous mutation after P2P send failure', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { AmbiguousMutationError, BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      let relayCalls = 0;
      const p2p = {
        ready: true,
        async fetch() { throw new Error('socket closed after send'); },
        async downloadFile() { return new Blob(); },
      };
      const controller = new BrowserTransportController({
        getP2PTransport: () => p2p,
        httpFetch: async () => { relayCalls++; return new Response('must not retry'); },
      });
      try {
        await controller.fetch(`${location.origin}/api/mkdir`, { method: 'POST', body: 'name=folder' });
        return { error: false, ambiguous: false, relayCalls };
      } catch (error) {
        return { error: true, ambiguous: error instanceof AmbiguousMutationError, relayCalls };
      }
    });

    expect(result).toEqual({ error: true, ambiguous: true, relayCalls: 0 });
  });

  test('uses the chunked P2P download API when direct transport is ready', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      const calls: any[] = [];
      const p2p = {
        ready: true,
        async fetch() { throw new Error('not expected'); },
        async downloadFile(path: string, fileName: string, onProgress: (bytes: number) => void) {
          calls.push({ path, fileName });
          onProgress(4);
          return new Blob(['data'], { type: 'text/plain' });
        },
      };
      const controller = new BrowserTransportController({ getP2PTransport: () => p2p });
      const blob = await controller.downloadFile(`${location.origin}/api/file-content?path=Common%2Fnote.txt&nodeId=NODE_A`, 'note.txt', () => {});
      return { calls, text: await blob.text(), mode: controller.mode };
    });

    expect(result.calls).toEqual([{ path: '/api/file-content?path=Common%2Fnote.txt', fileName: 'note.txt' }]);
    expect(result.text).toBe('data');
    expect(result.mode).toBe('p2p');
  });

  test('falls back to relay HTTP when the chunked P2P download fails', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      const p2p = {
        ready: true,
        async fetch() { throw new Error('not expected'); },
        async downloadFile() { throw new Error('data channel closed'); },
      };
      const controller = new BrowserTransportController({
        getP2PTransport: () => p2p,
        httpFetch: async () => new Response('relay bytes', { status: 200, headers: { 'Content-Type': 'text/plain' } }),
      });
      const blob = await controller.downloadFile(`${location.origin}/api/file-content?path=Common%2Fnote.txt`, 'note.txt', () => {});
      return { text: await blob.text(), mode: controller.mode };
    });

    expect(result).toEqual({ text: 'relay bytes', mode: 'relay' });
  });
});
