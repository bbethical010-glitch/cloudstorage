import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE } from './ui-repair-contract';

/**
 * G6 contrast audit: measures every visible text run on the real V2 screens, in both themes, from the colours the
 * browser actually renders (text colour and opacity composited over the stacked backgrounds behind it).
 * WCAG 2.2 AA: 4.5:1 for body text, 3:1 for large text (24 px, or 18.66 px bold). Disabled controls are exempt.
 * Placeholders are checked against their field. No new dependency: the maths is the WCAG relative-luminance formula.
 */
type Finding = { text: string; where: string; fg: string; bg: string; ratio: number; min: number };

async function audit(page: Page, label: string): Promise<Finding[]> {
  // Measure the settled screen: let one-off entrance animations (a section rising in, a panel sliding in) finish.
  // Looping ones (weather, loaders) never finish and are left running.
  await page.evaluate(() => Promise.all(document.getAnimations()
    .filter(animation => animation.effect?.getTiming().iterations !== Infinity)
    .map(animation => animation.finished.catch(() => undefined))));
  return page.evaluate((label) => {
    // Let the browser convert any CSS colour (rgb, oklab, color-mix…) by painting it on a 1×1 canvas.
    const ctx = document.createElement('canvas').getContext('2d', { willReadFrequently: true })!;
    ctx.canvas.width = ctx.canvas.height = 1;
    const parse = (c: string): number[] => {
      ctx.clearRect(0, 0, 1, 1);
      ctx.fillStyle = 'rgba(0,0,0,0)';
      ctx.fillStyle = c;
      ctx.fillRect(0, 0, 1, 1);
      const [r, g, b, a] = ctx.getImageData(0, 0, 1, 1).data;
      return a === 0 ? [0, 0, 0, 0] : [r, g, b, a / 255];
    };
    const over = (top: number[], under: number[]) => {
      const a = top[3] + under[3] * (1 - top[3]);
      if (a === 0) return [0, 0, 0, 0];
      return [0, 1, 2].map(i => (top[i] * top[3] + under[i] * under[3] * (1 - top[3])) / a).concat(a);
    };
    const lum = (c: number[]) => {
      const [r, g, b] = c.slice(0, 3).map(v => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; });
      return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    };
    const ratio = (a: number[], b: number[]) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x + 0.05) / (y + 0.05); };
    const pageBg = parse(getComputedStyle(document.documentElement).backgroundColor);
    const base = pageBg[3] ? pageBg : parse(getComputedStyle(document.body).backgroundColor)[3] ? parse(getComputedStyle(document.body).backgroundColor) : [255, 255, 255, 1];
    const backdrop = (el: Element): number[] => {
      const layers: number[][] = [];
      for (let n: Element | null = el; n; n = n.parentElement) {
        const c = parse(getComputedStyle(n).backgroundColor);
        if (c[3] > 0) { layers.push(c); if (c[3] >= 1) break; }
      }
      return layers.reverse().reduce((acc, layer) => over(layer, acc), [...base.slice(0, 3), 1]);
    };
    const opacity = (el: Element) => { let o = 1; for (let n: Element | null = el; n; n = n.parentElement) o *= Number(getComputedStyle(n).opacity); return o; };
    const describe = (el: Element) => {
      const parts: string[] = [];
      for (let n: Element | null = el; n && parts.length < 3; n = n.parentElement) {
        const name = n.getAttribute('aria-label') || n.getAttribute('role') || n.tagName.toLowerCase();
        parts.unshift(name);
      }
      return parts.join(' > ');
    };
    const out: Finding[] = [];
    const seen = new Set<string>();
    const check = (el: Element, text: string, fgColour: string, min: number) => {
      const bg = backdrop(el);
      const fg = over([...parse(fgColour).slice(0, 3), parse(fgColour)[3] * opacity(el)], bg);
      const r = ratio(fg, bg);
      const key = `${text}|${fgColour}|${bg.join()}`;
      if (r + 1e-6 < min && !seen.has(key)) {
        seen.add(key);
        out.push({ text: text.slice(0, 60), where: `${label}: ${describe(el)}`, fg: fgColour, bg: `rgb(${bg.slice(0, 3).map(Math.round).join(',')})`, ratio: Math.round(r * 100) / 100, min });
      }
    };
    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    for (let t = walker.nextNode(); t; t = walker.nextNode()) {
      const text = (t.textContent || '').trim();
      const el = t.parentElement;
      if (!text || !el) continue;
      const s = getComputedStyle(el);
      const rect = el.getBoundingClientRect();
      if (rect.width === 0 || rect.height === 0 || s.visibility === 'hidden' || s.display === 'none') continue;
      if (el.closest('[aria-hidden="true"], .sr-only, script, style, noscript')) continue;
      if (el.closest('button:disabled, input:disabled, select:disabled, textarea:disabled, [aria-disabled="true"]')) continue;
      // WCAG exempts the label of an inactive control too.
      const label = el.closest('label');
      const control = label && ((label as HTMLLabelElement).control || label.querySelector('input, select, textarea'));
      if (control && (control as HTMLInputElement).disabled) continue;
      const size = parseFloat(s.fontSize);
      const large = size >= 24 || (size >= 18.66 && Number(s.fontWeight) >= 700);
      check(el, text, s.color, large ? 3 : 4.5);
    }
    for (const input of Array.from(document.querySelectorAll('input[placeholder], textarea[placeholder]'))) {
      const rect = input.getBoundingClientRect();
      if (!rect.width || (input as HTMLInputElement).disabled || (input as HTMLInputElement).value) continue;
      check(input, `placeholder: ${input.getAttribute('placeholder')}`, getComputedStyle(input, '::placeholder').color, 4.5);
    }
    return out;
  }, label);
}

