import { expect, test } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, type UiRepairHost } from './ui-repair-contract';

const fakeStateText = /842910|ESC-2026|Pixel 7 Pro|P2P-8472|14\.2 MB\/s|18\.4 MB\/s|42\.8 MB\/s|128 GB|89\.6 GB|Direct P2P|Direct tunnel|Wi-Fi Direct|TLS 1\.3|Air-Gap|LIVE SOCKET|Cloud is Blazing|Relay Active/i;

test.describe('Phase 1 — truthful V2 state and telemetry', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('unauthenticated connect screen starts without a code, device, storage or connection claim', async ({ page }) => {
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Connect to Phone', exact: true })).toBeVisible();
    // S17: the entry is a console link / node ID field (the old 6-digit code could not work); it starts empty.
    await expect(page.getByLabel('Console link or node ID')).toHaveValue('');
    await expect(page.locator('input[inputmode="numeric"]')).toHaveCount(0);
    await expect(page.locator('body')).not.toContainText(fakeStateText);
    await expect(page.getByText(/Connection status unavailable/i).first()).toBeVisible();
    await expect(page.getByText(/Transport security not reported/i)).toBeVisible();
  });

  test('authenticated console does not render invented telemetry or transport claims', async ({ page }) => {
    const host: UiRepairHost = await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
    await expect(page.locator('body')).not.toContainText(fakeStateText);
    await expect(page.getByText(/GB Free|Storage capacity unavailable|Not measured/i).first()).toBeVisible();
    await expect(page.getByText(/Host request path active|Connection state unknown/i)).toBeVisible();
    expect(host.unexpected).toEqual([]);
  });

  test('transfers surface uses host-confirmed state and does not claim speed or security protocol', async ({ page }) => {
    await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await page.getByRole('navigation').getByRole('button', { name: /Transfers/i }).click();
    await expect(page.getByRole('heading', { name: 'Transfers & Activity', exact: true })).toBeVisible();
    await expect(page.locator('body')).not.toContainText(fakeStateText);
    await expect(page.getByText(/Speed not measured|Not measured/i).first()).toBeVisible();
    await expect(page.getByText(/Transport security not reported/i)).toBeVisible();
    await expect(page.getByText(/No transfers currently in flight/i)).toBeVisible();
  });
});
