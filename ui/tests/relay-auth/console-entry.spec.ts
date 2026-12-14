import { expect, test } from '@playwright/test';
import { consoleRouteFor, parseConsoleTarget } from '../../src/app-v2/lib/consoleTarget';

// S17: Home used to advertise a 6-character "connect code" that the browser rejected. The entry now
// accepts what the Android app gives: the console link or the node ID. It selects a node only.
const id = 'ab'.repeat(32);

test('console targets parse from the app link, a hash link or the bare node id', () => {
  expect(parseConsoleTarget(id)).toBe(id.toUpperCase());
  expect(parseConsoleTarget(`  ${id}  `)).toBe(id.toUpperCase());
  expect(parseConsoleTarget(`https://easy-storage-relay.onrender.com/node/${id}`)).toBe(id.toUpperCase());
  expect(parseConsoleTarget(`https://easy-storage-relay.onrender.com/node/${id}/`)).toBe(id.toUpperCase());
  expect(parseConsoleTarget(`http://127.0.0.1:8080/#/console/${id}`)).toBe(id.toUpperCase());
  for (const bad of ['', '123456', 'ABC-DEF', id.slice(1), `javascript:alert(1)//${id}`, `https://x.test/node/${id}/files`, `ftp://x.test/node/${id}`]) {
    expect(parseConsoleTarget(bad), bad).toBeNull();
  }
  expect(consoleRouteFor(id.toUpperCase())).toBe(`#/console/${id.toUpperCase()}`);
});

test('a pasted console link opens that node sign-in on this site and never authenticates', async ({ page }) => {
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  let filesRequested = false;
  await page.route('**/api/files*', route => { filesRequested = true; return route.fulfill({ status: 401, json: { error: 'AUTH_FAILED' } }); });
  await page.goto('/');
  await page.getByLabel('Your link or phone code').fill(`https://elsewhere.example/node/${id}`);
  await page.getByRole('button', { name: /^Continue$/i }).click();
  await expect(page).toHaveURL(new RegExp(`^http://127\\.0\\.0\\.1:4175/#/console/${id.toUpperCase()}$`));
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
  expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
  expect(filesRequested).toBe(false);
});
