import { expect, test, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';

const nodeId = 'A'.repeat(64);
const token = 'S'.repeat(43);
const grant = 'G'.repeat(43);
const api = `/api/share/${token}`;
const publicRoute = `/#/share/${token}?nodeId=${nodeId}&v=1`;
const fixture = '/tests/relay-auth/ui-repair-shares-fixture.html';
const folder = { path: 'Shared/docs', permission: 'READ_ONLY', isDirectory: true, items: [
  { name: 'notes.txt', path: 'Shared/docs/notes.txt', isDirectory: false, size: 14, lastModified: 1 },
] };

// API/UI assertions must not depend on Google font hosts completing a page load.
test.beforeEach(async ({ page }) => {
  await page.route('https://fonts.googleapis.com/**', route => route.fulfill({ contentType: 'text/css', body: '' }));
  await page.route('https://fonts.gstatic.com/**', route => route.abort());
});

async function protectedShare(page: Page, acceptLegacyUnlock = false) {
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === grant
    ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/${acceptLegacyUnlock ? '{unlock,auth}' : 'unlock'}*`, route => route.fulfill({
    json: { accessToken: grant, expiresAt: Date.now() + 60_000 },
  }));
  await page.goto(publicRoute);
  await page.getByLabel('Share password', { exact: true }).fill('synthetic password');
  await page.getByRole('button', { name: 'Unlock share', exact: true }).click();
}

test('V2 public network failure shows an error, no fabricated files, and retry recovers', async ({ page }) => {
  let offline = true;
  await page.route(`**${api}/files*`, route => offline ? route.abort('failed') : route.fulfill({ json: folder }));
  await page.goto(publicRoute);
  await expect(page.getByRole('alert')).toContainText(/connect|load|network/i);
  await expect(page.getByRole('button', { name: /Download/ })).toHaveCount(0);
  await expect(page.getByText(/Shared_Photos_2026|Presentation_Final/)).toHaveCount(0);
  offline = false;
  await page.getByRole('button', { name: 'Try again', exact: true }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
});

test('V2 says a shared folder the phone cannot read is unreadable, not empty', async ({ page }) => {
  let silent = true;
  await page.route(`**${api}/files*`, route => route.fulfill(silent ? { status: 503, json: { error: 'SHARE_STORAGE_UNAVAILABLE' } } : { json: folder }));
  await page.goto(publicRoute);
  await expect(page.getByRole('alert')).toContainText("Can't show this folder right now");
  await expect(page.getByRole('alert')).toContainText("That doesn't mean the folder is empty");
  silent = false;
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
});

test('V2 unlock uses the production endpoint and preserves the exact password', async ({ page }) => {
  let correctEndpoint = false;
  let exactPassword = false;
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === grant
    ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock*`, route => {
    correctEndpoint = route.request().method() === 'POST' && route.request().headers()['x-node-id'] === nodeId;
    exactPassword = route.request().postDataJSON().password === ' synthetic password ';
    return route.fulfill({ json: { accessToken: grant, expiresAt: Date.now() + 60_000 } });
  });
  await page.goto(publicRoute);
  await expect(page.getByLabel('Share password', { exact: true })).toHaveValue('');
  await page.getByLabel('Share password', { exact: true }).fill(' synthetic password ');
  await page.getByRole('button', { name: 'Unlock share', exact: true }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  expect(correctEndpoint && exactPassword).toBe(true);
});

test('V2 protected download sends only a header grant and saves verified successful bytes', async ({ page }) => {
  let headerGrant = false;
  let noSecretQuery = false;
  let noOwnerSession = false;
  await page.addInitScript(() => sessionStorage.setItem('node_session_token', 'unrelated-synthetic-session'));
  await page.route(`**${api}/download*`, route => {
    const request = route.request();
    const url = new URL(request.url());
    headerGrant = request.headers()['x-share-access'] === grant && request.headers()['x-node-id'] === nodeId;
    noOwnerSession = !request.headers()['x-session-token'] && !request.headers().authorization;
    noSecretQuery = !['token', 'shareAccess', 'password'].some(key => url.searchParams.has(key));
    return route.fulfill({ body: 'verified bytes', contentType: 'application/octet-stream' });
  });
  await protectedShare(page, true);
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  const received = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download notes.txt', exact: true }).click();
  const download = await received;
  expect(headerGrant).toBe(true);
  expect(noSecretQuery).toBe(true);
  expect(noOwnerSession).toBe(true);
  expect(download.suggestedFilename()).toBe('notes.txt');
  expect(await readFile((await download.path())!, 'utf8')).toBe('verified bytes');
});

