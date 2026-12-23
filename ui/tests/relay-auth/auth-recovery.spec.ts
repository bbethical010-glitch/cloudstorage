import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

const invitation = `${UI_REPAIR_CONSOLE}?invite=${'ab'.repeat(16)}&v=1`;
async function login(page: Page) {
  await page.getByRole('textbox', { name: 'Username', exact: true }).fill('Contract owner');
  await page.getByLabel('Password', { exact: true }).fill('fixture-only-password');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
}

test('logout leaves credentials reusable and removes the consumed invite from this tab', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.inviteAllowed = true;
  host.state.loginAllowed = true;
  await page.goto(invitation);
  await login(page);
  await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  await page.getByRole('button', { name: /Sign out/i }).click();
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
  expect(page.url()).not.toContain('invite=');
  await login(page);
  await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  expect(host.requests('/api/auth/redeem-invite', 'POST')).toHaveLength(1);
  expect(host.requests('/api/auth/verify', 'POST')).toHaveLength(1);
});

test('another person with a consumed invitation can explicitly choose ordinary credential login', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.loginAllowed = true;
  await page.route('**/api/auth/redeem-invite', route => route.fulfill({ status: 401, json: { error: 'INVITE_ALREADY_USED' } }));
  await page.goto(invitation);
  await login(page);
  await expect(page.getByRole('alert')).toContainText("Your password hasn't changed");
  expect(host.requests('/api/auth/verify')).toHaveLength(0);
  expect(host.requests('/api/files')).toHaveLength(0);
  // The page asks the cloud again and draws a new form; what is typed into the old one before that is lost.
  const checked = page.waitForResponse('**/api/auth/status*');
  await page.getByRole('button', { name: 'Sign in without the invite' }).click();
  await checked;
  await expect(page).not.toHaveURL(/invite=/);
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
  await login(page);
  await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  expect(host.requests('/api/auth/verify', 'POST')).toHaveLength(1);
});

for (const status of [500, 504]) {
  test(`login HTTP ${status} is reported as host failure and explicit retry works`, async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.loginAllowed = true;
    await page.route('**/api/auth/verify', route => route.fulfill({ status, body: 'upstream unavailable' }));
    await page.goto(UI_REPAIR_CONSOLE);
    await login(page);
    await expect(page.getByRole('alert')).toContainText(status === 500 ? 'Your cloud had a problem.' : "Can't reach your cloud.");
    await expect(page.getByRole('alert')).not.toContainText(/HTTP|Android|relay|Check your name and password/);
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
    expect(host.requests('/api/files')).toHaveLength(0);
    await page.unroute('**/api/auth/verify');
    await login(page);
    await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  });
}

test('a cloud the operator blocked is said to be offline for that reason, never a wrong password', async ({ page }) => {
  await installUiRepairHost(page);
  await page.route('**/api/auth/**', route => route.fulfill({ status: 403, json: { error: 'node_blocked' } }));
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByRole('alert')).toContainText("This cloud can't go online right now.");
  await login(page);
  await expect(page.getByRole('alert')).toContainText("Your password hasn't changed.");
  await expect(page.getByRole('alert')).not.toContainText(/Check your name|HTTP|blocked/);
});

test('validation 504 retains only the candidate and retries validation without spending another invite', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.inviteAllowed = true;
  await page.route('**/api/auth/me', route => route.fulfill({ status: 504, json: { error: 'NODE_UNREACHABLE' } }));
  await page.goto(invitation);
  await login(page);
  await expect(page.getByRole('button', { name: 'Check again' })).toBeVisible();
  expect(host.requests('/api/files')).toHaveLength(0);
  expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).not.toBeNull();
  expect(await page.evaluate(() => sessionStorage.getItem('node_role'))).toBe('VIEWER');
  await page.unroute('**/api/auth/me');
  await page.getByRole('button', { name: 'Check again' }).click();
  await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  expect(host.requests('/api/auth/redeem-invite', 'POST')).toHaveLength(1);
});

test('retrying a candidate after a temporary outage clears it on authoritative revocation', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.inviteAllowed = true;
  await page.route('**/api/auth/me', route => route.fulfill({ status: 503, json: { error: 'NODE_OFFLINE' } }));
  await page.goto(invitation);
  await login(page);
  await expect(page.getByRole('button', { name: 'Check again' })).toBeVisible();
  await page.reload();
  await expect(page.getByRole('button', { name: 'Check again' })).toBeVisible();
  await page.unroute('**/api/auth/me');
  await page.route('**/api/auth/me', route => route.fulfill({ status: 401, json: { error: 'AUTH_FAILED' } }));
  await page.getByRole('button', { name: 'Check again' }).click();
  await expect(page.getByRole('alert')).toContainText("Sign-in didn't work.");
  await expect(page.getByRole('button', { name: 'Check again' })).toHaveCount(0);
  expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
  expect(host.requests('/api/files')).toHaveLength(0);
  expect(host.requests('/api/auth/redeem-invite', 'POST')).toHaveLength(1);
});

test('legacy entry offers explicit host login for an exhausted invitation and reports gateway failure truthfully', async ({ page }) => {
  const nodeId = 'A'.repeat(64);
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  await page.route('**/api/auth/redeem-invite', route => route.fulfill({ status: 401, json: { error: 'INVITE_ALREADY_USED' } }));
  let loginBody: unknown;
  await page.route('**/api/auth/verify', route => {
    loginBody = route.request().postDataJSON();
    return route.fulfill({ status: 504, body: 'upstream timeout' });
  });
  await page.goto(`/tests/relay-auth/fixture.html#/console/${nodeId}?invite=${'ab'.repeat(16)}`);
  await page.evaluate(() => (window as any).mountConsole());
  await page.getByPlaceholder('Username', { exact: true }).fill('owner');
  await page.getByPlaceholder('Password', { exact: true }).fill('synthetic password');
  await page.getByRole('button', { name: 'Unlock Node Bridge' }).click();
  await expect(page.getByRole('alert')).toContainText("Your password hasn't changed");
  await page.getByRole('button', { name: 'Sign in with host credentials' }).click();
  await page.getByPlaceholder('Password', { exact: true }).fill('synthetic password');
  await page.getByRole('button', { name: 'Unlock Node Bridge' }).click();
  await expect(page.getByRole('alert')).toContainText("Can't reach your cloud.");
  expect(loginBody).toEqual({ username: 'owner', password: 'synthetic password' });
  expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
});
