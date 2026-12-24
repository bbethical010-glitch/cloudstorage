// The Enablit mark as files: favicon, icons and the share picture, from the geometry in src/brand/Mark.tsx.
// Run by hand after a change: PLAYWRIGHT_DIR=<repo>/ui node scripts/brand.mjs
import { createRequire } from 'node:module';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const root = join(dirname(fileURLToPath(import.meta.url)), '..'); const out = join(root, 'public/brand'); mkdirSync(out, { recursive: true });
const { chromium } = createRequire(join(process.env.PLAYWRIGHT_DIR ?? join(root, '../ui'), 'package.json'))('playwright');
const src = readFileSync(join(root, 'src/brand/Mark.tsx'), 'utf8'); const geo = (n) => new RegExp(`${n}: '([^']+)'`).exec(src)[1];
const mark = (ink, sun, plug = true) => `<path d="${geo('sun')}" fill="${sun}"/><path d="${geo('ring')}" fill="none" stroke="${ink}" stroke-width="8.5"/><path d="${plug ? geo('bar') : 'M27 54H75.2'}" fill="none" stroke="${ink}" stroke-width="8.5"/>${plug ? `<path d="${geo('plug')}" fill="${ink}" fill-rule="evenodd"/>` : ''}`;
const [R, P, M, K] = ['#C9362B', '#F0F0ED', '#E9BE4C', '#222629'];
const svg = (viewBox, inner, extra = '') => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${viewBox}"${extra}>${inner}</svg>\n`;
// A tab icon is 16 px: no plug, larger letter.
writeFileSync(join(root, 'public/favicon.svg'), svg('20 25 58 58', `<rect x="20" y="25" width="58" height="58" rx="13" fill="${R}"/>${mark(P, M, false)}`));
writeFileSync(join(out, 'enablit-icon.svg'), svg('18 18 72 72', `<rect x="18" y="18" width="72" height="72" rx="16" fill="${R}"/>${mark(P, M)}`));
writeFileSync(join(out, 'enablit-mark.svg'), svg('20 27 68 54', mark(K, '#D7A928')));
writeFileSync(join(out, 'enablit-mark-one-colour.svg'), svg('20 27 68 54', mark(K, 'none')));
const anton = readFileSync(join(root, 'node_modules/@fontsource/anton/files/anton-latin-400-normal.woff2')).toString('base64');
const browser = await chromium.launch({ channel: process.env.PLAYWRIGHT_CHANNEL ?? 'chrome' }); const page = await browser.newPage();
const png = async (name, w, h, html, omit = true) => { await page.setViewportSize({ width: w, height: h }); await page.setContent(`<style>@font-face{font-family:Anton;src:url(data:font/woff2;base64,${anton})}body{margin:0}svg{display:block}</style>${html}`); await page.evaluate(() => document.fonts.ready); await page.screenshot({ path: join(out, name), omitBackground: omit }); };
for (const size of [192, 512]) await png(`icon-${size}.png`, size, size, svg('18 18 72 72', `<rect x="18" y="18" width="72" height="72" fill="${R}"/>${mark(P, M)}`, ` width="${size}" height="${size}"`));
await png('share.png', 1200, 630, `<div style="width:1200px;height:630px;background:${R};color:#fff;font:400 176px/1.02 Anton;text-transform:uppercase;position:relative"><div style="position:absolute;left:64px;top:92px">Your drive,<br>everywhere.</div><div style="position:absolute;left:64px;bottom:44px;font:700 34px Arial;text-transform:none">Enablit</div><div style="position:absolute;right:60px;bottom:56px">${svg('20 27 68 54', mark(P, M), ' width="330"')}</div></div>`, false);
await browser.close();
