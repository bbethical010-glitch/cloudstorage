import { expect, test } from '@playwright/test';

// The share page people really get (AppV2), when the 15 minutes after typing the password are over.
const fixture = '/tests/relay-auth/share-page-fixture.html';
const token = 'S'.repeat(43);
const nodeId = 'A'.repeat(64);
const accessToken = 'G'.repeat(43);
const api = `/api/share/${token}`;
const folder = { path: 'Shared/docs', permission: 'READ_ONLY', isDirectory: true, items: [
  { name: 'notes.txt', path: 'Shared/docs/notes.txt', isDirectory: false, size: 12, lastModified: 1 },
] };

test('a download that is running when the unlock ends still finishes', async ({ page }) => {
  await page.clock.install();
  // A body that arrives when the test says so; the first request for it is the only one.
  await page.addInitScript(() => {
    const real = window.fetch;
    window.fetch = (input, init) => {
      if (!String(input instanceof Request ? input.url : input).includes('/download?')) return real(input, init);
      const body = new ReadableStream({
        start(controller) {
          init?.signal?.addEventListener('abort', () => { try { controller.error(new DOMException('Aborted', 'AbortError')); } catch { /* already done */ } });
          (window as any).__finish = () => { controller.enqueue(new Uint8Array(12)); controller.close(); };
        },
      });
      return Promise.resolve(new Response(body, { headers: { 'Content-Length': '12' } }));
    };
  });
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === accessToken
    ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock*`, async route => route.fulfill({ json: { accessToken, expiresAt: await page.evaluate(() => Date.now()) + 60_000 } }));
  await page.goto(`${fixture}#/share/${token}?nodeId=${nodeId}&v=1`);
  await expect.poll(() => page.evaluate(() => 'mountSharePage' in window)).toBe(true);
  await page.evaluate(() => (window as any).mountSharePage());
  await page.getByLabel('Share password').fill('test password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await page.getByRole('link', { name: 'Download notes.txt' }).or(page.getByRole('button', { name: 'Download notes.txt' })).click();
  await expect.poll(() => page.evaluate(() => '__finish' in window)).toBe(true); // waitForFunction stands still with the clock.

  await page.clock.fastForward(61_000);
  await expect(page.getByRole('heading', { name: 'Password required' })).toBeVisible();
  await expect(page.getByRole('alert')).toContainText('still finishes');
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  const saved = page.waitForEvent('download');
  await page.evaluate(() => (window as any).__finish());
  expect((await saved).suggestedFilename()).toBe('notes.txt');
  await expect(page.getByRole('alert')).not.toContainText('still finishes');
});