test('V2 denied download shows failure before offering a downloaded error body', async ({ page }) => {
  const downloads: string[] = [];
  page.on('download', event => downloads.push(event.suggestedFilename()));
  await page.route(`**${api}/download*`, route => route.fulfill({ status: 403, json: { error: 'SHARE_PATH_OUT_OF_SCOPE' } }));
  await protectedShare(page, true);
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Download notes.txt', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText(/download|outside/i);
  expect(downloads).toEqual([]);
});

test('V2 share modal password starts empty', async ({ page }) => {
  await page.goto(`${fixture}?mode=link`);
  await page.getByLabel('Require a password', { exact: true }).check();
  await expect(page.getByPlaceholder('At least 8 characters')).toHaveValue('');
});

test('V2 share modal cannot copy or display a capability before server creation', async ({ page }) => {
  await page.goto(`${fixture}?mode=link`);
  await expect(page.getByRole('button', { name: /Copy link/ })).toBeDisabled();
  await expect(page.locator('input[readonly]')).toHaveValue('');
});

test('V2 clipboard denial cannot claim copied success and reports an actionable error', async ({ page }) => {
  await page.addInitScript(() => Object.defineProperty(navigator, 'clipboard', { value: {
    async writeText() { throw new DOMException('Permission denied', 'NotAllowedError'); },
  } }));
  await page.goto(`${fixture}?mode=link`);
  await page.getByRole('button', { name: /Update Permissions|Create link/ }).click();
  await expect(page.locator('input[readonly]')).not.toHaveValue('');
  await page.getByRole('button', { name: /Copy link/ }).click();
  await expect(page.getByRole('alert')).toContainText(/copy|clipboard/i);
  await expect(page.getByRole('button', { name: /Copied/ })).toHaveCount(0);
});

test('V2 share modal shows creation errors and keeps copy disabled', async ({ page }) => {
  await page.goto(`${fixture}?mode=reject`);
  await page.getByRole('button', { name: /Update Permissions|Create link/ }).click();
  await expect(page.getByRole('alert')).toContainText(/denied|create/i);
  await expect(page.getByRole('button', { name: /Copy link/ })).toBeDisabled();
});

test('V2 closing and reopening clears typed passwords and prior links', async ({ page }) => {
  await page.goto(`${fixture}?mode=link`);
  await page.getByLabel('Require a password', { exact: true }).check();
  await page.getByPlaceholder('At least 8 characters').fill('synthetic password');
  await page.getByRole('button', { name: /Update Permissions|Create link/ }).click();
  await expect(page.locator('input[readonly]')).not.toHaveValue('');
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await page.getByRole('button', { name: 'Open share dialog', exact: true }).click();
  await expect(page.locator('input[readonly]')).toHaveValue('');
  await page.getByLabel('Require a password', { exact: true }).check();
  await expect(page.getByPlaceholder('At least 8 characters')).toHaveValue('');
});

function createdShare(origin: string) {
  const createdAt = Date.now();
  return { token, path: 'Shared/docs', isDirectory: true, permission: 'READ_ONLY', passwordProtected: false,
    createdAt, expiresAt: createdAt + 24 * 3_600_000, shareUrl: `${origin}/#/share/${token}?nodeId=${nodeId}&v=1` };
}

