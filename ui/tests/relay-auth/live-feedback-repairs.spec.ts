import { expect, test } from '@playwright/test';

test.describe('Live tester feedback repairs', () => {
  test('active V2 settings exposes a host-backed revoke action', async ({ page }) => {
    await page.goto('/tests/relay-auth/fixture.html');
    await page.evaluate(() => (window as any).mountV2SettingsWithShares());
    await expect(page.getByRole('heading', { name: 'Share links', exact: true })).toBeVisible();
    await expect(page.getByText('Shared/report.txt', { exact: true })).toBeVisible();
    await page.getByRole('button', { name: 'Stop sharing', exact: true }).click();
    await page.getByRole('dialog', { name: 'Stop this share link?' }).getByRole('button', { name: 'Stop sharing', exact: true }).click();
    await expect.poll(() => page.evaluate(() => Boolean((window as any).revokedShare))).toBe(true);
  });

  test('settings has no SecureVault section while the vault is turned off (owner decision 2026-12-22)', async ({ page }) => {
    const vaultCalls: string[] = [];
    await page.route('**/api/vault/**', route => { vaultCalls.push(route.request().url()); return route.abort(); });
    await page.goto('/tests/relay-auth/fixture.html');
    await page.evaluate(() => (window as any).mountV2SettingsAsOwner());
    await expect(page.getByRole('heading', { name: 'Share links', exact: true })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'SecureVault', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: /Set up vault|Unlock vault/ })).toHaveCount(0);
    expect(vaultCalls).toEqual([]);
  });

  test('share management API rejects invalid records and uses DELETE for revocation', async ({ page }) => {
    await page.goto('/tests/relay-auth/fixture.html');
    const result = await page.evaluate(async () => {
      const { listShares, revokeShare } = await import('/src/app-v2/lib/shareApi.ts');
      const nodeId = 'A'.repeat(64);
      const token = 'S'.repeat(43);
      const link = `${location.origin}/#/share/${token}?nodeId=${nodeId}&v=1`;
      const calls: string[] = [];
      const context = {
        nodeId,
        request: async (path: string, init: RequestInit = {}) => {
          calls.push(`${init.method || 'GET'} ${path}`);
          if (path === '/api/shares') return new Response(JSON.stringify({ shares: [{ token, path: 'Shared/report.txt', isDirectory: false,
            permission: 'READ_ONLY', passwordProtected: true, createdAt: Date.now() - 1000, expiresAt: Date.now() + 60_000, shareUrl: link }] }));
          return new Response('{}', { status: 200 });
        },
      };
      const shares = await listShares(context);
      await revokeShare(token, context);
      let invalidRejected = false;
      try { await listShares({ ...context, request: async () => new Response(JSON.stringify({ shares: [{ token: 'bad' }] })) }); }
      catch { invalidRejected = true; }
      return { count: shares.length, invalidRejected, calls };
    });
    expect(result.count).toBe(1);
    expect(result.invalidRejected).toBe(true);
    expect(result.calls).toEqual(['GET /api/shares', `DELETE /api/shares/${'S'.repeat(43)}`]);
  });
});
