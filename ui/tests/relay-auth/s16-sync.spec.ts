import { expect, test } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';

test.describe('S16 synchronization UI', () => {
  test('requires an explicit destination and renders conflict status honestly', async ({ page }) => {
    await page.route('**/api/sync/status', route => route.fulfill({ json: {
      folders: [{ path: 'Common/source', destinationPath: 'Common/backup', status: 'CONFLICT', lastSyncTimestamp: Date.now(), nextSyncTimestamp: 0, errorMessage: 'Conflict requires review: file.txt' }],
    } }));
    await page.route('**/api/sync/folders', route => route.fulfill({ status: 201, json: { path: 'Common/new', destinationPath: 'Common/archive', status: 'IDLE' } }));
    await page.goto(fixture);
    await page.evaluate(() => (window as any).mountSync());

    await expect(page.getByText('Common/backup')).toBeVisible();
    await expect(page.getByTitle('CONFLICT')).toHaveCount(1);
    await page.getByRole('button', { name: '+ Add' }).click();
    await page.getByPlaceholder('Folder path (e.g. /Photos)').fill('Common/new');
    await expect(page.getByRole('button', { name: 'Enable' })).toBeDisabled();
    await page.getByPlaceholder('Destination folder (e.g. Backup/Photos)').fill('Common/archive');
    await expect(page.getByRole('button', { name: 'Enable' })).toBeEnabled();
  });
});
