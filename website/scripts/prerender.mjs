// Renders every page to static HTML after `vite build`: the client build is in dist/, the server build of
// src/entry-server.tsx in .ssr/. Each dist page's <!--app--> slot is replaced with its markup; the client then
// hydrates it. Pages read fully without JavaScript (legal pages have no scroll animations).
import { readFileSync, writeFileSync, rmSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const { render } = await import(pathToFileURL(join(root, '.ssr/entry-server.js')).href);
const pages = { index: 'index.html', stencil: 'stencil/index.html', download: 'download/index.html', privacy: 'privacy/index.html', terms: 'terms/index.html', conditions: 'conditions/index.html',
  deletion: 'deletion/index.html', support: 'support/index.html', join: 'join/index.html', '404': '404.html' };

for (const [page, file] of Object.entries(pages)) {
  const path = join(root, 'dist', file);
  const html = readFileSync(path, 'utf8');
  if (!html.includes('<!--app-->')) throw new Error(`${file}: no <!--app--> slot`);
  writeFileSync(path, html.replace('<!--app-->', render(page)));
  console.log(`prerendered ${file}`);
}
rmSync(join(root, '.ssr'), { recursive: true, force: true });
