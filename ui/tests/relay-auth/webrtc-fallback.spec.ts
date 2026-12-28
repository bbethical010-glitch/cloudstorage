import { expect, test, type Page, type WebSocketRoute } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';

/**
 * Device run 2026-12-10: after ICE failed and the console fell back to the relay, the same peer
 * connection kept restarting ICE every few seconds for as long as the page was open. The hook must
 * restart ICE once, then close the peer and retry the direct path only a bounded number of times.
 */
async function install(page: Page) {
  await page.clock.install();
  await page.addInitScript(() => {
    const peers: any[] = [];
    (window as any).__peers = peers;
    (window as any).RTCPeerConnection = class {
      connectionState = 'new';
      iceConnectionState = 'new';
      signalingState = 'stable';
      restarts = 0;
      closed = false;
      onconnectionstatechange: (() => void) | null = null;
      oniceconnectionstatechange: (() => void) | null = null;
      onicecandidate: ((event: unknown) => void) | null = null;
      onnegotiationneeded: (() => void) | null = null;
      ondatachannel: ((event: unknown) => void) | null = null;
      constructor() { peers.push(this); }
      channels: any[] = [];
      createDataChannel() {
        const channel: any = { close() {}, readyState: 'connecting', send() {}, addEventListener() {}, removeEventListener() {} };
        this.channels.push(channel);
        return channel;
      }
      restartIce() { this.restarts++; }
      close() { this.closed = true; this.connectionState = 'closed'; }
    };
    /** The direct link of a peer comes up. */
    (window as any).__open = (index: number) => {
      const peer = peers[index];
      peer.connectionState = 'connected';
      peer.iceConnectionState = 'connected';
      peer.oniceconnectionstatechange?.();
      for (const channel of peer.channels) { channel.readyState = 'open'; channel.onopen?.(); }
      peer.iceConnectionState = 'completed';
      peer.oniceconnectionstatechange?.();
    };
    (window as any).__fail = (index: number) => {
      const peer = peers[index];
      peer.iceConnectionState = 'failed';
      peer.oniceconnectionstatechange?.();
      peer.connectionState = 'failed';
      peer.onconnectionstatechange?.();
    };
  });
  await page.route('**/api/turn-credentials', route => route.fulfill({ json: [{ urls: 'stun:fixture.invalid' }] }));
  const sockets: WebSocketRoute[] = [];
  await page.routeWebSocket('**/signal/*', ws => {
    sockets.push(ws);
    ws.send(JSON.stringify({ type: 'status', agentOnline: true }));
    ws.onMessage(() => {});
  });
  await page.goto(fixture);
  await page.waitForFunction(() => 'mountTurn' in window);
  await page.evaluate(() => sessionStorage.setItem('node_session_token', 'test-session'));
  return sockets;
}

const peers = (page: Page) => page.evaluate(() => (window as any).__peers.map((peer: any) => ({ restarts: peer.restarts, closed: peer.closed })));

test('after a fallback the browser stops restarting ICE and retries the direct path only three times', async ({ page }) => {
  await install(page);
  await page.evaluate(() => (window as any).mountTurn('NODE_A'));
  await page.clock.runFor(2_000);
  await expect.poll(async () => (await peers(page)).length).toBe(1);

  // One ICE restart, then fallback after the 5 s grace: the failed peer is closed for good.
  await page.evaluate(() => (window as any).__fail(0));
  await page.clock.runFor(5_000);
  expect(await peers(page)).toEqual([{ restarts: 1, closed: true }]);
  await page.evaluate(() => (window as any).__fail(0)); // a closed peer has no handlers left
  await page.clock.runFor(30_000);
  expect(await peers(page)).toEqual([{ restarts: 1, closed: true }]);

  // Direct retries at 1, 2 and 4 minutes after each fallback.
  for (const [index, delay] of [[1, 60_000], [2, 120_000], [3, 240_000]] as const) {
    await page.clock.runFor(delay - 30_000 * (index === 1 ? 1 : 0) - 2_000);
    expect((await peers(page)).length).toBe(index);
    await page.clock.runFor(3_000);
    await expect.poll(async () => (await peers(page)).length).toBe(index + 1);
    await page.evaluate(i => (window as any).__fail(i), index);
    await page.clock.runFor(5_000);
    expect((await peers(page))[index]).toEqual({ restarts: 1, closed: true });
  }

  // After three retries the console stays on the relay.
  await page.clock.runFor(30 * 60_000);
  expect((await peers(page)).length).toBe(4);

  // A manual reconnect starts a fresh direct attempt.
  await page.getByRole('button', { name: 'Reconnect' }).click();
  await page.clock.runFor(2_000);
  await expect.poll(async () => (await peers(page)).length).toBe(5);
});

test('a lost signalling socket is opened again, and the direct path gets its turn', async ({ page }) => {
  const sockets = await install(page);
  await page.evaluate(() => (window as any).mountTurn('NODE_A'));
  await page.clock.runFor(2_000);
  await expect.poll(async () => (await peers(page)).length).toBe(1);
  await page.evaluate(() => (window as any).__fail(0));
  await page.clock.runFor(5_000); // On the relay now, with the next direct try a minute away.

  await sockets[0].close();
  await expect.poll(async () => { await page.clock.runFor(500); return sockets.length; }).toBe(2);
  await expect.poll(async () => { await page.clock.runFor(500); return (await peers(page)).length; }).toBe(2);

  // Losing the socket over and over is not a reason for endless direct tries, and the waits grow.
  const from = await page.evaluate(() => Date.now());
  for (let lost = 1; lost <= 5; lost++) {
    await sockets[lost].close();
    await expect.poll(async () => { await page.clock.runFor(4_000); return sockets.length; }, { timeout: 15_000 }).toBe(lost + 2);
  }
  expect(await page.evaluate(() => Date.now()) - from).toBeGreaterThan(30_000);
});

test('a working direct link is left alone when the socket goes, and is made again when it ends', async ({ page }) => {
  const sockets = await install(page);
  await page.evaluate(() => (window as any).mountTurn('NODE_A'));
  await page.clock.runFor(2_000);
  await expect.poll(async () => (await peers(page)).length).toBe(1);
  await page.evaluate(() => (window as any).__open(0));

  await sockets[0].close();
  await page.evaluate(() => { window.dispatchEvent(new Event('online')); document.dispatchEvent(new Event('visibilitychange')); });
  await page.clock.runFor(120_000);
  expect(sockets.length).toBe(1);
  expect(await peers(page)).toEqual([{ restarts: 0, closed: false }]);

  await page.evaluate(() => (window as any).__fail(0));
  await page.clock.runFor(5_000);
  await expect.poll(async () => { await page.clock.runFor(500); return sockets.length; }).toBe(2);
  await expect.poll(async () => { await page.clock.runFor(500); return (await peers(page)).length; }).toBe(2);
});

test('when the network is back, the console connects anew at once, also with a socket that still looks open', async ({ page }) => {
  const sockets = await install(page);
  await page.evaluate(() => (window as any).mountTurn('NODE_A'));
  await page.clock.runFor(2_000);
  await expect.poll(async () => (await peers(page)).length).toBe(1);
  await page.evaluate(() => (window as any).__fail(0));
  await page.clock.runFor(5_000);
  await page.evaluate(() => window.dispatchEvent(new Event('online')));
  await expect.poll(() => sockets.length).toBe(2);
  await expect.poll(async () => { await page.clock.runFor(500); return (await peers(page)).length; }).toBe(2);
});
