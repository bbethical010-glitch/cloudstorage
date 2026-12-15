import { test, expect } from '@playwright/test';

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
  const token = 'S'.repeat(43);
  const link = `http://127.0.0.1:4175/#/share/${token}?nodeId=${'A'.repeat(64)}&v=1`;
  const share = { token, shareUrl: link, path: 'Common/report.txt', permission: 'READ_ONLY', passwordProtected: true, expiresAt: Date.now() + 3600000 };
  let revoked = '';
  await page.route('**/api/shares**', async route => {
    if (route.request().method() === 'DELETE') { revoked = new URL(route.request().url()).pathname; await route.fulfill({ json: { revoked: true } }); }
    else await route.fulfill({ json: { shares: revoked ? [] : [share] } });
  });
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'clipboard', { value: { async writeText(text: string) { (window as any).copiedLink = text; } } });
  });
  const alerts: string[] = [];
  page.on('dialog', async dialog => { alerts.push(dialog.message()); await dialog.accept(); });
  await page.goto('/tests/relay-auth/public-share-fixture.html');
  await page.evaluate(() => (window as any).mountShareManagement());
  await expect(page.getByText('Password protected')).toBeVisible();
  await page.getByRole('button', { name: 'Copy Link', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as any).copiedLink)).toBe(link);
  expect(alerts).toContain('Share URL copied to clipboard!');
  await page.getByRole('button', { name: 'Revoke', exact: true }).click();
  await expect.poll(() => revoked).toBe(`/api/shares/${token}`);
  await expect(page.getByText('No active shares')).toBeVisible();
});

test('management reports denied list and clipboard failure without claiming empty or copied success', async ({ page }) => {
  let permitted = false;
  await page.route('**/api/shares', async route => {
    if (!permitted) await route.fulfill({ status: 403, json: { error: 'PERMISSION_DENIED' } });
    else await route.fulfill({ json: { shares: [{ token: 'T'.repeat(43), shareUrl: `http://127.0.0.1/#/share/${'T'.repeat(43)}?nodeId=${'A'.repeat(64)}&v=1`, path: 'Common/a.txt', permission: 'READ_ONLY', expiresAt: Date.now() + 60000 }] } });
  });
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'clipboard', { value: { async writeText() { throw new Error('clipboard denied'); } } });
  });
  let alert = '';
  page.on('dialog', async dialog => { alert = dialog.message(); await dialog.accept(); });
  await page.goto('/tests/relay-auth/public-share-fixture.html');
  await page.evaluate(() => (window as any).mountShareManagement());
  await expect(page.getByRole('alert')).toContainText('HTTP 403');
  await expect(page.getByText('No active shares')).not.toBeVisible();
  permitted = true;
  await page.getByRole('button', { name: 'Retry', exact: true }).click();
  await expect(page.getByRole('alert')).not.toBeVisible();
  await page.getByRole('button', { name: 'Copy Link', exact: true }).click();
  await expect.poll(() => alert).toContain('Copy failed: clipboard denied');
});
