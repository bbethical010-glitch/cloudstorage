import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_FOLDER, type UiRepairHost } from './ui-repair-contract';

/** Large folders open at once and fill in; the Transfers page measures speed (owner reports 2026-12-22). */
const fileSection = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });

/** [count] photos in the main folder, sorted by name after the two items the folder always has (docs, the file). */
function addPhotos(host: UiRepairHost, count: number) {
  for (let i = 0; i < count; i++) {
    const name = `IMG_${String(i).padStart(4, '0')}.jpg`;
    host.files.push({ id: `p${i}`, name, path: `/${name}`, isDirectory: false, size: 1_000 + i, lastModified: 1_700_000_000_000 + i });
  }
}
const photos = (page: Page) => fileSection(page).getByText(/^IMG_\d{4}\.jpg$/);
const topPager = (page: Page) => page.getByRole('navigation', { name: 'Pages', exact: true });
const bottomPager = (page: Page) => page.getByRole('navigation', { name: 'Pages, below the files' });
const status = (page: Page, text: RegExp) => page.getByRole('status').filter({ hasText: text });
/** The parts of the list after the first are held back until the returned function is called, as on a slow phone. */
async function holdRestOfList(page: Page) {
  let release!: () => void;
  const held = new Promise<void>(done => { release = done; });
  await page.route(url => url.pathname === '/api/files' && Number(url.searchParams.get('offset') || 0) > 0, async route => { await held; await route.fallback(); });
  return release;
}

test('a 1,200-file folder shows 100 at a time, with every page offered before the whole list is here', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.pageSize = 500;
  addPhotos(host, 1_200);
  const release = await holdRestOfList(page);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);

  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await expect(status(page, /Loading the list, 41%/)).toBeVisible();
  // The true number of items, not how many names have arrived.
  await expect(page.getByText('1,202 items')).toBeVisible();
  await expect(topPager(page)).toContainText('1–100 of 1,202');
  await expect(bottomPager(page).getByRole('button', { name: 'Page 13' })).toBeVisible();
  expect(await photos(page).count()).toBeLessThanOrEqual(100);

  // Ticking something and turning pages does not wait for the rest of the list.
  await fileSection(page).getByRole('checkbox', { name: 'Select IMG_0003.jpg' }).click();
  await topPager(page).getByRole('button', { name: 'Next page' }).click();
  await expect(topPager(page)).toContainText('101–200 of 1,202');
  await expect(photos(page)).toHaveCount(100);
  await expect(photos(page).first()).toHaveText('IMG_0098.jpg');
  await expect(page.getByRole('button', { name: 'New folder' })).toBeVisible();
  // A page that has not arrived says so, and fills in when it does.
  await bottomPager(page).getByRole('button', { name: 'Page 13' }).click();
  await expect(status(page, /Getting this page from your cloud/)).toBeVisible();
  release();
  await expect(photos(page)).toHaveText(['IMG_1198.jpg', 'IMG_1199.jpg']);
  await expect(status(page, /Loading|Getting/)).toHaveCount(0);
  await expect(topPager(page)).toContainText('1,201–1,202 of 1,202');
  await expect(topPager(page).getByRole('button', { name: 'Next page' })).toBeDisabled();
  await expect(page.getByText('1 Item Selected')).toBeVisible();
  expect(host.unexpected).toEqual([]);
});

test('the tick box picks this page; the whole folder takes a second step', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.pageSize = 500;
  addPhotos(host, 600);
  const release = await holdRestOfList(page);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await topPager(page).getByRole('button', { name: 'Next page' }).click();
  await page.getByLabel('Select this page').check();
  await expect(page.getByText('100 Items Selected')).toBeVisible();
  // Not offered while part of the list is missing: "all" would leave files out.
  const all = page.getByRole('button', { name: 'Select all 602 in this folder' });
  await expect(all).toHaveCount(0);
  release();
  await all.click();
  await expect(page.getByText('602 Items Selected')).toBeVisible();
  await expect(status(page, /All 602 items are selected/)).toBeVisible();
  // Clearing the box clears only this page.
  await page.getByLabel('Select this page').uncheck();
  await expect(page.getByText('502 Items Selected')).toBeVisible();
});

