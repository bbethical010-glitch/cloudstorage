import { expect, test, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';

declare global {
  interface Window {
    mountS19: (mode: string) => void;
  }
}

export {};

const fixture = '/tests/relay-auth/s19-fixture.html';
const productionFixture = '/tests/relay-auth/fixture.html';

async function mount(page: Page, mode: string) {
  await page.goto(fixture);
  await page.evaluate((selectedMode) => window.mountS19(selectedMode as never), mode);
}

test.describe('S19 focused UI behavior', () => {
  test('production console route mounts the real authenticated file surface', async ({ page }) => {
    const nodeId = 'A'.repeat(64);
    await page.addInitScript(() => sessionStorage.setItem('node_session_token', 's19-production-session'));
    await page.route('**/api/**', async (route) => {
      const pathname = new URL(route.request().url()).pathname;
      if (pathname === '/api/auth/me') {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ role: 'VIEWER', permissions: ['BROWSE', 'DOWNLOAD'] }),
        });
        return;
      }
      if (pathname === '/api/files') {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ files: [{ name: 'production-note.txt', path: '/production-note.txt', isDirectory: false, size: 4, modifiedAt: 1 }], hasMore: false, total: 1 }),
        });
        return;
      }
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({}) });
    });
    await page.goto(`${productionFixture}#/console/${nodeId}`);
    await page.evaluate(() => (window as unknown as { mountConsole: () => void }).mountConsole());
    await page.getByRole('button', { name: /^FIFiles$/ }).click();
    await expect(page.getByText('production-note.txt', { exact: true })).toBeVisible();
    await expect(page.getByTitle('Download')).toBeVisible();
  });

  test('Radix checkbox selection does not bubble into the file row', async ({ page }) => {
    await mount(page, 'files');
    const checkbox = page.getByRole('checkbox', { name: 'Select note.txt' });
    const row = page.getByText('note.txt', { exact: true });

    await checkbox.click();
    await expect(checkbox).toHaveAttribute('data-state', 'checked');
    await expect(page.getByTestId('selected-files')).toHaveText('note');

    await checkbox.click();
    await expect(checkbox).toHaveAttribute('data-state', 'unchecked');
    await expect(page.getByTestId('selected-files')).toHaveText('');

    await row.click();
    await expect(checkbox).toHaveAttribute('data-state', 'checked');
  });

  test('table select-all reports indeterminate, checked and unchecked states', async ({ page }) => {
    await mount(page, 'table');
    const selectAll = page.getByRole('checkbox', { name: 'Select all' });
    const rows = page.getByRole('checkbox', { name: /^Select row / });

    await expect(selectAll).toHaveAttribute('data-state', 'indeterminate');
    await selectAll.click();
    await expect(selectAll).toHaveAttribute('data-state', 'checked');
    await expect(rows).toHaveCount(2);
    await expect(rows.nth(0)).toHaveAttribute('data-state', 'checked');
    await expect(rows.nth(1)).toHaveAttribute('data-state', 'checked');

    await selectAll.click();
    await expect(selectAll).toHaveAttribute('data-state', 'unchecked');
    await expect(rows.nth(0)).toHaveAttribute('data-state', 'unchecked');
  });

  test('an empty table is not reported as fully selected', async ({ page }) => {
    await mount(page, 'empty-table');
    await expect(page.getByRole('checkbox', { name: 'Select all' })).toHaveAttribute('data-state', 'unchecked');
  });

  test('context menu listens to the supplied anchor without replacing its ref', async ({ page }) => {
    await mount(page, 'context-menu');
    const anchor = page.getByRole('button', { name: 'Context anchor' });

    await anchor.click({ button: 'right' });
    await expect(page.getByRole('menu')).toBeVisible();
    await page.getByRole('menuitem', { name: 'Open' }).click();
    await expect(page.getByTestId('context-action')).toHaveText('open');
  });

  test('share link renders a QR code and copies without a blocking alert', async ({ page }) => {
    await page.addInitScript(() => {
      let copied = '';
      Object.defineProperty(navigator, 'clipboard', {
        configurable: true,
        value: { writeText: async (value: string) => { copied = value; } },
      });
      Object.defineProperty(window, '__s19Copied', {
        configurable: true,
        get: () => copied,
      });
    });
    await mount(page, 'share');

    await expect(page.getByTestId('share-qr').locator('svg')).toBeVisible();
    await page.getByRole('button', { name: 'Copy' }).click();
    await expect(page.getByRole('button', { name: 'Copied!' })).toBeVisible();
    expect(await page.evaluate(() => (window as unknown as { __s19Copied: string }).__s19Copied)).toBe('https://example.test/share/abc');
  });

  test('node status consumes the online payload instead of treating every 200 as online', async ({ page }) => {
    await page.route('**/api/node/NODE_STATUS/status', async (route) => {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ online: false }) });
    });
    await mount(page, 'status');
    await expect(page.getByTestId('node-status')).toHaveText('NODE_OFFLINE');
  });

  test('node status maps authorization errors and ignores stale poll responses', async ({ page }) => {
    await page.route('**/api/node/NODE_STATUS/status', async (route) => {
      await route.fulfill({ status: 401, contentType: 'application/json', body: JSON.stringify({ error: 'AUTH_FAILED' }) });
    });
    await mount(page, 'status');
    await expect(page.getByTestId('node-status')).toHaveText('AUTH_FAILED');

    await page.unroute('**/api/node/NODE_STATUS/status');
    await page.reload();
    let requestCount = 0;
    await page.route('**/api/node/NODE_STATUS/status', async (route) => {
      requestCount += 1;
      if (requestCount === 1) {
        await new Promise((resolve) => setTimeout(resolve, 250));
        await route.fulfill({ status: 404, contentType: 'application/json', body: JSON.stringify({ error: 'NODE_OFFLINE' }) });
      } else {
        await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ online: true }) });
      }
    });
    await mount(page, 'status');
    await page.getByRole('button', { name: 'Force status check' }).click();
    await expect(page.getByTestId('node-status')).toHaveText('ONLINE');
    await page.waitForTimeout(300);
    await expect(page.getByTestId('node-status')).toHaveText('ONLINE');
  });

  test('authorized relay downloads preserve bytes, reject failures and clean object URLs', async ({ page }) => {
    const downloads: string[] = [];
    await page.addInitScript(() => {
      const originalRevoke = URL.revokeObjectURL.bind(URL);
      const revoked: string[] = [];
      URL.revokeObjectURL = (value: string) => { revoked.push(value); originalRevoke(value); };
      Object.defineProperty(window, '__s19Revoked', { configurable: true, get: () => revoked });
    });
    await page.route('**/api/file-content**', async (route) => {
      expect(route.request().headers()['x-s19-authorized']).toBe('yes');
      await route.fulfill({ status: 200, contentType: 'application/octet-stream', body: Buffer.from([0, 255, 1, 0]) });
    });
    await page.route('**/api/media/token**', async (route) => {
      expect(route.request().headers()['x-s19-authorized']).toBe('yes');
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ token: 'media-token' }) });
    });
    page.on('download', (download) => downloads.push(download.suggestedFilename()));
    await mount(page, 'download-relay');
    const downloadPromise = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download file' }).click();
    const download = await downloadPromise;
    expect(downloads).toEqual(['note.bin']);
    expect(await readFile((await download.path())!)).toEqual(Buffer.from([0, 255, 1, 0]));
     await expect.poll(() => page.evaluate(() => (window as unknown as { __s19Revoked: string[] }).__s19Revoked.length)).toBe(1);
  });

  test('denied downloads do not navigate or emit a download', async ({ page }) => {
    let requests = 0;
    await page.route('**/api/file-content**', async (route) => {
      requests += 1;
      await route.fulfill({ status: 403, contentType: 'application/json', body: JSON.stringify({ error: 'PATH_NOT_ALLOWED' }) });
    });
    await page.route('**/api/media/token**', async (route) => {
      requests += 1;
      await route.fulfill({ status: 403, contentType: 'application/json', body: JSON.stringify({ error: 'PATH_NOT_ALLOWED' }) });
    });
    await mount(page, 'download-relay');
    let downloaded = false;
    page.on('download', () => { downloaded = true; });
    await page.getByRole('button', { name: 'Download file' }).click();
    await page.waitForTimeout(200);
    expect(requests).toBe(1);
    expect(downloaded).toBe(false);
    expect(page.url()).toContain('s19-fixture.html');
  });

  test('P2P downloads use the transport bytes and reject an empty completion', async ({ page }) => {
    await mount(page, 'download-p2p');
    const downloadPromise = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download file' }).click();
    const download = await downloadPromise;
    expect(await readFile((await download.path())!)).toEqual(Buffer.from([0, 255, 1, 0]));
  });

  test('empty P2P downloads fall back through authorization without navigating', async ({ page }) => {
    await page.route('**/api/media/token**', async (route) => {
      await route.fulfill({ status: 403, contentType: 'application/json', body: JSON.stringify({ error: 'PATH_NOT_ALLOWED' }) });
    });
    await mount(page, 'download-p2p-empty');
    let downloaded = false;
    page.on('download', () => { downloaded = true; });
    await page.getByRole('button', { name: 'Download file' }).click();
    await page.waitForTimeout(200);
    expect(downloaded).toBe(false);
    expect(page.url()).toContain('s19-fixture.html');
  });
});
