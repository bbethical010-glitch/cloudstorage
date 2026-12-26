import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, type HostFile, type UiRepairHost } from './ui-repair-contract';

/** Moving, pictures on the cards, choosing several files, the folder path, messages after an action, and phone-sized windows. */
const entry = (path: string, isDirectory = false): HostFile => ({ id: `id:${path}`, name: path.split('/').pop()!, path: `/${path}`, isDirectory,
  size: isDirectory ? 0 : 1000, lastModified: 1_700_000_000_000 });
const notices = (page: Page) => page.getByTestId('notices');
const bar = (page: Page) => page.getByRole('toolbar', { name: 'Chosen items' });
const files = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });
const tick = (page: Page, name: string) => page.getByRole('checkbox', { name: `Select ${name}`, exact: true }).last();
const heading = (page: Page, name: string) => page.getByRole('heading', { level: 1, name, exact: true });
const thumbs = (host: UiRepairHost) => host.requests('/api/file-content').filter(call => call.url.searchParams.has('thumb'));

async function open(page: Page, paths: HostFile[], change?: (host: UiRepairHost) => void) {
  const host = await installUiRepairHost(page);
  host.files = paths;
  host.state.mutationStatus = 200;
  change?.(host);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(files(page)).toBeVisible();
  return host;
}
const everyday = () => [entry('Trip', true), entry('Trip/Day one', true), entry('Work', true), entry('.cache', true),
  entry('a.txt'), entry('b.txt'), entry('c.txt'), entry('d.txt')];
async function chooseAndMove(page: Page, names: string[], folder: string) {
  for (const name of names) { await tick(page, name).hover({ force: true }); await tick(page, name).click(); }
  await bar(page).getByRole('button', { name: 'Move to…' }).click();
  await page.getByRole('dialog').getByRole('button', { name: folder, exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: /Move here/ }).click();
}

test('several files and a folder move together, and one message says so', async ({ page }) => {
  const host = await open(page, everyday());
  await chooseAndMove(page, ['a.txt', 'b.txt', 'Work'], 'Trip');
  await expect(notices(page)).toContainText('Moved to Trip');
  await expect(notices(page)).toContainText('3 items');
  await expect(page.getByRole('dialog')).toHaveCount(0);
  expect(JSON.parse(host.requests('/api/bulk_action')[0].body!)).toEqual({ action: 'move', destinationPath: 'Trip',
    items: [{ path: '', name: 'a.txt' }, { path: '', name: 'b.txt' }, { path: '', name: 'Work' }].sort((a, b) => ['Work', 'a.txt', 'b.txt'].indexOf(a.name) - ['Work', 'a.txt', 'b.txt'].indexOf(b.name)) });
  await expect(files(page).getByText('a.txt', { exact: true })).toHaveCount(0);
  await expect(files(page).getByText('c.txt', { exact: true })).toBeVisible();
  await expect(bar(page)).toHaveCount(0);
  await notices(page).getByRole('button', { name: 'Open folder' }).click();
  await expect(heading(page, 'Trip')).toBeVisible();
  await expect(files(page).getByText('a.txt', { exact: true })).toBeVisible();
  expect(host.unexpected).toEqual([]);
});

test('a move that only partly works says how many moved and why the rest stayed', async ({ page }) => {
  await open(page, [...everyday(), entry('Trip/a.txt')]);
  await chooseAndMove(page, ['a.txt', 'b.txt', 'c.txt'], 'Trip');
  await expect(notices(page)).toContainText('2 of 3 moved to Trip');
  await expect(notices(page)).toContainText('“a.txt” stayed: that folder already has something with this name.');
  await expect(files(page).getByText('a.txt', { exact: true })).toBeVisible();
  await expect(files(page).getByText('b.txt', { exact: true })).toHaveCount(0);
});

test('a move where nothing moved stays in the dialog and says why', async ({ page }) => {
  await open(page, [...everyday(), entry('Trip/a.txt')]);
  await chooseAndMove(page, ['a.txt'], 'Trip');
  await expect(page.getByRole('dialog').getByRole('alert')).toContainText('Nothing was moved. “a.txt” stayed: that folder already has something with this name.');
  await expect(notices(page)).toHaveCount(0);
});

