import { expect, test, type Page, type Route } from '@playwright/test';
import { UI_REPAIR_CONSOLE, UI_REPAIR_FOLDER, installUiRepairHost, seedConsoleSession } from './ui-repair-contract';

/** Many files downloaded at once (owner's log 2026-12-25: 61 asked for together, 29 refused and never asked for again). */

const LIMIT = 32; // STREAM_MAX_DOWNLOADS_PER_PHONE in RelayServer.kt
const MB = 1024 * 1024;
const refuse = (route: Route, status: number, error: string) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ error, metric: 'downloads_per_phone' }) });

async function openWith(page: Page, count: number, answer?: (route: Route, name: string, times: number) => Promise<boolean>, sizes: Record<number, number> = {}) {
  await page.route('https://fonts.googleapis.com/**', route => route.fulfill({ contentType: 'text/css', body: '' }));
  const host = await installUiRepairHost(page);
  host.state.thumbnails = false;
  host.files = host.files.filter(file => file.name === UI_REPAIR_FOLDER);
  for (let i = 1; i <= count; i++) host.files.push({ id: `n${i}`, name: `clip-${i}.bin`, path: `/clip-${i}.bin`, isDirectory: false, size: sizes[i] ?? 4, lastModified: 1_700_000_000_000 + i });
  const seen = { asked: [] as string[], now: 0, most: 0, refused: 0, saved: [] as string[], cancelled: [] as string[] };
  await page.route(url => url.pathname === '/api/file-content' && !url.searchParams.has('thumb'), async route => {
    const query = new URL(route.request().url()).searchParams;
    const name = query.get('path')!.split('/').pop()!;
    if (query.has('cancelled')) {
      expect(await route.request().headerValue('Range')).toBe('bytes=1-1'); // Older apps send this much instead of the file.
      seen.cancelled.push(name);
      return route.fulfill({ json: { cancelled: true } });
    }
    seen.asked.push(name);
    if (seen.now >= LIMIT) { seen.refused++; return refuse(route, 429, 'RELAY_CAPACITY'); }
    seen.most = Math.max(seen.most, ++seen.now);
    try {
      await new Promise(resolve => setTimeout(resolve, 30));
      if (answer && await answer(route, name, seen.asked.filter(one => one === name).length)) return;
      await route.fulfill({ status: 200, contentType: 'application/octet-stream', body: Buffer.from('safe'), headers: { 'Content-Length': '4' } }).catch(() => {});
    } finally { seen.now--; }
  });
  page.on('download', download => { seen.saved.push(download.suggestedFilename()); });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByRole('button', { name: `Folder actions for ${UI_REPAIR_FOLDER}` })).toBeVisible();
  await noDirectLink(page);
  return { host, seen };
}

/** A computer without a direct connection: known at once, instead of every file waiting for it to come. */
const noDirectLink = (page: Page) => page.evaluate(async () => { const { useWebRTCStore } = await import('/src/app/stores/useWebRTCStore.ts'); useWebRTCStore.getState().setConnectionState('fallback'); });

/** Chooses every file, not the folder, and presses Download. */
async function downloadAll(page: Page) {
  await page.keyboard.press('ControlOrMeta+a');
  await page.getByRole('checkbox', { name: new RegExp(UI_REPAIR_FOLDER) }).first().click();
  await page.getByRole('region', { name: 'Selection' }).or(page.getByRole('toolbar')).getByRole('button', { name: 'Download' }).click();
}
const transfers = async (page: Page) => { await page.getByRole('navigation').getByRole('button', { name: /Transfers/ }).click(); };

test('61 files are all saved, a few at a time, and neither the service nor the browser drops one', async ({ page }) => {
  const { seen } = await openWith(page, 61);
  await downloadAll(page);
  await expect(page.getByText('61 items downloaded')).toBeVisible({ timeout: 25_000 });
  expect(seen).toMatchObject({ refused: 0, most: 3 });
  expect(new Set(seen.asked).size).toBe(61);
  await expect.poll(() => new Set(seen.saved).size).toBe(61);
});

test('files downloaded before are left out, changed ones are not, and all can be had again', async ({ page }) => {
  const { host, seen } = await openWith(page, 6);
  await downloadAll(page);
  await expect(page.getByText('6 items downloaded')).toBeVisible();

  // The same six: nothing is asked for without a yes.
  seen.asked = [];
  await page.reload();
  await expect(page.getByText('clip-1.bin').first()).toBeVisible();
  await noDirectLink(page);
  await downloadAll(page);
  await expect(page.getByRole('dialog', { name: 'You already downloaded all 6 files' })).toBeVisible();
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click();
  expect(seen.asked).toEqual([]);

  // One new, one with another size, one with another time.
  host.files.push({ id: 'n7', name: 'clip-7.bin', path: '/clip-7.bin', isDirectory: false, size: 4, lastModified: 1_700_000_000_007 });
  host.files.find(file => file.name === 'clip-2.bin')!.lastModified += 5_000;
  await page.reload();
  await expect(page.getByText('clip-7.bin').first()).toBeVisible();
  await noDirectLink(page);
  await downloadAll(page);
  await expect(page.getByRole('dialog', { name: 'You already downloaded 5 of these 7' })).toBeVisible();
  await page.getByRole('button', { name: 'Download the other 2' }).click();
  await expect(page.getByText('2 items downloaded')).toBeVisible();
  expect(seen.asked.sort()).toEqual(['clip-2.bin', 'clip-7.bin']);

  seen.asked = [];
  await page.reload();
  await expect(page.getByText('clip-7.bin').first()).toBeVisible();
  await noDirectLink(page);
  await downloadAll(page);
  await page.getByRole('button', { name: 'Download again' }).click();
  await expect(page.getByText('7 items downloaded')).toBeVisible();
  expect(seen.asked).toHaveLength(7);
  // No names are kept in the browser.
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toContain('clip-');
});

