import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

/** The Bin against the phone's routes (as NodeBinRoutes answers), and the delete dialog's honesty about it. */
const nav = (page: Page) => page.getByRole('navigation', { name: 'Sections' });
const filesSection = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });
const day = 86_400_000;
const entry = (id: string, name: string, originalPath: string, daysAgo: number, extra: Partial<{ isDirectory: boolean; size: number; deletedBy: string | null }> = {}) => ({
  id: id.repeat(32).slice(0, 32), name, originalPath, isDirectory: false, size: 2_000_000, deletedBy: 'Pat',
  deletedAt: Date.now() - daysAgo * day, expiresAt: Date.now() + (30 - daysAgo) * day, ...extra,
});

test('the Bin lists deleted items with where they were and days left, and puts one back', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.bin = [entry('a', 'holiday.mov', 'Videos/holiday.mov', 2), entry('b', 'Old notes', 'Old notes', 29, { isDirectory: true, size: 0, deletedBy: null })];
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  const list = page.getByRole('list', { name: 'Bin' });
  await expect(list.getByRole('listitem')).toHaveCount(2);
  await expect(list.getByRole('listitem').first()).toContainText('From Videos · 2.0 MB');
  await expect(list.getByRole('listitem').first()).toContainText('by Pat · 28 days left');
  await expect(list.getByRole('listitem').nth(1)).toContainText('From your main folder · Folder');
  await expect(list.getByRole('listitem').nth(1)).toContainText('1 day left');
  await expect(page.getByText('2 items · 2.0 MB of files')).toBeVisible();

  await list.getByRole('button', { name: 'Put back holiday.mov' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Put back holiday.mov in Videos.' })).toBeVisible();
  await expect(list.getByRole('listitem')).toHaveCount(1);
  expect(host.files.some(file => file.path === '/Videos/holiday.mov')).toBe(true);
  expect(host.unexpected).toEqual([]);
});

test('erasing one item and emptying the Bin each ask first, in the page', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.bin = [entry('c', 'a.txt', 'a.txt', 1), entry('d', 'b.txt', 'b.txt', 1), entry('e', 'c.txt', 'c.txt', 1)];
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  const list = page.getByRole('list', { name: 'Bin' });

  await list.getByRole('button', { name: 'Erase a.txt' }).click();
  const erase = page.getByRole('dialog', { name: 'Erase for good?' });
  await expect(erase).toContainText('a.txt will be erased from your drive. This can’t be undone.');
  await erase.getByRole('button', { name: 'Cancel' }).click();
  await expect(list.getByRole('listitem')).toHaveCount(3);
  await list.getByRole('button', { name: 'Erase a.txt' }).click();
  await page.getByRole('dialog', { name: 'Erase for good?' }).getByRole('button', { name: 'Erase', exact: true }).click();
  await expect(list.getByRole('listitem')).toHaveCount(2);

  await page.getByRole('button', { name: 'Empty Bin' }).click();
  const empty = page.getByRole('dialog', { name: 'Empty the Bin?' });
  await expect(empty).toContainText('2 items will be erased');
  await empty.getByRole('button', { name: 'Empty Bin' }).click();
  await expect(page.getByRole('heading', { name: 'The Bin is empty' })).toBeVisible();
  await expect(page.getByRole('status').filter({ hasText: 'Erased 2 items.' })).toBeVisible();
  expect(host.bin).toEqual([]);
});

test('with a Bin, Delete says Move to Bin and the item lands there', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.bin = [];
  host.state.mutationStatus = 200;
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await filesSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  await expect.poll(() => host.requests('/api/bin', 'GET').length).toBeGreaterThan(0);
  await page.getByRole('complementary').filter({ hasText: 'File details' }).getByRole('button', { name: 'Delete', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: /Move 1 item to the Bin/ });
  await expect(dialog).toContainText('You can put them back from the Bin for 30 days.');
  await dialog.getByRole('button', { name: 'Move to Bin' }).click();
  await expect.poll(() => host.bin?.map(item => item.name)).toEqual([UI_REPAIR_FILE]);
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  await expect(page.getByRole('list', { name: 'Bin' }).getByRole('listitem')).toHaveCount(1);
});

test('an older phone app without a Bin: the dialog warns it erases, and the Bin page says to update', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.mutationStatus = 200; // host.bin stays null: no /api/bin, like an 11 Dec build
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await filesSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  await expect.poll(() => host.requests('/api/bin', 'GET').length).toBeGreaterThan(0);
  await page.getByRole('complementary').filter({ hasText: 'File details' }).getByRole('button', { name: 'Delete', exact: true }).click();
  await expect(page.getByRole('dialog', { name: /Delete 1 item/ })).toContainText('This can’t be undone.');
  await expect(page.getByRole('button', { name: 'Delete permanently' })).toBeVisible();
  await page.getByRole('button', { name: 'Close delete dialog' }).click();
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  await expect(page.getByText('Update the Enablit app your cloud runs on to use the Bin.')).toBeVisible();
});

test('a viewer has no Bin and the console never asks the phone for it', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.bin = [entry('f', 'x.txt', 'x.txt', 1)];
  await page.route('**/api/auth/me', route => route.fulfill({ json: { role: 'VIEWER', profileId: 'profile-viewer', displayName: 'alice', permissions: ['BROWSE', 'DOWNLOAD'] } }));
  const binRequests: string[] = [];
  page.on('request', request => { if (new URL(request.url()).pathname.startsWith('/api/bin')) binRequests.push(request.url()); });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(filesSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'No Bin for you' })).toBeVisible();
  expect(binRequests).toEqual([]);
});
