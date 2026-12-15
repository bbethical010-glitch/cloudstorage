import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_NODE_ID, UI_REPAIR_SESSION } from './ui-repair-contract';

const permissions = {
  VIEWER: ['BROWSE', 'DOWNLOAD'],
  EDITOR: ['BROWSE', 'DOWNLOAD', 'UPLOAD', 'CREATE_FOLDER'],
  MANAGER: ['BROWSE', 'DOWNLOAD', 'UPLOAD', 'CREATE_FOLDER', 'RENAME', 'DELETE'],
};
const file = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ }).getByText(UI_REPAIR_FILE, { exact: true });

for (const [role, label] of [['VIEWER', 'Viewer'], ['EDITOR', 'Contributor'], ['MANAGER', 'Manager']] as const) {
  test(`${label} uses the authoritative role label and distinct action controls`, async ({ page }) => {
    await installUiRepairHost(page);
    await page.route('**/api/auth/me', route => route.fulfill({ json: {
      role, profileId: `profile-${role}`, displayName: 'alice', permissions: permissions[role],
    } }));
    await seedConsoleSession(page); // deliberately stale OWNER cached role
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByLabel('Your role', { exact: true })).toHaveText(label);
    await expect(page.getByRole('banner').getByRole('button', { name: /Upload$/ })).toHaveCount(role === 'VIEWER' ? 0 : 1);
    await file(page).click();
    const inspector = page.getByRole('complementary').filter({ hasText: 'File Inspector & Metadata' });
    for (const action of ['Rename', 'Delete', 'Share']) {
      await expect(inspector.getByRole('button', { name: action, exact: true })).toHaveCount(role === 'MANAGER' ? 1 : 0);
    }
  });
}

test('new invitation in an authenticated tab cannot inherit Contributor and Manager survives reload', async ({ page }) => {
  const host = await installUiRepairHost(page);
  let role: keyof typeof permissions = 'EDITOR';
  let redemptions = 0;
  await page.route('**/api/auth/me', route => route.fulfill({ json: {
    role, profileId: `profile-${role}`, displayName: 'guest', permissions: permissions[role],
  } }));
  await page.route('**/api/auth/redeem-invite', route => {
    expect(route.request().postDataJSON()).toMatchObject({ inviteCode: 'cd'.repeat(16), username: 'owner' });
    redemptions++;
    role = 'MANAGER';
    return route.fulfill({ json: { token: UI_REPAIR_SESSION } });
  });
  // Seed once; addInitScript would incorrectly restore the old token on every reload.
  await page.goto(UI_REPAIR_CONSOLE);
  await page.evaluate(({ token, node }) => {
    sessionStorage.setItem('node_session_token', token);
    sessionStorage.setItem('node_session_context', JSON.stringify([node, 'ab'.repeat(16)]));
  }, { token: UI_REPAIR_SESSION, node: UI_REPAIR_NODE_ID });
  await page.goto(`${UI_REPAIR_CONSOLE}?invite=${'ab'.repeat(16)}`);
  await expect(page.getByLabel('Your role', { exact: true })).toHaveText('Contributor');
  // Count only after the first tab's own listing has landed; the role label can render before that read,
  // which made the "no new reads" check below race the first tab instead of testing the new one.
  await expect(file(page)).toBeVisible();
  const readsBefore = host.requests('/api/files').length;
  await page.goto(`${UI_REPAIR_CONSOLE}?invite=${'cd'.repeat(16)}`);
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
  await expect(page.getByLabel('Your role', { exact: true })).toHaveCount(0);
  expect(host.requests('/api/files')).toHaveLength(readsBefore);
  expect(redemptions).toBe(0);
  await page.getByRole('textbox', { name: 'Username', exact: true }).fill('owner');
  await page.getByLabel('Password', { exact: true }).fill('synthetic owner password');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByLabel('Your role', { exact: true })).toHaveText('Manager');
  await page.reload();
  await expect(page.getByLabel('Your role', { exact: true })).toHaveText('Manager');
  expect(redemptions).toBe(1);
});
