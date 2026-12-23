import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_FOLDER, UI_REPAIR_NODE_ID } from './ui-repair-contract';

/** Recent, Favorites and Shared links against the phone's routes (as NodeLibraryRoutes and NodeShareRoutes answer). */
const nav = (page: Page) => page.getByRole('navigation', { name: 'Sections' });
const filesSection = (page: Page) => page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ });

test('Recent lists the newest files and opens one where it lives', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.files.push({ id: 'new', name: 'newest.txt', path: '/newest.txt', isDirectory: false, size: 2_048, lastModified: 1_700_000_900_000 });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(filesSection(page).getByText(UI_REPAIR_FILE, { exact: true })).toBeVisible();

  await nav(page).getByRole('button', { name: 'Recent', exact: true }).click();
  const list = page.getByRole('list', { name: 'Recent' });
  await expect(list.getByRole('listitem')).toHaveCount(2);
  await expect(list.getByRole('listitem').first()).toContainText('newest.txt');
  await expect(list.getByRole('listitem').first()).toContainText('In your main folder · 2.0 KB');
  expect(host.requests('/api/recent', 'GET')[0].url.searchParams.get('limit')).toBe('50');

  await list.getByRole('button', { name: `Open ${UI_REPAIR_FILE}` }).click();
  await expect(page.getByRole('complementary').filter({ hasText: 'File details' })).toContainText(UI_REPAIR_FILE);
  expect(host.unexpected).toEqual([]);
});

test('Favorites: star from the details panel, list it, open a folder, and unstar from the list', async ({ page }) => {
  const host = await installUiRepairHost(page);
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Favorites', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Nothing starred yet' })).toBeVisible();

  await nav(page).getByRole('button', { name: 'All files', exact: true }).click();
  await filesSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  const details = page.getByRole('complementary').filter({ hasText: 'File details' });
  await details.getByRole('button', { name: 'Add to favorites' }).click();
  await expect(details.getByRole('button', { name: 'Remove from favorites' })).toHaveAttribute('aria-pressed', 'true');
  expect(host.favorites).toEqual([UI_REPAIR_FILE]);
  await details.getByRole('button', { name: 'Close file details' }).click();

  host.favorites.unshift(UI_REPAIR_FOLDER);
  await nav(page).getByRole('button', { name: 'Favorites', exact: true }).click();
  const list = page.getByRole('list', { name: 'Favorites' });
  await expect(list.getByRole('listitem')).toHaveCount(2);
  await list.getByRole('button', { name: `Remove ${UI_REPAIR_FILE} from favorites` }).click();
  await expect(list.getByRole('listitem')).toHaveCount(1);
  expect(host.favorites).toEqual([UI_REPAIR_FOLDER]);

  await list.getByRole('button', { name: `Open ${UI_REPAIR_FOLDER}` }).click();
  await expect.poll(() => host.requests('/api/files').some(call => call.url.searchParams.get('path') === UI_REPAIR_FOLDER)).toBe(true);
  expect(host.unexpected).toEqual([]);
});

test('A starred item that is gone shows as missing and cannot be opened', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.favorites.push('Old/gone.txt');
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Favorites', exact: true }).click();
  const row = page.getByRole('list', { name: 'Favorites' }).getByRole('listitem');
  await expect(row).toContainText('Not on your drive any more');
  await expect(row.getByRole('button', { name: 'gone.txt (not on your drive any more)' })).toBeDisabled();
});

test('An older phone app without favorites says to update it', async ({ page }) => {
  await installUiRepairHost(page);
  await page.route('**/api/favorites**', route => route.fulfill({ status: 404, json: { error: 'UNKNOWN_API_ROUTE' } }));
  await page.route('**/api/recent**', route => route.fulfill({ status: 404, json: { error: 'UNKNOWN_API_ROUTE' } }));
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Favorites', exact: true }).click();
  await expect(page.getByText('Update the Enablit app your cloud runs on to use this page.')).toBeVisible();
  await nav(page).getByRole('button', { name: 'Recent', exact: true }).click();
  await expect(page.getByText('Update the Enablit app your cloud runs on to use this page.')).toBeVisible();

  await nav(page).getByRole('button', { name: 'All files', exact: true }).click();
  await filesSection(page).getByText(UI_REPAIR_FILE, { exact: true }).click();
  await page.getByRole('button', { name: 'Add to favorites' }).click();
  await expect(page.getByText('Update the Enablit app your cloud runs on to use favorites.')).toBeVisible();
});

test('Recent says so while the phone is still indexing', async ({ page }) => {
  await installUiRepairHost(page);
  await page.route('**/api/recent**', route => route.fulfill({ status: 503, json: { error: 'RECENT_UNAVAILABLE' } }));
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Recent', exact: true }).click();
  await expect(page.getByText('Your cloud is still getting your files ready. Try again in a minute.')).toBeVisible();
});

test('Shared links lists links with copy and stop for the owner', async ({ page }) => {
  const host = await installUiRepairHost(page);
  const token = 'a'.repeat(43);
  let shares = 1;
  await page.route('**/api/shares', route => route.fulfill({ json: { shares: shares ? [{
    token, path: UI_REPAIR_FOLDER, isDirectory: true, permission: 'READ_ONLY', passwordProtected: true,
    createdAt: Date.now() - 3_600_000, expiresAt: Date.now() + 24 * 3_600_000,
    shareUrl: `${new URL(page.url()).origin}/#/share/${token}?nodeId=${UI_REPAIR_NODE_ID}&v=1`,
  }] : [] } }));
  await page.route(`**/api/shares/${token}`, route => { shares = 0; return route.fulfill({ json: { revoked: true } }); });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Shared links', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Shared links', level: 1 })).toBeVisible();
  await expect(page.getByText('Folder · Look only · Needs a password', { exact: false })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Copy link' })).toBeVisible();
  // The console's own dialog (not window.confirm), which also works in embedded browsers.
  await page.getByRole('button', { name: 'Stop sharing', exact: true }).click();
  const confirm = page.getByRole('dialog', { name: 'Stop this share link?' });
  await expect(confirm).toContainText(`Anyone using the link to ${UI_REPAIR_FOLDER} loses access`);
  await confirm.getByRole('button', { name: 'Stop sharing', exact: true }).click();
  await expect(page.getByText('No share links right now.')).toBeVisible();
  expect(host.unexpected).toEqual([]);
});

test('Shared links explains itself to a viewer', async ({ page }) => {
  const host = await installUiRepairHost(page);
  host.state.role = 'VIEWER';
  await page.route('**/api/auth/me', route => route.fulfill({ json: { role: 'VIEWER', profileId: 'profile-viewer', displayName: 'alice', permissions: ['BROWSE', 'DOWNLOAD'] } }));
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await nav(page).getByRole('button', { name: 'Shared links', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Only the owner can see share links' })).toBeVisible();
  expect(host.requests('/api/shares', 'GET')).toEqual([]);
});
