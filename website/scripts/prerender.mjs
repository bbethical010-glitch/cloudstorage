// Renders every page to static HTML after `vite build`: the client build is in dist/, the server build of
// src/entry-server.tsx in .ssr/. Each dist page's <!--app--> slot is replaced with its markup; the client then
// hydrates it. Pages read fully without JavaScript (legal pages have no scroll animations).
import { readFileSync, writeFileSync, rmSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const { render } = await import(pathToFileURL(join(root, '.ssr/entry-server.js')).href);
const pages = Object.fromEntries(['index', 'how-it-works', 'download', 'about', 'founder', 'support', 'report', 'privacy', 'terms', 'conditions', 'deletion', 'join', 'get', '404']
  .map((page) => [page, page === 'index' || page === '404' ? `${page}.html` : `${page}/index.html`]));

for (const [page, file] of Object.entries(pages)) {
  const path = join(root, 'dist', file);
  const html = readFileSync(path, 'utf8');
  if (!html.includes('<!--app-->')) throw new Error(`${file}: no <!--app--> slot`);
  writeFileSync(path, html.replace('<!--app-->', render(page)));
  console.log(`prerendered ${file}`);
}
// The sitemap lists the pages that search engines may show: those with a canonical address.
const listed = Object.values(pages).map((file) => /rel="canonical" href="([^"]+)"/.exec(readFileSync(join(root, 'dist', file), 'utf8'))?.[1]).filter(Boolean);
writeFileSync(join(root, 'dist/sitemap.xml'), `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${listed.map((url) => `  <url><loc>${url}</loc></url>`).join('\n')}\n</urlset>\n`);
rmSync(join(root, '.ssr'), { recursive: true, force: true });