test('a service with no place free, or a cloud out of reach for a moment, is asked again', async ({ page }) => {
  const { seen } = await openWith(page, 5, async (route, name, times) => {
    if (times > 1) return false;
    if (name === 'clip-1.bin') { await refuse(route, 429, 'RELAY_CAPACITY'); return true; }
    if (name === 'clip-2.bin') { await refuse(route, 404, 'NODE_NOT_FOUND'); return true; }
    if (name === 'clip-3.bin') { await route.abort('connectionreset'); return true; }
    return false;
  });
  await downloadAll(page);
  await expect(page.getByText('5 items downloaded')).toBeVisible();
  expect(seen.asked).toHaveLength(8);
});

test('a file that is refused for good is listed with the reason, and only it is tried again', async ({ page }) => {
  let broken = true;
  const { seen } = await openWith(page, 5, async (route, name) => {
    if (name !== 'clip-4.bin' || !broken) return false;
    await refuse(route, 503, 'DRIVE_UNPLUGGED');
    return true;
  });
  await downloadAll(page);
  await expect(page.getByText('4 of 5 items downloaded')).toBeVisible();
  await page.getByRole('button', { name: 'See which' }).click();
  await expect(page.getByText(/The drive was unplugged or ejected/)).toBeVisible();
  broken = false;
  seen.asked = [];
  await page.getByRole('button', { name: 'Try the failed downloads again' }).click();
  await expect(page.getByRole('heading', { name: /Finished\s*\(5\)/ })).toBeVisible();
  expect(seen.asked).toEqual(['clip-4.bin']);
  await expect(page.getByRole('button', { name: 'Try the failed downloads again' })).toHaveCount(0);
});

test('waiting files show, can be cancelled one by one or together, and are never asked for', async ({ page }) => {
  let open = () => {};
  const gate = new Promise<void>(resolve => { open = resolve; });
  const { seen } = await openWith(page, 12, async () => { await gate; return false; });
  await downloadAll(page);
  await expect.poll(() => seen.asked.length).toBe(3);
  await transfers(page);
  await expect(page.getByText('4 more waiting for their turn')).toBeVisible();
  const row = page.locator('.gs-lift').filter({ hasText: seen.asked.includes('clip-5.bin') ? 'clip-6.bin' : 'clip-5.bin' }).filter({ hasText: 'Waiting' });
  await row.getByRole('button', { name: 'Cancel' }).click();
  await expect(page.getByText('3 more waiting for their turn')).toBeVisible();
  await page.getByRole('button', { name: 'Cancel all downloads' }).click();
  await expect(page.getByRole('heading', { name: /Finished\s*\(12\)/ })).toBeVisible();
  // The device hears it for those it was sending, once each. It knows nothing of the others.
  await expect.poll(() => [...seen.cancelled].sort()).toEqual([...seen.asked].sort());
  open();
  await page.waitForTimeout(500);
  expect(seen.cancelled).toHaveLength(3);
  expect(seen.asked).toHaveLength(3);
  expect(seen.saved).toEqual([]);
});

test('signing out stops the files that were still waiting', async ({ page }) => {
  let open = () => {};
  const gate = new Promise<void>(resolve => { open = resolve; });
  const { seen } = await openWith(page, 8, async () => { await gate; return false; });
  await downloadAll(page);
  await expect.poll(() => seen.asked.length).toBe(3);
  await page.evaluate(() => window.dispatchEvent(new CustomEvent('session-expired')));
  await expect(page.getByText(/sign-in ended/i).first()).toBeVisible();
  open();
  await page.waitForTimeout(500);
  expect(seen.cancelled).toEqual([]); // Nobody cancelled anything.
  expect(seen.asked).toHaveLength(3);
  expect(seen.saved).toEqual([]);
});

test('files too large for the relay come last, and one message says how many are missing', async ({ page }) => {
  const { seen } = await openWith(page, 6, undefined, { 1: 70 * MB, 2: 80 * MB });
  await downloadAll(page);
  await expect(page.getByText('4 of 6 items downloaded')).toBeVisible({ timeout: 25_000 });
  await expect(page.getByText(/2 items didn’t finish/)).toBeVisible();
  expect(seen.asked.sort()).toEqual(['clip-3.bin', 'clip-4.bin', 'clip-5.bin', 'clip-6.bin']);
  await transfers(page);
  await expect(page.getByText(/larger than 64 MB need a direct connection/)).toHaveCount(2);
});
