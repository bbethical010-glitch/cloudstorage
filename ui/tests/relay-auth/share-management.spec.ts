import { test, expect, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_NODE_ID, UI_REPAIR_SESSION } from './ui-repair-contract';

/** One working link as the phone lists it. */
const record = (token: string, passwordProtected: boolean) => ({ token, path: 'Common/report.txt', isDirectory: false, permission: 'READ_ONLY',
  passwordProtected, createdAt: Date.now() - 60_000, expiresAt: Date.now() + 3_600_000, shareUrl: `http://127.0.0.1:4175/#/share/${token}?nodeId=${UI_REPAIR_NODE_ID}&v=1` });

/** The real console on its Shared links page, with a clipboard that keeps or refuses what it is given. */
async function openSharedLinks(page: Page, clipboardWorks: boolean) {
  await page.addInitScript(works => {
    Object.defineProperty(navigator, 'clipboard', { value: { async writeText(text: string) {
      if (!works) throw new Error('clipboard denied');
      (window as any).copiedLink = text;
    } } });
  }, clipboardWorks);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await page.getByRole('navigation').getByRole('button', { name: 'Shared links', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Shared links', level: 1 })).toBeVisible();
}

test('actual app routes anonymous protected shares without requesting owner login', async ({ page }) => {
  const token = 's'.repeat(43);
  const authRequests: string[] = [];
  await page.route('**/api/auth/**', async route => { authRequests.push(route.request().url()); await route.fulfill({ status: 401, json: { error: 'AUTH_FAILED' } }); });
  await page.route(`**/api/share/${token}/files?*`, route => route.fulfill({ status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.goto(`/#/share/${token}?nodeId=${'A'.repeat(64)}&v=1`);
  await expect(page.getByRole('heading', { name: 'Password required', exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).not.toBeVisible();
  expect(authRequests).toEqual([]);
});

test('management copies the complete server node-bound link and revokes the full capability', async ({ page }) => {
  const share = record('S'.repeat(43), true);
  const stops: { path: string; session?: string }[] = [];
  const host = await installUiRepairHost(page);
  await page.route('**/api/shares**', async route => {
    const request = route.request();
    if (request.method() === 'DELETE') {
      stops.push({ path: new URL(request.url()).pathname, session: request.headers()['x-session-token'] ?? request.headers().authorization?.replace(/^Bearer /, '') });
      await route.fulfill({ json: { revoked: true } });
    } else await route.fulfill({ json: { shares: stops.length ? [] : [share] } });
  });
  const dialogs: string[] = [];
  page.on('dialog', async dialog => { dialogs.push(dialog.message()); await dialog.dismiss(); });
  await openSharedLinks(page, true);
  await expect(page.getByText('Needs a password')).toBeVisible();
  await page.getByRole('button', { name: 'Copy link', exact: true }).click();
  await expect(page.getByText('Link copied.', { exact: true })).toBeVisible();
  expect(await page.evaluate(() => (window as any).copiedLink)).toBe(share.shareUrl);
  await page.getByRole('button', { name: 'Stop sharing', exact: true }).click();
  const confirm = page.getByRole('dialog', { name: 'Stop this share link?' });
  await expect(confirm).toBeVisible();
  expect(stops).toEqual([]);
  await confirm.getByRole('button', { name: 'Stop sharing', exact: true }).click();
  await expect(page.getByText('No share links right now.')).toBeVisible();
  expect(stops).toEqual([{ path: `/api/shares/${share.token}`, session: UI_REPAIR_SESSION }]);
  expect(dialogs).toEqual([]);
  expect(host.unexpected).toEqual([]);
});

test('management reports denied list and clipboard failure without claiming empty or copied success', async ({ page }) => {
  let permitted = false;
  const host = await installUiRepairHost(page);
  await page.route('**/api/shares', route => route.fulfill(permitted
    ? { json: { shares: [record('T'.repeat(43), false)] } } : { status: 403, json: { error: 'PERMISSION_DENIED' } }));
  await openSharedLinks(page, false);
  await expect(page.getByRole('alert')).toContainText('Only the owner and managers can see share links.');
  await expect(page.getByText('No share links right now.')).toHaveCount(0);
  permitted = true;
  await page.getByRole('button', { name: 'Try again', exact: true }).click();
  await expect(page.getByText('Common/report.txt', { exact: true })).toBeVisible();
  await expect(page.getByRole('alert')).toHaveCount(0);
  await page.getByRole('button', { name: 'Copy link', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Couldn’t copy the link');
  await expect(page.getByText('Link copied.', { exact: true })).toHaveCount(0);
  expect(host.unexpected).toEqual([]);
});
