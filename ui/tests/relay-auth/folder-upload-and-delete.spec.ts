import { expect, test, type Page } from '@playwright/test';
import { mkdtempSync, mkdirSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

/** Whole-folder uploads, and deleting no longer waiting for the folder's new listing (owner requests 2026-12-22). */
const fileSection = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });
const inspector = (page: Page) => page.getByRole('complementary').filter({ hasText: 'File details' });

async function openConsole(page: Page) {
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
}

test('a folder picked with "Choose a folder" arrives whole, each file in its place, as one batch', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.uploadMode = 'accept';
  const root = mkdtempSync(join(tmpdir(), 'enablit-folder-'));
  const trip = join(root, 'Trip');
  mkdirSync(join(trip, 'day1'), { recursive: true });
  writeFileSync(join(trip, 'notes.txt'), 'top');
  writeFileSync(join(trip, 'day1', 'a.bin'), 'alpha');
  writeFileSync(join(trip, 'day1', 'b.bin'), 'bravo!');
  await openConsole(page);
  await expect(page.getByRole('button', { name: 'Choose a folder' })).toBeVisible();
  await expect(page.getByRole('banner').getByRole('button', { name: /Upload folder$/ })).toBeVisible();

  await page.getByTestId('folder-input').setInputFiles(trip);
  await expect.poll(() => host.files.filter(file => !file.isDirectory && file.path.startsWith('/Trip/')).map(file => file.path).sort(), { timeout: 15_000 })
    .toEqual(['/Trip/day1/a.bin', '/Trip/day1/b.bin', '/Trip/notes.txt']);
  const inits = host.requests('/api/uploads/v1/init', 'POST').map(call => JSON.parse(call.body || '{}'))
    .map(body => `${body.targetPath}|${body.filename}`).sort();
  expect(inits).toEqual(['Trip/day1|a.bin', 'Trip/day1|b.bin', 'Trip|notes.txt']);
  // The new folder shows in the current folder, and opening it shows what arrived.
  await expect(page.locator('main').getByText('Trip', { exact: true }).first()).toBeVisible();
  expect(host.unexpected).toEqual([]);
});

test('a dropped folder is walked to every file inside it, keeping each file\'s place', async ({ page }) => {
  await page.goto('/tests/relay-auth/fixture.html');
  const paths = await page.evaluate(async () => {
    const { filesFromDrop, folderPathOf } = await import('/src/app-v2/lib/folderUpload.ts');
    const file = (name: string) => ({ isFile: true, isDirectory: false, name, file: (ok: (f: File) => void) => ok(new File(['x'], name)) });
    const dir = (name: string, children: unknown[]) => ({ isFile: false, isDirectory: true, name,
      // Answers in pages, as Chrome does, then an empty page.
      createReader: () => { let given = false; return { readEntries: (ok: (e: unknown[]) => void) => { const page = given ? [] : children; given = true; ok(page); } }; } });
    const tree = dir('Trip', [file('notes.txt'), dir('day1', [file('a.jpg'), file('b.jpg')]), dir('empty', [])]);
    const loose = file('single.pdf');
    const data = { items: [tree, loose].map(entry => ({ kind: 'file', webkitGetAsEntry: () => entry })), files: [] } as unknown as DataTransfer;
    const files = await filesFromDrop(data);
    return files.map(f => folderPathOf(f) || `(no folder) ${f.name}`);
  });
  expect(paths).toEqual(['Trip/notes.txt', 'Trip/day1/a.jpg', 'Trip/day1/b.jpg', '(no folder) single.pdf']);
});

test('moving a file to the Bin closes the dialog as soon as the phone confirms, even while the folder list is slow', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.mutationStatus = 200;
  await openConsole(page);
  await fileSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  await inspector(page).getByRole('button', { name: 'Delete', exact: true }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toBeVisible();
  // From here the folder's new listing does not come back until released, like a slow direct-link listing did.
  const release = host.holdFiles();
  await dialog.getByRole('button', { name: /Delete permanently$|Move to Bin$/i }).click();
  await expect(dialog).toHaveCount(0, { timeout: 5_000 });
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);
  expect(host.requests('/api/delete')).toHaveLength(1);
  release();
});

test('over the direct link a change is sent once; only reads are asked again', async ({ page }) => {
  await page.goto('/tests/relay-auth/fixture.html');
  const sends = await page.evaluate(async () => {
    const { P2PTransport } = await import('/src/app/hooks/p2pTransport.ts');
    const count = async (method: string) => {
      let sent = 0;
      const channel = () => Object.assign(new EventTarget(), { readyState: 'open', binaryType: 'arraybuffer', bufferedAmount: 0,
        bufferedAmountLowThreshold: 0, send(data: unknown) { if (typeof data === 'string' && data.includes('"req"')) { sent++; throw new Error('channel busy'); } }, close() {} });
      const transport = new P2PTransport();
      const control = channel();
      transport.attach(control as unknown as RTCDataChannel, channel() as unknown as RTCDataChannel);
      control.dispatchEvent(new Event('open'));
      await transport.fetch('/api/delete?path=x', { method }).catch(() => undefined);
      return sent;
    };
    return { del: await count('DELETE'), get: await count('GET') };
  });
  expect(sends).toEqual({ del: 1, get: 3 });
});