test('V2 modal and production create API send exact node contracts and copy only the server link', async ({ page, baseURL }) => {
  let requestValid = false;
  let calls = 0;
  const serverShare = { ...createdShare(baseURL!), permission: 'READ_WRITE', passwordProtected: true };
  serverShare.expiresAt = serverShare.createdAt + 3_600_000;
  await page.route('**/api/shares', route => {
    calls++;
    const body = route.request().postDataJSON();
    requestValid = route.request().method() === 'POST' && body.path === 'Shared/docs' && body.permission === 'READ_WRITE' &&
      body.expiresInHours === 1 && body.passwordProtected === true && body.password === ' synthetic password ' && !('role' in body);
    return route.fulfill({ json: serverShare });
  });
  await page.addInitScript(() => Object.defineProperty(navigator, 'clipboard', { value: {
    async writeText(value: string) { (window as any).copiedShare = value; },
  } }));
  await page.goto(fixture);
  await page.getByRole('button', { name: /Contributor/ }).click();
  await page.getByLabel('Link works for', { exact: true }).selectOption('1h');
  await page.getByLabel('Require a password', { exact: true }).check();
  await page.getByPlaceholder('At least 8 characters').fill(' synthetic password ');
  await page.getByRole('button', { name: 'Create link', exact: true }).click();
  await expect(page.getByLabel('Confirmed share link')).toHaveValue(serverShare.shareUrl);
  expect(requestValid).toBe(true);
  expect(calls).toBe(1);
  await expect(page.getByPlaceholder('At least 8 characters')).toHaveValue('');
  await page.getByRole('button', { name: /Copy link/ }).click();
  await expect(page.getByRole('button', { name: /Copied/ })).toBeVisible();
  expect(await page.evaluate(link => (window as any).copiedShare === link, serverShare.shareUrl)).toBe(true);
  await page.getByLabel('Link works for', { exact: true }).selectOption('7d');
  await expect(page.getByLabel('Confirmed share link')).toHaveValue('');
  await expect(page.getByRole('button', { name: /Copy link/ })).toBeDisabled();
});

for (const [label, mutate] of [
  ['malformed payload', () => ({ shareUrl: 'invalid' })],
  ['wrong node', (share: any) => ({ ...share, shareUrl: share.shareUrl.replace(nodeId, 'B'.repeat(64)) })],
  ['untrusted origin', (share: any) => ({ ...share, shareUrl: share.shareUrl.replace(new URL(share.shareUrl).origin, 'https://untrusted.invalid') })],
  ['inconsistent capability', (share: any) => ({ ...share, token: 'T'.repeat(43) })],
  ['unconfirmed protection', (share: any) => ({ ...share, passwordProtected: false })],
  ['missing protection', (share: any) => ({ ...share, passwordProtected: undefined })],
  ['wrong scope', (share: any) => ({ ...share, path: 'Shared/docs-sibling' })],
  ['wrong permissions', (share: any) => ({ ...share, permission: 'READ_WRITE' })],
  ['wrong item type', (share: any) => ({ ...share, isDirectory: false })],
  ['unconfirmed expiration', (share: any) => ({ ...share, expiresAt: share.createdAt + 7 * 24 * 3_600_000 })],
  ['secret-bearing URL', (share: any) => ({ ...share, shareUrl: `${share.shareUrl}&shareAccess=untrusted` })],
] as const) {
  test(`V2 production create API rejects ${label} without exposing a link`, async ({ page, baseURL }) => {
    await page.route('**/api/shares', route => route.fulfill({ json: mutate({ ...createdShare(baseURL!), passwordProtected: true }) }));
    await page.goto(fixture);
    await page.getByLabel('Require a password', { exact: true }).check();
    await page.getByPlaceholder('At least 8 characters').fill('synthetic password');
    await page.getByRole('button', { name: 'Create link', exact: true }).click();
    await expect(page.getByRole('alert')).toContainText(/working link|didn’t confirm|can’t read/i);
    await expect(page.getByLabel('Confirmed share link')).toHaveValue('');
    await expect(page.getByRole('button', { name: /Copy link/ })).toBeDisabled();
  });
}

