import { expect, test, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import { startShareBoundary } from './public-share-http-fixture';

const fixture = '/tests/relay-auth/public-share-fixture.html';
const token = 'S'.repeat(43);
const nodeId = 'A'.repeat(64);
const accessToken = 'G'.repeat(43);
const api = `/api/share/${token}`;
const folder = { path: 'Shared/docs', permission: 'READ_ONLY', isDirectory: true, items: [
  { name: 'notes.txt', path: 'Shared/docs/notes.txt', isDirectory: false, size: 12, lastModified: 1 },
  { name: 'nested', path: 'Shared/docs/nested', isDirectory: true, size: 0, lastModified: 1 },
] };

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

test('public folder navigation and download URLs use explicit node and never console session', async ({ page }) => {
  const requests: { url: URL; headers: Record<string, string> }[] = [];
  let downloadHeaders: Record<string, string> | undefined;
  const boundary = await startShareBoundary((request, response) => {
    const url = new URL(request.url!, 'http://boundary.invalid');
    if (url.pathname === `${api}/download`) {
      downloadHeaders = request.headers as Record<string, string>;
      response.setHeader('Content-Type', 'text/plain');
      response.setHeader('Content-Disposition', 'attachment; filename="notes.txt"');
      response.end('downloaded verified bytes');
    } else if (url.pathname === `${api}/files`) {
      requests.push({ url, headers: request.headers as Record<string, string> });
      const path = url.searchParams.get('path');
      response.setHeader('Content-Type', 'application/json');
      response.end(JSON.stringify(path && path !== folder.path ? { ...folder, path, items: [] } : folder));
    } else { response.writeHead(404); response.end(); }
  });
  try {
  await load(page, true, boundary.baseUrl);
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  const download = page.getByRole('link', { name: 'Download notes.txt' });
  const url = new URL((await download.getAttribute('href'))!, 'http://127.0.0.1:4175');
  expect(url.pathname).toBe(`${api}/download`);
  expect(url.searchParams.get('path')).toBe('Shared/docs/notes.txt');
  expect(url.searchParams.get('nodeId')).toBe(nodeId);
  expect(url.searchParams.has('password')).toBe(false);
  expect(url.searchParams.has('shareAccess')).toBe(false);
  const received = page.waitForEvent('download');
  await download.click();
  const downloaded = await received;
  expect(downloaded.suggestedFilename()).toBe('notes.txt');
  expect(await readFile((await downloaded.path())!, 'utf8')).toBe('downloaded verified bytes');
  expect(downloadHeaders!['x-session-token']).toBeUndefined();
  expect(downloadHeaders!.authorization).toBeUndefined();
  await expect(page.getByRole('button', { name: 'Download All' })).toHaveCount(0);
  await expect(page.getByLabel('Upload file')).toHaveCount(0);
  await page.getByRole('button', { name: 'Open nested' }).click();
  await expect(page.getByText('This shared folder is empty.')).toBeVisible();
  expect(requests[1].url.searchParams.get('path')).toBe('Shared/docs/nested');
  expect(requests.every(request => request.headers['x-node-id'] === nodeId)).toBe(true);
  expect(requests.every(request => !request.headers['x-session-token'] && !request.headers.authorization)).toBe(true);
  await page.getByRole('button', { name: 'Back to shared root' }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  } finally { await boundary.close(); }
});

test('protected link denies missing and wrong password then unlocks with header grant and opaque download query', async ({ page }) => {
  const requests: { url: string; headers: Record<string, string>; body: string | null }[] = [];
  await page.route(`**${api}/files*`, route => {
    requests.push({ url: route.request().url(), headers: route.request().headers(), body: route.request().postData() });
    return route.request().headers()['x-share-access'] === accessToken
      ? route.fulfill({ json: folder })
      : route.fulfill({ status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } });
  });
  await page.route(`**${api}/unlock`, route => {
    const request = route.request();
    requests.push({ url: request.url(), headers: request.headers(), body: request.postData() });
    return route.fulfill(request.postDataJSON().password === 'correct share password'
      ? { json: { accessToken, expiresAt: Date.now() + 15 * 60_000 } }
      : { status: 401, json: { error: 'SHARE_PASSWORD_INVALID' } });
  });
  await load(page);
  await expect(page.getByRole('heading', { name: 'Password required' })).toBeVisible();
  await expect(page.getByText('notes.txt', { exact: true })).toHaveCount(0);
  await page.getByLabel('Share password').fill('wrong password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await expect(page.getByRole('alert')).toContainText('Incorrect password');
  await page.getByLabel('Share password').fill('correct share password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  const href = (await page.getByRole('link', { name: 'Download notes.txt' }).getAttribute('href'))!;
  expect(new URL(href, 'http://127.0.0.1:4175').searchParams.get('shareAccess')).toBe(accessToken);
  expect(href).not.toContain('password');
  expect(requests.filter(request => request.body).map(request => JSON.parse(request.body!))).toEqual([
    { password: 'wrong password' }, { password: 'correct share password' },
  ]);
  expect(requests.every(request => !request.headers['x-session-token'] && !request.headers.authorization)).toBe(true);
  expect(await page.evaluate(() => JSON.stringify(sessionStorage))).not.toContain(accessToken);
});

test('revoked response removes files and grant without clearing unrelated console session', async ({ page }) => {
  let gone = false;
  await page.route(`**${api}/files*`, route => route.fulfill(gone
    ? { status: 410, json: { error: 'SHARE_GONE' } } : route.request().headers()['x-share-access'] === accessToken
      ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock`, route => route.fulfill({ json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await load(page);
  await page.getByLabel('Share password').fill('test password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  gone = true;
  await page.getByRole('button', { name: 'Refresh shared files' }).click();
  await expect(page.getByRole('alert')).toContainText('expired or been revoked');
  await expect(page.getByRole('link', { name: 'Download notes.txt' })).toHaveCount(0);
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
  await expect(page.getByRole('link', { name: 'Download notes.txt' })).toHaveCount(0);
  status = 429;
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByRole('alert')).toContainText('Too many');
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
  await page.route(`**${api}/**`, route => { calls++; return route.fulfill({ json: folder }); });
  await load(page, false);
  await expect(page.getByRole('alert')).toContainText('missing its node ID');
  expect(calls).toBe(0);
});

test('file share lists its exact file and never offers folder upload or archive', async ({ page }) => {
  await page.route(`**${api}/files*`, route => route.fulfill({ json: {
    ...folder, path: 'Shared/docs/notes.txt', isDirectory: false, permission: 'READ_WRITE', items: [folder.items[0]],
  } }));
  await load(page);
  await expect(page.getByRole('link', { name: 'Download notes.txt' })).toBeVisible();
  await expect(page.getByLabel('Upload file')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Download All' })).toHaveCount(0);
});

test('read write ordinary upload sends exact bytes filename and path with no unrelated session', async ({ page }) => {
  let upload: { url: URL; headers: Record<string, string>; bytes: string | null } | undefined;
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, permission: 'READ_WRITE' } }));
  await page.route(`**${api}/upload*`, route => {
    upload = { url: new URL(route.request().url()), headers: route.request().headers(), bytes: route.request().postData() };
    return route.fulfill({ json: { success: true } });
  });
  await load(page);
  await page.getByLabel('Upload file').setInputFiles({ name: 'small notes.txt', mimeType: 'text/plain', buffer: Buffer.from('verified bytes') });
  await expect(page.getByRole('status')).toContainText('Upload complete');
  expect(upload!.url.searchParams.get('filename')).toBe('small notes.txt');
  expect(upload!.url.searchParams.get('path')).toBe('Shared/docs');
  expect(upload!.headers['x-node-id']).toBe(nodeId);
  expect(upload!.headers['x-session-token']).toBeUndefined();
  expect(upload!.bytes).toBe('verified bytes');
});

test('protected uploads use a grant and a grant expires out of component memory', async ({ page }) => {
  await page.clock.install();
  const expiresAt = await page.evaluate(() => Date.now() + 5000);
  let uploadHeaders: Record<string, string> | undefined;
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === accessToken
    ? { json: { ...folder, permission: 'READ_WRITE' } } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock`, route => route.fulfill({ json: { accessToken, expiresAt } }));
  await page.route(`**${api}/upload*`, route => {
    uploadHeaders = route.request().headers();
    return route.fulfill({ json: { success: true } });
  });
  await load(page);
  await page.getByLabel('Share password').fill('test password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await page.getByLabel('Upload file').setInputFiles({ name: 'small.txt', mimeType: 'text/plain', buffer: Buffer.from('protected bytes') });
  await expect(page.getByRole('status')).toContainText('Upload complete');
  expect(uploadHeaders!['x-share-access']).toBe(accessToken);
  expect(uploadHeaders!['x-session-token']).toBeUndefined();
  await page.clock.fastForward(5001);
  await expect(page.getByRole('heading', { name: 'Password required' })).toBeVisible();
  await expect(page.getByRole('alert')).toContainText('expired');
  await expect(page.getByRole('link', { name: 'Download notes.txt' })).toHaveCount(0);
});

test('identity change cannot reuse another share grant', async ({ page }) => {
  const otherToken = 'B'.repeat(43);
  const otherNode = 'B'.repeat(64);
  let secondHeaders: Record<string, string> | undefined;
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === accessToken
    ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock`, route => route.fulfill({ json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await page.route(`**/api/share/${otherToken}/files*`, route => {
    secondHeaders = route.request().headers();
    return route.fulfill({ status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } });
  });
  await load(page);
  await page.getByLabel('Share password').fill('test password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
  await page.evaluate(({ token, node }) => { window.location.hash = `/share/${token}?nodeId=${node}&v=1`; }, { token: otherToken, node: otherNode });
  await expect(page.getByRole('heading', { name: 'Password required' })).toBeVisible();
  expect(secondHeaders!['x-share-access']).toBeUndefined();
  expect(secondHeaders!['x-node-id']).toBe(otherNode);
  await expect(page.getByRole('link', { name: 'Download notes.txt' })).toHaveCount(0);
});

test('out of scope listing is never rendered as a downloadable file', async ({ page }) => {
  await page.route(`**${api}/files*`, route => route.fulfill({ json: {
    ...folder, items: [{ ...folder.items[0], path: 'Shared/docs-sibling/private.txt' }],
  } }));
  await load(page);
  await expect(page.getByRole('alert')).toContainText('out-of-scope');
  await expect(page.getByRole('link', { name: 'Download notes.txt' })).toHaveCount(0);
});

test('ordinary oversized upload is rejected before any network write', async ({ page }) => {
  let uploads = 0;
  await page.route(`**${api}/files*`, route => route.fulfill({ json: { ...folder, permission: 'READ_WRITE' } }));
  await page.route(`**${api}/upload*`, route => { uploads++; return route.fulfill({ json: { success: true } }); });
  await load(page);
  await page.getByLabel('Upload file').setInputFiles({ name: 'large.bin', mimeType: 'application/octet-stream', buffer: Buffer.alloc(25 * 1024 * 1024 + 1) });
  await expect(page.getByRole('alert')).toContainText('limited to 25 MiB');
  expect(uploads).toBe(0);
});

test('unlock rate denial recovers without a fabricated successful grant', async ({ page }) => {
  let throttled = true;
  await page.route(`**${api}/files*`, route => route.fulfill(route.request().headers()['x-share-access'] === accessToken
    ? { json: folder } : { status: 401, json: { error: 'SHARE_PASSWORD_REQUIRED' } }));
  await page.route(`**${api}/unlock`, route => route.fulfill(throttled
    ? { status: 429, json: { error: 'SHARE_RATE_LIMITED' } } : { json: { accessToken, expiresAt: Date.now() + 60_000 } }));
  await load(page);
  await page.getByLabel('Share password').fill('test password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await expect(page.getByRole('alert')).toContainText('Too many');
  await expect(page.getByRole('link', { name: 'Download notes.txt' })).toHaveCount(0);
  throttled = false;
  await page.getByLabel('Share password').fill('test password');
  await page.getByRole('button', { name: 'Unlock share' }).click();
  await expect(page.getByText('notes.txt', { exact: true })).toBeVisible();
});

test('creation closes clear typed passwords and backend denial never produces a link', async ({ page }) => {
  let calls = 0;
  await page.route('**/api/shares', route => {
    calls++;
    return route.fulfill({ status: 403, json: { error: 'PERMISSION_DENIED' } });
  });
  await creation(page);
  await page.getByRole('switch', { name: 'Password Protection' }).click();
  await page.getByLabel('Share password').fill('sensitive typed password');
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(page.getByText('Share dialog closed')).toBeVisible();
  expect(calls).toBe(0);
  await page.evaluate(node => (window as any).mountShareCreation(node), nodeId);
  await page.getByRole('switch', { name: 'Password Protection' }).click();
  await expect(page.getByLabel('Share password')).toHaveValue('');
  await page.getByLabel('Share password').fill('new protected password');
  await page.getByRole('button', { name: 'Generate Link' }).click();
  await expect(page.getByRole('alert')).toContainText('cannot create this share');
  await expect(page.getByRole('heading', { name: 'Link Ready' })).toHaveCount(0);
});

test('backend protection or selected node mismatch cannot be presented as link success', async ({ page }) => {
  let wrongNode = false;
  await page.route('**/api/shares', route => route.fulfill({ json: {
     token, shareUrl: `http://127.0.0.1:4175/#/share/${token}?nodeId=${wrongNode ? 'B'.repeat(64) : nodeId}&v=1`,
    permission: 'READ_ONLY', passwordProtected: wrongNode, expiresAt: Date.now() + 86_400_000,
  } }));
  await creation(page);
  await page.getByRole('switch', { name: 'Password Protection' }).click();
  await page.getByLabel('Share password').fill('test protected password');
  await page.getByRole('button', { name: 'Generate Link' }).click();
  await expect(page.getByRole('alert')).toContainText('requested protection and permissions');
  await expect(page.getByRole('heading', { name: 'Link Ready' })).toHaveCount(0);
  wrongNode = true;
  await page.getByRole('button', { name: 'Generate Link' }).click();
  await expect(page.getByRole('alert')).toContainText('valid share link');
  await expect(page.getByRole('heading', { name: 'Link Ready' })).toHaveCount(0);
});

test('password creation cannot send an empty password or claim protection without validated response', async ({ page }) => {
  const bodies: any[] = [];
  let malformed = false;
  await page.route('**/api/shares', route => {
    bodies.push(route.request().postDataJSON());
    return route.fulfill({ json: malformed ? { token, shareUrl: '' } : {
       token, shareUrl: `http://127.0.0.1:4175/#/share/${token}?nodeId=${nodeId}&v=1`,
      permission: 'READ_WRITE', passwordProtected: true, expiresAt: Date.now() + 86_400_000,
    } });
  });
  await creation(page);
  await page.getByRole('switch', { name: 'Password Protection' }).click();
  await page.getByRole('button', { name: 'Generate Link' }).click();
  await expect(page.getByRole('alert')).toContainText('8–1024');
  expect(bodies).toHaveLength(0);
  await page.getByLabel('Share password').fill('synthetic protected password');
  await page.getByRole('button', { name: 'Read & Write' }).click();
  await page.getByRole('button', { name: 'Generate Link' }).click();
  await expect(page.getByRole('heading', { name: 'Link Ready' })).toBeVisible();
  expect(bodies[0]).toEqual({ path: 'Shared/docs', permission: 'READ_WRITE', expiresInHours: 24,
    passwordProtected: true, password: 'synthetic protected password' });
  await expect(page.getByText('Password required', { exact: false })).toBeVisible();
  await expect(page.getByLabel('Share password')).toHaveCount(0);
  await page.getByRole('button', { name: 'Done', exact: true }).click();
  await expect(page.getByText('Share dialog closed')).toBeVisible();
  malformed = true;
  await page.evaluate(node => (window as any).mountShareCreation(node), nodeId);
  await page.getByRole('button', { name: 'Generate Link' }).click();
  await expect(page.getByRole('alert')).toContainText('valid share link');
  await expect(page.getByRole('heading', { name: 'Link Ready' })).toHaveCount(0);
});
