import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

/** Large folders open at once and fill in; the Transfers page measures speed (owner reports 2026-12-22). */
const fileSection = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });

test('a 1,200-file folder shows its first page at once, draws in steps, and fills in as later pages arrive', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.pageSize = 500;
  for (let i = 0; i < 1_200; i++) {
    host.files.push({ id: `p${i}`, name: `IMG_${String(i).padStart(4, '0')}.jpg`, path: `/IMG_${String(i).padStart(4, '0')}.jpg`,
      isDirectory: false, size: 1_000 + i, lastModified: 1_700_000_000_000 + i });
  }
  // Later pages are slow, as on a phone reading a large folder.
  let release!: () => void;
  const held = new Promise<void>(done => { release = done; });
  await page.route(url => url.pathname === '/api/files' && Number(url.searchParams.get('offset') || 0) > 0, async route => {
    await held; await route.fallback();
  });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);

  // The first page is on screen while the rest is still coming.
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await expect(page.getByRole('status').filter({ hasText: /Loading 500 of 1,202/ })).toBeVisible();
  expect(host.requests('/api/files')[0].url.searchParams.get('limit')).toBe('500');
  // Drawn in steps: not every card at once.
  await expect(fileSection(page).getByRole('button', { name: /^Show more \(\d[\d,]* more files\)$/ })).toBeVisible();
  expect(await fileSection(page).getByText(/^IMG_\d{4}\.jpg$/).count()).toBeLessThanOrEqual(240);

  release();
  await expect(page.getByRole('status').filter({ hasText: /Loading/ })).toHaveCount(0, { timeout: 10_000 });
  await expect(page.getByText('/ 1202 items')).toBeVisible();
  // Scrolling to the end draws more.
  const shown = await fileSection(page).getByText(/^IMG_\d{4}\.jpg$/).count();
  await fileSection(page).getByRole('button', { name: /^Show more/ }).click();
  await expect.poll(() => fileSection(page).getByText(/^IMG_\d{4}\.jpg$/).count()).toBeGreaterThan(shown);
  expect(host.unexpected).toEqual([]);
});

test('speed is the bytes moved over the last seconds, and nothing until there is a second of data', async ({ page }) => {
  await page.goto('/tests/relay-auth/fixture.html');
  const result = await page.evaluate(async () => {
    const { bytesPerSecond, formatSpeed } = await import('/src/app-v2/lib/transferSpeed.ts');
    return {
      steady: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 1000, bytes: 2_000_000 }, { at: 2000, bytes: 4_000_000 }], 2000),
      tooShort: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 400, bytes: 1_000_000 }], 400),
      stalled: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 1000, bytes: 1_000_000 }, { at: 4000, bytes: 1_000_000 }], 4000),
      oldIgnored: bytesPerSecond([{ at: 0, bytes: 0 }, { at: 10_000, bytes: 5_000_000 }, { at: 12_000, bytes: 7_000_000 }], 12_000),
      text: formatSpeed(4_200_000),
    };
  });
  expect(result.steady).toBe(2_000_000);
  expect(result.tooShort).toBeNull();
  expect(result.stalled).toBe(250_000);
  expect(result.oldIgnored).toBe(1_000_000);
  expect(result.text).toBe('4.2 MB/s');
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
  // The sidebar shows it too.
  await expect(page.getByRole('navigation', { name: 'Sections' }).getByRole('button', { name: 'Transfers' })).toContainText(/\/s/);
});