test('an older phone app that answers a bare OK is checked, never believed', async ({ page }) => {
  await open(page, [...everyday(), entry('Trip/a.txt')], host => { host.state.thumbnails = false; });
  await chooseAndMove(page, ['a.txt', 'b.txt'], 'Trip');
  await expect(notices(page)).toContainText('1 of 2 moved to Trip');
  await expect(notices(page)).toContainText('“a.txt” stayed');
});

for (const longWork of ['accepted', 'timed-out'] as const) {
  test(`a long move (${longWork}) goes on in the background and is announced when it ends`, async ({ page }) => {
    const host = await open(page, everyday(), made => { made.bin = []; made.state.longWork = longWork; });
    await chooseAndMove(page, ['a.txt', 'b.txt'], 'Trip');
    await expect(page.getByRole('status').filter({ hasText: 'Moving 2 items to Trip…' })).toBeVisible();
    await expect(page.getByRole('dialog')).toHaveCount(0);
    await expect(notices(page)).toHaveCount(0);
    host.finishWork(true);
    await expect(notices(page)).toContainText('Moved to Trip', { timeout: 15_000 });
    await expect(page.getByRole('status').filter({ hasText: 'Moving 2 items' })).toHaveCount(0);
  });
}

test('the move dialog looks inside folders, and leaves out what cannot be a target', async ({ page }) => {
  const host = await open(page, everyday());
  await tick(page, 'Work').hover({ force: true });
  await tick(page, 'Work').click();
  await tick(page, 'a.txt').click();
  await bar(page).getByRole('button', { name: 'Move to…' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog.getByRole('button', { name: 'Trip', exact: true })).toBeVisible();
  await expect(dialog.getByText('Work', { exact: true })).toHaveCount(0);
  await expect(dialog.getByText('.cache', { exact: true })).toHaveCount(0);
  await dialog.getByRole('button', { name: 'Look inside Trip' }).click();
  await dialog.getByRole('button', { name: 'Look inside Day one' }).click();
  await expect(dialog).toContainText('No folders in here.');
  await dialog.getByRole('button', { name: /Move here/ }).click();
  await expect(notices(page)).toContainText('Moved to Day one');
  expect(host.files.map(file => file.path)).toContain('/Trip/Day one/a.txt');
});

test('pictures show on the cards without opening anything, only for files that have one, two at a time', async ({ page }) => {
  let now = 0, most = 0;
  const pictures = Array.from({ length: 60 }, (_, i) => entry(`photo-${String(i).padStart(2, '0')}.jpg`));
  const host = await installUiRepairHost(page);
  await page.route(/\/api\/file-content.*thumb=/, async route => {
    most = Math.max(most, ++now);
    await new Promise(done => setTimeout(done, 60));
    now--;
    await route.fallback();
  });
  host.files = [...pictures, entry('notes.txt')];
  await page.setViewportSize({ width: 1280, height: 800 });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(files(page).getByTestId('file-picture').first()).toBeVisible();
  await expect.poll(() => now).toBe(0);
  await page.waitForTimeout(400);
  const first = thumbs(host).length;
  // Only what is on screen, never the whole folder, and never a file without a picture.
  expect(first).toBeGreaterThan(0);
  expect(first).toBeLessThan(40);
  expect(most).toBeLessThanOrEqual(2);
  await files(page).getByText('notes.txt', { exact: true }).scrollIntoViewIfNeeded();
  await expect.poll(() => thumbs(host).length).toBeGreaterThan(first);
  expect(thumbs(host).some(call => call.url.searchParams.get('path') === '/notes.txt')).toBe(false);
  // Nothing was asked for twice.
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.waitForTimeout(400);
  const asked = thumbs(host).map(call => call.url.searchParams.get('path'));
  expect(new Set(asked).size).toBe(asked.length);
});

test('a phone app that makes no pictures is never asked for them', async ({ page }) => {
  const host = await open(page, [entry('photo.jpg')], made => { made.state.thumbnails = false; });
  await page.waitForTimeout(800);
  expect(host.requests('/api/file-content')).toHaveLength(0);
  await expect(page.getByTestId('file-picture')).toHaveCount(0);
});

test('Select turns clicks into choosing; Shift takes a run; Esc and Done stop', async ({ page }) => {
  await open(page, everyday());
  await page.getByRole('button', { name: 'Select', exact: true }).click();
  await expect(bar(page)).toContainText('Click or drag across what you want');
  await files(page).getByText('a.txt', { exact: true }).click();
  await expect(bar(page)).toContainText('1 Item Selected');
  await expect(page.getByText('File details')).toHaveCount(0);
  await expect(bar(page).getByRole('button', { name: 'Share' })).toBeVisible();
  await files(page).getByText('d.txt', { exact: true }).click({ modifiers: ['Shift'] });
  await expect(bar(page)).toContainText('4 Items Selected');
  // A link opens one thing, so it isn't offered for four.
  await expect(bar(page).getByRole('button', { name: 'Share' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Trip', exact: false }).first().waitFor();
  await page.getByText('Trip', { exact: true }).first().click();
  await expect(tick(page, 'Trip')).toHaveAttribute('aria-checked', 'true');
  await expect(heading(page, 'Your files')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(bar(page)).toHaveCount(0);
  await page.keyboard.press('ControlOrMeta+a');
  await expect(bar(page)).toContainText('Items Selected');
  await page.getByRole('button', { name: 'Done', exact: true }).click();
  await expect(bar(page)).toHaveCount(0);
  await files(page).getByText('a.txt', { exact: true }).click();
  await expect(page.getByText('File details')).toBeVisible();
});

async function drag(page: Page, from: { x: number; y: number }, to: { x: number; y: number }, letGo = true) {
  await page.mouse.move(from.x, from.y);
  await page.mouse.down();
  await page.mouse.move((from.x + to.x) / 2, (from.y + to.y) / 2, { steps: 4 });
  await page.mouse.move(to.x, to.y, { steps: 4 });
  if (letGo) await page.mouse.up();
}
const middle = async (page: Page, name: string) => {
  const box = (await files(page).getByText(name, { exact: true }).boundingBox())!;
  return { x: box.x + box.width / 2, y: box.y + box.height / 2 };
};

for (const view of ['Grid', 'List']) {
  test(`dragging the mouse across files chooses them, without opening any (${view})`, async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    await open(page, everyday());
    await expect(page.getByText('Drag across files, or hold Shift, to choose several')).toBeVisible();
    await page.getByRole('button', { name: `${view} view` }).click();
    await files(page).getByText('d.txt', { exact: true }).scrollIntoViewIfNeeded();
    // Starts on a file, as people do: the cards leave little room between them.
    await drag(page, await middle(page, 'a.txt'), await middle(page, 'c.txt'), false);
    await expect(page.getByTestId('drag-box')).toBeVisible();
    await expect(bar(page)).toContainText('3 Items Selected');
    await page.mouse.up();
    await expect(page.getByTestId('drag-box')).toHaveCount(0);
    await expect(bar(page)).toContainText('3 Items Selected');
    await expect(page.getByText('File details')).toHaveCount(0);
    await expect(tick(page, 'd.txt')).toHaveAttribute('aria-checked', 'false');

    // A plain drag starts again; Ctrl or Cmd adds; Esc puts back what was there.
    await drag(page, await middle(page, 'c.txt'), await middle(page, 'd.txt'));
    await expect(bar(page)).toContainText('2 Items Selected');
    await page.keyboard.down('ControlOrMeta');
    const a = await middle(page, 'a.txt');
    await drag(page, a, { x: a.x + 20, y: a.y + 3 });
    await page.keyboard.up('ControlOrMeta');
    await expect(bar(page)).toContainText('3 Items Selected');
    const b = await middle(page, 'b.txt');
    await drag(page, b, { x: b.x + 30, y: b.y + 5 }, false);
    await expect(bar(page)).toContainText('1 Item Selected');
    await page.keyboard.press('Escape');
    await expect(page.getByTestId('drag-box')).toHaveCount(0);
    await page.mouse.up();
    await expect(bar(page)).toContainText('3 Items Selected');
    for (const name of ['a.txt', 'c.txt', 'd.txt']) await expect(tick(page, name)).toHaveAttribute('aria-checked', 'true');
    await expect(page.getByText('File details')).toHaveCount(0);

    // What was dragged over can be moved, and afterwards a click is a click again.
    await chooseAndMove(page, [], 'Trip');
    await expect(notices(page)).toContainText('Moved to Trip');
    await files(page).getByText('b.txt', { exact: true }).click();
    await expect(page.getByText('File details')).toBeVisible();
  });
}

test('Shift chooses a run without pressing Select first', async ({ page }) => {
  await open(page, everyday());
  await files(page).getByText('a.txt', { exact: true }).click({ modifiers: ['Shift'] });
  await expect(bar(page)).toContainText('1 Item Selected');
  await files(page).getByText('c.txt', { exact: true }).click({ modifiers: ['Shift'] });
  await expect(bar(page)).toContainText('3 Items Selected');
  await expect(page.getByText('File details')).toHaveCount(0);
});

test('dragging to the edge scrolls on and keeps choosing', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 700 });
  await open(page, Array.from({ length: 60 }, (_, i) => entry(`file-${String(i).padStart(2, '0')}.txt`)));
  // To the top of the window, so the drag has the whole folder ahead of it.
  await files(page).getByText('file-00.txt', { exact: true }).evaluate(element => window.scrollBy(0, element.getBoundingClientRect().top - 200));
  await drag(page, await middle(page, 'file-00.txt'), { x: 1200, y: 695 }, false);
  await expect(tick(page, 'file-59.txt')).toHaveAttribute('aria-checked', 'true', { timeout: 15_000 });
  await page.mouse.up();
  await expect(bar(page)).toContainText('60 Items Selected');
});

test('pictures come back after a lost answer, and when the drive cannot say how full it is', async ({ page }) => {
  let storage = 0, pictures = 0;
  const host = await installUiRepairHost(page);
  await page.route(/\/api\/storage/, route => ++storage === 1 ? route.fulfill({ status: 502, body: '{}' })
    : route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ usedBytes: 0, freeBytes: 0, totalBytes: 0, thumbnails: true }) }));
  await page.route(/\/api\/file-content.*thumb=/, route => ++pictures === 1 ? route.abort() : route.fallback());
  host.files = [entry('photo.jpg')];
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(files(page).getByTestId('file-picture')).toBeVisible({ timeout: 15_000 });
  expect(storage).toBeGreaterThan(1);
  expect(pictures).toBeGreaterThan(1);
});

