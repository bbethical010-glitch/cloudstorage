import { expect, test } from '@playwright/test';
import {
  installUiRepairHost,
  seedConsoleSession,
  UI_REPAIR_CONSOLE,
  UI_REPAIR_FILE,
} from './ui-repair-contract';

test.describe('Phase 7 — active-component regression and evidence matrix', () => {
  test('invalid entry stays unauthenticated and exposes a recoverable boundary', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await page.goto('/');
    const digits = page.locator('input[inputmode="numeric"]');
    await expect(digits).toHaveCount(6);
    for (let index = 0; index < 6; index++) await digits.nth(index).fill(String(index + 1));
    await page.getByRole('button', { name: /^Connect to phone$/i }).click();
    await expect(page.getByRole('heading', { name: /Connect to Phone|Node Locked|Sign in/i })).toBeVisible();
    await expect(page.getByRole('alert')).toContainText(/code|password|auth|supported|pair/i);
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
    expect(host.requests('/api/files')).toHaveLength(0);
  });

  test('narrow authenticated console remains bounded and keyboard-reachable', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const host = await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).last()).toBeVisible();

    const dimensions = await page.evaluate(() => ({
      viewport: window.innerWidth,
      scrollWidth: document.documentElement.scrollWidth,
    }));
    expect(dimensions.scrollWidth).toBeLessThanOrEqual(dimensions.viewport);

    await page.getByRole('button', { name: 'My Files', exact: true }).focus();
    await page.keyboard.press('Enter');
    await expect(page.getByText('Storage Root', { exact: true })).toBeVisible();
    expect(host.unexpected).toEqual([]);
  });
});
