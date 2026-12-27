import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_NODE_ID } from './ui-repair-contract';

// Seen 2026-12-24: for one to two minutes after a new relay goes live it doesn't know any cloud, and answers
// 404 NODE_NOT_FOUND. The page took that for the cloud's own answer and said its app was too old.
const unknownCloud = { status: 404, contentType: 'application/json', body: '{"error":"NODE_NOT_FOUND"}' };

async function open(page: Page) {
  await page.clock.install();
  const host = await installUiRepairHost(page);
  host.state.uploadMode = 'accept';
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  return host;
}
const send = (page: Page, count = 1) => page.locator('input[type="file"][multiple]:not([webkitdirectory])')
  .setInputFiles(Array.from({ length: count }, (_, index) => ({ name: `trip ${index}.txt`, mimeType: 'text/plain', buffer: Buffer.from(`file ${index}`) })));

/** Answers the upload's first question with [answer] while it returns one. */
async function answerContext(page: Page, answer: (asked: number) => typeof unknownCloud | null) {
  const asked = { count: 0 };
  await page.route('**/api/uploads/v1/context', route => {
    const given = answer(++asked.count);
    return given ? route.fulfill(given) : route.fallback();
  });
  return asked;
}

test('an upload waits for a cloud that is connecting again, then goes through by itself', async ({ page }) => {
  const host = await open(page);
  const asked = await answerContext(page, count => count <= 3 ? unknownCloud : null);
  await send(page, 5);
  await expect(page.getByText('Waiting for your cloud')).toBeVisible();
  await expect.poll(async () => { await page.clock.runFor(1_000); return host.files.filter(file => file.name.startsWith('trip ')).length; }, { timeout: 20_000 }).toBe(5);
  expect(asked.count).toBe(4);
  // One note for all five files, and no error.
  await expect(page.getByText('older than this page')).toHaveCount(0);
  await expect(page.getByText("Can't reach your cloud")).toHaveCount(0);
  expect(host.unexpected).toEqual([]);
});

test('a cloud that stays away is called offline after two minutes, not too old, and nothing is sent', async ({ page }) => {
  const host = await open(page);
  await answerContext(page, () => unknownCloud);
  await send(page, 4);
  await expect(page.getByText('Waiting for your cloud')).toBeVisible();
  await page.clock.runFor(60_000);
  await expect(page.getByText(/Your cloud went offline/)).toHaveCount(0);
  // The four files wait two minutes together, not two minutes each.
  let waited = 60;
  await expect.poll(async () => { await page.clock.runFor(3_000); waited += 3; return page.getByText(/Your cloud went offline/).count(); }, { timeout: 20_000 }).toBeGreaterThan(0);
  expect(waited).toBeLessThan(150);
  await expect(page.getByText('older than this page')).toHaveCount(0);
  expect(host.requests('/api/uploads/v1/init')).toHaveLength(0);
});

test('an app that really is too old is still told to update, at once', async ({ page }) => {
  await open(page);
  await answerContext(page, () => ({ ...unknownCloud, body: '{"error":"UNKNOWN_API_ROUTE"}' }));
  await send(page);
  await expect(page.getByText(/older than this page/)).toBeVisible();
  await expect(page.getByText('Waiting for your cloud')).toHaveCount(0);
});

test('an upload can be stopped while it waits', async ({ page }) => {
  await open(page);
  await answerContext(page, () => unknownCloud);
  const error = await page.evaluate(async () => {
    const { uploadManager } = await import('/src/app/lib/upload/UploadManager.ts');
    const controller = new AbortController();
    let message = '';
    await uploadManager.enqueue([new File(['x'], 'stop.txt')], '', 'synthetic', location.origin,
      { signal: controller.signal, onWaiting: () => setTimeout(() => controller.abort()), onError: value => { message = value.message; } }, { 'X-Node-Id': 'SYNTHETIC' });
    return message;
  }).catch(String);
  expect(error).toMatch(/^You cancelled this upload\. Nothing was saved\.$/);
});

test('other pages say the cloud can’t be reached, never that the app is old or an item is gone', async ({ page }) => {
  await open(page);
  await page.route(/\/api\/(recent|favorites|bin)(\?|$)/, route => route.fulfill(unknownCloud));
  await page.getByRole('button', { name: /^Recent/ }).first().click();
  await expect(page.getByText(/Can’t reach your cloud right now/)).toBeVisible();
  await expect(page.getByText(/Update the Enablit app/)).toHaveCount(0);
  await page.getByRole('button', { name: /^Bin/ }).first().click();
  await expect(page.getByText(/Your cloud couldn’t load the Bin just now/)).toBeVisible();
  await expect(page.getByText(/isn’t in the Bin any more/)).toHaveCount(0);
});

test('reloading the page while the cloud connects again keeps the sign-in', async ({ page }) => {
  await open(page);
  await page.route('**/api/auth/me', route => route.fulfill(unknownCloud));
  await page.reload();
  await expect(page.getByRole('alert')).toContainText("Can't reach your cloud.");
  await expect(page.getByRole('alert')).toContainText('Open Enablit on it to bring your cloud back.');
  await page.unroute('**/api/auth/me');
  await page.getByRole('button', { name: 'Check again' }).click();
  await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
});

test('a share link that couldn’t be stopped is never called stopped', async ({ page }) => {
  await open(page);
  const token = 'S'.repeat(43), createdAt = Date.now() - 60_000;
  await page.route('**/api/shares**', route => route.request().method() === 'DELETE' ? route.fulfill(unknownCloud)
    : route.fulfill({ json: { shares: [{ token, path: 'trip.txt', isDirectory: false, permission: 'READ_ONLY', passwordProtected: false, createdAt,
      expiresAt: createdAt + 24 * 3_600_000, shareUrl: `${new URL(page.url()).origin}/#/share/${token}?nodeId=${UI_REPAIR_NODE_ID}&v=1` }] } }));
  await page.getByRole('button', { name: /^Shared links/ }).first().click();
  await page.getByRole('button', { name: 'Stop sharing', exact: true }).click();
  await page.getByRole('dialog', { name: 'Stop this share link?' }).getByRole('button', { name: 'Stop sharing', exact: true }).click();
  await expect(page.getByText(/Couldn’t stop that link/)).toBeVisible();
  await expect(page.getByText(/already ran out or was stopped|Link stopped/)).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Stop sharing', exact: true })).toBeVisible();
});
