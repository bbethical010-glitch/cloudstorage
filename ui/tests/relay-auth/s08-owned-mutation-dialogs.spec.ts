import { expect, test, type Page } from '@playwright/test';

const fixture = '/tests/relay-auth/s08-owned-mutation-dialogs-fixture.html';
const actions = { folder: 'Create Folder', rename: 'Save New Name', delete: 'Delete Permanently', move: 'Move Here' };
type Kind = keyof typeof actions;
const kinds = Object.keys(actions) as Kind[];

async function control(page: Page, name: string) {
  // Fixture controls sit outside the modal and model parent prop/async changes.
  await page.getByRole('button', { name, exact: true }).evaluate((button: HTMLButtonElement) => button.click());
}

async function prepare(page: Page, kind: Kind) {
  if (kind === 'folder') await page.getByPlaceholder('e.g., Summer Trip 2026').fill('Draft folder');
  if (kind === 'rename') await page.getByLabel('NEW NAME', { exact: false }).fill('Draft name');
  if (kind === 'move') await page.getByText('Archive', { exact: true }).click();
}

async function expectDraft(page: Page, kind: Kind) {
  if (kind === 'folder') await expect(page.getByLabel('Folder Name', { exact: false })).toHaveValue('Draft folder');
  if (kind === 'rename') await expect(page.getByLabel('NEW NAME', { exact: false })).toHaveValue('Draft name');
  if (kind === 'move') await expect(page.getByRole('button', { name: /Archive/ })).toHaveAttribute('aria-pressed', 'true');
  if (kind === 'delete') await expect(page.getByRole('dialog')).toContainText('notes.txt');
}

for (const kind of kinds) {
  test(`${kind}: rejection retains dialog and draft, then explicit retry closes only on success`, async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.goto(`${fixture}?kind=${kind}`);
    await prepare(page, kind);
    await page.getByRole('button', { name: actions[kind], exact: false }).click();
    await control(page, 'Reject fixture operation');
    await expect(page.getByRole('alert')).toContainText('Server denied this mutation.');
    await expect(page.getByRole('dialog')).toBeVisible();
    await expectDraft(page, kind);
    await expect(page.getByTestId('closes')).toHaveText('0');
    await control(page, 'Rerender same target');
    await expect(page.getByRole('alert')).toBeVisible();
    await expectDraft(page, kind);
    await page.getByRole('button', { name: actions[kind], exact: false }).click();
    await expect(page.getByRole('alert')).toHaveCount(0);
    await expect(page.getByTestId('calls')).toHaveText('2');
    await control(page, 'Resolve fixture operation');
    await expect(page.getByRole('dialog')).toHaveCount(0);
    await expect(page.getByTestId('closes')).toHaveText('1');
    expect(errors).toEqual([]);
  });

  test(`${kind}: pending operation blocks same-tick duplicate submission and dismissal`, async ({ page }) => {
    await page.goto(`${fixture}?kind=${kind}`);
    await prepare(page, kind);
    await page.getByRole('button', { name: actions[kind], exact: false }).evaluate((button: HTMLButtonElement) => {
      if (button.form) {
        button.form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
        button.form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      } else {
        button.click();
        button.click();
      }
    });
    await expect(page.getByTestId('calls')).toHaveText('1');
    await expect(page.getByRole('button', { name: /Creating|Saving|Deleting|Moving/ })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Cancel', exact: true })).toBeDisabled();
    await expect(page.getByRole('button', { name: /^Close/ })).toBeDisabled();
    if (kind === 'folder' || kind === 'rename') await expect(page.getByRole('textbox')).toBeDisabled();
    await control(page, 'Reject without message');
    await expect(page.getByRole('alert')).toContainText(/could not|unable/i);
    await expect(page.getByRole('button', { name: actions[kind], exact: false })).toBeEnabled();
  });

  test(`${kind}: target changes and reopening clear prior errors and reset draft`, async ({ page }) => {
    await page.goto(`${fixture}?kind=${kind}`);
    await prepare(page, kind);
    await page.getByRole('button', { name: actions[kind], exact: false }).click();
    await control(page, 'Reject fixture operation');
    await expect(page.getByRole('alert')).toBeVisible();
    await control(page, 'Change fixture target');
    await expect(page.getByRole('alert')).toHaveCount(0);
    await expect(page.getByRole('dialog')).toContainText('Other');
    if (kind === 'folder') await expect(page.getByLabel('Folder Name', { exact: false })).toHaveValue('');
    if (kind === 'rename') await expect(page.getByLabel('NEW NAME', { exact: false })).toHaveValue('notes');
    if (kind === 'move') await expect(page.getByRole('button', { name: 'Move Here', exact: false })).toBeDisabled();
    await prepare(page, kind);
    await page.getByRole('button', { name: actions[kind], exact: false }).click();
    await control(page, 'Reject fixture operation');
    await expect(page.getByRole('alert')).toBeVisible();
    await page.getByRole('button', { name: 'Cancel', exact: true }).click();
    await control(page, 'Open fixture dialog');
    await expect(page.getByRole('alert')).toHaveCount(0);
  });

  for (const outcome of ['Resolve fixture operation', 'Reject fixture operation']) {
    test(`${kind}: stale ${outcome} cannot change a newly opened target`, async ({ page }) => {
      await page.goto(`${fixture}?kind=${kind}`);
      await prepare(page, kind);
      await page.getByRole('button', { name: actions[kind], exact: false }).click();
      await control(page, 'Change fixture target');
      await expect(page.getByRole('dialog')).toContainText('Other');
      await control(page, outcome);
      await expect(page.getByRole('dialog')).toBeVisible();
      await expect(page.getByRole('alert')).toHaveCount(0);
      await expect(page.getByTestId('closes')).toHaveText('0');
    });
  }

  test(`${kind}: synchronous callback throw is an accessible recoverable error`, async ({ page }) => {
    await page.goto(`${fixture}?kind=${kind}&failure=sync`);
    await prepare(page, kind);
    await page.getByRole('button', { name: actions[kind], exact: false }).click();
    await expect(page.getByRole('alert')).toContainText('Synchronous mutation denied.');
    await expectDraft(page, kind);
    await expect(page.getByRole('button', { name: actions[kind], exact: false })).toBeEnabled();
  });
}