test('search and other folders start at their first page; Refresh keeps the page', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.pageSize = 500;
  addPhotos(host, 450);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await bottomPager(page).getByRole('button', { name: 'Page 5' }).click();
  await expect(topPager(page)).toContainText('401–452 of 452');
  await page.getByRole('button', { name: 'Refresh this folder' }).click();
  await expect(topPager(page)).toContainText('401–452 of 452');

  // Search looks through every page, not only the one on screen.
  await page.getByRole('searchbox').fill('IMG_00');
  await expect(photos(page).first()).toHaveText('IMG_0000.jpg');
  await expect(photos(page)).toHaveCount(100);
  await expect(topPager(page)).toHaveCount(0);
  await page.getByRole('searchbox').fill('');
  await expect(topPager(page)).toContainText('1–100 of 452');

  // Fewer files than the page asked for: the last page there is.
  await bottomPager(page).getByRole('button', { name: 'Page 5' }).click();
  host.files.splice(host.files.length - 100, 100);
  await page.getByRole('button', { name: 'Refresh this folder' }).click();
  await expect(topPager(page)).toContainText('301–352 of 352');
});

test('a refresh that fails while the list is still arriving never passes the first part off as the whole folder', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.pageSize = 500;
  host.state.uploadMode = 'accept';
  addPhotos(host, 1_200);
  // The first load waits for ever; refreshes are refused until the phone answers again.
  let later = 0;
  let refuse = true;
  await page.route(url => url.pathname === '/api/files' && Number(url.searchParams.get('offset') || 0) > 0, async route => {
    later++;
    if (later === 1) return;
    if (refuse) return route.fulfill({ status: 500, contentType: 'application/json', body: '{}' });
    await route.fallback();
  });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(topPager(page)).toContainText('of 1,202');
  await page.getByLabel('Select this page').check();
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('banner').getByRole('button', { name: /Upload$/ }).click();
  await (await chooser).setFiles({ name: 'zz.bin', mimeType: 'application/octet-stream', buffer: Buffer.alloc(1000, 7) });
  // The upload is over and every refresh it caused has failed; what follows is the page asking again by itself.
  await expect.poll(() => later, { timeout: 15_000 }).toBeGreaterThanOrEqual(4);
  await expect(page.getByText('1,202 items')).toBeVisible();
  await expect(status(page, /Loading the list/)).toBeVisible();
  await expect(page.getByRole('button', { name: /^Select all \d/ })).toHaveCount(0);
  // Only a whole list makes the folder complete.
  refuse = false;
  await expect(page.getByText('1,203 items')).toBeVisible({ timeout: 20_000 });
  await expect(status(page, /Loading the list/)).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Select all 1,203 in this folder' })).toBeVisible();
  await expect(page.getByText('100 Items Selected')).toBeVisible();
});

test('leaving a large folder stops loading its list', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.pageSize = 500;
  addPhotos(host, 2_400);
  const release = await holdRestOfList(page);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(status(page, /Loading the list/)).toBeVisible();
  await page.getByText(UI_REPAIR_FOLDER, { exact: true }).first().click();
  await expect(page.getByRole('heading', { level: 1, name: UI_REPAIR_FOLDER })).toBeVisible();
  release();
  await page.waitForTimeout(500);
  const asked = host.requests('/api/files').map(entry => entry.url.searchParams).filter(query => query.get('path') === '/').map(query => query.get('offset'));
  expect(asked).toEqual(['0', '500']);
});

test('page numbers and page cuts', async ({ page }) => {
  await page.goto('/tests/relay-auth/fixture.html');
  const result = await page.evaluate(async () => {
    const { cutPage, pageNumbers } = await import('/src/app-v2/lib/filePages.ts');
    const make = (n: number, isDirectory: boolean) => Array.from({ length: n }, (_, i) => ({ id: `${isDirectory}${i}`, name: String(i), path: String(i), isDirectory, size: 0, lastModified: 0 }));
    const cut = (folders: number, files: number, total: number, wanted: number) => {
      const p = cutPage(make(folders, true), make(files, false), total, wanted, 10);
      return [p.page, p.pages, p.folders.length, p.files.map(f => f.name).join(), p.from, p.to, p.waiting];
    };
    return { first: pageNumbers(1, 30), middle: pageNumbers(4, 30), last: pageNumbers(30, 30), few: pageNumbers(2, 3),
      mixed: cut(12, 5, 0, 2), beyond: cut(0, 5, 0, 9), empty: cut(0, 0, 0, 1), arriving: cut(0, 5, 40, 3), partly: cut(0, 15, 40, 2) };
  });
  expect(result).toEqual({ first: [1, 2, null, 30], middle: [1, 2, 3, 4, 5, null, 30], last: [1, null, 29, 30], few: [1, 2, 3],
    mixed: [2, 2, 2, '0,1,2,3,4', 11, 17, false], beyond: [1, 1, 0, '0,1,2,3,4', 1, 5, false], empty: [1, 1, 0, '', 0, 0, false],
    arriving: [3, 4, 0, '', 21, 30, true], partly: [2, 4, 0, '10,11,12,13,14', 11, 20, true] });
});