test('V2 create failures remain visible and recover without a fabricated capability', async ({ page, baseURL }) => {
  let status = 403;
  await page.route('**/api/shares', route => route.fulfill(status === 200 ? { json: createdShare(baseURL!) }
    : { status, json: { error: 'PERMISSION_DENIED' } }));
  await page.goto(fixture);
  await page.getByRole('button', { name: 'Create link', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('not allowed to share that');
  await expect(page.getByLabel('Confirmed share link')).toHaveValue('');
  status = 401;
  await page.getByRole('button', { name: 'Create link', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Your sign-in ended');
  status = 200;
  await page.getByRole('button', { name: 'Create link', exact: true }).click();
  await expect(page.getByLabel('Confirmed share link')).not.toHaveValue('');
  await expect(page.getByRole('alert')).toHaveCount(0);
});

test('V2 password validation blocks empty protected requests and never offers unsupported policies', async ({ page }) => {
  let calls = 0;
  await page.route('**/api/shares', route => { calls++; return route.fulfill({ status: 400 }); });
  await page.goto(fixture);
  await expect(page.getByRole('button', { name: /Manager/ })).toHaveCount(0);
  await expect(page.getByRole('option', { name: /Single Use/ })).toHaveCount(0);
  await page.getByLabel('Require a password', { exact: true }).check();
  await page.getByRole('button', { name: 'Create link', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('8–1024');
  expect(calls).toBe(0);
});

test('V2 closing a pending creation cannot populate a reopened dialog or enable early copy', async ({ page, baseURL }) => {
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  await page.route('**/api/shares', async route => {
    await pending;
    await route.fulfill({ json: createdShare(baseURL!) });
  });
  await page.goto(fixture);
  const request = page.waitForRequest('**/api/shares');
  await page.getByRole('button', { name: 'Create link', exact: true }).click();
  await request;
  await expect(page.getByRole('button', { name: 'Create link', exact: true })).toBeDisabled();
  await expect(page.getByRole('button', { name: /Copy link/ })).toBeDisabled();
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await page.getByRole('button', { name: 'Open share dialog', exact: true }).click();
  const response = page.waitForResponse('**/api/shares');
  release();
  await (await response).finished();
  await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => resolve())));
  await expect(page.getByLabel('Confirmed share link')).toHaveValue('');
  await expect(page.getByRole('button', { name: /Copy link/ })).toBeDisabled();
});

test('V2 changed share identity never reuses the prior grant', async ({ page }) => {
  let noOldGrant = false;
  const otherToken = 'T'.repeat(43);
  const otherNode = 'B'.repeat(64);
  await page.route(`**/api/share/${otherToken}/files*`, route => {
    noOldGrant = !route.request().headers()['x-share-access'] && route.request().headers()['x-node-id'] === otherNode;
    return route.fulfill({ status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } });
  });
  await protectedShare(page);
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  await page.evaluate(({ nextToken, nextNode }) => { window.location.hash = `/share/${nextToken}?nodeId=${nextNode}&v=1`; }, { nextToken: otherToken, nextNode: otherNode });
  await expect(page.getByRole('heading', { name: 'Password required', exact: true })).toBeVisible();
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  expect(noOldGrant).toBe(true);
});

test('V2 expired grants clear files and memory without persisting bearer access', async ({ page }) => {
  await page.clock.install();
  await page.route(`**${api}/unlock*`, route => route.fulfill({ json: { accessToken: grant, expiresAt: Date.now() + 3000 } }));
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === grant
    ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.goto(publicRoute);
  await page.getByLabel('Share password', { exact: true }).fill('synthetic password');
  await page.getByRole('button', { name: 'Unlock share', exact: true }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  expect(await page.evaluate(value => JSON.stringify([localStorage, sessionStorage]).includes(value), grant)).toBe(false);
  await page.clock.fastForward(3001);
  await expect(page.getByRole('alert')).toContainText('access ended');
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await expect(page.getByLabel('Share password', { exact: true })).toHaveValue('');
});

test('V2 rejects malformed unlock grants without granting file access', async ({ page }) => {
  await page.route(`**${api}/files*`, route => route.fulfill({ status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock*`, route => route.fulfill({ json: { token: grant, expiresAt: Date.now() + 60_000 } }));
  await page.goto(publicRoute);
  await page.getByLabel('Share password', { exact: true }).fill('synthetic password');
  await page.getByRole('button', { name: 'Unlock share', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText("didn't confirm the password");
  await expect(page.getByRole('button', { name: /Download/ })).toHaveCount(0);
});

test('V2 out-of-scope and malformed listing responses never render downloadable files', async ({ page }) => {
  let invalidScope = true;
  await page.route(`**${api}/files*`, route => route.fulfill({ json: invalidScope
    ? { ...folder, items: [{ ...folder.items[0], path: 'Shared/docs-sibling/notes.txt' }] }
    : { ...folder, items: null } }));
  await page.goto(publicRoute);
  await expect(page.getByRole('alert')).toContainText("couldn't read");
  await expect(page.getByRole('button', { name: /Download/ })).toHaveCount(0);
  invalidScope = false;
  await page.getByRole('button', { name: 'Try again', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText("couldn't read");
  await expect(page.getByRole('button', { name: /Download/ })).toHaveCount(0);
});

test('V2 partial download is rejected without saving bytes and can be retried', async ({ page }) => {
  let truncated = true;
  let downloads = 0;
  page.on('download', () => downloads++);
  await page.route(`**${api}/files*`, route => route.fulfill({ json: folder }));
  await page.route(`**${api}/download*`, route => route.fulfill({ body: truncated ? 'partial' : 'verified bytes',
    headers: { 'Content-Length': '14', 'Content-Type': 'application/octet-stream' } }));
  await page.goto(publicRoute);
  await page.getByRole('button', { name: 'Download notes.txt', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('incomplete');
  expect(downloads).toBe(0);
  truncated = false;
  const received = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download notes.txt', exact: true }).click();
  await received;
  expect(downloads).toBe(1);
});

test('V2 folders navigate using scoped listing paths rather than file download', async ({ page }) => {
  let nestedPath = false;
  await page.route(`**${api}/files*`, route => {
    nestedPath = new URL(route.request().url()).searchParams.get('path') === 'Shared/docs/nested';
    return route.fulfill({ json: nestedPath ? { ...folder, path: 'Shared/docs/nested', items: [] }
      : { ...folder, items: [{ name: 'nested', path: 'Shared/docs/nested', isDirectory: true, size: 0 }] } });
  });
  await page.goto(publicRoute);
  await page.getByRole('button', { name: 'Open nested', exact: true }).click();
  await expect(page.getByText('This shared folder is currently empty.', { exact: true })).toBeVisible();
  expect(nestedPath).toBe(true);
  await page.getByRole('button', { name: 'Back to shared root', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Open nested', exact: true })).toBeVisible();
});

test('V2 rate-limited and wrong unlocks remain locked, then recover with the same exact endpoint', async ({ page }) => {
  let unlockStatus = 429;
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === grant
    ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock*`, route => route.fulfill(unlockStatus === 200
    ? { json: { accessToken: grant, expiresAt: Date.now() + 60_000 } }
    : { status: unlockStatus, json: { error: 'SHARE_PASSWORD_INVALID' } }));
  await page.goto(publicRoute);
  await page.getByLabel('Share password', { exact: true }).fill('synthetic password');
  await page.getByRole('button', { name: 'Unlock share', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Too many');
  await expect(page.getByRole('button', { name: /Download/ })).toHaveCount(0);
  unlockStatus = 401;
  await page.getByRole('button', { name: 'Unlock share', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('Incorrect password');
  unlockStatus = 200;
  await page.getByRole('button', { name: 'Unlock share', exact: true }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  await expect(page.getByRole('alert')).toHaveCount(0);
});

test('V2 large downloads fail before requesting bytes when no streaming file sink exists', async ({ page }) => {
  let requests = 0;
  await page.addInitScript(() => Object.defineProperty(window, 'showSaveFilePicker', { value: undefined }));
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder,
    items: [{ ...folder.items[0], size: 50 * 1024 * 1024 + 1 }] } }));
  await page.route(`**${api}/download*`, route => { requests++; return route.abort(); });
  await page.goto(publicRoute);
  await page.getByRole('button', { name: 'Download notes.txt', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('50 MiB');
  expect(requests).toBe(0);
});

test('V2 large downloads stream exact bytes to a file sink and commit only after completion', async ({ page }) => {
  const size = 50 * 1024 * 1024 + 1;
  await page.addInitScript(() => Object.defineProperty(window, 'showSaveFilePicker', { value: async () => ({
    async createWritable() { return {
      async write(bytes: Uint8Array) { (window as any).sinkBytes = ((window as any).sinkBytes || 0) + bytes.byteLength; },
      async close() { (window as any).sinkCommitted = true; },
      async abort() { (window as any).sinkAborted = true; },
    }; },
  }) }));
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, items: [{ ...folder.items[0], size }] } }));
  await page.route(`**${api}/download*`, route => route.fulfill({ body: Buffer.alloc(size, 42), contentType: 'application/octet-stream' }));
  await page.goto(publicRoute);
  await page.getByRole('button', { name: 'Download notes.txt', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as any).sinkCommitted)).toBe(true);
  expect(await page.evaluate(() => (window as any).sinkBytes)).toBe(size);
  expect(await page.evaluate(() => Boolean((window as any).sinkAborted))).toBe(false);
});

test('V2 failed large downloads abort the staged sink without committing an HTTP error body', async ({ page }) => {
  await page.addInitScript(() => Object.defineProperty(window, 'showSaveFilePicker', { value: async () => ({
    async createWritable() { return {
      async write() { (window as any).sinkWritten = true; },
      async close() { (window as any).sinkCommitted = true; },
      async abort() { (window as any).sinkAborted = true; },
    }; },
  }) }));
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder,
    items: [{ ...folder.items[0], size: 50 * 1024 * 1024 + 1 }] } }));
  await page.route(`**${api}/download*`, route => route.fulfill({ status: 503, body: 'Node unavailable' }));
  await page.goto(publicRoute);
  await page.getByRole('button', { name: 'Download notes.txt', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('HTTP 503');
  await expect.poll(() => page.evaluate(() => Boolean((window as any).sinkAborted))).toBe(true);
  expect(await page.evaluate(() => Boolean((window as any).sinkCommitted || (window as any).sinkWritten))).toBe(false);
});

// S13: "Download all" streams the node's zip; completeness is proven by the End-Of-Central-Directory record.
const emptyZip = Buffer.from([0x50, 0x4b, 0x05, 0x06, ...new Array(18).fill(0)]);
test('V2 shared folder downloads all items as a verified zip and rejects a truncated archive', async ({ page }) => {
  await page.addInitScript(() => Object.defineProperty(window, 'showSaveFilePicker', { value: undefined }));
  let truncated = true;
  let downloads = 0;
  page.on('download', () => downloads++);
  await page.route(`**${api}/files*`, route => route.fulfill({ json: folder }));
  await page.route(`**${api}/download-archive*`, route => {
    expect(new URL(route.request().url()).searchParams.get('path')).toBe('Shared/docs');
    return route.fulfill({ body: truncated ? emptyZip.subarray(0, 10) : emptyZip, headers: { 'Content-Type': 'application/zip' } });
  });
  await page.goto(publicRoute);
  await page.getByRole('button', { name: 'Download all (.zip)' }).click();
  await expect(page.getByRole('alert')).toContainText('incomplete');
  expect(downloads).toBe(0);
  truncated = false;
  const received = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download all (.zip)' }).click();
  expect((await received).suggestedFilename()).toBe('docs.zip');
});

test('V2 empty shared folder offers no Download all', async ({ page }) => {
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, items: [] } }));
  await page.goto(publicRoute);
  await expect(page.getByText('This shared folder is currently empty.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Download all (.zip)' })).toHaveCount(0);
});
