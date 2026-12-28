import { expect, test, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import { startShareBoundary } from './public-share-http-fixture';

const fixture = '/tests/relay-auth/public-share-fixture.html';
const token = 'S'.repeat(43);
const nodeId = 'A'.repeat(64);
const accessToken = 'G'.repeat(43);
const api = `/api/share/${token}`;
const folder = { path: 'Shared/docs', permission: 'READ_ONLY', isDirectory: true, items: [
  { name: 'notes.txt', path: 'Shared/docs/notes.txt', isDirectory: false, size: 14, lastModified: 1 },
  { name: 'nested', path: 'Shared/docs/nested', isDirectory: true, size: 0, lastModified: 1 },
] };
const fileBytes = 'verified bytes'; // 14 bytes, as the list says: the page refuses a download of any other length.
const emptyZip = Buffer.from([0x50, 0x4b, 0x05, 0x06, ...new Array(18).fill(0)]);

async function load(page: Page, withNode = true, baseUrl = '') {
  await page.goto(`${fixture}#/share/${token}${withNode ? `?nodeId=${nodeId}&v=1` : ''}`);
  await page.waitForFunction(() => 'mountPublicShare' in window);
  await page.evaluate(url => {
    sessionStorage.setItem('node_session_token', 'unrelated-owner-secret');
    (window as any).mountPublicShare(url);
  }, baseUrl);
}

async function creation(page: Page) {
  await page.goto(fixture);
  await page.waitForFunction(() => 'mountShareCreation' in window);
  await page.evaluate(node => (window as any).mountShareCreation(node), nodeId);
}

async function unlock(page: Page, password: string) {
  await page.getByLabel('Share password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Unlock share' }).click();
}

/** A protected share: files only for the grant, and every request to the list kept in order. */
async function protect(page: Page, listing: object = folder) {
  const lists: Record<string, string>[] = [];
  await page.route(`**${api}/files*`, route => {
    const headers = route.request().headers();
    lists.push(headers);
    return route.fulfill(headers['x-share-access'] === accessToken ? { json: listing } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } });
  });
  return lists;
}

/** What the page offers for a file or folder. These are buttons, so a check for links would always pass. */
const offered = (page: Page) => page.getByRole('button', { name: /^(Download|Open) / });

async function expectNoLink(page: Page) {
  await expect(page.getByLabel('Confirmed share link')).toHaveValue('');
  await expect(page.getByRole('button', { name: /Copy link|Copied/ })).toBeDisabled();
  await expect(page.getByText('Link ready', { exact: true })).toHaveCount(0);
}

/** What the phone answers when it made the link that was asked for. */
function created(changes: Record<string, unknown> = {}) {
  const createdAt = Date.now();
  return { token, path: 'Shared/docs', isDirectory: true, permission: 'READ_ONLY', passwordProtected: false, createdAt,
    expiresAt: createdAt + 24 * 3_600_000, shareUrl: `http://127.0.0.1:4175/#/share/${token}?nodeId=${nodeId}&v=1`, ...changes };
}

