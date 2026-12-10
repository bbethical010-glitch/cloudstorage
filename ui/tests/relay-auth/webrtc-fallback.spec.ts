import { expect, test, type Page } from '@playwright/test';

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
      createDataChannel() { return { close() {}, readyState: 'connecting', send() {} }; }
      restartIce() { this.restarts++; }
      close() { this.closed = true; this.connectionState = 'closed'; }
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
  await page.routeWebSocket('**/signal/*', ws => {
    ws.send(JSON.stringify({ type: 'status', agentOnline: true }));
    ws.onMessage(() => {});
  });
  await page.goto(fixture);
  await page.waitForFunction(() => 'mountTurn' in window);
  await page.evaluate(() => sessionStorage.setItem('node_session_token', 'test-session'));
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
