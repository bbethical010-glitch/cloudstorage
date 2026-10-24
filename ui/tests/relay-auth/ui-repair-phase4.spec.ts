import { expect, test } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

test.describe('Phase 4 — truthful V2 request states', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('file loading renders a neutral skeleton until the host responds', async ({ page }) => {
    const host = await installUiRepairHost(page);
    const releaseFiles = host.holdFiles();
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);

    await expect(page.getByRole('status', { name: 'Loading phone storage' })).toBeVisible();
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
    await expect(page.getByText(/Loading phone storage/i)).toHaveCount(0);
  });

  test('timeout renders an actionable operation-specific recovery state', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.filesStatus = 504;
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);

    await expect(page.getByRole('heading', { name: 'Request timed out', exact: true })).toBeVisible();
    await expect(page.getByRole('alert')).toHaveAttribute('data-request-error-kind', 'timed-out');
    await expect(page.getByRole('button', { name: 'Try again', exact: true })).toBeVisible();
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);
  });
});
