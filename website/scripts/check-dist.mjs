// Fails the build if the output is missing something GitHub Pages or Android App Links depend on, if a page was
// not prerendered, or if any page would load a script, stylesheet, font or image from another host.
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const dist = join(dirname(fileURLToPath(import.meta.url)), '..', 'dist');
const problems = [];
const must = ['index.html', '404.html', '.nojekyll', 'favicon.svg', 'robots.txt', '.well-known/assetlinks.json',
  'brand/icon-192.png', 'brand/preview.png', 'sitemap.xml', 'how-it-works/index.html', 'download/index.html', 'about/index.html', 'founder/index.html', 'report/index.html', 'privacy/index.html', 'terms/index.html', 'conditions/index.html', 'deletion/index.html', 'support/index.html', 'join/index.html', 'get/index.html', 'teaser/something-is-coming.mp4', 'teaser/something-is-coming.webp', 'film/enablit-demo.mp4', 'film/enablit-demo-phone.mp4', 'film/enablit-demo.webp'];
for (const f of must) if (!existsSync(join(dist, f))) problems.push(`missing ${f}`);

try {
  const links = JSON.parse(readFileSync(join(dist, '.well-known/assetlinks.json'), 'utf8'));
  if (!links.some((l) => l.target?.package_name === 'com.pratham.cloudstorage')) problems.push('assetlinks.json has no com.pratham.cloudstorage entry');
} catch (e) { problems.push(`assetlinks.json unreadable: ${e.message}`); }

const walk = (dir) => readdirSync(dir).flatMap((n) => { const p = join(dir, n); return statSync(p).isDirectory() ? walk(p) : [p]; });
for (const file of walk(dist)) {
  // Cloudflare Pages refuses bigger files.
  if (statSync(file).size > 25 * 1024 * 1024) problems.push(`${file.slice(dist.length + 1)}: over 25 MiB`);
  if (!/\.(html|css|js)$/.test(file)) continue;
  const text = readFileSync(file, 'utf8');
  const rel = file.slice(dist.length + 1);
  if (file.endsWith('.html')) {
    if (text.split('id="en-boot"').length !== 2) problems.push(`${rel}: needs its own loading screen, once`);
    if (text.includes('<!--app-->')) problems.push(`${rel}: not prerendered`);
    for (const tag of ['og:title', 'og:description', 'og:image', 'og:image:alt', 'twitter:card', 'twitter:image']) if (text.split(`"${tag}" content="`).length !== 2) problems.push(`${rel}: needs ${tag} exactly once`);
    if (text.includes('content="noindex"') === text.includes('rel="canonical"')) problems.push(`${rel}: either a canonical address or noindex`);
    for (const m of text.matchAll(/<(?:script|link(?! rel="canonical")|img|iframe)[^>]+(?:src|href)="(https?:)?\/\/([^"/]+)/g)) problems.push(`${rel}: loads from ${m[2]}`);
  }
  if (file.endsWith('.css')) {
    if (/[\d.]d?vh\b/.test(text)) problems.push(`${rel}: heights use svh, or the page jumps on a phone`);
    if (/outline(?:-style|-width)?:\s*(?:none|0(?![.\d]))/.test(text.replace(/@layer[^{]*\{[^}]*--tw[^}]*\}/g, ''))) problems.push(`${rel}: something removes the focus ring`);
  }
  if (file.endsWith('.css')) for (const m of text.matchAll(/url\(\s*["']?https?:\/\/([^"')/]+)/g)) problems.push(`${rel}: CSS loads from ${m[1]}`);
}

// A release that is offered has an https address, a name that says its version, and a whole checksum.
const releases = readFileSync(join(dist, '..', 'src/releases.ts'), 'utf8');
for (const [, system, body] of releases.matchAll(/^  (macos|windows): \{(.*?)\}/gms)) {
  const value = (name) => new RegExp(`${name}: '([^']*)'`).exec(body)?.[1] ?? '';
  const [version, file, sha256] = ['version', 'file', 'sha256'].map(value);
  if (file !== `Enablit-${version}-${system === 'macos' ? 'mac-arm64.dmg' : 'windows-x64.msi'}` || !/^[0-9a-f]{64}$/.test(sha256)) problems.push(`releases.ts: ${system} isn't a whole release`);
  else if (!readFileSync(join(dist, 'download/index.html'), 'utf8').toLowerCase().includes(sha256)) problems.push(`download/index.html: no checksum for ${system}`);
}

// A build for trying things out must never be published.
if (!process.env.VITE_CONTROL_API && !process.env.VITE_TURNSTILE_KEY) for (const file of walk(join(dist, 'assets'))) if (/\.js$/.test(file) && /localhost:\d|[123]x0{20}[AF]{2}/.test(readFileSync(file, 'utf8'))) problems.push(`${file.slice(dist.length + 1)}: has a test address or test key in it`);
if (problems.length) { console.error(`dist check failed:\n  ${problems.join('\n  ')}`); process.exit(1); }
// Facts only the owner knows. They don't stop a local build, but the site shouldn't be published without them.
const config = readFileSync(join(dist, '..', 'src/config.ts'), 'utf8');
const blanks = [[/placeholder: true/, 'support email, publisher and law (CONTACT)'], [/photo: ''/, "founder's photo"], [/storyApproved: false/, "founder's story (only suggested so far)"], ...(process.env.VITE_TURNSTILE_KEY ? [] : [[/VITE_TURNSTILE_KEY as string \| undefined\) \?\? ''/, 'robot check of the sign-up page (SIGNUP)']]), ...[...config.matchAll(/name: '([^']+)', href: ''/g)].map((m) => [/./, `${m[1]} address`])].filter(([re]) => re.test(config)).map(([, what]) => what);
if (blanks.length) console.warn(`still to fill in (src/config.ts): ${blanks.join(', ')}`);
console.log(`dist check passed: ${must.length} required files, prerendered pages, no third-party hosts.`);
