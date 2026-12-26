import { createHash } from 'node:crypto';
import { expect, test, type Page, type Route } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

/**
 * Stopping an upload, on the page and on the phone, through the whole console. Both failed on a phone (2026-12-26): the
 * page ended its own request to take the parts back, and a Stop on the phone was told as a name that is taken.
 */
const PART = 5 * 1024 * 1024;
const FILE = { name: 'film.bin', mimeType: 'application/octet-stream', buffer: Buffer.alloc(4 * PART, 7) };

/** Like VerifiedUploadStore: one upload for each fingerprint, which stays what it became. */
async function phone(page: Page, options: { part?: (route: Route, id: string) => Promise<boolean>; cancel?: number; interrupted?: 'file absent' | 'file there' } = {}) {
  const host = await installUiRepairHost(page);
  const rows = new Map<string, Record<string, unknown> & { state: string }>();
  const asked: string[] = [];
  await page.route(/\/api\/uploads\/v1\/(init|[a-f0-9]{64})/, async route => {
    const request = route.request();
    const [, id = '', what = ''] = new URL(request.url()).pathname.match(/\/v1\/([^/]+)\/?(\w*)$/) ?? [];
    asked.push(`${request.method()} ${what || (id === 'init' ? 'init' : 'upload')}`);
    if (id === 'init') {
      const body = request.postDataJSON();
      const own = createHash('sha256').update(body.fingerprint).digest('hex');
      if (options.interrupted && rows.size === 0) rows.set(own, { ...body, uploadId: own, path: body.filename, state: 'NEEDS_REVIEW' });
      else if (options.interrupted === 'file there' && !rows.has(own)) return route.fulfill({ status: 409, json: { error: 'UPLOAD_CONFLICT' } });
      if (!rows.has(own)) rows.set(own, { ...body, uploadId: own, path: body.filename, state: 'UPLOADING' });
      return route.fulfill({ json: rows.get(own) });
    }
    const row = rows.get(id)!;
    if (request.method() === 'DELETE') {
      if (options.cancel) return route.fulfill({ status: options.cancel, json: { error: 'NODE_UNREACHABLE' } });
      row.state = 'CANCELLED';
      return route.fulfill({ json: { ...row, success: true } });
    }
    if (row.state === 'CANCELLED') return route.fulfill({ status: 409, json: { error: 'UPLOAD_STOPPED' } });
    if (row.state !== 'UPLOADING') return route.fulfill({ status: 409, json: { error: 'UPLOAD_CONFLICT' } });
    if (what === 'complete') {
      row.state = 'COMPLETED';
      return route.fulfill({ json: { ...row, bytesWritten: row.totalSize } });
    }
    if (options.part && await options.part(route, id)) return;
    return route.fulfill({ json: { ...row, chunkIndex: Number(new URL(request.url()).searchParams.get('chunkIndex')) } }).catch(() => {});
  });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
  return { host, rows, asked };
}

async function send(page: Page) {
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('banner').getByRole('button', { name: /Upload$/ }).click();
  await (await chooser).setFiles(FILE);
}
const openTransfers = (page: Page) => page.getByRole('navigation').getByRole('button', { name: /Transfers/ }).click();

test('Cancel takes the upload back on the phone, and the same file can be sent again', async ({ page }) => {
  let hold = true;
  const { rows, asked } = await phone(page, { part: async route => {
    // Two parts arrive, the next ones are still on their way when Cancel is pressed.
    if (!hold || asked.filter(what => what === 'PUT chunk').length <= 2) return false;
    return true;
  } });
  await send(page);
  await openTransfers(page);
  await expect.poll(() => asked.filter(what => what === 'PUT chunk').length).toBe(4);
  await page.getByRole('button', { name: /^Cancel/ }).click();

  await expect(page.getByText('Cancelled', { exact: true })).toBeVisible();
  expect(asked.filter(what => what === 'DELETE upload')).toHaveLength(1);
  expect([...rows.values()].map(row => row.state)).toEqual(['CANCELLED']);
  await expect(page.getByText(/cleanup|staged|confirm/i)).toHaveCount(0);
  await expect(page.getByRole('alert')).toHaveCount(0); // What one asked for is no fault.

  hold = false;
  await send(page);
  await expect(page.getByText('Completed', { exact: true })).toBeVisible();
  expect([...rows.values()].map(row => row.state)).toEqual(['CANCELLED', 'COMPLETED']);

  // It was deleted or moved away since: that is no reason to refuse it either.
  await send(page);
  await expect(page.getByText('Completed', { exact: true })).toHaveCount(2);
});

test('a Cancel the phone does not confirm says so in words one can act on', async ({ page }) => {
  const { asked } = await phone(page, { cancel: 504, part: async () => true });
  await send(page);
  await openTransfers(page);
  await expect.poll(() => asked.filter(what => what === 'PUT chunk').length).toBe(2);
  await page.getByRole('button', { name: /^Cancel/ }).click();
  await expect(page.getByText(/your cloud didn’t confirm it\. If Enablit there still shows it, stop it there too/).first()).toBeVisible();
});

test('a file whose last upload was interrupted while it was put in place can be sent again', async ({ page }) => {
  const { rows } = await phone(page, { interrupted: 'file absent' });
  await send(page);
  await openTransfers(page);
  await expect(page.getByText('Completed', { exact: true })).toBeVisible();
  expect([...rows.values()].map(row => row.state)).toEqual(['NEEDS_REVIEW', 'COMPLETED']);
});

test('if that file did arrive, its name is taken: never that nothing was saved', async ({ page }) => {
  const { asked } = await phone(page, { interrupted: 'file there' });
  await send(page);
  await expect(page.getByText(/a file with this name already exists/).first()).toBeVisible();
  await expect(page.getByText(/was stopped|Nothing was saved/)).toHaveCount(0);
  expect(asked.filter(what => what === 'PUT chunk')).toHaveLength(0);
});

for (const code of ['UPLOAD_STOPPED', 'UPLOAD_CONFLICT']) { // The second is what apps up to 1.0.5 say.
  test(`Stop on the phone is told as a stop, not as a name that is taken (${code})`, async ({ page }) => {
    let late = 0;
    const { asked } = await phone(page, { part: async route => {
      const parts = asked.filter(what => what === 'PUT chunk').length;
      if (parts <= 2) return false;
      if (parts === 3) await route.fulfill({ status: 409, json: { error: code } });
      else late++;
      return true;
    } });
    await send(page);
    await expect(page.getByText('This upload was stopped on the device it goes to. Nothing was saved.').first()).toBeVisible();
    await expect(page.getByText(/already exists|Rename the file|HTTP/)).toHaveCount(0);
    // The other part under way ends with it, and no further one begins.
    await page.waitForTimeout(500);
    expect(late).toBeLessThanOrEqual(1);
    // It doesn't cover the list on the Transfers page, and can be closed there.
    await openTransfers(page);
    await expect(page.getByText('Failed', { exact: true })).toBeVisible();
    await page.getByRole('alert').getByRole('button', { name: 'Dismiss' }).click();
    await expect(page.getByRole('alert')).toHaveCount(0);
    await expect(page.getByText('film.bin', { exact: true })).toBeVisible();
  });
}
