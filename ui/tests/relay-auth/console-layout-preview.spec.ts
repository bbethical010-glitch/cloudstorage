import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_NODE_ID, type UiRepairHost } from './ui-repair-contract';

/** The resizable, hideable sidebar; one progress bar per batch; no reload flash after a send; file previews. */
const fileSection = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });
const inspector = (page: Page) => page.getByRole('complementary').filter({ hasText: 'File details' });
const sidebar = (page: Page) => page.getByRole('complementary', { name: 'Sidebar' });
const handle = (page: Page) => page.getByRole('separator', { name: 'Resize sidebar' });
const preview = (page: Page) => inspector(page).getByTestId('file-preview');
const ONE_PIXEL_PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==', 'base64');

async function openConsole(page: Page) {
  await page.setViewportSize({ width: 1280, height: 800 });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
}

const width = async (page: Page) => (await sidebar(page).boundingBox())!.width;
const topBarLeft = async (page: Page) => (await page.getByRole('banner').boundingBox())!.x;

test('the sidebar resizes by keyboard and by dragging, hides, and comes back the same after a reload', async ({ page }) => {
  await installUiRepairHost(page);
  await openConsole(page);
  await expect(handle(page)).toHaveAttribute('aria-valuenow', '288');
  await expect.poll(() => width(page)).toBe(288);

  await handle(page).focus();
  await page.keyboard.press('ArrowRight');
  await page.keyboard.press('ArrowRight');
  await expect(handle(page)).toHaveAttribute('aria-valuenow', '320');
  await expect.poll(() => width(page)).toBe(320);
  await expect.poll(() => topBarLeft(page)).toBe(320);

  const box = (await handle(page).boundingBox())!;
  await page.mouse.move(box.x + box.width / 2, 300);
  await page.mouse.down();
  await page.mouse.move(400, 300, { steps: 5 });
  await page.mouse.up();
  await expect(handle(page)).toHaveAttribute('aria-valuenow', '400');
  await expect.poll(() => topBarLeft(page)).toBe(400);
  await page.mouse.move(400, 300);
  await page.mouse.down();
  await page.mouse.move(2000, 300, { steps: 3 });
  await page.mouse.up();
  await expect(handle(page)).toHaveAttribute('aria-valuenow', '480');

  // Dragged far to the left, it hides; it comes back at the width it had before that drag.
  await page.mouse.move(480, 300);
  await page.mouse.down();
  await page.mouse.move(40, 300, { steps: 5 });
  await page.mouse.up();
  await expect(sidebar(page)).toHaveCount(0);
  await expect.poll(() => topBarLeft(page)).toBe(0);

  await page.reload();
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await expect(sidebar(page)).toHaveCount(0);
  await page.getByRole('button', { name: 'Show sidebar' }).click();
  await expect(handle(page)).toHaveAttribute('aria-valuenow', '480');

  await sidebar(page).getByRole('button', { name: 'Hide sidebar' }).click();
  await expect(sidebar(page)).toHaveCount(0);
  await page.getByRole('button', { name: 'Show sidebar' }).click();
  await handle(page).dblclick();
  await expect(handle(page)).toHaveAttribute('aria-valuenow', '288');
  await expect(page.getByRole('button', { name: 'Show sidebar' })).toHaveCount(0);
});

/** Records every label the transfer dock shows, and whether the loading screen ever came back after the first listing. */
async function watchConsole(page: Page) {
  await page.evaluate(() => {
    const seen = { dock: [] as string[], loadingScreen: 0 };
    (window as unknown as { __seen: typeof seen }).__seen = seen;
    new MutationObserver(() => {
      const dock = document.querySelector('button[aria-label$="Open transfers"]')?.getAttribute('aria-label');
      if (dock && seen.dock[seen.dock.length - 1] !== dock) seen.dock.push(dock);
      if (document.querySelector('[aria-label="Loading your files"]')) seen.loadingScreen++;
    }).observe(document.body, { subtree: true, childList: true, attributes: true });
  });
  return () => page.evaluate(() => (window as unknown as { __seen: { dock: string[]; loadingScreen: number } }).__seen);
}