test('a drag may start on a picture, in the grid and in the list', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 });
  await open(page, ['a', 'b', 'c'].map(name => entry(`${name}.jpg`)));
  for (const view of ['Grid', 'List']) {
    await page.getByRole('button', { name: `${view} view` }).click();
    const pictures = files(page).locator('img');
    await expect(pictures).toHaveCount(3);
    await pictures.last().scrollIntoViewIfNeeded();
    const [from, to] = [(await pictures.first().boundingBox())!, (await pictures.last().boundingBox())!];
    await drag(page, { x: from.x + from.width / 2, y: from.y + from.height / 2 }, { x: to.x + to.width / 2, y: to.y + to.height / 2 });
    await expect(bar(page)).toContainText('3 Items Selected');
    await expect(page.getByText('File details')).toHaveCount(0);
    await page.keyboard.press('Escape');
    await expect(bar(page)).toHaveCount(0);
  }
});

/** The page as a built one, whose script [live] names; a later look finds whatever it names then. */
async function builtPage(page: Page, live: { script: string }) {
  await page.clock.install();
  await page.route(/index-(OLD|NEW)\d+\.js/, route => route.fulfill({ status: 200, contentType: 'text/javascript', body: '' }));
  await page.route(url => url.pathname === '/' && !url.search, async route => {
    const response = await route.fetch();
    await route.fulfill({ response, body: (await response.text()).replace('</body>', `<script type="module" src="./assets/${live.script}"></script></body>`) });
  });
}
const comeBack = async (page: Page) => { await page.clock.runFor(40_000); await page.evaluate(() => window.dispatchEvent(new Event('focus'))); };

