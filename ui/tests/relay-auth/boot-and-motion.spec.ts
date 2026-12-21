import { expect, test } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

/** The Enablit boot screen and the console's screen motion (owner request 2026-12-22). */
const nav = (page: import('@playwright/test').Page) => page.getByRole('navigation', { name: 'Sections' });

test('the boot screen draws "enablit", never blocks a click, and goes away by itself', async ({ page }) => {
  await installUiRepairHost(page);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  const boot = page.getByTestId('boot-screen');
  await expect(boot).toBeVisible();
  await expect(boot).toHaveAttribute('aria-hidden', 'true');
  expect(await boot.evaluate(el => getComputedStyle(el).pointerEvents)).toBe('none');
  // Seven letters (the a is a ring and a stem) and the dot of the i; the strokes are animating.
  await expect(boot.locator('path')).toHaveCount(8);
  expect(await boot.locator('path.gs-wordmark-letter').first().evaluate(el => getComputedStyle(el).animationName)).toContain('gs-wordmark-dash');
  expect(await boot.locator('path.gs-wordmark-ring').evaluate(el => getComputedStyle(el).animationName)).toContain('gs-wordmark-spin');
  await expect(boot).toHaveCount(0, { timeout: 4_000 });
});

test('a click during the boot screen reaches the page and skips it', async ({ page }) => {
  await installUiRepairHost(page);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByTestId('boot-screen')).toBeVisible();
  await nav(page).getByRole('button', { name: 'Recent', exact: true }).click();
  await expect(page.getByRole('list', { name: 'Recent' })).toBeVisible();
  await expect(page.getByTestId('boot-screen')).toHaveCount(0, { timeout: 1_000 });
});

test('with reduced motion the word is still and the boot screen is short', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await installUiRepairHost(page);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  const boot = page.getByTestId('boot-screen');
  await expect(boot).toBeVisible();
  const names = await boot.locator('path').evaluateAll(els => els.map(el => getComputedStyle(el).animationName));
  expect(names.every(name => name === 'none')).toBe(true);
  await expect(boot).toHaveCount(0, { timeout: 1_500 });
});

test('sections and folders rise in when opened; a background refresh does not; reduced motion turns it off', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.uploadMode = 'accept';
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  const screen = page.locator('main > .gs-screen-in');
  await expect(screen).toHaveCount(1);
  expect(await screen.evaluate(el => getComputedStyle(el).animationName)).toBe('gs-screen-in');
  await screen.evaluate(el => { (el as HTMLElement).dataset.marker = 'first'; });

  // A background refresh (after a send) keeps the same screen element: no replay.
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('banner').getByRole('button', { name: /Upload$/ }).click();
  await (await chooser).setFiles({ name: 'quiet.bin', mimeType: 'application/octet-stream', buffer: Buffer.from('quiet') });
  await expect(page.locator('main').getByText('quiet.bin', { exact: true }).first()).toBeVisible();
  await expect(page.locator('main > .gs-screen-in[data-marker="first"]')).toHaveCount(1);

  // Another section is a new screen.
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  await expect(page.locator('main > .gs-screen-in[data-marker="first"]')).toHaveCount(0);
  await expect(page.locator('main > .gs-screen-in')).toHaveCount(1);

  // Panels and dialogs move in too.
  await nav(page).getByRole('button', { name: 'All files', exact: true }).click();
  await page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).last().click();
  const panel = page.getByRole('complementary').filter({ hasText: 'File details' });
  expect(await panel.evaluate(el => getComputedStyle(el).animationName)).toBe('gs-panel-in');

  await page.emulateMedia({ reducedMotion: 'reduce' });
  expect(await panel.evaluate(el => getComputedStyle(el).animationName)).toBe('none');
  expect(await page.locator('main > .gs-screen-in').evaluate(el => getComputedStyle(el).animationName)).toBe('none');
});
