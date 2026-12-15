import { expect, test } from '@playwright/test';
import { connectionHoldMs, STEADY_BUSY_MS, STEADY_DROP_MS, weatherHoldMs } from '../../src/app-v2/lib/steadyState';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

// The phone card must not flicker during a transfer: getting worse shows only once it has lasted.

test('weather: busy holds between files; drops are held; what needs the person shows at once', () => {
  expect(weatherHoldMs('busy', 'on')).toBe(STEADY_BUSY_MS);
  expect(weatherHoldMs('on', 'busy')).toBe(0);
  for (const to of ['waiting', 'off', 'offline', 'starting', 'local'] as const) {
    expect(weatherHoldMs('on', to)).toBe(STEADY_DROP_MS);
    expect(weatherHoldMs('busy', to)).toBe(STEADY_DROP_MS);
    expect(weatherHoldMs(to, 'on')).toBe(0);
  }
  for (const to of ['needs', 'nofolder'] as const) {
    expect(weatherHoldMs('on', to)).toBe(0);
    expect(weatherHoldMs('busy', to)).toBe(0);
  }
});

test('connection: leaving relay or direct is held; reaching them is not', () => {
  for (const from of ['direct', 'relay'] as const) {
    for (const to of ['connecting', 'offline', 'failed', 'unknown'] as const) {
      expect(connectionHoldMs(from, to)).toBe(STEADY_DROP_MS);
      expect(connectionHoldMs(to, from)).toBe(0);
    }
  }
  expect(connectionHoldMs('direct', 'relay')).toBe(0);
  expect(connectionHoldMs('connecting', 'offline')).toBe(0);
});

test.describe('console phone card', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('a short network drop does not flip the card; a lasting one does', async ({ page, context }) => {
    test.setTimeout(45_000);
    await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();

    const weather = page.getByTestId('console-weather').locator('[data-weather]');
    const before = await weather.getAttribute('data-weather');
    expect(before === 'on' || before === 'busy').toBe(true);

    // 1.5 s offline, sampled every 100 ms: the card never shows it.
    await context.setOffline(true);
    const seen = new Set<string | null>();
    const until = Date.now() + 1500;
    while (Date.now() < until) {
      seen.add(await weather.getAttribute('data-weather'));
      await page.waitForTimeout(100);
    }
    await context.setOffline(false);
    for (let i = 0; i < 10; i++) {
      seen.add(await weather.getAttribute('data-weather'));
      await page.waitForTimeout(100);
    }
    expect([...seen]).toEqual([before]);

    // Offline for longer than the hold: now it shows.
    await context.setOffline(true);
    await expect(weather).toHaveAttribute('data-weather', 'offline', { timeout: STEADY_DROP_MS + 3000 });
    await context.setOffline(false);
    // And recovery shows at once.
    await expect(weather).not.toHaveAttribute('data-weather', 'offline', { timeout: 2000 });
  });
});

test.describe('console loading screen', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('shows the square loader: seven squares in brand colours, moving', async ({ page }) => {
    const host = await installUiRepairHost(page);
    const releaseFiles = host.holdFiles();
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);

    const status = page.getByRole('status', { name: 'Loading phone storage' });
    await expect(status).toBeVisible();
    await expect(status.getByRole('heading', { name: 'Opening your files…' })).toBeVisible();
    const loader = status.getByTestId('square-loader');
    await expect(loader).toBeVisible();
    await expect(loader).toHaveAttribute('aria-hidden', 'true');
    const squares = loader.locator('.gs-square-loader__square');
    await expect(squares).toHaveCount(7);
    const styles = await squares.evaluateAll((els) => els.map((el) => {
      const s = getComputedStyle(el);
      return { name: s.animationName, duration: s.animationDuration, delay: s.animationDelay, bg: s.backgroundColor, w: s.width };
    }));
    expect(new Set(styles.map((s) => s.name))).toEqual(new Set(['gs-square-loader-move']));
    expect(styles.every((s) => s.duration === '10s' && s.w === '28px')).toBe(true);
    expect(styles.map((s) => s.delay)).toEqual(['-1.42857s', '-2.85714s', '-4.28571s', '-5.71429s', '-7.14286s', '-8.57143s', '-10s']);
    // Red, yellow, blue, repeating: three colours, none of them the original white.
    expect(new Set(styles.map((s) => s.bg)).size).toBe(3);
    expect(styles.some((s) => s.bg === 'rgb(255, 255, 255)')).toBe(false);
    expect(await loader.evaluate((el) => getComputedStyle(el).transform)).not.toBe('none');

    releaseFiles();
    await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
    await expect(loader).toHaveCount(0);
  });

  test('with reduced motion the squares hold still', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    const host = await installUiRepairHost(page);
    host.holdFiles();
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    const squares = page.getByTestId('square-loader').locator('.gs-square-loader__square');
    await expect(squares).toHaveCount(7);
    const states = await squares.evaluateAll((els) => els.map((el) => getComputedStyle(el).animationPlayState));
    expect(new Set(states)).toEqual(new Set(['paused']));
  });
});