test('folder: creation has no unsupported guest permission argument or switch', async ({ page }) => {
  await page.goto(`${fixture}?kind=folder`);
  await expect(page.getByRole('checkbox')).toHaveCount(0);
  await expect(page.getByRole('dialog')).toContainText(/guest.*unavailable/i);
  await prepare(page, 'folder');
  await page.getByRole('button', { name: /Create Folder/ }).click();
  await expect(page.getByTestId('args')).toHaveText('["Draft folder"]');
});

test('move: destinations are explicit, labeled, keyboard-selectable and submitted exactly', async ({ page }) => {
  await page.goto(`${fixture}?kind=move`);
  await expect(page.getByRole('button', { name: /Move Here/ })).toBeDisabled();
  await page.getByLabel('Search destination folders', { exact: true }).fill('Archive');
  await page.getByRole('button', { name: /Archive/ }).focus();
  await page.keyboard.press('Enter');
  await page.getByRole('button', { name: /Move Here/ }).click();
  await expect(page.getByTestId('args')).toContainText('"Archive"]');
  await control(page, 'Reject fixture operation');
  await expect(page.getByLabel('Search destination folders', { exact: true })).toHaveValue('Archive');
});

test('move: missing or removed destinations cannot submit fabricated or stale targets', async ({ page }) => {
  await page.goto(`${fixture}?kind=move&folders=none`);
  await expect(page.getByRole('dialog')).toContainText(/no.*destination.*available/i);
  await expect(page.getByRole('button', { name: /Move Here/ })).toBeDisabled();
  await expect(page.getByText('/Work', { exact: true })).toHaveCount(0);
  await page.goto(`${fixture}?kind=move`);
  await prepare(page, 'move');
  await control(page, 'Remove fixture destinations');
  await expect(page.getByRole('button', { name: /Move Here/ })).toBeDisabled();
  await expect(page.getByTestId('calls')).toHaveText('0');
});
