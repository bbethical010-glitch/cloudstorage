import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';

// G1 (Graphite Signal): component behaviour, accessibility and theming on the component gallery fixture.
const GALLERY = '/tests/relay-auth/graphite-components-fixture.html';
const tokens = JSON.parse(readFileSync(new URL('../../../design/tokens/graphite-signal.json', import.meta.url), 'utf8')) as {
  color: Record<'light' | 'dark', Record<string, string>>;
};
const rgb = (hex: string) => {
  const n = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
  return `rgb(${n[0]}, ${n[1]}, ${n[2]})`;
};

test('icons are decorative SVGs and no third-party font or icon hosts are requested', async ({ page }) => {
  const thirdParty: string[] = [];
  page.on('request', (request) => {
    const host = new URL(request.url()).hostname;
    if (!['127.0.0.1', 'localhost'].includes(host)) thirdParty.push(request.url());
  });
  await page.goto(GALLERY);
  await expect(page.getByRole('heading', { name: 'Graphite components' })).toBeVisible();
  const icons = page.locator('svg.lucide');
  expect(await icons.count()).toBeGreaterThan(20);
  expect(await page.locator('svg.lucide:not([aria-hidden="true"])').count()).toBe(0);
  await expect(page.locator('.material-symbols-outlined')).toHaveCount(0);
  expect(thirdParty).toEqual([]);
});

test('buttons expose names, loading and disabled states', async ({ page }) => {
  await page.goto(GALLERY);
  await expect(page.getByRole('button', { name: 'Upload', exact: true })).toBeEnabled();
  await expect(page.getByRole('button', { name: 'Share file' })).toBeVisible();
  const loading = page.getByRole('button', { name: 'Uploading' });
  await expect(loading).toBeDisabled();
  await expect(loading).toHaveAttribute('aria-busy', 'true');
  await expect(page.getByRole('button', { name: 'Disabled' })).toBeDisabled();
});

test('text fields are labelled and announce errors', async ({ page }) => {
  await page.goto(GALLERY);
  const folder = page.getByLabel('Folder name');
  await expect(folder).toHaveAttribute('placeholder', 'For example, Invoices 2026');
  await expect(folder).toHaveAccessibleDescription('Letters, numbers and spaces');
  const password = page.getByLabel('Password');
  await expect(password).toHaveAttribute('aria-invalid', 'true');
  await expect(password).toHaveAccessibleDescription('Use at least 8 characters');
  await expect(page.getByLabel('Phone ID')).toBeDisabled();
});

test('switch, checkbox and segmented choice work by pointer and keyboard', async ({ page }) => {
  await page.goto(GALLERY);
  const sw = page.getByRole('switch', { name: 'Share phone model' });
  await expect(sw).toHaveAttribute('aria-checked', 'false');
  await sw.click();
  await expect(sw).toHaveAttribute('aria-checked', 'true');
  const box = page.getByRole('checkbox', { name: 'Keep a copy on this computer' });
  await box.check();
  await expect(box).toBeChecked();
  const light = page.getByRole('radio', { name: 'Light' });
  await expect(light).toHaveAttribute('aria-checked', 'true');
  await light.focus();
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('radio', { name: 'Dark' })).toHaveAttribute('aria-checked', 'true');
  await expect(page.getByRole('radio', { name: 'Dark' })).toBeFocused();
});

test('confirm dialog traps focus, cannot close while busy and returns focus', async ({ page }) => {
  await page.goto(GALLERY);
  const opener = page.getByRole('button', { name: 'Delete', exact: true });
  await opener.click();
  const dialog = page.getByRole('dialog', { name: 'Delete "Q4-report.pdf"?' });
  await expect(dialog).toBeVisible();
  await expect(dialog).toHaveAccessibleDescription(/can't be undone/);
  await expect(dialog.getByRole('button', { name: 'Cancel' })).toBeFocused();
  // Tab cycles within the dialog.
  await page.keyboard.press('Tab');
  await expect(dialog.getByRole('button', { name: 'Delete file' })).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(dialog.getByRole('button', { name: 'Cancel' })).toBeFocused();
  // Escape cancels without confirming and focus returns to the opener.
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(opener).toBeFocused();
  await expect(page.getByTestId('confirmed')).toHaveText('0');
  // While the confirm action runs, Escape does not close it.
  await opener.click();
  await dialog.getByRole('button', { name: 'Delete file' }).click();
  await page.keyboard.press('Escape');
  await expect(dialog).toBeVisible();
  await expect(page.getByTestId('confirmed')).toHaveText('1');
  await expect(dialog).toBeHidden();
});

test('menu opens with keyboard, lists destructive items last and restores focus', async ({ page }) => {
  await page.goto(GALLERY);
  const trigger = page.getByRole('button', { name: 'More actions for notes.txt' });
  await trigger.click();
  const menu = page.getByRole('menu', { name: 'More actions for notes.txt' });
  await expect(menu).toBeVisible();
  await expect(menu.getByRole('menuitem')).toHaveText(['Download', 'RenameF2', 'Delete']);
  await expect(menu.getByRole('menuitem', { name: 'Download' })).toBeFocused();
  await page.keyboard.press('ArrowDown');
  await expect(menu.getByRole('menuitem', { name: /Rename/ })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(menu).toBeHidden();
  await expect(trigger).toBeFocused();
  await trigger.click();
  await page.keyboard.press('End');
  await page.keyboard.press('Enter');
  await expect(page.getByTestId('menu-result')).toHaveText('delete');
});

test('tooltip describes its trigger on focus', async ({ page }) => {
  await page.goto(GALLERY);
  const trigger = page.getByRole('button', { name: 'Hover name' });
  await trigger.focus();
  await expect(page.getByRole('tooltip')).toBeVisible();
  await expect(trigger).toHaveAccessibleDescription('IMG_2048_long_holiday_name_from_camera.jpg');
});

test('status always has a word, progress reports its value, support details expand', async ({ page }) => {
  await page.goto(GALLERY);
  for (const word of ['Uploading', 'Downloading', 'Completed', 'Failed', 'Paused', 'Pending', 'Shared', 'Offline']) {
    await expect(page.getByRole('region', { name: 'Status' }).getByText(word, { exact: true })).toBeVisible();
  }
  await expect(page.getByRole('progressbar', { name: 'trip-photos.zip upload' })).toHaveAttribute('aria-valuenow', '42');
  await expect(page.getByRole('progressbar', { name: 'Reconnecting' })).not.toHaveAttribute('aria-valuenow', /.+/);
  const details = page.getByRole('button', { name: 'Details for support' });
  await expect(details).toHaveAttribute('aria-expanded', 'false');
  await details.click();
  await expect(details).toHaveAttribute('aria-expanded', 'true');
  await expect(page.getByText('SAF_GRANT_REVOKED')).toBeVisible();
});

for (const theme of ['light', 'dark'] as const) {
  test(`${theme} theme paints Graphite token colours`, async ({ page }) => {
    await page.goto(`${GALLERY}?theme=${theme}`);
    const t = tokens.color[theme];
    await expect(page.locator('main')).toHaveCSS('background-color', rgb(t.bg));
    await expect(page.getByRole('button', { name: 'Upload', exact: true })).toHaveCSS('background-color', rgb(t.primary));
    await expect(page.getByRole('button', { name: 'Upload', exact: true })).toHaveCSS('color', rgb(t['on-primary']));
    await expect(page.getByRole('heading', { name: 'Graphite components' })).toHaveCSS('color', rgb(t.text));
    await expect(page.getByLabel('Folder name').locator('..')).toHaveCSS('border-top-color', rgb(t['control-border']));
  });
}