test('public folder navigation, downloads and archive use explicit node and never console session', async ({ page }) => {
  const requests: { url: URL; headers: Record<string, string> }[] = [];
  const boundary = await startShareBoundary((request, response) => {
    const url = new URL(request.url!, 'http://boundary.invalid');
    requests.push({ url, headers: request.headers as Record<string, string> });
    if (url.pathname === `${api}/download`) {
      response.setHeader('Content-Type', 'text/plain');
      response.setHeader('Content-Disposition', 'attachment; filename="notes.txt"');
      response.end(fileBytes);
    } else if (url.pathname === `${api}/download-archive`) {
      response.setHeader('Content-Type', 'application/zip');
      response.end(emptyZip);
    } else if (url.pathname === `${api}/files`) {
      const path = url.searchParams.get('path');
      response.setHeader('Content-Type', 'application/json');
      response.end(JSON.stringify(path && path !== folder.path ? { ...folder, path, items: [] } : folder));
    } else { response.writeHead(404); response.end(); }
  });
  const sent = (operation: string) => requests.filter(request => request.url.pathname === `${api}/${operation}`);
  try {
    await page.addInitScript(() => Object.defineProperty(window, 'showSaveFilePicker', { value: undefined }));
    await load(page, true, boundary.baseUrl);
    await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
    const received = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download notes.txt' }).click();
    const downloaded = await received;
    expect(downloaded.suggestedFilename()).toBe('notes.txt');
    expect(await readFile((await downloaded.path())!, 'utf8')).toBe(fileBytes);
    expect(sent('download')).toHaveLength(1);
    expect(sent('download')[0].url.searchParams.get('path')).toBe('Shared/docs/notes.txt');
    const zipped = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download all (.zip)' }).click();
    expect((await zipped).suggestedFilename()).toBe('docs.zip');
    expect(sent('download-archive')).toHaveLength(1);
    expect(sent('download-archive')[0].url.searchParams.get('path')).toBe('Shared/docs');
    // A link that only allows looking offers no way to send a file.
    await expect(page.getByLabel('Upload file')).toHaveCount(0);
    await expect(page.locator('input[type="file"]')).toHaveCount(0);
    await page.getByRole('button', { name: 'Open nested' }).click();
    await expect(page.getByText('This shared folder is currently empty.')).toBeVisible();
    expect(sent('files')[1].url.searchParams.get('path')).toBe('Shared/docs/nested');
    await page.getByRole('button', { name: 'Back to shared root' }).click();
    await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
    // Every request, whatever it was for.
    for (const { url, headers } of requests) {
      expect(url.searchParams.get('nodeId')).toBe(nodeId);
      expect(headers['x-node-id']).toBe(nodeId);
      expect(headers['x-session-token']).toBeUndefined();
      expect(headers.authorization).toBeUndefined();
      expect(headers.cookie).toBeUndefined();
      expect(url.searchParams.has('password')).toBe(false);
      expect(url.searchParams.has('shareAccess')).toBe(false);
      expect(url.href).not.toContain('unrelated-owner-secret');
    }
  } finally { await boundary.close(); }
});

test('protected link denies missing and wrong password then unlocks with a grant sent only as a header', async ({ page }) => {
  const requests: { url: string; headers: Record<string, string>; body: string | null }[] = [];
  const keep = (request: import('@playwright/test').Request) => requests.push({ url: request.url(), headers: request.headers(), body: request.postData() });
  await page.route(`**${api}/files*`, route => {
    keep(route.request());
    return route.request().headers()['x-share-access'] === accessToken
      ? route.fulfill({ json: folder })
      : route.fulfill({ status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } });
  });
  await page.route(`**${api}/unlock?*`, route => {
    keep(route.request());
    return route.fulfill(route.request().postDataJSON().password === 'correct share password'
      ? { json: { accessToken, expiresAt: Date.now() + 15 * 60_000 } }
      : { status: 401, json: { error: 'SHARE_PASSWORD_INVALID' } });
  });
  await page.route(`**${api}/download?*`, route => {
    keep(route.request());
    return route.fulfill({ body: fileBytes, contentType: 'application/octet-stream' });
  });
  await load(page);
  await expect(page.getByRole('heading', { name: 'Password required' })).toBeVisible();
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await unlock(page, 'wrong password');
  await expect(page.getByRole('alert')).toContainText('Incorrect password');
  await expect(offered(page)).toHaveCount(0);
  await unlock(page, 'correct share password');
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  const received = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download notes.txt' }).click();
  expect(await readFile((await (await received).path())!, 'utf8')).toBe(fileBytes);
  const download = requests.filter(request => new URL(request.url).pathname === `${api}/download`);
  expect(download).toHaveLength(1);
  expect(download[0].headers['x-share-access']).toBe(accessToken);
  expect(requests.filter(request => request.body).map(request => JSON.parse(request.body!))).toEqual([
    { password: 'wrong password' }, { password: 'correct share password' },
  ]);
  for (const { url, headers } of requests) {
    expect(url).not.toContain(accessToken);
    expect(url).not.toMatch(/password|shareAccess/i);
    expect(headers['x-session-token']).toBeUndefined();
    expect(headers.authorization).toBeUndefined();
  }
  expect(await page.evaluate(() => JSON.stringify([{ ...sessionStorage }, { ...localStorage }, location.href, document.cookie]))).not.toContain(accessToken);
});

