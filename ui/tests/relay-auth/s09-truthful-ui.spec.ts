import { expect, test } from '@playwright/test';

const fixture = '/tests/relay-auth/fixture.html';

test.describe('S09 truthful critical UI', () => {
  test('vault does not claim unlock, protection or upload before S14', async ({ page }) => {
    await page.goto(fixture);
    await page.evaluate(() => (window as any).mountVault());

    await expect(page.getByText('Vault unavailable')).toBeVisible();
    await expect(page.getByText('Locked — implementation pending S14')).toBeVisible();
    await expect(page.getByRole('button', { name: /Unlock Vault/i })).toHaveCount(0);
    await expect(page.getByText(/Upload to Vault/i)).toHaveCount(0);
  });

  test('security settings expose unavailable/scoped policy instead of fabricated success', async ({ page }) => {
    await page.goto(fixture);
    await page.evaluate(() => (window as any).mountSettings('Relay fallback'));
    await page.getByRole('button', { name: 'Security', exact: true }).click();

    await expect(page.getByText('Vault encryption')).toBeVisible();
    await expect(page.getByText('Unavailable', { exact: true })).toBeVisible();
    await expect(page.getByText('Transport-scoped', { exact: true })).toBeVisible();
    await expect(page.getByText('24h absolute', { exact: true })).toBeVisible();
    await expect(page.getByText('All transfers use AES-256-GCM encryption.')).toHaveCount(0);
    await expect(page.getByText('30 min', { exact: true })).toHaveCount(0);
  });

  test('dashboard does not invent activity, category totals or historical transfer counts', async ({ page }) => {
    await page.goto(fixture);
    await page.evaluate(() => (window as any).mountDashboard());

    await expect(page.getByText('Not available', { exact: true })).toBeVisible();
    await expect(page.getByText('of Not available total', { exact: true })).toBeVisible();
    await expect(page.getByText('Category totals are not reported by the storage API.')).toBeVisible();
    await expect(page.getByText('Historical completed and failed counts are not loaded by this console.')).toBeVisible();
    await expect(page.getByText('Uploaded quarterly-report.pdf')).toHaveCount(0);
    await expect(page.getByText('1.8 GB', { exact: true })).toHaveCount(0);
    await expect(page.getByText('12', { exact: true })).toHaveCount(0);
  });

  test('secure-vault download failure cannot fall back to plaintext relay bytes', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      const { BrowserTransportController } = await import('/src/app/lib/p2p/TransportController.ts');
      let relayCalls = 0;
      const controller = new BrowserTransportController({
        getP2PTransport: () => ({
          ready: true,
          async fetch() { throw new Error('not expected'); },
          async downloadFile() { throw new Error('VAULT_UNAVAILABLE'); },
        }),
        httpFetch: async () => { relayCalls++; return new Response('plaintext'); },
      });
      try {
        await controller.downloadFile(`${location.origin}/api/file-content?path=SecureVault%2Fsecret.txt`, 'secret.txt', () => {});
        return { rejected: false, relayCalls };
      } catch (error) {
        return { rejected: String(error).includes('VAULT_UNAVAILABLE'), relayCalls };
      }
    });

    expect(result).toEqual({ rejected: true, relayCalls: 0 });
  });

  test('stale browser vault keys are cleared and key derivation remains unavailable', async ({ page }) => {
    await page.goto(fixture);
    const result = await page.evaluate(async () => {
      sessionStorage.setItem('vault_raw_key', 'stale-key-from-an-older-build');
      const { getVaultKey, deriveKey } = await import('/src/app/lib/crypto.ts');
      const key = await getVaultKey();
      let derivationRejected = false;
      try {
        await deriveKey('password');
      } catch (error) {
        derivationRejected = String(error).includes('VAULT_UNAVAILABLE');
      }
      return { key: key === null, removed: sessionStorage.getItem('vault_raw_key') === null, derivationRejected };
    });

    expect(result).toEqual({ key: true, removed: true, derivationRejected: true });
  });
});
