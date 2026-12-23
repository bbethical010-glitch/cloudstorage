import { expect, test } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

test('a page that breaks while drawing says so and can be loaded again, instead of going blank', async ({ page }) => {
  await installUiRepairHost(page);
  await seedConsoleSession(page);
  // Until the page is loaded again, drawing anything from the phone's file list throws.
  await page.addInitScript((file) => {
    const real = Array.prototype.map;
    window.addEventListener('break-now', () => {
      Array.prototype.map = function (this: { name?: string }[], ...args: Parameters<typeof real>) {
        if (this.some((item) => item?.name === file)) throw new TypeError('synthetic failure');
        return real.apply(this, args);
      } as typeof real;
    });
  }, UI_REPAIR_FILE);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByText(UI_REPAIR_FILE).first()).toBeVisible();
  const recent = page.getByRole('navigation', { name: 'Sections' }).getByRole('button', { name: 'Recent', exact: true });
  await recent.evaluate((button) => { window.dispatchEvent(new Event('break-now')); (button as HTMLElement).click(); });

  await expect(page.getByRole('heading', { name: 'This page stopped working' })).toBeVisible();
  await page.getByRole('button', { name: 'Details for support' }).click();
  await expect(page.getByText('TypeError: synthetic failure')).toBeVisible();
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByText(UI_REPAIR_FILE).first()).toBeVisible();
});