test('revoked response removes files and grant without clearing unrelated console session', async ({ page }) => {
  let gone = false;
  let last: Record<string, string> = {};
  await page.route(`**${api}/files*`, route => {
    last = route.request().headers();
    return route.fulfill(gone ? { status: 410, json: { error: 'SHARE_GONE' } } : last['x-share-access'] === accessToken
      ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } });
  });
  await page.route(`**${api}/unlock?*`, route => route.fulfill({ json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await load(page);
  await unlock(page, 'test password');
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  gone = true;
  await page.getByRole('button', { name: 'Refresh shared files' }).click();
  await expect(page.getByRole('alert')).toContainText('expired or been revoked');
  expect(last['x-share-access']).toBe(accessToken);
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await expect(offered(page)).toHaveCount(0);
  const again = page.waitForRequest(`**${api}/files*`);
  await page.getByRole('button', { name: 'Try again' }).click();
  expect((await again).headers()['x-share-access']).toBeUndefined();
  expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBe('unrelated-owner-secret');
});

test('scope denial and rate failure show real errors and recover on refresh', async ({ page }) => {
  let status = 200;
  await page.route(`**${api}/files*`, route => route.fulfill(status === 200
    ? { json: folder } : { status, json: { error: status === 403 ? 'SHARE_PATH_OUT_OF_SCOPE' : 'SHARE_RATE_LIMITED' } }));
  await load(page);
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  status = 403;
  await page.getByRole('button', { name: 'Open nested' }).click();
  await expect(page.getByRole('alert')).toContainText('outside this share');
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await expect(offered(page)).toHaveCount(0);
  status = 429;
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByRole('alert')).toContainText('Too many');
  await expect(offered(page)).toHaveCount(0);
  status = 200;
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
});

test('ordinary URL node parameter also routes the public link explicitly', async ({ page }) => {
  let selected = '';
  await page.route(`**${api}/files*`, route => {
    selected = route.request().headers()['x-node-id'];
    return route.fulfill({ json: folder });
  });
  await page.goto(`${fixture}?nodeId=${nodeId}&v=1#/share/${token}`);
  await page.waitForFunction(() => 'mountPublicShare' in window);
  await page.evaluate(() => (window as any).mountPublicShare());
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  expect(selected).toBe(nodeId);
});

test('missing node never guesses identity from token or sends a request', async ({ page }) => {
  let calls = 0;
  await page.route(url => url.pathname.startsWith('/api/'), route => { calls++; return route.fulfill({ json: folder }); });
  await load(page, false);
  await expect(page.getByRole('alert')).toContainText("This share link isn't complete");
  await expect(offered(page)).toHaveCount(0);
  expect(calls).toBe(0);
});

const fileShare = { ...folder, path: 'Shared/docs/notes.txt', isDirectory: false, permission: 'READ_WRITE', items: [folder.items[0]] };

test('file share lists its exact file and never offers folder upload', async ({ page }) => {
  await page.route(`**${api}/files*`, route => route.fulfill({ json: fileShare }));
  await load(page);
  await expect(page.getByRole('button', { name: 'Download notes.txt' })).toBeVisible();
  await expect(page.getByRole('button', { name: /^Open / })).toHaveCount(0);
  await expect(page.getByLabel('Upload file')).toHaveCount(0);
  await expect(page.locator('input[type="file"]')).toHaveCount(0);
  await expect(page.getByText('Look only', { exact: true })).toBeVisible();
});

test('file share never offers a folder archive', async ({ page }) => {
  await page.route(`**${api}/files*`, route => route.fulfill({ json: fileShare }));
  await load(page);
  await expect(page.getByRole('button', { name: 'Download notes.txt' })).toBeVisible();
  // All the page's buttons, so that a page gone blank can't pass for one without the archive.
  await expect(page.getByRole('main').getByRole('button')).toHaveText(['Refresh', 'Download']);
});

test('read write ordinary upload sends exact bytes filename and path with no unrelated session', async ({ page }) => {
  let upload: { url: URL; headers: Record<string, string>; bytes: string | null } | undefined;
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, permission: 'READ_WRITE' } }));
  await page.route(`**${api}/upload*`, route => {
    upload = { url: new URL(route.request().url()), headers: route.request().headers(), bytes: route.request().postData() };
    return route.fulfill({ json: { success: true } });
  });
  await load(page);
  await expect(page.getByText('You can look and add files')).toBeVisible();
  await page.getByLabel('Upload file').setInputFiles({ name: 'small notes.txt', mimeType: 'text/plain', buffer: Buffer.from('verified bytes') });
  await expect(page.getByRole('status').filter({ hasText: 'Upload complete' })).toBeVisible();
  expect(upload!.url.searchParams.get('filename')).toBe('small notes.txt');
  expect(upload!.url.searchParams.get('path')).toBe('Shared/docs');
  expect(upload!.headers['x-node-id']).toBe(nodeId);
  expect(upload!.headers['x-session-token']).toBeUndefined();
  expect(upload!.headers.authorization).toBeUndefined();
  expect(upload!.bytes).toBe('verified bytes');
});