test('speed is the bytes moved over the last seconds, and nothing until there is a second of data', async ({ page }) => {
  await page.goto('/tests/relay-auth/fixture.html');
  const result = await page.evaluate(async () => {
    const { bytesPerSecond, formatSpeed } = await import('/src/app-v2/lib/transferSpeed.ts');
    return {
      steady: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 1000, bytes: 2_000_000 }, { at: 2000, bytes: 4_000_000 }], 2000),
      tooShort: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 400, bytes: 1_000_000 }], 400),
      stalled: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 1000, bytes: 1_000_000 }, { at: 4000, bytes: 1_000_000 }], 4000),
      // Parts arriving often: only the last seconds count, not the slow start.
      oldIgnored: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 10_000, bytes: 1_000 }, ...[1, 2, 3, 4].map(n => ({ at: 10_000 + n * 1000, bytes: 1_000 + n * 1_000_000 }))], 14_000),
      // As seen on a phone at 6 Mbit/s: 5 MB parts landing in pairs, 12 s apart. Looked at every second, as the page does.
      slowPairs: Array.from({ length: 28 }, (_, i) => 15_000 + i * 1000).map(now => bytesPerSecond(
        [[0, 0], [14_500, 5], [16_500, 10], [28_500, 15], [30_000, 20]].filter(([at]) => at <= now).map(([at, mb]) => ({ at, bytes: mb * 1_000_000 })), now)),
      verySlow: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 40_000, bytes: 5_000_000 }], 50_000),
      stalledLong: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 1_000, bytes: 1_000_000 }], 200_000),
      text: formatSpeed(4_200_000),
    };
  });
  expect(result.steady).toBe(2_000_000);
  expect(result.tooShort).toBeNull();
  expect(result.stalled).toBe(250_000);
  expect(result.oldIgnored).toBe(1_000_000);
  for (const speed of result.slowPairs) { expect(speed).toBeGreaterThan(300_000); expect(speed).toBeLessThan(750_000); }
  expect(result.verySlow).toBe(100_000);
  expect(result.stalledLong).toBe(5_000);
  expect(result.text).toBe('4.2 MB/s');
});

