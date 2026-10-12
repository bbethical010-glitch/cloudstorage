import { expect, test } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';

test.describe('S15 stable profiles', () => {
  test('renders persisted profile records and requires a profile passkey before creation', async ({ page }) => {
    const profile = {
      profileId: 'profile_0123456789abcdef0123456789abcdef', displayName: 'Research team', role: 'EDITOR',
      createdAt: 1_700_000_000_000, updatedAt: 1_700_000_000_000, isOwner: false, revision: 1, canLogin: true,
    };
    await page.route('**/api/profiles*', route => route.fulfill({ json: { profiles: [
      { ...profile, isOwner: true, displayName: 'owner', role: 'OWNER', canLogin: true }, profile,
    ] } }));
    await page.goto(fixture);
    await page.evaluate(() => { sessionStorage.setItem('node_session_token', 'synthetic-session'); (window as any).mountProfiles(); });

    await expect(page.locator('input[value="Research team"]').first()).toBeVisible();
    await expect(page.getByText('created 2026-08-08')).toHaveCount(0);
    const add = page.getByRole('button', { name: 'Add profile' });
    await expect(add).toBeDisabled();
    await page.getByLabel('Display name').fill('Operations');
    await page.getByLabel('Passkey').fill('short');
    await expect(add).toBeDisabled();
    await page.getByLabel('Passkey').fill('synthetic profile password');
    await expect(add).toBeEnabled();
  });
});
