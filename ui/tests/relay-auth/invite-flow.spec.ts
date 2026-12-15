import { expect, test } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';
const nodeId = 'A'.repeat(64);
const inviteCode = 'I'.repeat(32);
const sessionToken = 'synthetic-session-token';

test('actual app does not redeem a fresh invite until owner credentials are submitted', async ({ page }) => {
  let request: { body: unknown; headers: Record<string, string> } | undefined;
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  await page.route('**/api/auth/redeem-invite*', async route => {
    request = { body: route.request().postDataJSON(), headers: route.request().headers() };
    await route.fulfill({ json: { token: sessionToken, role: 'MANAGER', permissions: ['BROWSE'] } });
  });
  await page.goto(`/#/console/${nodeId}?invite=${inviteCode}&v=1`);
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud', exact: true })).toBeVisible();
  await expect.poll(() => request).toBeUndefined();
  await page.getByRole('textbox', { name: 'Username', exact: true }).fill('owner');
  await page.getByLabel('Password', { exact: true }).fill('owner password');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect.poll(() => request).toBeTruthy();
  expect(request!.headers.authorization).toBeUndefined();
  expect(request!.headers['x-session-token']).toBeUndefined();
  expect(request!.body).toEqual({ inviteCode, displayName: 'Guest', username: 'owner', password: 'owner password' });
});

test('hash invite URLs submit credentials through the POST redemption contract without an unrelated session', async ({ page }) => {
  let request: { body: unknown; headers: Record<string, string> } | undefined;
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  await page.route('**/api/auth/redeem-invite*', async route => {
    request = { body: route.request().postDataJSON(), headers: route.request().headers() };
    await route.fulfill({ json: { token: sessionToken, role: 'VIEWER', permissions: ['BROWSE'], expiresAt: Date.now() + 60_000 } });
  });
  await page.goto(`${fixture}#/console/${nodeId}?invite=${inviteCode}&v=1`);
  await page.evaluate(() => (window as any).mountConsole());

  await expect(page.getByRole('heading', { name: 'Node Locked', exact: true })).toBeVisible();
  await page.getByPlaceholder('Username').fill('owner');
  await page.getByPlaceholder('Password').fill('owner password');
  await page.getByRole('button', { name: 'Unlock Node Bridge' }).click();
  await expect.poll(() => request).toEqual({
    body: { inviteCode, displayName: 'Guest', username: 'owner', password: 'owner password' },
    headers: expect.objectContaining({ 'x-node-id': nodeId, 'content-type': 'application/json' }),
  });
  expect(request!.headers.authorization).toBeUndefined();
  expect(request!.headers['x-session-token']).toBeUndefined();
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBe(sessionToken);
  await expect(page.getByRole('heading', { name: 'Sign In' })).toHaveCount(0);
});

test('malformed hash invite is rejected before a redemption request', async ({ page }) => {
  let calls = 0;
  await page.route('**/api/auth/redeem-invite*', route => { calls++; return route.fulfill({ json: {} }); });
  await page.goto(`${fixture}#/console/${nodeId}?invite=short`);
  await page.evaluate(() => (window as any).mountConsole());
  await expect(page.getByRole('alert')).toContainText('valid 32-character invite code');
  expect(calls).toBe(0);
});
