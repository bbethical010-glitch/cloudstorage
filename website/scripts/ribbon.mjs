// Draws the ribbon's twelve pictures into public/ribbon/ (webp). Six are drawn here in the brand's flat shapes; six
// frame real screens of the apps, rendered by the apps' own screen tests (scripts/art/screens/, sample files and names).
// Run by hand after a change: PLAYWRIGHT_DIR=<repo>/ui node scripts/ribbon.mjs. The site's build does not need it.
import { createRequire } from 'node:module';
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const { chromium } = createRequire(join(process.env.PLAYWRIGHT_DIR ?? join(root, '../ui'), 'package.json'))('playwright');
const K = '#222629', W = '#FFFFFF', P = '#F0F0ED', R = '#C9362B', M = '#D7A928', B = '#315F9E', G = '#16834A', V = '#7552A3';
const T = { red: '#F6DEDB', mus: '#F8E9BD', blue: '#D9E5F4', green: '#D5EBDD', violet: '#E6DDF1' };
const st = (w = 7) => `stroke="${K}" stroke-width="${w}" stroke-linejoin="round" stroke-linecap="round"`;
const sh = (d, dx = 14) => `<g transform="translate(${dx} ${dx})" fill="${K}">${d}</g>`;
const rect = (x, y, w, h, f, r = 14, o = 14) => (o ? `<rect x="${x + o}" y="${y + o}" width="${w}" height="${h}" rx="${r}" fill="${K}"/>` : '') + `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${f}" ${st()}/>`;
const cloud = (x, y, s, f = W) => `<g transform="translate(${x} ${y}) scale(${s})"><path d="M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z" fill="${f}" stroke="${K}" stroke-width="${7 / s}" stroke-linejoin="round"/></g>`;
const sun = (x, y, r, f = M) => Array.from({ length: 8 }, (_, i) => `<line x1="${x}" y1="${y - r - 22}" x2="${x}" y2="${y - r - 52}" ${st(12)} transform="rotate(${i * 45} ${x} ${y})"/>`).join('') + `<circle cx="${x}" cy="${y}" r="${r}" fill="${f}" ${st()}/>`;
const person = (x, y, f, s = 1) => `<g transform="translate(${x} ${y}) scale(${s})"><path d="M-105 190a105 105 0 0 1 210 0z" fill="${f}" ${st()}/><circle r="64" fill="${W}" ${st()}/><circle cx="-20" cy="-4" r="6" fill="${K}"/><circle cx="20" cy="-4" r="6" fill="${K}"/><path d="M-20 22q20 18 40 0" fill="none" ${st(6)}/></g>`;
const scenes = {
  photos: [T.blue, `<g transform="rotate(-7 400 360)">${rect(150, 120, 480, 430, W)}<rect x="180" y="150" width="420" height="300" fill="${M}" ${st()}/><circle cx="480" cy="240" r="50" fill="${R}" ${st()}/><path d="M180 450L300 280 380 380 440 320 600 450z" fill="${G}" ${st()}/></g><g transform="rotate(6 760 400)">${rect(590, 190, 340, 400, W)}<rect x="618" y="218" width="284" height="270" fill="${T.red}" ${st()}/><circle cx="760" cy="330" r="52" fill="${W}" ${st()}/><path d="M660 488a100 100 0 0 1 200 0z" fill="${B}" ${st()}/></g>`],
  film: [V, `${rect(170, 130, 740, 420, K, 26)}<rect x="205" y="165" width="670" height="350" rx="8" fill="${T.mus}" ${st()}/><path d="M205 515V430q120-60 230-10t220-20 220 10V515z" fill="${B}" ${st()}/><circle cx="730" cy="260" r="46" fill="${W}" ${st()}/><path d="M480 250L630 340 480 430z" fill="${R}" ${st()}/><path d="M440 555l-40 75h280l-40-75" fill="${P}" ${st()}/><path d="M340 630H740" ${st(12)}/>`],
  send: [B, `<path d="M90 560C260 640 330 420 250 400S120 520 330 500 560 420 610 370" fill="none" ${st(8)} stroke-dasharray="4 26"/>${sh('<path d="M470 340L980 110 800 580 690 420z"/>')}<path d="M470 340L980 110 690 420z" fill="${W}" ${st()}/><path d="M690 420L980 110 800 580z" fill="${P}" ${st()}/><path d="M690 420L640 560 745 498z" fill="${R}" ${st()}/>`],
  family: [T.green, `${person(300, 260, R)}${person(780, 260, B)}${person(540, 220, M, 1.12)}${sh('<path d="M330 420h150l40 44h260a18 18 0 0 1 18 18v150H312V438a18 18 0 0 1 18-18z"/>')}<path d="M330 420h150l40 44h260a18 18 0 0 1 18 18v150a18 18 0 0 1-18 18H330a18 18 0 0 1-18-18V438a18 18 0 0 1 18-18z" fill="${M}" ${st()}/><path d="M555 600c-60-40-70-72-48-90 20-16 40-4 48 14 8-18 28-30 48-14 22 18 12 50-48 90z" fill="${R}" ${st(6)}/>`],
  bin: [T.red, `<path d="M300 330A250 250 0 0 1 740 220" fill="none" ${st(10)} stroke-dasharray="4 26"/><path d="M700 150l54 74-90 14" fill="none" ${st(12)}/>${sh('<path d="M390 330H690L660 640H420z"/>')}<path d="M390 330H690L660 640H420z" fill="${W}" ${st()}/><path d="M480 400l10 180M540 400V580M600 400l-10 180" ${st(10)}/><g transform="rotate(-12 540 270)"><rect x="350" y="240" width="380" height="44" rx="12" fill="${R}" ${st()}/><rect x="490" y="206" width="100" height="36" rx="10" fill="${R}" ${st()}/></g><g transform="rotate(14 850 330)">${rect(780, 240, 150, 190, W, 8)}<path d="M810 300h90M810 335h90M810 370h55" ${st(8)}/></g>`],
  drive: [R, `<g transform="translate(20 0)"><path d="M560 360C690 360 640 540 800 540" fill="none" stroke="${K}" stroke-width="30"/><path d="M560 360C690 360 640 540 800 540" fill="none" stroke="${P}" stroke-width="15"/>${rect(130, 250, 330, 220, M, 24)}<rect x="460" y="300" width="100" height="120" fill="${P}" ${st()}/><rect x="495" y="325" width="30" height="24" fill="${K}"/><rect x="495" y="371" width="30" height="24" fill="${K}"/><circle cx="195" cy="360" r="26" fill="${R}" ${st()}/><path d="M260 330h130M260 390h90" ${st(12)}/>${rect(720, 90, 260, 520, K, 40)}<rect x="742" y="120" width="216" height="460" rx="22" fill="${T.blue}" ${st(5)}/></g>${sun(840, 260, 36)}${cloud(790, 250, .9)}<rect x="800" y="450" width="140" height="44" rx="10" fill="${R}" ${st(6)}/>`],
};
const shot = (n) => `data:image/png;base64,${readFileSync(join(root, 'scripts/art/screens', n + '.png')).toString('base64')}`;
const windowOf = (bg, name, x = 60, y = 70, s = 1.1) => [bg, `<g transform="translate(${x} ${y}) scale(${s}) "><rect x="12" y="12" width="1080" height="700" rx="14" fill="${K}"/><rect width="1080" height="700" rx="14" fill="${W}" stroke="${K}" stroke-width="5"/><circle cx="24" cy="17" r="6" fill="${R}"/><circle cx="46" cy="17" r="6" fill="${M}"/><circle cx="68" cy="17" r="6" fill="${G}"/><image href="${shot(name)}" x="2" y="34" width="1076" height="663"/><path d="M0 34H1080" stroke="${K}" stroke-width="3"/></g>`];
Object.assign(scenes, {
  'app-home': windowOf(M, 'home-light', 60, 52, .89), 'app-files': windowOf(B, 'files-light', 60, 52, .89), 'app-sharing': windowOf(G, 'sharing-light', 60, 52, .89),
  'app-moving': windowOf(T.violet, 'home-moving-light', 60, 52, .89), 'app-bin': windowOf(R, 'bin-light', 60, 52, .89),
  'app-phone': [T.mus, `<rect x="334" y="54" width="440" height="860" rx="52" fill="${K}"/><rect x="320" y="40" width="440" height="860" rx="52" fill="${K}" ${st()}/><svg x="338" y="60" width="404" height="820"><rect width="404" height="820" rx="36" fill="${P}"/><image href="${shot('phone-files')}" width="404" height="883"/></svg>${sun(150, 200, 60)}${cloud(780, 380, 1.4)}`],
});
const browser = await chromium.launch({ channel: process.env.PLAYWRIGHT_CHANNEL ?? 'chrome' });
await Promise.all(Object.entries(scenes).map(async ([name, [bg, art]]) => {
  const page = await browser.newPage();
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1080 720" width="1080" height="720"><rect width="1080" height="720" fill="${bg}"/>${art}</svg>`;
  const webp = await page.evaluate(async (s) => { const i = new Image(); i.src = URL.createObjectURL(new Blob([s], { type: 'image/svg+xml' })); await i.decode(); const c = Object.assign(document.createElement('canvas'), { width: 1080, height: 720 }); c.getContext('2d').drawImage(i, 0, 0); return c.toDataURL('image/webp', .86).split(',')[1]; }, svg);
  writeFileSync(join(root, 'public/ribbon', `${name}.webp`), Buffer.from(webp, 'base64')); await page.close();
}));
await browser.close();