test('time left: in words people say, steady, and only when it is known', async ({ page }) => {
  await page.goto('/tests/relay-auth/fixture.html');
  const result = await page.evaluate(async () => {
    const { formatTimeLeft, TimeLeft } = await import('/src/app-v2/lib/transferSpeed.ts');
    /** What is shown, second by second, while [arrivals] come in: only where the words change. */
    const shown = (arrivals: number[][], total: number, until: number) => {
      const left = new TimeLeft(0, 0); const words: string[] = [];
      for (let now = 0, next = 0; now <= until; now += 500) {
        while (next < arrivals.length && arrivals[next][0] * 1000 <= now) { left.arrived(arrivals[next][0] * 1000, arrivals[next][1] * 1e6); next++; }
        const text = left.text(now, total * 1e6 - (arrivals[next - 1]?.[1] ?? 0) * 1e6) ?? '-';
        if (text !== words[words.length - 1]) words.push(text);
      }
      return words;
    };
    // An upload and a download over the relay as they went on a phone (2026-12-26): when, in seconds, and how many MB.
    const upload = [16, 17.5, 27, 29, 38, 39, 46, 51, 56, 60, 63, 68, 70, 73, 77, 81, 83, 87, 90].map((at, i) => [at, (i + 1) * 5.24]);
    const download = [[5, 0.06], [6, 0.6], [7, 1.3], [8, 2.5], [9, 4.4], [10, 6.9], [11, 8.8], [12, 10.7], [13, 12.6], [14, 14.5], [16, 17.6], [18, 20], [20, 24], [22, 28], [26, 35], [30, 43], [34, 52], [38, 62]];
    return {
      words: [10, 50, 170, 7_200, 400_000].map(seconds => formatTimeLeft(seconds, 1)),
      unknown: [formatTimeLeft(100, 0), formatTimeLeft(100, null), formatTimeLeft(0, 5)].map(text => text ?? null),
      steady: shown(Array.from({ length: 20 }, (_, i) => [i + 1, i + 1]), 190, 20_000),
      upload: shown(upload, 104.8, 90_000),
      download: shown(download, 62.9, 38_000),
      slower: shown(Array.from({ length: 80 }, (_, i) => [i + 1, i < 40 ? (i + 1) * 2 : 80 + (i - 39) * 0.5]), 200, 80_000),
      // Parts of 5 MB landing 12 s apart, looked at every second: about 12 s for each 5 MB that is left.
      slowParts: shown([[12, 5], [24, 10], [36, 15]], 115, 47_000),
      stalled: shown([[4, 4], [8, 8]], 100, 60_000),
    };
  });
  expect(result.words).toEqual(['Less than a minute left', 'About a minute left', 'About 3 minutes left', 'About 2 hours left', 'More than 2 days left']);
  expect(result.unknown).toEqual([null, null, null]);
  expect(result.steady).toEqual(['-', 'About 4 minutes left', 'About 3 minutes left']);
  // Never back and forth, and no hours at the start.
  const minutes = (words: string[]) => words.filter(text => text !== '-').map(text => text.startsWith('Less') ? 0 : text.includes('a minute') ? 1 : Number(text.match(/About (\d+) minutes/)![1]));
  for (const words of [result.upload, result.download, result.slowParts]) {
    expect(minutes(words)).toEqual([...minutes(words)].sort((a, b) => b - a));
    expect(minutes(words)[0]).toBeLessThanOrEqual(6);
    expect(words.length).toBeLessThanOrEqual(6);
  }
  expect(result.upload[result.upload.length - 1]).toBe('Less than a minute left');
  // A line that really gets slower says so.
  expect(Math.max(...minutes(result.slower).slice(2))).toBeGreaterThan(2);
  expect(result.stalled).toEqual(['-', 'About 2 minutes left', '-']);
});

test('the Transfers page shows the measured speed while a file is sent', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.uploadMode = 'accept';
  await page.route(/\/api\/uploads\/v1\/[a-f0-9]{64}\/chunk/, async route => {
    await new Promise(done => setTimeout(done, 900));
    await route.fallback();
  });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await page.getByRole('navigation').getByRole('button', { name: /Transfers/ }).click();
  await expect(page.getByText('Not measured yet')).toBeVisible();

  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('banner').getByRole('button', { name: /Upload$/ }).click();
  await (await chooser).setFiles({ name: 'big.bin', mimeType: 'application/octet-stream', buffer: Buffer.alloc(40 * 1024 * 1024, 7) });

  const speed = page.locator('dt', { hasText: 'Speed' }).locator('xpath=following-sibling::dd[1]');
  await expect(speed).toHaveText(/^\d+(\.\d)? (bytes|KB|MB|GB)\/s$/, { timeout: 15_000 });
  await expect(page.getByText('Not measured yet')).toHaveCount(0);
  // How long it still takes: for all of it, for the file, and in the box in the corner.
  const left = /(Less than a minute|About a minute|About \d+ minutes) left/;
  await expect(page.locator('dt', { hasText: 'Speed' }).locator('xpath=following-sibling::dd[2]')).toHaveText(left);
  await expect(page.locator('section').filter({ hasText: 'Moving now' }).getByText(/ of 41\.9 MB · /)).toHaveText(left);
  await expect(page.getByRole('button', { name: /% done, (less than a|about).* left\. Open transfers$/ })).toContainText(left);
  // The sidebar shows it too.
  await expect(page.getByRole('navigation', { name: 'Sections' }).getByRole('button', { name: 'Transfers' })).toContainText(/\/s/);
});