async function slowUploads(page: Page) {
  await page.route(/\/api\/uploads\/v1\/[a-f0-9]{64}\/chunk/, async route => {
    await new Promise(done => setTimeout(done, 350));
    await route.fallback();
  });
}

test('several files sent together show one bar for the whole batch, and the folder never reloads in front of you', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.uploadMode = 'accept';
  await slowUploads(page);
  await openConsole(page);
  await page.locator('#select-all').check();
  await expect(page.getByText('2 Selected')).toBeVisible();
  const seen = await watchConsole(page);

  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('banner').getByRole('button', { name: /Upload$/ }).click();
  await (await chooser).setFiles(['one', 'two', 'three'].map(name => ({ name: `${name}.bin`, mimeType: 'application/octet-stream', buffer: Buffer.alloc(1000, name.length) })));

  const dock = page.getByRole('button', { name: /^Sending 3 files, \d+% done(, [a-z0-9 ]+ left)?\. Open transfers$/ });
  await expect(dock).toBeVisible();
  await expect(dock).toContainText(/[0-2] of 3 done/);
  await expect(dock).toContainText('3.0 KB');
  await expect.poll(() => host.files.filter(file => file.name.endsWith('.bin')).length, { timeout: 15_000 }).toBe(3);
  await expect(dock).toHaveCount(0);
  for (const name of ['one.bin', 'two.bin', 'three.bin']) await expect(fileSection(page).getByText(name, { exact: true })).toBeVisible();

  const { dock: labels, loadingScreen } = await seen();
  expect(labels.length).toBeGreaterThan(0);
  expect(labels.every(label => label.startsWith('Sending 3 files'))).toBe(true);
  const percents = labels.map(label => Number(label.match(/(\d+)% done/)![1]));
  expect(percents).toEqual([...percents].sort((a, b) => a - b));
  expect(loadingScreen).toBe(0);
  // The background refresh kept what was selected.
  await expect(page.getByText('2 Selected')).toBeVisible();
  expect(host.unexpected).toEqual([]);
});

test('the dock summary counts bytes across a whole batch, and between files', async ({ page }) => {
  await page.goto('/');
  const result = await page.evaluate(async () => {
    const { summarizeActiveTransfers } = await import('/src/app-v2/lib/transferStore.ts');
    const scope = { origin: 'o', nodeId: 'n', sessionId: 's', destinationPath: 'x' };
    const record = (id: string, status: string, bytes: number, total: number) => ({ id, name: `${id}.bin`, direction: 'upload',
      status, progress: 0, bytesTransferred: bytes, totalBytes: total, timestamp: 1, updatedAt: 1, scope, batchId: 'b' });
    const batch = (ended: boolean) => [{ id: 'b', direction: 'upload', fileCount: 3, totalBytes: 300, createdAt: 1, ended }];
    return {
      midway: summarizeActiveTransfers([record('a', 'completed', 100, 100), record('c', 'active', 50, 100)] as never, batch(false) as never),
      between: summarizeActiveTransfers([record('a', 'completed', 100, 100), record('c', 'completed', 100, 100)] as never, batch(false) as never),
      failed: summarizeActiveTransfers([record('a', 'failed', 10, 100), record('c', 'active', 0, 100)] as never, batch(false) as never),
      done: summarizeActiveTransfers([record('a', 'completed', 100, 100), record('c', 'completed', 100, 100), record('d', 'completed', 100, 100)] as never, batch(true) as never),
    };
  });
  expect(result.midway).toMatchObject({ fileCount: 3, finishedCount: 1, bytesDone: 150, totalBytes: 300, progress: 50, direction: 'upload' });
  expect(result.midway?.current?.id).toBe('c');
  expect(result.between).toMatchObject({ fileCount: 3, finishedCount: 2, progress: 66 });
  expect(result.between?.current).toBeUndefined();
  expect(result.failed).toMatchObject({ failedCount: 1, finishedCount: 1, bytesDone: 100, progress: 33 });
  expect(result.done).toBeNull();
});

async function showFile(page: Page, host: UiRepairHost, name: string, size: number) {
  host.files.push({ id: name, name, path: `/${name}`, isDirectory: false, size, lastModified: 1_700_000_100_000 });
  await openConsole(page);
  await fileSection(page).getByText(name, { exact: true }).click();
  await expect(inspector(page)).toBeVisible();
}

