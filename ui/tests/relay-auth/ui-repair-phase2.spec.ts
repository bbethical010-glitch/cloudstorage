import { expect, test, type Page } from '@playwright/test';
import type * as TransportControllerModule from '../../src/app/lib/p2p/TransportController';
import type * as WebRTCStoreModule from '../../src/app/stores/useWebRTCStore';
import type { P2PTransport } from '../../src/app/hooks/p2pTransport';
import {
  installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE,
} from './ui-repair-contract';

// Positive waits only (something must appear). Matches the config's 10 s expect timeout: headless Chrome 158
// on macOS freezes a new page for 4-6 s on its first text layout (measured 2026-12-14, also on untouched HEAD),
// so a 4 s wait failed whenever the freeze overlapped it. Negative windows below keep their own short timeouts.
const uiTimeout = 10_000;

async function holdWebRtcSignal(page: Page) {
  await page.addInitScript(() => {
    const NativeWebSocket = window.WebSocket;
    const attempts: string[] = [];
    const SignalWebSocket = function (this: unknown, url: string | URL, protocols?: string | string[]) {
      if (!String(url).includes('/signal/')) return new NativeWebSocket(String(url), protocols);
      attempts.push(String(url));
      const socket = {
        url: String(url),
        readyState: 0,
        onopen: null as (() => void) | null,
        onmessage: null as ((event: MessageEvent) => void) | null,
        onerror: null as ((event: Event) => void) | null,
        onclose: null as (() => void) | null,
        send() {},
        close() { this.readyState = 3; },
      };
      return socket;
    } as unknown as typeof WebSocket;
    Object.defineProperties(SignalWebSocket, {
      OPEN: { value: NativeWebSocket.OPEN },
      CONNECTING: { value: NativeWebSocket.CONNECTING },
      CLOSING: { value: NativeWebSocket.CLOSING },
      CLOSED: { value: NativeWebSocket.CLOSED },
    });
    Object.defineProperty(window, 'WebSocket', { configurable: true, value: SignalWebSocket });
    Object.defineProperty(window, '__webrtcSignalAttempts', { configurable: true, value: attempts });
  });
}

const attempts = (page: Page) => page.evaluate(() =>
  ((window as unknown as { __webrtcSignalAttempts?: string[] }).__webrtcSignalAttempts || []).length,
);

