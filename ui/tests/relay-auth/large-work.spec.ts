import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_FOLDER } from './ui-repair-contract';

/**
 * Large folders and many files (device run 2026-12-22): deleting 3 000 files took 86 s and held the page, 51 small files
 * went one after another at 2 s each, a folder put back did not show, and an upload began by saying "0 bytes/s".
 */
const files = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });
const folder = (page: Page) => page.locator('main').getByText(UI_REPAIR_FOLDER, { exact: true });
const nav = (page: Page) => page.getByRole('navigation', { name: 'Sections' });
const working = (page: Page) => page.getByRole('status').filter({ hasText: `Moving ${UI_REPAIR_FOLDER} to the Bin…` });

async function open(page: Page) {
  const host = await installUiRepairHost(page);
  host.bin = [];
  host.state.mutationStatus = 200;
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(files(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  return host;
}

async function deleteFolder(page: Page) {
  await page.getByRole('button', { name: `Folder actions for ${UI_REPAIR_FOLDER}` }).click();
  await page.getByRole('complementary').filter({ hasText: 'File details' }).getByRole('button', { name: 'Delete', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Move to Bin' }).click();
}

for (const mode of ['accepted', 'timed-out', 'older-phone'] as const) {
  test(`a delete that outlasts its request closes the dialog and is followed to its end (${mode})`, async ({ page }) => {
    const host = await open(page);
    host.state.longWork = mode;
    await deleteFolder(page);
    await expect(page.getByRole('dialog')).toHaveCount(0, { timeout: 4_000 });
    await expect(working(page)).toBeVisible();
    await expect(folder(page)).toHaveCount(0);
    // The page works meanwhile, and a refresh does not bring the folder back while it is on its way.
    await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'The Bin is empty' })).toBeVisible();
    await nav(page).getByRole('button', { name: 'All files', exact: true }).click();
    await expect(files(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
    await expect(folder(page)).toHaveCount(0);

    host.finishWork(true);
    await expect(working(page)).toHaveCount(0, { timeout: 10_000 });
    await expect(folder(page)).toHaveCount(0);
    expect(host.requests('/api/delete')).toHaveLength(1);
    await expect(page.getByRole('alert')).toHaveCount(0);
  });
}

test('a long delete that fails says so and shows the folder again', async ({ page }) => {
  const host = await open(page);
  host.state.longWork = 'accepted';
  await deleteFolder(page);
  await expect(working(page)).toBeVisible({ timeout: 4_000 });
  host.finishWork(false);
  await expect(page.getByText(`Your phone couldn’t move ${UI_REPAIR_FOLDER} to the Bin. It is still where it was.`)).toBeVisible({ timeout: 10_000 });
  await expect(folder(page).first()).toBeVisible();
  await expect(working(page)).toHaveCount(0);
});

test('what is put back shows in the open folder without Refresh, also after long work', async ({ page }) => {
  const host = await open(page);
  await deleteFolder(page);
  await expect(folder(page)).toHaveCount(0);
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  await page.getByRole('button', { name: `Put back ${UI_REPAIR_FOLDER}` }).click();
  await expect(page.getByRole('status').filter({ hasText: `Put back ${UI_REPAIR_FOLDER}` })).toBeVisible();
  await nav(page).getByRole('button', { name: 'All files', exact: true }).click();
  await expect(folder(page).first()).toBeVisible();

  await deleteFolder(page);
  await expect(folder(page)).toHaveCount(0);
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  host.state.longWork = 'accepted';
  await page.getByRole('button', { name: `Put back ${UI_REPAIR_FOLDER}` }).click();
  await expect(page.getByText('Your phone is working on this…')).toBeVisible();
  await expect(page.getByRole('button', { name: `Erase ${UI_REPAIR_FOLDER}` })).toBeDisabled();
  await nav(page).getByRole('button', { name: 'All files', exact: true }).click();
  host.finishWork(true);
  await expect(folder(page).first()).toBeVisible({ timeout: 10_000 });
});

test('erasing a large folder does not hold the page', async ({ page }) => {
  const host = await open(page);
  await deleteFolder(page);
  await expect(folder(page)).toHaveCount(0);
  await nav(page).getByRole('button', { name: 'Bin', exact: true }).click();
  host.state.longWork = 'accepted';
  await page.getByRole('button', { name: `Erase ${UI_REPAIR_FOLDER}` }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Erase', exact: true }).click();
  await expect(page.getByRole('dialog')).toHaveCount(0, { timeout: 4_000 });
  await expect(page.getByText('Your phone is working on this…')).toBeVisible();
  host.finishWork(true);
  await expect(page.getByRole('heading', { name: 'The Bin is empty' })).toBeVisible({ timeout: 10_000 });
});

test('many small files go three at a time, ask for the context once, and a busy phone is asked again', async ({ page }) => {
  const host = await open(page);
  host.state.uploadMode = 'accept';
  let inFlight = 0, most = 0, refusals = 0, listings = 0;
  await page.route('**/api/uploads/v1/**', async route => {
    // Twice the phone has no place left; it says so without looking at the request.
    if (route.request().url().endsWith('/complete') && refusals < 2) {
      refusals++;
      return route.fulfill({ status: 503, contentType: 'application/json', body: '{"error":"LOCAL_NODE_BUSY"}' });
    }
    inFlight++; most = Math.max(most, inFlight);
    await new Promise(resolve => setTimeout(resolve, 60));
    inFlight--;
    return route.fallback();
  });
  await page.route('**/api/files?**', route => { listings++; return route.fallback(); });
  await page.locator('input[type="file"][multiple]:not([webkitdirectory])').setInputFiles(Array.from({ length: 24 }, (_, index) => ({
    name: `small ${index}.txt`, mimeType: 'text/plain', buffer: Buffer.from(`file number ${index}`) })));
  await expect.poll(() => host.files.filter(file => file.name.startsWith('small ')).length, { timeout: 20_000 }).toBe(24);
  await expect(files(page).getByText('small 23.txt', { exact: true })).toBeVisible({ timeout: 10_000 });
  expect(refusals).toBe(2);
  expect(most).toBe(3);
  expect(host.requests('/api/uploads/v1/context')).toHaveLength(1);
  expect(host.requests('/api/uploads/v1/init')).toHaveLength(24);
  // Every few seconds, not once a file.
  expect(listings).toBeLessThan(8);
  expect(host.unexpected).toEqual([]);
});

test('a folder opens, and a change goes through once, although the phone has no place free at first', async ({ page }) => {
  const host = await open(page);
  const refused: string[] = [];
  await page.route(/\/api\/(files|delete)\?/, async route => {
    const key = `${route.request().method()} ${new URL(route.request().url()).pathname}`;
    if (refused.filter(item => item === key).length < 2) {
      refused.push(key);
      return route.fulfill({ status: 503, contentType: 'application/json', body: '{"error":"LOCAL_NODE_BUSY"}' });
    }
    return route.fallback();
  });
  await folder(page).first().click();
  await expect(page.getByRole('heading', { name: UI_REPAIR_FOLDER })).toBeVisible();
  await page.getByRole('button', { name: 'Your files' }).first().click();
  await deleteFolder(page);
  await expect(folder(page)).toHaveCount(0);
  await expect(page.getByRole('dialog')).toHaveCount(0);
  expect(refused.sort()).toEqual(['DELETE /api/delete', 'DELETE /api/delete', 'GET /api/files', 'GET /api/files']);
  // The phone acted on one request only: the refused ones never reached it.
  expect(host.requests('/api/delete')).toHaveLength(1);
});

test('the last files show soon even when the folder is slow to list', async ({ page }) => {
  const host = await open(page);
  host.state.uploadMode = 'accept';
  await page.route('**/api/files?**', async route => { await new Promise(resolve => setTimeout(resolve, 1_500)); return route.fallback(); });
  await page.route('**/api/uploads/v1/*/complete', async route => { await new Promise(resolve => setTimeout(resolve, 250)); return route.fallback(); });
  await page.locator('input[type="file"][multiple]:not([webkitdirectory])').setInputFiles(Array.from({ length: 12 }, (_, index) => ({
    name: `late ${index}.txt`, mimeType: 'text/plain', buffer: Buffer.from(`late ${index}`) })));
  await expect.poll(() => host.files.filter(file => file.name.startsWith('late ')).length, { timeout: 15_000 }).toBe(12);
  // Two listings at most: the one under way and the last one. Three times the listing's length is not waited out.
  await expect(files(page).getByText('late 11.txt', { exact: true })).toBeVisible({ timeout: 4_500 });
});

test('a file of several parts goes alone, and its speed is not called 0 before the first part arrives', async ({ page }) => {
  const host = await open(page);
  host.state.uploadMode = 'accept';
  let release!: () => void;
  const firstPart = new Promise<void>(resolve => { release = resolve; });
  const during: string[] = [];
  await page.route('**/api/uploads/v1/**', async route => {
    const url = route.request().url();
    if (url.includes('/chunk')) await firstPart;
    if (url.endsWith('/init')) during.push(JSON.parse(route.request().postData() || '{}').filename);
    return route.fallback();
  });
  await page.locator('input[type="file"][multiple]:not([webkitdirectory])').setInputFiles([
    { name: 'large.bin', mimeType: 'application/octet-stream', buffer: Buffer.alloc(6 * 1024 * 1024, 7) },
    { name: 'after.txt', mimeType: 'text/plain', buffer: Buffer.from('after') },
  ]);
  await nav(page).getByRole('button', { name: /^Transfers/ }).click();
  await expect(page.getByText('Measuring…')).toBeVisible();
  await expect(page.getByText('Nothing moving right now.')).toHaveCount(0);
  await expect(page.getByText(/^(large\.bin|after\.txt)$/).first()).toBeVisible();
  // Long enough for the old "0 bytes/s" (shown after one second) to have appeared.
  await page.waitForTimeout(2_500);
  await expect(page.getByText('0 bytes/s')).toHaveCount(0);
  const early = [...during];
  release();
  await expect.poll(() => host.files.some(file => file.name === 'large.bin') && host.files.some(file => file.name === 'after.txt'), { timeout: 15_000 }).toBe(true);
  // Whichever was read first goes first, and the other waits for it.
  expect(early).toHaveLength(1);
});

test('a folder the phone cannot read is said to be unreadable, never empty', async ({ page }) => {
  const host = await open(page);
  host.state.filesStatus = 503;
  host.state.filesError = 'STORAGE_NOT_ANSWERING';
  await page.reload();
  const alert = page.getByRole('alert').filter({ hasText: "Can't show this folder right now" });
  await expect(alert).toContainText("That doesn't mean the folder is empty");
  await expect(alert).toHaveAttribute('data-request-error-kind', 'storage-disconnected');
  await expect(page.getByText(/HTTP 503|STORAGE_NOT_ANSWERING|This folder is empty/)).toHaveCount(0);
  host.state.filesStatus = 200;
  await alert.getByRole('button', { name: 'Try again' }).click();
  await expect(files(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await expect(alert).toHaveCount(0);
});

test('a drive pulled out of the computer is said to be unplugged, and its files come back with it', async ({ page }) => {
  const host = await open(page);
  host.state.filesStatus = 503;
  host.state.filesError = 'DRIVE_UNPLUGGED';
  await page.reload();
  const alert = page.getByRole('alert').filter({ hasText: "The drive isn't plugged in" });
  await expect(alert).toContainText('Plug it back in, then try again.');
  await expect(alert).toHaveAttribute('data-request-error-kind', 'storage-disconnected');
  await expect(page.getByText(/HTTP 503|DRIVE_UNPLUGGED|This folder is empty/)).toHaveCount(0);
  host.state.filesStatus = 200;
  await alert.getByRole('button', { name: 'Try again' }).click();
  await expect(files(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await expect(alert).toHaveCount(0);
});

test('a delete on a drive that was pulled out says nothing was deleted', async ({ page }) => {
  const host = await open(page);
  host.state.mutationStatus = 503;
  host.state.mutationError = 'DRIVE_UNPLUGGED';
  await deleteFolder(page);
  await expect(page.getByText(/Plug it back in, then try again\. Nothing was deleted\./).first()).toBeVisible({ timeout: 10_000 });
  await expect(folder(page).first()).toBeVisible();
});

test('a delete the phone cannot check says nothing was deleted and keeps the folder', async ({ page }) => {
  const host = await open(page);
  host.state.mutationStatus = 503;
  host.state.mutationError = 'STORAGE_NOT_ANSWERING';
  await deleteFolder(page);
  await expect(page.getByText('Your phone’s storage isn’t answering, so nothing was deleted. Try again in a moment.').first()).toBeVisible({ timeout: 10_000 });
  await expect(working(page)).toHaveCount(0);
  await expect(folder(page).first()).toBeVisible();
});
