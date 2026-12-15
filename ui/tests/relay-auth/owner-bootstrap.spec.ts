import { expect, test } from '@playwright/test';

const nodeId = 'a'.repeat(64);

test('unconfigured owner is established on Android, never through browser signup', async ({ page }) => {
  const signupRequests: string[] = [];
  await page.route('**/api/auth/status*', route => {
    expect(route.request().headers()['x-node-id']).toBe(nodeId.toUpperCase());
    return route.fulfill({ json: { hasAccount: false, ownerSetupRequired: true } });
  });
  await page.route('**/api/auth/signup*', route => {
    signupRequests.push(route.request().url());
    return route.fulfill({ status: 403, json: { error: 'LOCAL_OWNER_SETUP_REQUIRED' } });
  });
  await page.goto(`/#/console/${nodeId}`);
  await expect(page.getByRole('heading', { name: 'Finish setting up on your phone' })).toBeVisible();
  await expect(page.getByText(/Open Enablit on your phone/)).toBeVisible();
  await expect(page.getByPlaceholder('Password', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Set Password' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Check again' }).click();
  await expect(page.getByRole('heading', { name: 'Finish setting up on your phone' })).toBeVisible();
  expect(signupRequests).toEqual([]);
});

for (const status of [401, 410, 502, 503]) {
  test(`stored token validation ${status} cannot fabricate authenticated success`, async ({ page }) => {
    await page.addInitScript(() => {
      sessionStorage.setItem('node_session_token', 'synthetic-revoked-token');
      sessionStorage.setItem('node_role', 'OWNER');
    });
    await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
    const validatorRequests: string[] = [];
    await page.route('**/api/auth/me*', route => {
      validatorRequests.push(route.request().method());
      return route.fulfill({ status, json: { error: 'fixture_denial' } });
    });
    // Historical wrong-method validator call also fails; it must not count as a pass.
    await page.route('**/api/auth/verify*', route => route.fulfill({ status, json: { error: 'fixture_denial' } }));
    await page.goto(`/#/console/${nodeId}`);
    await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
    expect(validatorRequests.length).toBeGreaterThan(0);
    expect(validatorRequests.every(method => method === 'GET')).toBe(true);
  });
}

test('valid stored viewer session is checked on its node without elevating its role', async ({ page }) => {
  await page.addInitScript(() => {
    sessionStorage.setItem('node_session_token', 'synthetic-viewer-token');
    sessionStorage.setItem('node_role', 'OWNER'); // Stale UI role must not override authoritative identity.
  });
  // Match HTTP API paths only, not Vite source modules such as /src/app/lib/api/...
  await page.route(url => url.pathname.startsWith('/api/'), route => route.fulfill({ json: [] }));
  await page.route('**/api/files*', route => route.fulfill({ json: { items: [], total: 0, offset: 0, hasMore: false } }));
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  const headers: Record<string, string>[] = [];
  await page.route('**/api/auth/me*', route => {
    headers.push(route.request().headers());
    return route.fulfill({ json: { role: 'VIEWER', displayName: 'guest', profileId: 'profile-test-viewer', permissions: ['BROWSE', 'DOWNLOAD'] } });
  });
  await page.goto(`/#/console/${nodeId}`);
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('node_role'))).toBe('VIEWER');
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toHaveCount(0);
  expect(headers.some(header => header['authorization'] === 'Bearer synthetic-viewer-token' && header['x-node-id'] === nodeId.toUpperCase())).toBe(true);
});

test('malformed successful validator identity still requires login', async ({ page }) => {
  await page.addInitScript(() => sessionStorage.setItem('node_session_token', 'synthetic-token'));
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  await page.route('**/api/auth/me*', route => route.fulfill({ json: { role: 'OWNER' } }));
  await page.goto(`/#/console/${nodeId}`);
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
});

test('a reset detected during credential login returns to local setup without retaining password', async ({ page }) => {
  await page.route('**/api/auth/status*', route => route.fulfill({ json: { hasAccount: true, ownerSetupRequired: false } }));
  await page.route('**/api/auth/verify*', route => route.fulfill({ status: 423, json: { error: 'LOCAL_OWNER_SETUP_REQUIRED' } }));
  await page.goto(`/#/console/${nodeId}`);
  await expect(page.getByRole('heading', { name: 'Sign in to your cloud' })).toBeVisible();
  await page.getByPlaceholder('Username', { exact: true }).fill('owner');
  await page.getByPlaceholder('Password', { exact: true }).fill('synthetic owner password');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Finish setting up on your phone' })).toBeVisible();
  await expect(page.getByPlaceholder('Password', { exact: true })).toHaveCount(0);
});
