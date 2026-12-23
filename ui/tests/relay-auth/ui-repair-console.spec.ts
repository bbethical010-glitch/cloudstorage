import { createHash } from 'node:crypto';
import { expect, test, type Locator, type Page } from '@playwright/test';
import {
  installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE,
  UI_REPAIR_FOLDER, UI_REPAIR_ZIP, UI_REPAIR_NODE_ID, UI_REPAIR_SESSION, type ApiCall, type UiRepairHost,
} from './ui-repair-contract';

const demoNames = /^(Documents|Camera Photos|Audio Recordings|Vacation_Video_4K\.mp4|Project_Proposal_2026\.pdf|Camera_Roll_Sunset\.raw|Family_Archive_Backup\.zip|Enablit_Device_Audit\.pdf|PXL_20250218_142011\.jpg|Voice_Memo_034_Brief\.mp3|Node_Config_Backup\.tar\.gz)$/;
// Positive waits only (something must appear). Matches the config's 10 s expect timeout: headless Chrome 158
// on macOS freezes a new page for 4-6 s on its first text layout (measured 2026-12-14, also on untouched HEAD),
// so a 4 s wait failed whenever the freeze overlapped it. Negative windows below keep their own short timeouts.
const uiTimeout = 10_000;

test.beforeEach(async ({ page }) => {
  await page.route('https://fonts.googleapis.com/**', route => route.fulfill({ contentType: 'text/css', body: '' }));
  await page.route('https://fonts.gstatic.com/**', route => route.abort());
});

// Scope to the real file section: quick-access pins intentionally duplicate names.
const fileSection = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });
const inspector = (page: Page) => page.getByRole('complementary').filter({ hasText: 'File details' });
const authenticationHeading = (page: Page) => page.getByRole('heading', { name: /^(Open your cloud|Sign in to your cloud)$/i });
const errorAlert = (page: Page) => page.getByRole('alert').filter({ hasText: /failed|error|unavailable|denied|permission|cannot|could not|unable|not allowed|incomplete|invalid|HTTP\s*[45]\d\d/i }).first();

async function openConsole(page: Page, host: UiRepairHost) {
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect.poll(() => host.requests('/api/auth/me').length, { timeout: uiTimeout }).toBeGreaterThan(0);
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible({ timeout: uiTimeout });
}

async function openInspector(page: Page) {
  await fileSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  await expect(inspector(page)).toBeVisible();
}

function expectAuthorized(call: ApiCall) {
  expect.soft(call.headers.authorization || call.headers['x-session-token']).toMatch(
    new RegExp(`^(Bearer )?${UI_REPAIR_SESSION}$`),
  );
  expect.soft(call.headers['x-node-id'] || call.url.searchParams.get('nodeId')).toBe(UI_REPAIR_NODE_ID);
}

