import { expect, test } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, type UiRepairHost } from './ui-repair-contract';

test.describe('Phase 6 — navigation and surface contracts', () => {
  test('every visible navigation item reaches its own supported or unavailable destination', async ({ page }) => {
    const host: UiRepairHost = await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();

    await page.getByRole('button', { name: 'Dashboard', exact: true }).click();
    await expect(page.getByText(/Quick Access & Recent Pins/i)).toBeVisible();

    const navigation = page.getByRole('navigation');

    await navigation.getByRole('button', { name: 'My Files', exact: true }).click();
    await expect(page.getByText('Storage Root', { exact: true })).toBeVisible();

    for (const surface of ['Shared with Me', 'Recent', 'Favorites', 'Bin / Trash']) {
      await navigation.getByRole('button', { name: new RegExp(surface.replace('/', '\\/'), 'i') }).click();
      await expect(page.getByRole('heading', { name: `${surface} unavailable`, exact: true })).toBeVisible();
      await page.getByRole('button', { name: 'Back to My Files', exact: true }).click();
      await expect(page.getByText('Storage Root', { exact: true })).toBeVisible();
    }

    await navigation.getByRole('button', { name: /Transfers/i }).click();
    await expect(page.getByRole('heading', { name: 'Transfers & Activity', exact: true })).toBeVisible();
    expect(host.unexpected).toEqual([]);
  });
});
