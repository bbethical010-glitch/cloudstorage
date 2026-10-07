import { expect, test, type Page } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';
const node = (id: string) => ({ id, lastSeen: Date.now(), storageUsedBytes: 12, storageTotalBytes: 100, isPublic: false, isOnline: true });

async function load(page: Page) {
  await page.goto(fixture);
  await page.waitForFunction(() => 'mountPanel' in window);
  await page.evaluate(() => {
    sessionStorage.setItem('node_session_token', 'test-session');
    sessionStorage.setItem('node_role', 'OWNER');
  });
}

test('node status sends explicit node and session, renders owner result and role denial', async ({ page }) => {
  let status = 200;
  const requests: Record<string, string>[] = [];
  await page.route('**/api/nodes', route => {
    requests.push(route.request().headers());
    return route.fulfill({ status, json: status === 200 ? { nodes: [node('NODE_A')] } : { error: 'permission_denied' } });
  });
  await load(page);
  await page.evaluate(() => (window as any).mountPanel('NODE_A'));
  await expect(page.getByText('NODE_A', { exact: true })).toBeVisible();
  expect(requests[0]['x-node-id']).toBe('NODE_A');
  expect(requests[0]['x-session-token']).toBe('test-session');
  status = 403;
  await page.getByRole('button', { name: 'Refresh', exact: true }).click();
  await expect(page.getByText('Your role cannot view node status')).toBeVisible();
  await expect(page.getByText('NODE_A', { exact: true })).toHaveCount(0);
  status = 401;
  await page.getByRole('button', { name: 'Refresh', exact: true }).click();
  await expect(page.getByText('Node status requires authentication')).toBeVisible();
  status = 200;
  await page.getByRole('button', { name: 'Refresh', exact: true }).click();
  await expect(page.getByText('NODE_A', { exact: true })).toBeVisible();
});

test('late node response cannot restore private metadata after switching nodes', async ({ page }) => {
  let release!: () => void;
  const held = new Promise<void>(resolve => { release = resolve; });
  let received = false;
  await page.route('**/api/nodes', async route => {
    const id = route.request().headers()['x-node-id'];
    if (id === 'NODE_A') { received = true; await held; }
    await route.fulfill({ json: { nodes: [node(id)] } }).catch(() => {}); // aborted old request is valid cleanup
  });
  await load(page);
  await page.evaluate(() => (window as any).mountPanel('NODE_A'));
  await expect.poll(() => received).toBe(true);
  await page.evaluate(() => (window as any).mountPanel('NODE_B'));
  await expect(page.getByText('NODE_B', { exact: true })).toBeVisible();
  release();
  // Flush completed requests and React updates before asserting absence of the old identity.
  await page.waitForLoadState('networkidle');
  await expect(page.getByText('NODE_A', { exact: true })).toHaveCount(0);
  await expect(page.getByText('NODE_B', { exact: true })).toBeVisible();
});

async function capturePeerConfiguration(page: Page) {
  await page.addInitScript(() => {
    (window as any).peerConfigurations = [];
    // Boundary double: observe what the production hook passes to the browser's WebRTC API.
    // No network traversal or data-channel behavior is claimed by these authorization tests.
    (window as any).RTCPeerConnection = class {
      constructor(config: RTCConfiguration) { (window as any).peerConfigurations.push(config); }
      createDataChannel() { return { close() {}, readyState: 'connecting' }; }
      close() {}
    };
  });
  await page.routeWebSocket('**/signal/*', ws => {
    ws.send(JSON.stringify({ type: 'status', agentOnline: true }));
  });
}

test('TURN denial after node switch cannot reuse previously authorized credentials', async ({ page }) => {
  await capturePeerConfiguration(page);
  const requests: Record<string, string>[] = [];
  await page.route('**/api/turn-credentials', route => {
    const headers = route.request().headers();
    requests.push(headers);
    return route.fulfill(headers['x-node-id'] === 'NODE_A'
      ? { json: [{ urls: 'turn:fixture.invalid', username: 'fixture', credential: 'old-secret' }] }
      : { status: 401, json: { error: 'invalid_session_token' } });
  });
  await load(page);
  await page.evaluate(() => (window as any).mountTurn('NODE_A'));
  await expect.poll(() => page.evaluate(() => (window as any).peerConfigurations.length)).toBe(1);
  expect(await page.evaluate(() => (window as any).peerConfigurations[0].iceServers[0].urls)).toBe('turn:fixture.invalid');
  await page.evaluate(() => (window as any).mountTurn('NODE_B'));
  await expect.poll(() => page.evaluate(() => (window as any).peerConfigurations.length)).toBe(2);
  expect(requests.map(request => request['x-node-id'])).toEqual(['NODE_A', 'NODE_B']);
  expect(requests.every(request => request['x-session-token'] === 'test-session')).toBe(true);
  const next = await page.evaluate(() => (window as any).peerConfigurations[1].iceServers);
  expect(next).toEqual([{ urls: 'stun:stun.l.google.com:19302' }]);
  await page.evaluate(() => sessionStorage.removeItem('node_session_token'));
  await page.getByRole('button', { name: 'Reconnect' }).click();
  await expect.poll(() => page.evaluate(() => (window as any).peerConfigurations.length)).toBe(3);
  expect(requests).toHaveLength(2); // An anonymous attempt never asks for TURN credentials.
  expect(await page.evaluate(() => (window as any).peerConfigurations[2].iceServers))
    .toEqual([{ urls: 'stun:stun.l.google.com:19302' }]);
});

test('delayed TURN response must not authorize a replaced session', async ({ page }) => {
  await capturePeerConfiguration(page);
  let release!: () => void;
  const held = new Promise<void>(resolve => { release = resolve; });
  let received = false;
  await page.route('**/api/turn-credentials', async route => {
    received = true;
    await held;
    await route.fulfill({ json: [{ urls: 'turn:fixture.invalid', username: 'fixture', credential: 'old-secret' }] });
  });
  await load(page);
  await page.evaluate(() => (window as any).mountTurn('NODE_A'));
  await expect.poll(() => received).toBe(true);
  await page.evaluate(() => sessionStorage.setItem('node_session_token', 'replacement-session'));
  release();
  await expect.poll(() => page.evaluate(() => (window as any).peerConfigurations.length)).toBe(1);
  expect(await page.evaluate(() => (window as any).peerConfigurations[0].iceServers))
    .toEqual([{ urls: 'stun:stun.l.google.com:19302' }]);
});
