// The Enablit mark as files: favicon, icons and the link preview, from the geometry in src/brand/Mark.tsx.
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
// The link preview. WhatsApp and others crop it to a square or shrink it to a thumbnail, so the words are large and on the left.
const head = readFileSync(join(root, 'node_modules/@fontsource/space-grotesk/files/space-grotesk-latin-700-normal.woff2')).toString('base64'); const screen = readFileSync(join(root, 'public/app/files.webp')).toString('base64');
const S = '#4C1510'; // the red's own shadow: skies.ts, shadowOn
await png('preview.png', 1200, 630, `<style>@font-face{font-family:SG;src:url(data:font/woff2;base64,${head})}.a{position:absolute}</style><div style="width:1200px;height:630px;overflow:hidden;background:${R};color:#fff;position:relative">
<div class="a" style="left:732px;top:92px;width:760px;height:470px;border:3px solid ${K};border-radius:18px;background:${K};padding:14px;box-sizing:border-box;box-shadow:12px 14px 0 ${S}"><img src="data:image/webp;base64,${screen}" style="display:block;width:100%;height:100%;object-fit:cover;object-position:0 0;border-radius:6px"></div>
<div class="a" style="left:694px;top:556px;width:840px;height:24px;border:3px solid ${K};border-radius:0 0 18px 18px;background:#B8BCB8;box-sizing:border-box;box-shadow:12px 14px 0 ${S}"></div>
<svg class="a" style="left:470px;top:478px;overflow:visible" width="238" height="136" viewBox="0 0 140 80" stroke="${K}" stroke-width="2.4" stroke-linejoin="round" stroke-linecap="round"><rect x="6" y="14" width="98" height="60" rx="12" fill="${S}" stroke="none"/><path d="M98 52h34" fill="none" stroke="${P}" stroke-width="7"/><rect x="0" y="8" width="98" height="60" rx="12" fill="#315F9E"/><path d="M18 54h40" stroke="#fff" stroke-width="4"/><circle cx="78" cy="26" r="5" fill="${M}" stroke="none"/></svg>
<div class="a" style="left:60px;top:84px;font:400 126px/1.04 Anton;text-transform:uppercase;letter-spacing:-.005em">Your drive,<br>everywhere.</div>
<div class="a" style="left:62px;top:372px;width:560px;font:700 30px/1.3 SG;letter-spacing:-.01em">Pen drive, SSD, hard drive or SD card.</div>
<div class="a" style="left:64px;top:512px;display:flex;align-items:center;gap:18px;font:700 46px/1 SG;letter-spacing:-.045em">${svg('20 27 68 54', mark(P, M), ' width="78"')}Enablit</div></div>`, false);
await browser.close();