test('a text file previews as text, and an HTML file is shown as its source, never as a page', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.downloadMode = 'success';
  await page.route(url => url.pathname === '/api/file-content' && url.searchParams.get('path') === '/page.html', route =>
    route.fulfill({ status: 200, contentType: 'text/html', body: '<b>x</b>', headers: { 'Content-Length': '8' } }));
  await showFile(page, host, 'page.html', 8);
  await expect(preview(page).locator('pre')).toHaveText('<b>x</b>');
  await expect(page.locator('iframe')).toHaveCount(0);

  await inspector(page).getByRole('button', { name: 'Close file details' }).click();
  await fileSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  await expect(preview(page).locator('pre')).toHaveText('safe');
  for (const call of host.requests('/api/file-content')) expect(call.headers.authorization).toMatch(/^Bearer /);

  await inspector(page).getByRole('button', { name: 'Open preview full window' }).click();
  const dialog = page.getByRole('dialog', { name: `Preview of ${UI_REPAIR_FILE}` });
  await expect(dialog.locator('pre')).toHaveText('safe');
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  expect(host.unexpected).toEqual([]);
});

test('a picture previews from its bytes with the type its name gives, whatever type the phone sends', async ({ page }) => {
  const host = await installUiRepairHost(page);
  await page.route(url => url.pathname === '/api/file-content' && url.searchParams.get('path') === '/photo.png', route =>
    route.fulfill({ status: 200, contentType: 'text/html', body: ONE_PIXEL_PNG, headers: { 'Content-Length': String(ONE_PIXEL_PNG.length) } }));
  await showFile(page, host, 'photo.png', ONE_PIXEL_PNG.length);
  const img = preview(page).getByRole('img', { name: 'photo.png' });
  await expect(img).toBeVisible();
  await expect.poll(() => img.evaluate(element => (element as HTMLImageElement).naturalWidth)).toBe(1);
  expect(await img.getAttribute('src')).toMatch(/^blob:/);
});

test('a video streams from a short-lived address for that one file, with no sign-in header', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.downloadMode = 'success';
  // The video element's own request: held open (a real phone would stream), and recorded.
  const streamed: Record<string, string>[] = [];
  await page.route(url => url.pathname === '/api/file-content' && url.searchParams.has('token'), route => {
    streamed.push(route.request().headers());
    return new Promise<void>(() => {});
  });
  await showFile(page, host, 'clip.mp4', 900_000_000);
  const video = preview(page).locator('video');
  await expect(video).toHaveCount(1);
  await expect.poll(() => streamed.length).toBeGreaterThan(0);
  expect(streamed[0].authorization).toBeUndefined();
  const src = new URL((await video.getAttribute('src'))!, 'http://x');
  expect(src.pathname).toBe('/api/file-content');
  expect(src.searchParams.get('path')).toBe('/clip.mp4');
  expect(src.searchParams.get('token')).toMatch(/^media-[0-9a-f]{16}$/);
  expect(src.searchParams.get('nodeId')).toBe(UI_REPAIR_NODE_ID);
  const tokenCall = host.requests('/api/media/token')[0];
  expect(tokenCall.url.searchParams.get('path')).toBe('/clip.mp4');
  expect(tokenCall.headers.authorization).toMatch(/^Bearer /);
});

test('a file too big to preview says so, and a refused preview is a quiet note, not an error', async ({ page }) => {
  const host = await installUiRepairHost(page);
  await showFile(page, host, 'manual.pdf', 50_000_000);
  await expect(preview(page)).toContainText('This file is 50.0 MB. Previews here go up to 41.9 MB');
  // The cards ask for its small picture; the file itself is never read.
  expect(host.requests('/api/file-content').filter(call => !call.url.searchParams.has('thumb'))).toHaveLength(0);

  await inspector(page).getByRole('button', { name: 'Close file details' }).click();
  await fileSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  await expect(preview(page).getByRole('status')).toContainText('HTTP 403');
  await expect(page.getByRole('alert')).toHaveCount(0);
});