test('a file that was not added is never called added, and says why', async ({ page }) => {
  let answer: { status?: number; json: unknown } | 'lost' = { status: 409, json: { error: 'SHARE_FILE_EXISTS' } };
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, permission: 'READ_WRITE' } }));
  await page.route(`**${api}/upload*`, route => answer === 'lost' ? route.abort('failed') : route.fulfill(answer));
  await load(page);
  for (const [given, says] of [
    [{ status: 409, json: { error: 'SHARE_FILE_EXISTS' } }, 'already has a file called “small.txt”'],
    [{ status: 413, json: { error: 'SHARE_BODY_TOO_LARGE' } }, 'too large to add through a link'],
    [{ status: 403, json: { error: 'PERMISSION_DENIED' } }, 'doesn’t let you add files here'],
    [{ status: 429, json: { error: 'SHARE_RATE_LIMITED' } }, 'Too many'],
    [{ status: 503, json: { error: 'SHARE_STORAGE_UNAVAILABLE' } }, "wasn't added"],
    [{ json: {} }, "didn't confirm this file"],
    ['lost', 'Refresh to see whether it was added'],
  ] as const) {
    answer = given;
    await page.getByLabel('Upload file').setInputFiles({ name: 'small.txt', mimeType: 'text/plain', buffer: Buffer.from('bytes') });
    await expect(page.getByRole('alert')).toContainText(says);
    await expect(page.getByText(/Upload complete|Uploading/)).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Add a file' })).toBeEnabled();
  }
  answer = { status: 410, json: { error: 'SHARE_GONE' } };
  await page.getByLabel('Upload file').setInputFiles({ name: 'small.txt', mimeType: 'text/plain', buffer: Buffer.from('bytes') });
  await expect(page.getByRole('alert')).toContainText('expired or been revoked');
  await expect(offered(page)).toHaveCount(0);
});

test('opening another link while a file is being added starts afresh there', async ({ page }) => {
  const otherToken = 'B'.repeat(43);
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, permission: 'READ_WRITE' } }));
  await page.route(`**${api}/upload*`, () => { /* never answered */ });
  await page.route(`**/api/share/${otherToken}/files*`, route => route.fulfill({ json: { path: 'Other', permission: 'READ_WRITE', isDirectory: true, items: [] } }));
  await load(page);
  const left = page.waitForEvent('requestfailed', request => request.url().includes(`${api}/upload`));
  await page.getByLabel('Upload file').setInputFiles({ name: 'small.txt', mimeType: 'text/plain', buffer: Buffer.from('bytes') });
  await expect(page.getByText('Uploading small.txt')).toBeVisible();
  await page.evaluate(({ token, node }) => { window.location.hash = `/share/${token}?nodeId=${node}&v=1`; }, { token: otherToken, node: nodeId });
  await left;
  await expect(page.getByRole('button', { name: 'Add a file' })).toBeEnabled();
  await expect(page.getByText(/Uploading|Upload complete/)).toHaveCount(0);
});