test('a tab still running an old console says so and reloads', async ({ page }) => {
  const live = { script: 'index-OLD00001.js' };
  await builtPage(page, live);
  await open(page, everyday());
  const update = page.getByText('Enablit was updated.');
  await comeBack(page);
  await expect(update).toHaveCount(0);
  live.script = 'index-NEW00002.js';
  await comeBack(page);
  await expect(update).toBeVisible();
  await page.getByRole('button', { name: 'Reload', exact: true }).click();
  await expect(files(page)).toBeVisible();
  await expect(update).toHaveCount(0);
});

test('an old tab does not offer to reload while a move is still going, which would drop the rest of it', async ({ page }) => {
  const live = { script: 'index-OLD00001.js' };
  await builtPage(page, live);
  const host = await open(page, everyday(), made => { made.bin = []; made.state.longWork = 'accepted'; });
  await chooseAndMove(page, ['a.txt', 'b.txt'], 'Trip');
  await page.clock.runFor(2_000);
  await expect(page.getByRole('status').filter({ hasText: 'Moving 2 items to Trip…' })).toBeVisible();
  live.script = 'index-NEW00002.js';
  await comeBack(page);
  await expect(page.getByText('Reload this page once your files have finished.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Reload', exact: true })).toHaveCount(0);
  host.finishWork(true);
  await page.clock.runFor(10_000);
  await expect(page.getByRole('button', { name: 'Reload', exact: true })).toBeVisible();
});