const themes = ['light', 'dark'] as const;
const useTheme = (page: Page, theme: string) => page.addInitScript((t) => localStorage.setItem('enablit-theme', t), theme);
const report = (findings: Finding[]) => findings.map(f => `${f.ratio}:1 < ${f.min}:1  "${f.text}"  ${f.fg} on ${f.bg}  (${f.where})`).join('\n');

for (const theme of themes) {
  test(`contrast: connect, sign-in and share screens (${theme})`, async ({ page }) => {
    await useTheme(page, theme);
    const findings: Finding[] = [];
    await page.goto('/');
    await expect(page.getByText('Open your cloud')).toBeVisible();
    findings.push(...await audit(page, 'connect'));
    await installUiRepairHost(page);
    await page.goto(UI_REPAIR_CONSOLE);
    await expect(page.getByRole('button', { name: /sign in/i })).toBeVisible();
    findings.push(...await audit(page, 'sign-in'));
    await page.goto('/#/share/not-a-real-link');
    await expect(page.getByText("That didn't work")).toBeVisible();
    findings.push(...await audit(page, 'share error'));
    expect(findings, report(findings)).toEqual([]);
  });

  test(`contrast: file console, inspector, dialog, transfers (${theme})`, async ({ page }) => {
    test.setTimeout(90_000);
    await useTheme(page, theme);
    await installUiRepairHost(page);
    await seedConsoleSession(page);
    await page.goto(UI_REPAIR_CONSOLE);
    const findings: Finding[] = [];
    const file = page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ }).getByText(UI_REPAIR_FILE, { exact: true });
    await expect(file).toBeVisible();
    findings.push(...await audit(page, 'files'));
    await file.click();
    await expect(page.getByRole('complementary').last()).toBeVisible();
    findings.push(...await audit(page, 'inspector'));
    await page.getByRole('button', { name: 'Close file details' }).click();
    await page.getByRole('button', { name: /New folder$/i }).click();
    await expect(page.getByRole('dialog')).toBeVisible();
    findings.push(...await audit(page, 'new-folder dialog'));
    await page.getByRole('button', { name: /^Cancel$/i }).click();
    await page.getByRole('button', { name: 'Transfers', exact: true }).click();
    findings.push(...await audit(page, 'transfers'));
    for (const name of ['Recent', 'Favorites', 'Shared links', 'Bin']) {
      await page.getByRole('button', { name, exact: true }).click();
      findings.push(...await audit(page, name));
    }
    expect(findings, report(findings)).toEqual([]);
  });

  test(`contrast: component gallery (${theme})`, async ({ page }) => {
    await page.goto(`/tests/relay-auth/graphite-components-fixture.html?theme=${theme}`);
    await expect(page.getByRole('region', { name: 'Weather' })).toBeVisible();
    const findings = await audit(page, 'gallery');
    expect(findings, report(findings)).toEqual([]);
  });
}