test('protected uploads use the grant and no unrelated session', async ({ page }) => {
  let uploadHeaders: Record<string, string> | undefined;
  await protect(page, { ...folder, permission: 'READ_WRITE' });
  await page.route(`**${api}/unlock?*`, route => route.fulfill({ json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await page.route(`**${api}/upload*`, route => {
    uploadHeaders = route.request().headers();
    return route.fulfill({ json: { success: true } });
  });
  await load(page);
  await unlock(page, 'test password');
  await expect(page.getByText('You can look and add files')).toBeVisible();
  await page.getByLabel('Upload file').setInputFiles({ name: 'small.txt', mimeType: 'text/plain', buffer: Buffer.from('protected bytes') });
  await expect(page.getByRole('status').filter({ hasText: 'Upload complete' })).toBeVisible();
  expect(uploadHeaders!['x-share-access']).toBe(accessToken);
  expect(uploadHeaders!['x-session-token']).toBeUndefined();
});

test('a grant expires out of component memory', async ({ page }) => {
  await page.clock.install();
  const lists = await protect(page);
  await page.route(`**${api}/unlock?*`, async route => route.fulfill({ json: { accessToken, expiresAt: await page.evaluate(() => Date.now()) + 60_000 } }));
  await load(page);
  await unlock(page, 'test password');
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  expect(lists.at(-1)!['x-share-access']).toBe(accessToken);
  await page.clock.fastForward(60_001);
  await expect(page.getByRole('heading', { name: 'Password required' })).toBeVisible();
  await expect(page.getByRole('alert')).toContainText('Your access ended');
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await expect(offered(page)).toHaveCount(0);
  const again = page.waitForRequest(`**${api}/files*`);
  await page.getByRole('button', { name: 'Try again' }).click();
  expect((await again).headers()['x-share-access']).toBeUndefined();
});

test('identity change cannot reuse another share grant', async ({ page }) => {
  const otherToken = 'B'.repeat(43);
  const otherNode = 'B'.repeat(64);
  let secondHeaders: Record<string, string> | undefined;
  await protect(page);
  await page.route(`**${api}/unlock?*`, route => route.fulfill({ json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await page.route(`**/api/share/${otherToken}/files*`, route => {
    secondHeaders = route.request().headers();
    return route.fulfill({ status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } });
  });
  await load(page);
  await unlock(page, 'test password');
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  await page.evaluate(({ token, node }) => { window.location.hash = `/share/${token}?nodeId=${node}&v=1`; }, { token: otherToken, node: otherNode });
  await expect(page.getByRole('heading', { name: 'Password required' })).toBeVisible();
  expect(secondHeaders!['x-share-access']).toBeUndefined();
  expect(secondHeaders!['x-node-id']).toBe(otherNode);
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await expect(offered(page)).toHaveCount(0);
});

test('a grant for one share never goes along to another that needs no password', async ({ page }) => {
  const otherToken = 'B'.repeat(43);
  const otherNode = 'B'.repeat(64);
  const sent: Record<string, string>[] = [];
  await protect(page);
  await page.route(`**${api}/unlock?*`, route => route.fulfill({ json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await page.route(`**/api/share/${otherToken}/**`, route => {
    sent.push(route.request().headers());
    return route.fulfill(new URL(route.request().url()).pathname.endsWith('/files')
      ? { json: { ...folder, path: 'Other', items: [{ ...folder.items[0], name: 'other.txt', path: 'Other/other.txt' }] } }
      : { body: fileBytes, contentType: 'application/octet-stream' });
  });
  await load(page);
  await unlock(page, 'test password');
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  await page.evaluate(({ token, node }) => { window.location.hash = `/share/${token}?nodeId=${node}&v=1`; }, { token: otherToken, node: otherNode });
  const received = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download other.txt' }).click();
  await received;
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  expect(sent).toHaveLength(2);
  for (const headers of sent) {
    expect(headers['x-share-access']).toBeUndefined();
    expect(headers['x-node-id']).toBe(otherNode);
  }
});

test('out of scope listing is never rendered as a downloadable file', async ({ page }) => {
  let sibling = true;
  await page.route(`**${api}/files*`, route => route.fulfill({ json: sibling
    ? { ...folder, items: [{ ...folder.items[0], path: 'Shared/docs-sibling/notes.txt' }] } : folder }));
  await load(page);
  await expect(page.getByRole('alert')).toContainText("sent back a list we couldn't read");
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await expect(offered(page)).toHaveCount(0);
  // The same list with the path inside the share is shown: the path alone was refused.
  sibling = false;
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByRole('button', { name: 'Download notes.txt' })).toBeVisible();
});

test('ordinary oversized upload is rejected before any network write', async ({ page }) => {
  let uploads = 0;
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, permission: 'READ_WRITE' } }));
  await page.route(`**${api}/upload*`, route => { uploads++; return route.fulfill({ json: { success: true } }); });
  await load(page);
  await expect(page.getByText('You can look and add files')).toBeVisible();
  await page.getByLabel('Upload file').setInputFiles({ name: 'large.bin', mimeType: 'application/octet-stream', buffer: Buffer.alloc(25 * 1024 * 1024 + 1) });
  await expect(page.getByRole('alert')).toContainText('limited to 25 MiB');
  expect(uploads).toBe(0);
});

test('unlock rate denial recovers without a fabricated successful grant', async ({ page }) => {
  let throttled = true;
  const lists = await protect(page);
  await page.route(`**${api}/unlock?*`, route => route.fulfill(throttled
    ? { status: 429, json: { error: 'SHARE_RATE_LIMITED' } } : { json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await load(page);
  await unlock(page, 'test password');
  await expect(page.getByRole('alert')).toContainText('Too many');
  await expect(offered(page)).toHaveCount(0);
  expect(lists.every(headers => !headers['x-share-access'])).toBe(true);
  throttled = false;
  await unlock(page, 'test password');
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
});

test('creation closes clear typed passwords and backend denial never produces a link', async ({ page }) => {
  let calls = 0;
  await page.route('**/api/shares', route => {
    calls++;
    return route.fulfill({ status: 403, json: { error: 'PERMISSION_DENIED' } });
  });
  await creation(page);
  await page.getByLabel('Require a password').check();
  await page.getByLabel('New share password').fill('sensitive typed password');
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(page.getByText('Share dialog closed')).toBeVisible();
  expect(calls).toBe(0);
  await page.evaluate(node => (window as any).mountShareCreation(node), nodeId);
  await page.getByLabel('Require a password').check();
  await expect(page.getByLabel('New share password')).toHaveValue('');
  await page.getByLabel('New share password').fill('new protected password');
  await page.getByRole('button', { name: 'Create link' }).click();
  await expect(page.getByRole('alert')).toContainText('not allowed to share that');
  expect(calls).toBe(1);
  await expectNoLink(page);
});

test('backend protection or selected node mismatch cannot be presented as link success', async ({ page }) => {
  let answer: Record<string, unknown> = { passwordProtected: false };
  await page.route('**/api/shares', route => route.fulfill({ json: created(answer) }));
  await creation(page);
  await page.getByLabel('Require a password').check();
  await page.getByLabel('New share password').fill('test protected password');
  await page.getByRole('button', { name: 'Create link' }).click();
  await expect(page.getByRole('alert')).toContainText('didn’t confirm the link’s settings');
  await expectNoLink(page);
  answer = { passwordProtected: true, shareUrl: `http://127.0.0.1:4175/#/share/${token}?nodeId=${'B'.repeat(64)}&v=1` };
  await page.getByRole('button', { name: 'Create link' }).click();
  await expect(page.getByRole('alert')).toContainText('didn’t send back a working link');
  await expectNoLink(page);
  // The same answer with both right is accepted: nothing else was wrong with the two above.
  answer = { passwordProtected: true };
  await page.getByRole('button', { name: 'Create link' }).click();
  await expect(page.getByLabel('Confirmed share link')).toHaveValue(created().shareUrl);
});

test('password creation cannot send an empty password or claim protection without validated response', async ({ page }) => {
  const bodies: any[] = [];
  let malformed = false;
  await page.route('**/api/shares', route => {
    bodies.push(route.request().postDataJSON());
    return route.fulfill({ json: malformed ? created({ shareUrl: '' }) : created({ permission: 'READ_WRITE', passwordProtected: true }) });
  });
  await creation(page);
  await page.getByLabel('Require a password').check();
  await page.getByRole('button', { name: 'Create link' }).click();
  await expect(page.getByRole('alert')).toContainText('8–1024');
  expect(bodies).toHaveLength(0);
  await page.getByLabel('New share password').fill('synthetic protected password');
  await page.getByRole('button', { name: /^Contributor/ }).click();
  await page.getByRole('button', { name: 'Create link' }).click();
  await expect(page.getByText('Link ready', { exact: true })).toBeVisible();
  await expect(page.getByLabel('Confirmed share link')).toHaveValue(created().shareUrl);
  expect(bodies).toEqual([{ path: 'Shared/docs', permission: 'READ_WRITE', expiresInHours: 24,
    passwordProtected: true, password: 'synthetic protected password' }]);
  // Still says the link is protected, and no longer holds the password.
  await expect(page.getByLabel('Require a password')).toBeChecked();
  await expect(page.getByLabel('New share password')).toHaveValue('');
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(page.getByText('Share dialog closed')).toBeVisible();
  malformed = true;
  await page.evaluate(node => (window as any).mountShareCreation(node), nodeId);
  await page.getByRole('button', { name: 'Create link' }).click();
  await expect(page.getByRole('alert')).toContainText('didn’t send back a working link');
  await expectNoLink(page);
});
