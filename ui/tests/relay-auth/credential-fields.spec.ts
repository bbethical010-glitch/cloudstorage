import { expect, test } from '@playwright/test';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// Day 3 (S03 regression check, PR-05): a device report saw "admin" pre-filled into a login field.
// Credential fields must start empty, carry honest autocomplete hints, and no shipped console
// bundle may default a username.
const nodeId = 'c'.repeat(64);

test('node login starts with empty credentials and correct autocomplete hints', async ({ page }) => {
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  await page.goto(`/#/console/${nodeId}`);
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
  const username = page.getByPlaceholder('Username', { exact: true });
  const password = page.getByPlaceholder('Password', { exact: true });
  await expect(username).toHaveValue('');
  await expect(password).toHaveValue('');
  await expect(username).toHaveAttribute('autocomplete', 'username');
  await expect(password).toHaveAttribute('autocomplete', 'current-password');
  await expect(password).toHaveAttribute('type', 'password');
});

function bundles(dir: string): string[] {
  return readdirSync(dir).flatMap(name => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? bundles(path) : path.endsWith('.js') ? [path] : [];
  });
}

test('no shipped console bundle defaults a login username', () => {
  const root = resolve(dirname(fileURLToPath(import.meta.url)), '../../..');
  const shipped = [join(root, 'app/src/main/assets'), join(root, 'relay/src/main/resources/static')].flatMap(bundles);
  expect(shipped.length).toBeGreaterThan(0);
  for (const file of shipped) {
    expect(readFileSync(file, 'utf8'), file).not.toMatch(/useState\)?\(\s*["'](admin|owner|root)["']\s*\)/);
  }
});
