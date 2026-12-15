import { expect, test } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, type UiRepairHost } from './ui-repair-contract';

test.describe('Phase 6 — navigation and surface contracts', () => {
  test('every visible navigation item reaches its own supported or unavailable destination', async ({ page }) => {
    const host: UiRepairHost = await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();

    await page.getByRole('button', { name: 'Dashboard', exact: true }).click();
    await expect(page.getByText('Recent files', { exact: true })).toBeVisible();

    const navigation = page.getByRole('navigation');

    await navigation.getByRole('button', { name: 'All files', exact: true }).click();
    await expect(page.getByText('Your files', { exact: true })).toBeVisible();

    // Recent, Favorites and Shared links are real pages now; Bin is the one section still to come.
    for (const surface of ['Recent', 'Favorites', 'Shared links']) {
      await navigation.getByRole('button', { name: surface, exact: true }).click();
      await expect(page.getByRole('heading', { name: surface, exact: true, level: 1 })).toBeVisible();
    }
    await navigation.getByRole('button', { name: 'Bin', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Bin isn’t here yet', exact: true })).toBeVisible();
    await page.getByRole('button', { name: 'Back to all files', exact: true }).click();
    await expect(page.getByText('Your files', { exact: true })).toBeVisible();

    await navigation.getByRole('button', { name: /Transfers/i }).click();
    await expect(page.getByRole('heading', { name: 'Transfers', exact: true })).toBeVisible();
    expect(host.unexpected).toEqual([]);
  });
});