async function expectRealFilesPreserved(page: Page) {
  await expect(fileSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();
  await expect(page.locator('main').getByText(UI_REPAIR_FOLDER, { exact: true })).toBeVisible();
  await expect(page.locator('main').getByText(demoNames)).toHaveCount(0);
}

async function chooseUpload(page: Page, button: Locator, name: string, bytes: Buffer) {
  const chooser = page.waitForEvent('filechooser', { timeout: uiTimeout });
  await button.click();
  await (await chooser).setFiles({ name, mimeType: 'application/octet-stream', buffer: bytes });
}

async function openTransfers(page: Page) {
  await page.getByRole('navigation').getByRole('button', { name: /Transfers/i }).click();
  await expect(page.getByRole('heading', { name: 'Transfers', exact: true })).toBeVisible();
}

async function expectNoCompletedTransfer(page: Page) {
  await expect(page.getByRole('heading', { name: /Completed History\s*\([1-9]\d*\)/i })).toHaveCount(0);
  await expect(page.getByText(/^[1-9]\d*\s+completed$/i)).toHaveCount(0);
  await expect(page.getByText(/^(Uploaded|Downloaded)$/i)).toHaveCount(0);
}

async function emittedShareLinks(page: Page): Promise<string[]> {
  return page.locator('input[readonly], a[href*="#/share/"]').evaluateAll(elements => elements
    .map(element => element instanceof HTMLInputElement ? element.value : element.getAttribute('href') || '')
    .filter(value => /\/#\/share\//.test(value)));
}

test.describe('UI repair — production console entry and authoritative API outcomes', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('validated owner session renders only the host listing through the production route', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await expectRealFilesPreserved(page);
    expectAuthorized(host.requests('/api/auth/me')[0]);
    expectAuthorized(host.requests('/api/files')[0]);
    expect(host.unexpected).toEqual([]);
  });

  test('code-only connect cannot synthesize an authenticated session when every auth exchange is denied', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await page.goto('/');
    await expect(authenticationHeading(page)).toBeVisible();
    // S17: a short code cannot select a node; the entry takes a console link or node ID.
    await page.getByLabel('Your link or code').fill('123456');
    await page.getByRole('button', { name: /^Continue$/i }).click();

    // A code may select a node or be rejected as unsupported; neither outcome
    // permits a session without an authoritative credential exchange.
    await expect.soft(authenticationHeading(page)).toBeVisible({ timeout: uiTimeout });
    await expect.soft(page.getByRole('alert')).toContainText(/code|password|auth|supported|pair|link from the Enablit app|console link|node ID/i, { timeout: uiTimeout });
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
    expect(host.requests('/api/files')).toHaveLength(0);
    await expect(page.getByText(demoNames)).toHaveCount(0);
  });

  for (const [entryName, entry] of [['root', '/'], ['node route', UI_REPAIR_CONSOLE]] as const) {
    test(`window.Android presence at ${entryName} is not authentication`, async ({ page }) => {
      const host = await installUiRepairHost(page);
      await page.addInitScript(() => {
        // Presence-only bridge: no token or native credential API is provided.
        Object.defineProperty(window, 'Android', { configurable: true, value: {} });
      });
      await page.goto(entry);
      await expect.soft(authenticationHeading(page)).toBeVisible({ timeout: uiTimeout });
      expect(host.requests('/api/files')).toHaveLength(0);
      expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
      await expect(page.getByText(demoNames)).toHaveCount(0);
    });
  }

  test('invalid existing token is validated and removed before any protected listing', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await seedConsoleSession(page, 'ui-repair-revoked-session');
    await page.goto(UI_REPAIR_CONSOLE);
    await expect.poll(() => host.requests('/api/auth/me').length, { timeout: uiTimeout }).toBeGreaterThan(0);
    await expect(authenticationHeading(page)).toBeVisible({ timeout: uiTimeout });
    expect.soft(host.requests('/api/files'), 'Unvalidated cached credentials must not trigger a speculative listing').toHaveLength(0);
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);
    await expect(page.getByText(demoNames)).toHaveCount(0);
  });

  test('failed /api/files renders a recoverable error without substituting demo files or an empty success', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.filesStatus = 503;
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect.poll(() => host.requests('/api/files').length, { timeout: uiTimeout }).toBeGreaterThan(0);
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    await expect.soft(page.getByText(demoNames)).toHaveCount(0);
    await expect(page.getByRole('button', { name: /Try Again|Retry|Reconnect/i })).toBeVisible({ timeout: uiTimeout });
    await expect(page.getByText(/^(This folder is empty|No files here yet|No files yet|Nothing here yet)\.?$/i)).toHaveCount(0);
  });

  test('rejected create-folder leaves the authoritative files intact and reports failure', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await page.getByRole('button', { name: /New folder$/i }).click();
    await page.getByRole('textbox', { name: /Folder Name/i }).fill('rejected-new-folder');
    await page.getByRole('button', { name: /Create folder$/i }).click();
    await expect.poll(() => host.requests('/api/folder', 'POST').length, { timeout: uiTimeout }).toBe(1);
    const call = host.requests('/api/folder', 'POST')[0];
    expectAuthorized(call);
    expect(new URLSearchParams(call.body || '').get('name')).toBe('rejected-new-folder');
    expect(new URLSearchParams(call.body || '').get('path')).toBe('/');
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    await expect(page.locator('main').getByText('rejected-new-folder', { exact: true })).toHaveCount(0);
    await expectRealFilesPreserved(page);
  });

  test('rejected rename keeps the original filename instead of committing an optimistic replacement', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await openInspector(page);
    await inspector(page).getByRole('button', { name: 'Rename', exact: true }).click();
    await page.getByRole('textbox', { name: /New Name/i }).fill('rejected-renamed-note');
    await page.getByRole('button', { name: /Save new name$/i }).click();
    await expect.poll(() => host.requests('/api/rename', 'POST').length, { timeout: uiTimeout }).toBe(1);
    const call = host.requests('/api/rename', 'POST')[0];
    expectAuthorized(call);
    expect(new URLSearchParams(call.body || '').get('path')).toBe('/');
    expect(new URLSearchParams(call.body || '').get('id')).toBe(UI_REPAIR_FILE);
    expect(new URLSearchParams(call.body || '').get('newName')).toBe('rejected-renamed-note.txt');
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    await expect(fileSection(page).getByText('rejected-renamed-note.txt', { exact: true })).toHaveCount(0);
    await expectRealFilesPreserved(page);
  });

  test('rejected delete keeps the real file in the rendered listing', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await openInspector(page);
    await inspector(page).getByRole('button', { name: 'Delete', exact: true }).click();
    await page.getByRole('button', { name: /Delete permanently$/i }).click();
    await expect.poll(() => host.requests('/api/delete', 'DELETE').length, { timeout: uiTimeout }).toBe(1);
    const call = host.requests('/api/delete', 'DELETE')[0];
    expectAuthorized(call);
    expect(call.url.searchParams.get('path')).toBe(`/${UI_REPAIR_FILE}`);
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    await expectRealFilesPreserved(page);
  });

  test('online Upload button dispatches v1 initialization and never completes a denied upload', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    const bytes = Buffer.from([0, 255, 13, 10, 42, 0, 128]);
    await chooseUpload(page, page.getByRole('banner').getByRole('button', { name: /Upload$/i }), 'denied-upload.bin', bytes);
    await expect.soft.poll(() => host.requests('/api/uploads/v1/init', 'POST').length, { timeout: uiTimeout }).toBe(1);
    const init = host.requests('/api/uploads/v1/init', 'POST')[0];
    if (init) {
      expectAuthorized(init);
      expect(JSON.parse(init.body || '{}')).toMatchObject({
        version: 1, filename: 'denied-upload.bin', totalSize: bytes.length,
        sha256: createHash('sha256').update(bytes).digest('hex'),
      });
    }
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    await expectRealFilesPreserved(page);
    await openTransfers(page);
    // The original fake path completes after three 300 ms ticks. Observe beyond
    // that bound; an immediate negative assertion would miss the regression.
    await page.waitForTimeout(1_200);
    await expectNoCompletedTransfer(page);
    expect(host.uploadedBytes().length).toBe(0);
  });

  test('Transfers Send Files Now sends the exact source bytes but rejects failed final publication', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.uploadMode = 'reject-complete';
    await openConsole(page, host);
    await openTransfers(page);
    const bytes = Buffer.from('real upload bytes\0\u00ff', 'utf8');
    await chooseUpload(page, page.getByRole('button', { name: /Send files$/i }), 'unconfirmed-upload.bin', bytes);
    await expect.soft.poll(() => host.calls.filter(call => /\/api\/uploads\/v1\/[a-f0-9]{64}\/complete$/.test(call.url.pathname)).length,
      { timeout: uiTimeout }).toBe(1);
    expect.soft(host.uploadedBytes()).toEqual(bytes);
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    await page.waitForTimeout(1_200);
    await expectNoCompletedTransfer(page);
    expect(host.files.some(file => file.name === 'unconfirmed-upload.bin')).toBe(false);
  });

  test('successful online upload is backed by source bytes, publication proof, and a fresh host listing', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.uploadMode = 'accept';
    await openConsole(page, host);
    const bytes = Buffer.from([0, 1, 2, 0, 255, 128, 64]);
    const listingsBefore = host.requests('/api/files').length;
    await chooseUpload(page, page.getByRole('banner').getByRole('button', { name: /Upload$/i }), 'verified-upload.bin', bytes);
    await expect.poll(() => host.files.some(file => file.name === 'verified-upload.bin'), { timeout: uiTimeout }).toBe(true);
    expect(host.uploadedBytes()).toEqual(bytes);
    expect(host.requests('/api/uploads/v1/init', 'POST')).toHaveLength(1);
    await expect.poll(() => host.requests('/api/files').length, { timeout: uiTimeout }).toBeGreaterThan(listingsBefore);
    await expect(fileSection(page).getByText('verified-upload.bin', { exact: true })).toBeVisible();
    await openTransfers(page);
    await expect(page.getByRole('heading', { name: /Finished\s*\(1\)/i })).toBeVisible();
    await expect(page.getByText('verified-upload.bin', { exact: true })).toBeVisible();
    expect(host.unexpected).toEqual([]);
  });

  test('denied download emits no browser download and never claims a completed transfer', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await openInspector(page);
    const downloads: string[] = [];
    page.on('download', download => { downloads.push(download.suggestedFilename()); });
    const downloadObserved = page.waitForEvent('download', { timeout: 1_500 }).then(() => true, () => false);
    const originalUrl = page.url();
    await inspector(page).getByRole('button', { name: /Download$/i }).click();
    await expect.poll(() => host.calls.filter(call => ['/api/media/token', '/api/file-content'].includes(call.url.pathname)).length,
      { timeout: uiTimeout }).toBeGreaterThan(0);
    for (const call of host.calls.filter(call => ['/api/media/token', '/api/file-content'].includes(call.url.pathname))) expectAuthorized(call);
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    expect.soft(await downloadObserved, 'An HTTP denial must not be saved as an attachment').toBe(false);
    expect.soft(downloads).toEqual([]);
    expect.soft(page.url()).toBe(originalUrl);
    await openTransfers(page);
    await expectNoCompletedTransfer(page);
  });

  test('server share rejection cannot expose either a prefilled or newly fabricated link', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await openInspector(page);
    await inspector(page).getByRole('button', { name: 'Share', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Share', exact: true })).toBeVisible();
    await expect.soft.poll(() => emittedShareLinks(page), { timeout: uiTimeout }).toEqual([]);
    await page.getByRole('button', { name: /Update Permissions|Create link|Generate Link/i }).click();
    await expect.soft.poll(() => host.requests('/api/shares', 'POST').length, { timeout: uiTimeout }).toBe(1);
    const call = host.requests('/api/shares', 'POST')[0];
    if (call) {
      expectAuthorized(call);
      const body = JSON.parse(call.body || '{}');
      expect(body).toMatchObject({ permission: 'READ_ONLY' });
      // NodeShareRoutes uses canonical storage-relative paths; accept the UI's
      // root-relative spelling as the same scope at this denial boundary.
      expect(body.path?.replace(/^\/+/, '')).toBe(UI_REPAIR_FILE);
    }
    await expect.soft(errorAlert(page)).toBeVisible({ timeout: uiTimeout });
    await expect.poll(() => emittedShareLinks(page), { timeout: uiTimeout }).toEqual([]);
    await expect(page.getByText(/^(Link Ready|Link Created|Share Created)$/i)).toHaveCount(0);
  });

  test('observable retry performs a new files request and waits for the real host response', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.filesStatus = 503;
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect.poll(() => host.requests('/api/files').length, { timeout: uiTimeout }).toBeGreaterThan(0);
    const retry = page.getByRole('button', { name: /Try Again|Retry|Reconnect/i });
    await expect(retry).toBeVisible({ timeout: uiTimeout });
    const before = host.requests('/api/files').length;
    host.state.filesStatus = 200;
    const releaseFiles = host.holdFiles();
    try {
      await retry.click();
      await expect.poll(() => host.requests('/api/files').length, { timeout: uiTimeout }).toBeGreaterThan(before);
      await expect(page.getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);
      await expect(page.getByText(demoNames)).toHaveCount(0);
    } finally {
      releaseFiles();
    }
    await expectRealFilesPreserved(page);
    await expect(retry).toHaveCount(0);
    await expect(errorAlert(page)).toHaveCount(0);
  });

  test('protected files remain absent until server validation finishes', async ({ page }) => {
    const host = await installUiRepairHost(page);
    const release = host.holdValidation();
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    try {
      await expect.poll(() => host.requests('/api/auth/me').length).toBeGreaterThan(0);
      await expect(page.getByRole('status')).toContainText(/checking your sign-in/i);
      expect(host.requests('/api/files')).toHaveLength(0);
    } finally { release(); }
    await expectRealFilesPreserved(page);
  });

  test('credential login obtains a host token, validates it, then loads protected data', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.loginAllowed = true;
    await page.goto(UI_REPAIR_CONSOLE);
    await page.getByRole('textbox', { name: 'Username', exact: true }).fill('Contract owner');
    await page.getByLabel('Password', { exact: true }).fill('fixture-only-password');
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    await expectRealFilesPreserved(page);
    expect(host.requests('/api/auth/verify', 'POST')).toHaveLength(1);
    expectAuthorized(host.requests('/api/auth/me')[0]);
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBe(UI_REPAIR_SESSION);
  });

  test('fresh invitation is redeemed once and validated before it can list files', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.inviteAllowed = true;
    await page.goto(`${UI_REPAIR_CONSOLE}?invite=${'ab'.repeat(16)}&v=1`);
    await expect(page.getByRole('heading', { name: 'Sign in to your cloud', exact: true })).toBeVisible();
    await page.getByRole('textbox', { name: 'Username', exact: true }).fill('Contract owner');
    await page.getByLabel('Password', { exact: true }).fill('fixture-only-password');
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    await expectRealFilesPreserved(page);
    expect(host.requests('/api/auth/redeem-invite', 'POST')).toHaveLength(1);
    expectAuthorized(host.requests('/api/auth/me')[0]);
  });

  test('authoritative viewer permissions replace a forged cached owner role', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.role = 'VIEWER';
    await openConsole(page, host);
    await expect(page.getByRole('banner').getByRole('button', { name: /Upload$/i })).toHaveCount(0);
    await expect(page.locator('input[type="file"]')).toHaveCount(0);
    expect(await page.evaluate(() => sessionStorage.getItem('node_role'))).toBe('VIEWER');
  });

  test('all host listing pages are consumed without dropping later files', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.pageSize = 1;
    await openConsole(page, host);
    await expectRealFilesPreserved(page);
    expect(host.requests('/api/files').map(call => call.url.searchParams.get('offset'))).toEqual(['0', '1']);
  });

  for (const mode of ['malformed', 'traversal'] as const) {
    test(`${mode} host listing is an error, never a usable empty folder`, async ({ page }) => {
      const host = await installUiRepairHost(page);
      host.state.listingMode = mode;
      await seedConsoleSession(page);
      await page.goto(UI_REPAIR_CONSOLE);
      await expect(errorAlert(page)).toBeVisible();
      await expect(page.getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);
      await expect(page.getByText(demoNames)).toHaveCount(0);
    });
  }

  test('successful create, rename and delete render the refreshed host results', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.mutationStatus = 200;
    await openConsole(page, host);
    await page.getByRole('button', { name: /New folder$/i }).click();
    await page.getByRole('textbox', { name: /Folder Name/i }).fill('server-created-folder');
    await page.getByRole('button', { name: /Create folder$/i }).click();
    await expect(page.locator('main').getByText('server-created-folder', { exact: true })).toBeVisible();
    await openInspector(page);
    await inspector(page).getByRole('button', { name: 'Rename', exact: true }).click();
    await page.getByRole('textbox', { name: /New Name/i }).fill('server-renamed-note');
    await page.getByRole('button', { name: /Save new name$/i }).click();
    await expect(fileSection(page).getByText('server-renamed-note.txt', { exact: true })).toBeVisible();
    await fileSection(page).getByText('server-renamed-note.txt', { exact: true }).click();
    await inspector(page).getByRole('button', { name: 'Delete', exact: true }).click();
    await page.getByRole('button', { name: /Delete permanently$/i }).click();
    await expect(fileSection(page).getByText('server-renamed-note.txt', { exact: true })).toHaveCount(0);
    expect(host.files.map(file => file.name)).toEqual([UI_REPAIR_FOLDER, 'server-created-folder']);
    expect(host.requests('/api/files').length).toBeGreaterThanOrEqual(4);
  });

  test('folders can be renamed and deleted from their actions; a SecureVault folder is not listed while the vault is off', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.mutationStatus = 200;
    host.files.push({ id: 'vault-root', name: 'SecureVault', path: '/SecureVault', isDirectory: true, size: 0, lastModified: 1_700_000_000_000 });
    await openConsole(page, host);
    await expect(page.getByRole('button', { name: 'Folder actions for SecureVault' })).toHaveCount(0);
    await expect(page.locator('main').getByText('SecureVault', { exact: true })).toHaveCount(0);

    await page.getByRole('button', { name: `Folder actions for ${UI_REPAIR_FOLDER}` }).click();
    await expect(inspector(page).getByText('Folder', { exact: true }).first()).toBeVisible();
    await inspector(page).getByRole('button', { name: 'Rename', exact: true }).click();
    await page.getByRole('textbox', { name: /New Name/i }).fill('renamed-folder');
    await page.getByRole('button', { name: /Save new name$/i }).click();
    await expect(page.locator('main').getByText('renamed-folder', { exact: true })).toBeVisible();
    const rename = new URLSearchParams(host.requests('/api/rename', 'POST')[0].body || '');
    expect(rename.get('path')).toBe('/');
    expect(rename.get('id')).toBe(UI_REPAIR_FOLDER);
    expect(rename.get('newName')).toBe('renamed-folder');

    await page.getByRole('button', { name: 'Folder actions for renamed-folder' }).click();
    await inspector(page).getByRole('button', { name: 'Delete', exact: true }).click();
    await page.getByRole('button', { name: /Delete permanently$/i }).click();
    await expect(page.locator('main').getByText('renamed-folder', { exact: true })).toHaveCount(0);
    expect(host.requests('/api/delete')[0].url.searchParams.get('path')).toBe('/renamed-folder');
    expect(host.files.map(file => file.name)).toEqual([UI_REPAIR_FILE, 'SecureVault']);
  });

  test('the queued-action refresh does not poll the phone for offline context every second', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await expect.poll(() => host.requests('/api/offline/context').length, { timeout: uiTimeout }).toBeGreaterThan(0);
    const before = host.requests('/api/offline/context').length;
    await page.waitForTimeout(4_500);
    // The 1 s local queue refresh reuses the cached context; it used to send ~4 requests here.
    expect(host.requests('/api/offline/context').length - before).toBeLessThanOrEqual(1);
  });

  test('download success contains the actual host bytes before completion history appears', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.downloadMode = 'success';
    await openConsole(page, host);
    await openInspector(page);
    const promised = page.waitForEvent('download');
    await inspector(page).getByRole('button', { name: /Download$/i }).click();
    const download = await promised;
    expect(download.suggestedFilename()).toBe(UI_REPAIR_FILE);
    const stream = await download.createReadStream();
    const chunks: Buffer[] = [];
    for await (const chunk of stream!) chunks.push(Buffer.from(chunk));
    expect(Buffer.concat(chunks)).toEqual(Buffer.from('safe'));
    await openTransfers(page);
    await expect(page.getByRole('heading', { name: /Finished\s*\(1\)/i })).toBeVisible();
  });

  async function openFolderDownload(page: Page) {
    await page.getByRole('button', { name: `Folder actions for ${UI_REPAIR_FOLDER}` }).click();
    await inspector(page).getByRole('button', { name: 'Download (.zip)' }).click();
  }

  test('a folder downloads as the zip the phone serves', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.downloadMode = 'success';
    await openConsole(page, host);
    const promised = page.waitForEvent('download');
    await openFolderDownload(page);
    const download = await promised;
    expect(download.suggestedFilename()).toBe(`${UI_REPAIR_FOLDER}.zip`);
    const chunks: Buffer[] = [];
    for await (const chunk of (await download.createReadStream())!) chunks.push(Buffer.from(chunk));
    expect(Buffer.concat(chunks)).toEqual(UI_REPAIR_ZIP);
    expect(host.requests('/api/download-folder').length).toBe(1);
  });

  test('a folder zip that stops short is not saved', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.downloadMode = 'truncated';
    await openConsole(page, host);
    const downloads: string[] = [];
    page.on('download', download => downloads.push(download.suggestedFilename()));
    await openFolderDownload(page);
    await expect(errorAlert(page)).toBeVisible();
    expect(downloads).toEqual([]);
  });

  test('truncated successful HTTP response is not offered as a completed download', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.downloadMode = 'truncated';
    await openConsole(page, host);
    await openInspector(page);
    const downloads: string[] = [];
    page.on('download', download => downloads.push(download.suggestedFilename()));
    await inspector(page).getByRole('button', { name: /Download$/i }).click();
    await expect(errorAlert(page)).toBeVisible();
    expect(downloads).toEqual([]);
    await openTransfers(page);
    await expectNoCompletedTransfer(page);
  });

  test('HTTP success with an invalid upload proof cannot complete a transfer', async ({ page }) => {
    const host = await installUiRepairHost(page);
    host.state.uploadMode = 'invalid-proof';
    await openConsole(page, host);
    await chooseUpload(page, page.getByRole('banner').getByRole('button', { name: /Upload$/i }),
      'invalid-proof-upload.bin', Buffer.from([1, 2, 3]));
    await expect(errorAlert(page)).toContainText(/proof is invalid/i);
    await openTransfers(page);
    await expectNoCompletedTransfer(page);
  });

  test('revocation during a refresh locks the console and clears its token', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    host.state.filesStatus = 401;
    await page.getByRole('button', { name: /Refresh this folder/i }).click();
    await expect(authenticationHeading(page)).toBeVisible();
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true })).toHaveCount(0);
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
  });

  test('disconnect locks locally and sends only the original session to host logout', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await openConsole(page, host);
    await page.getByRole('button', { name: /Sign out/i }).click();
    await expect(authenticationHeading(page)).toBeVisible();
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
    await expect.poll(() => host.requests('/api/auth/logout', 'POST').length).toBe(1);
    expectAuthorized(host.requests('/api/auth/logout', 'POST')[0]);
  });
});