test.describe('Phase 2 — V2 authoritative WebRTC/controller lifecycle', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('starts connecting without claiming direct before a controller operation completes', async ({ page }) => {
    const host = await installUiRepairHost(page);
    const releaseFiles = host.holdFiles();
    let releaseStorage!: () => void;
    const storageGate = new Promise<void>(resolve => { releaseStorage = resolve; });
    await page.route('**/api/storage', async route => {
      await storageGate;
      await route.fallback();
    });
    await holdWebRtcSignal(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect.poll(() => host.requests('/api/auth/me').length, { timeout: uiTimeout }).toBeGreaterThan(0);
    await expect.poll(() => host.requests('/api/files').length, { timeout: uiTimeout }).toBeGreaterThan(0);
    await expect(page.getByText(/Connecting to your phone/)).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connected directly/)).toHaveCount(0);
    releaseStorage();
    releaseFiles();
  });

  test('maps relay, direct and disconnect states from controller/WebRTC events without HTTP false positives', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await holdWebRtcSignal(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connected through Enablit online/)).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connected directly/)).toHaveCount(0);

    const directResult = await page.evaluate(async () => {
      const transportModulePath = '/src/app/lib/p2p/TransportController.ts';
      const storeModulePath = '/src/app/stores/useWebRTCStore.ts';
      const { browserTransportController } = await import(transportModulePath) as typeof TransportControllerModule;
      const { useWebRTCStore } = await import(storeModulePath) as typeof WebRTCStoreModule;
      const bytes = new TextEncoder().encode('{"source":"p2p"}');
      useWebRTCStore.getState().setTransport({
        ready: true,
        async fetch() {
          return {
            ok: true, status: 200, headers: { 'Content-Type': 'application/json' },
            async arrayBuffer() { return bytes.buffer; },
            async json() { return { source: 'p2p' }; },
            async text() { return '{"source":"p2p"}'; },
            async blob() { return new Blob([bytes]); },
          };
        },
        async downloadFile() { return new Blob(); },
      } as unknown as P2PTransport);
      const response = await browserTransportController.fetch(`${location.origin}/api/status`);
      return { status: response.status, mode: browserTransportController.mode, body: await response.json() };
    });
    expect(directResult).toEqual({ status: 200, mode: 'p2p', body: { source: 'p2p' } });
    await expect(page.getByText(/Connected directly/)).toBeVisible({ timeout: uiTimeout });

    await page.evaluate(() => window.dispatchEvent(new CustomEvent('p2p-connection-change', { detail: { status: 'disconnected' } })));
    await expect(page.getByText(/Your phone is offline/)).toBeVisible({ timeout: uiTimeout });

    await page.route('**/api/transport-offline', route => route.abort());
    const offlineResult = await page.evaluate(async () => {
      const transportModulePath = '/src/app/lib/p2p/TransportController.ts';
      const { browserTransportController } = await import(transportModulePath) as typeof TransportControllerModule;
      browserTransportController.reset();
      try {
        await browserTransportController.fetch(`${location.origin}/api/transport-offline`, { bypassP2P: true });
      } catch {
        // The controller's offline event is the assertion boundary.
      }
      return browserTransportController.mode;
    });
    expect(offlineResult).toBe('offline');
    await expect(page.getByText(/Your phone is offline/)).toBeVisible({ timeout: uiTimeout });
    expect(host.unexpected).toEqual([]);
  });

  test('a working relay stays reported through an aborted request and a failed WebRTC attempt (device D6)', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await holdWebRtcSignal(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connected through Enablit online/)).toBeVisible({ timeout: uiTimeout });

    const mode = await page.evaluate(async () => {
      const transportModulePath = '/src/app/lib/p2p/TransportController.ts';
      const storeModulePath = '/src/app/stores/useWebRTCStore.ts';
      const { browserTransportController } = await import(transportModulePath) as typeof TransportControllerModule;
      const { useWebRTCStore } = await import(storeModulePath) as typeof WebRTCStoreModule;
      // An aborted request says nothing about the host's reachability.
      const aborted = new AbortController(); aborted.abort();
      await browserTransportController.fetch(`${location.origin}/api/files`, { signal: aborted.signal, bypassP2P: true }).catch(() => undefined);
      // The live sequence on the phone: signalling ran, ICE failed, the console fell back to the relay.
      const set = useWebRTCStore.getState().setConnectionState;
      for (const state of ['connecting', 'signaling', 'ice-gathering', 'dc-opening', 'failed', 'fallback'] as const) {
        set(state); await new Promise(resolve => setTimeout(resolve, 20));
      }
      window.dispatchEvent(new CustomEvent('connection-failed'));
      window.dispatchEvent(new CustomEvent('agent-status', { detail: { agentOnline: true } }));
      return browserTransportController.mode;
    });
    expect(mode).toBe('relay');
    await expect(page.getByText(/Connected through Enablit online/)).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connecting to your phone|Couldn’t connect|Your phone is offline/)).toHaveCount(0);
    expect(host.unexpected).toEqual([]);
  });

  test('after the phone agent drops and returns, the console reports the relay again once a request succeeds (device D6)', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await holdWebRtcSignal(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connected through Enablit online/)).toBeVisible({ timeout: uiTimeout });

    // The node restarts while the console stays open: the relay reports the agent offline, then online.
    await page.evaluate(() => window.dispatchEvent(new CustomEvent('agent-status', { detail: { agentOnline: false } })));
    await expect(page.getByText(/Your phone is offline/)).toBeVisible({ timeout: uiTimeout });
    await page.evaluate(() => window.dispatchEvent(new CustomEvent('agent-status', { detail: { agentOnline: true } })));
    // The controller is still in relay mode, so a successful request publishes nothing new; the console
    // must still return to the relay state instead of staying on "Connecting to host".
    await expect(page.getByText(/Connected through Enablit online/)).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connecting to your phone|Your phone is offline/)).toHaveCount(0);
    expect(host.unexpected).toEqual([]);
  });

  test('retry invokes WebRTC reconnect and waits for the real HTTP result', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.filesStatus = 503;
    await holdWebRtcSignal(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByRole('alert')).toContainText(/Could not load|HTTP 503/i, { timeout: uiTimeout });
    const before = await attempts(page);
    expect(before).toBeGreaterThan(0);
    await expect(page.getByText(/Connected directly/)).toHaveCount(0);

    host.state.filesStatus = 200;
    await page.getByRole('button', { name: /Try Again/i }).click();
    await expect.poll(() => attempts(page), { timeout: uiTimeout }).toBeGreaterThan(before);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connected through Enablit online/)).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/Connected directly/)).toHaveCount(0);
  });
});
