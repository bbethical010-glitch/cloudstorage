import { expect, test } from '@playwright/test';
import {
  installUiRepairHost,
  seedConsoleSession,
  UI_REPAIR_CONSOLE,
  UI_REPAIR_FILE,
  UI_REPAIR_SESSION,
} from './ui-repair-contract';

test.describe('Phase 7 — active-component regression and evidence matrix', () => {
  test('invalid entry stays unauthenticated and exposes a recoverable boundary', async ({ page }) => {
    const host = await installUiRepairHost(page);
    await page.goto('/');
    // S17: a short code cannot select a node; the entry takes a console link or node ID.
    await page.getByLabel('Your link or phone code').fill('123456');
    await page.getByRole('button', { name: /^Continue$/i }).click();
    await expect(page.getByRole('heading', { name: /Open your cloud|Sign in to your cloud/i })).toBeVisible();
    await expect(page.getByRole('alert')).toContainText(/code|password|auth|supported|pair|link from the Enablit app|console link|node ID/i);
    expect(await page.evaluate(() => sessionStorage.getItem('node_session_token'))).toBeNull();
    expect(host.requests('/api/files')).toHaveLength(0);
  });

  test('narrow authenticated console remains bounded and keyboard-reachable', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const host = await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.locator('main').getByText(UI_REPAIR_FILE, { exact: true }).last()).toBeVisible();

    const dimensions = await page.evaluate(() => ({
      viewport: window.innerWidth,
      scrollWidth: document.documentElement.scrollWidth,
    }));
    expect(dimensions.scrollWidth).toBeLessThanOrEqual(dimensions.viewport);

    // At this width the sidebar is a drawer behind the menu button.
    await page.getByRole('button', { name: 'Open menu', exact: true }).focus();
    await page.keyboard.press('Enter');
    await page.getByRole('button', { name: 'All files', exact: true }).focus();
    await page.keyboard.press('Enter');
    await expect(page.getByText('Your files', { exact: true })).toBeVisible();
    expect(host.unexpected).toEqual([]);
  });

  test('test-only console flag exposes a redacted copy-log control', async ({ page }) => {
    await page.addInitScript(() => {
      let copied = '';
      Object.defineProperty(navigator, 'clipboard', {
        configurable: true,
        value: { writeText: async (value: string) => { copied = value; } },
      });
      Object.defineProperty(window, '__copiedTestLogs', { configurable: true, get: () => copied });
    });
    await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByRole('button', { name: 'Copy test logs', exact: true })).toHaveCount(0);
    await page.goto(`/?test-logs=1${UI_REPAIR_CONSOLE.replace('/#', '#')}`);

    const copyButton = page.getByRole('button', { name: 'Copy test logs', exact: true });
    await expect(copyButton).toBeVisible();
    await copyButton.click();
    await expect(page.getByRole('button', { name: 'Copy test logs', exact: false })).toContainText('Logs copied');

    const report = await page.evaluate(() => (window as unknown as { __copiedTestLogs: string }).__copiedTestLogs);
    expect(report).toContain('WEB_CONSOLE_TEST_LOGS v1');
    expect(report).toContain('connection.state');
    expect(report).not.toContain(UI_REPAIR_SESSION);
    expect(report).not.toContain('A1'.repeat(32));
  });
});