test('the folder path and the browser Back button both go up', async ({ page }) => {
  await open(page, [entry('Trip', true), entry('Trip/Day one', true), entry('Trip/Day one/Evening', true), entry('Trip/Day one/Evening/x.txt'), entry('a.txt')]);
  for (const name of ['Trip', 'Day one', 'Evening']) {
    await page.locator('main').getByText(name, { exact: true }).last().click();
    await expect(heading(page, name)).toBeVisible();
  }
  await page.goBack();
  await expect(heading(page, 'Day one')).toBeVisible();
  await page.getByRole('navigation', { name: 'Folder path' }).getByRole('button', { name: 'Trip' }).click();
  await expect(heading(page, 'Trip')).toBeVisible();
  await page.getByRole('navigation', { name: 'Folder path' }).getByRole('button', { name: 'Your files' }).click();
  await expect(heading(page, 'Your files')).toBeVisible();
});

test('the next and previous file open without closing the details', async ({ page }) => {
  await open(page, everyday());
  await files(page).getByText('b.txt', { exact: true }).click();
  const details = page.getByRole('complementary').filter({ hasText: 'File details' });
  await expect(details.getByRole('heading', { name: 'b.txt' })).toBeVisible();
  await details.getByRole('button', { name: 'Next file' }).click();
  await expect(details.getByRole('heading', { name: 'c.txt' })).toBeVisible();
  await page.keyboard.press('ArrowLeft');
  await page.keyboard.press('ArrowLeft');
  await expect(details.getByRole('heading', { name: 'a.txt' })).toBeVisible();
  await expect(details.getByRole('button', { name: 'Previous file' })).toBeDisabled();
  await page.goBack();
  await expect(page.getByText('File details')).toHaveCount(0);
  await expect(heading(page, 'Your files')).toBeVisible();
});

test('sending, renaming and deleting each end with one message', async ({ page }) => {
  await open(page, everyday(), host => { host.state.uploadMode = 'accept'; host.bin = []; });
  await page.locator('input[type="file"]:not([webkitdirectory])').first().setInputFiles(['one', 'two'].map(name => ({ name: `${name}.bin`, mimeType: 'application/octet-stream', buffer: Buffer.from(name) })));
  await expect(notices(page)).toContainText('2 files sent to your drive', { timeout: 15_000 });
  await expect(notices(page).getByRole('status')).toHaveCount(1);
  await notices(page).getByRole('button', { name: 'Dismiss' }).click();
  await tick(page, 'a.txt').hover({ force: true });
  await tick(page, 'a.txt').click();
  await bar(page).getByRole('button', { name: 'Delete' }).click();
  await page.getByRole('dialog').getByRole('button', { name: /Bin|Delete/ }).last().click();
  await expect(notices(page)).toContainText('Moved to the Bin');
  await expect(notices(page)).toContainText('“a.txt”');
});

