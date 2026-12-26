import { expect, test } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

test.describe('Phase 4 — truthful V2 request states', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('file loading renders a neutral skeleton until the host responds', async ({ page }) => {
    const host = await installUiRepairHost(page);
    const releaseFiles = host.holdFiles();
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);

    await expect(page.getByRole('status', { name: 'Loading your files' })).toBeVisible();
    await expect(page.locator('body')).not.toContainText(/Pixel 7 Pro|MB\/s|P2P-8472|Discovered Files/i);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);

    releaseFiles();
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  });

  test('successful empty listing renders empty only after the host confirms zero items', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.files.splice(0);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);

    await expect(page.getByRole('heading', { name: 'No files here yet', exact: true })).toBeVisible();
    await expect(page.getByRole('alert')).toHaveCount(0);
    await expect(page.getByText(/Loading your files/i)).toHaveCount(0);
  });

  test('timeout renders an actionable operation-specific recovery state', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.filesStatus = 504;
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);

    await expect(page.getByRole('heading', { name: 'That took too long', exact: true })).toBeVisible();
    await expect(page.getByRole('alert')).toHaveAttribute('data-request-error-kind', 'timed-out');
    await expect(page.getByRole('button', { name: 'Try again', exact: true })).toBeVisible();
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);
  });

  test('shared listing loading and empty states wait for confirmed public-share responses', async ({ page }) => {
    const token = 'S'.repeat(43);
    const nodeId = 'A'.repeat(64);
    const folder = { path: 'Shared/docs', permission: 'READ_ONLY', isDirectory: true, items: [] };
    let release!: () => void;
    const pending = new Promise<void>(resolve => { release = resolve; });
    await page.route(`**/api/share/${token}/files*`, async route => {
      await pending;
      await route.fulfill({ json: folder });
    });
    await page.goto(`/#/share/${token}?nodeId=${nodeId}&v=1`);

    await expect(page.getByRole('status', { name: 'Loading shared files' })).toBeVisible();
    await expect(page.getByText(/Shared_Photos_2026|Presentation_Final/)).toHaveCount(0);
    release();
    await expect(page.locator('[data-request-status="empty"]')).toContainText('currently empty');
  });

  test('storage failure is visible in the active console instead of silently showing unavailable telemetry', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await page.route('**/api/storage', route => route.fulfill({ status: 503, json: { error: 'STORAGE_UNAVAILABLE' } }));
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
    await expect(page.locator('[data-request-error-kind="storage-disconnected"]')).toBeVisible();
    await expect(page.getByText(/Not measured yet|GB used/i).first()).toBeVisible();
    expect(host.unexpected).toEqual([]);
  });

  test('settings renders explicit loading and failure states instead of implying a successful host read', async ({ page }) => {
    await page.goto('/tests/relay-auth/fixture.html');
    await page.evaluate(() => (window as any).mountV2Settings('loading'));
    await expect(page.getByRole('status')).toContainText('Loading settings');
    await page.evaluate(() => (window as any).mountV2Settings('error'));
    await expect(page.locator('[data-request-error-kind="storage-disconnected"]')).toBeVisible();
    await expect(page.getByText('Storage information is unavailable.', { exact: true })).toBeVisible();
  });

  test('transfer rejection renders a reviewable error and never an empty success claim', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    const chooser = page.waitForEvent('filechooser');
    await page.getByRole('banner').getByRole('button', { name: /Upload$/i }).click();
    await (await chooser).setFiles({ name: 'phase4-rejected.bin', mimeType: 'application/octet-stream', buffer: Buffer.from('rejected') });
    await expect(page.getByRole('alert').filter({ hasText: /upload|failed|denied/i }).first()).toBeVisible();
    await page.getByRole('navigation').getByRole('button', { name: /Transfers/i }).click();
    await expect(page.getByRole('heading', { name: 'Transfers', exact: true })).toBeVisible();
    await expect(page.locator('[data-request-error-kind="permission-denied"]')).toBeVisible();
    // The error stands above the list instead of in its place. It was refused before it began: nothing moves, nothing counts as sent.
    await expect(page.getByText('Nothing moving right now.', { exact: true })).toBeVisible();
    await expect(page.locator('dl > div').filter({ hasText: 'Sent this visit' })).toContainText('Sent this visit0');
    await expect(page.getByText('Completed', { exact: true })).toHaveCount(0);
    expect(host.uploadedBytes()).toHaveLength(0);
  });
});
