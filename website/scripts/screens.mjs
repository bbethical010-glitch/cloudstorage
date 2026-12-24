// Makes the screens on the home page's laptop and phone (public/app/*.webp) from scripts/art/screens/*.png.
// Run by hand after a change: PLAYWRIGHT_DIR=<repo>/ui node scripts/screens.mjs. The site's build does not need it.
//
// The PNGs are drawn by the apps' own code, always with example files and names:
// - computer: desktop ScreensTest, with Density(2f) and twice the size, so 2160 by 1332;
// - phone-files, phone-away, phone-moving: OtherDevicesScreensTest.app(), with DeviceSamples holding the same drive and files;
// - phone-share: the web console's share page, 412 by 900 at 3x.
// The laptop and the phone show the same files and the same progress, so change them together.
import { createRequire } from 'node:module';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const { chromium } = createRequire(join(process.env.PLAYWRIGHT_DIR ?? join(root, '../ui'), 'package.json'))('playwright');
const SCREENS = { off: 'off-light', waking: 'waking-light', awake: 'awake-light', home: 'home-light', files: 'files-light', share: 'ask-share-light', sharing: 'sharing-light', moving: 'activity-light', 'p-away': 'phone-away', 'p-files': 'phone-files', 'p-share': 'phone-share', 'p-moving': 'phone-moving' };
const browser = await chromium.launch({ channel: process.env.PLAYWRIGHT_CHANNEL ?? 'chrome' }); const page = await browser.newPage();
mkdirSync(join(root, 'public/app'), { recursive: true });
for (const [name, from] of Object.entries(SCREENS)) {
  const png = readFileSync(join(root, 'scripts/art/screens', `${from}.png`)).toString('base64');
  const webp = await page.evaluate(async ([b64, width]) => {
    const i = new Image(); i.src = `data:image/png;base64,${b64}`; await i.decode();
    const c = Object.assign(document.createElement('canvas'), { width, height: Math.round((width * i.height) / i.width) }); const g = c.getContext('2d'); g.imageSmoothingQuality = 'high'; g.drawImage(i, 0, 0, c.width, c.height);
    return c.toDataURL('image/webp', 0.86).split(',')[1];
  }, [png, name.startsWith('p-') ? 760 : 1680]);
  writeFileSync(join(root, 'public/app', `${name}.webp`), Buffer.from(webp, 'base64'));
}
await browser.close();