test.describe('in a phone-sized window', () => {
  test.use({ viewport: { width: 360, height: 740 }, hasTouch: true, isMobile: true });
  const overflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);

  test('files come first, the menu is a drawer, and the selection bar is one row', async ({ page }) => {
    await open(page, [entry('A folder with a rather long name', true), ...Array.from({ length: 12 }, (_, i) => entry(`a file with a long name number ${i}.txt`))]);
    expect((await page.getByRole('banner').boundingBox())!.height).toBeLessThan(80);
    expect((await heading(page, 'Your files').boundingBox())!.y).toBeLessThan(150);
    await expect(page.getByRole('dialog', { name: 'Sidebar' })).toHaveCount(0);
    expect(await overflow(page)).toBeLessThanOrEqual(0);

    await page.getByRole('button', { name: 'Open menu' }).tap();
    const menu = page.getByRole('dialog', { name: 'Sidebar' });
    await expect(menu).toBeVisible();
    await menu.getByRole('button', { name: /Transfers/ }).tap();
    await expect(menu).toHaveCount(0);
    expect(await overflow(page)).toBeLessThanOrEqual(0);
    await page.getByRole('button', { name: 'Open menu' }).tap();
    await menu.getByRole('button', { name: 'Close menu' }).tap();
    await expect(menu).toHaveCount(0);
    await page.getByRole('button', { name: 'Open menu' }).tap();
    await menu.getByRole('button', { name: 'All files' }).tap();

    await page.getByRole('button', { name: 'Select', exact: true }).tap();
    await files(page).getByText('a file with a long name number 0.txt').tap();
    await expect(bar(page)).toBeVisible();
    expect((await bar(page).boundingBox())!.height).toBeLessThan(70);
    for (const name of ['Download', 'Share', 'Move to…', 'Delete', 'Clear selection']) await expect(bar(page).getByRole('button', { name })).toBeVisible();
    expect(await overflow(page)).toBeLessThanOrEqual(0);
    await bar(page).getByRole('button', { name: 'Move to…' }).tap();
    const box = (await page.getByRole('dialog').boundingBox())!;
    expect(box.x).toBeGreaterThanOrEqual(0);
    expect(box.x + box.width).toBeLessThanOrEqual(360);
  });

  for (const [way, width, height] of [['upright', 360, 740], ['sideways', 740, 360]] as const) {
    test(`choosing ends once everything moved, and the message never covers an open file's buttons (${way})`, async ({ page }) => {
      await page.setViewportSize({ width, height });
      await open(page, everyday());
      await page.getByRole('button', { name: 'Select', exact: true }).tap();
      await chooseAndMove(page, ['a.txt', 'b.txt'], 'Trip');
      await expect(notices(page)).toContainText('Moved to Trip');
      await expect(bar(page)).toHaveCount(0);
      await files(page).getByText('c.txt', { exact: true }).tap();
      await expect(page.getByText('File details')).toBeVisible();
      const message = (await notices(page).boundingBox())!;
      for (const name of ['Next file', 'Close file details', 'Download', 'Delete']) {
        const button = (await page.getByRole('complementary').last().getByRole('button', { name, exact: true }).boundingBox())!;
        expect(button.y + button.height <= message.y || button.y >= message.y + message.height, name).toBe(true);
      }
    });
  }

  test('holding a finger on a file chooses it', async ({ page }) => {
    await open(page, everyday());
    const card = files(page).getByText('a.txt', { exact: true });
    await card.scrollIntoViewIfNeeded();
    const box = (await card.boundingBox())!;
    const client = await page.context().newCDPSession(page);
    await client.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: box.x + 10, y: box.y + 5 }] });
    await page.waitForTimeout(700);
    await client.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
    await expect(bar(page)).toContainText('1');
    await expect(page.getByText('File details')).toHaveCount(0);
    await files(page).getByText('b.txt', { exact: true }).tap();
    await expect(bar(page)).toContainText('2');
  });
});

test('the drive has its own name, and nothing assumes that the cloud is a phone', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 });
  await open(page, everyday());
  for (const place of ['Transfers', 'Bin', 'Recent', 'Favorites', 'Shared links']) {
    await page.getByRole('button', { name: place, exact: true }).first().click();
    await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
    if (place === 'Transfers') await expect(page.getByText('Samsung T7')).toBeVisible();
    await expect(page.locator('body')).not.toContainText(/\bphone\b(?! or computer)/i);
  }
  // What the owner calls the phone or computer: in the bar at the top, and on a narrow window with the drive.
  await expect(page.locator('header').getByText('Maya’s study', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Transfers', exact: true }).first().click();
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.getByText('· Maya’s study')).toBeVisible();
});
