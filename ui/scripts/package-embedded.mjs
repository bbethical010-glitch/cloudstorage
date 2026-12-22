// Package the verified Vite output into both canonical consumers; refuse unfamiliar files.
import { cp, readdir, rm } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const ui = fileURLToPath(new URL('..', import.meta.url));
const root = path.resolve(ui, '..');
const destinations = ['app/src/main/assets/web', 'relay/src/main/resources/static'];
for (const relative of destinations) {
  const destination = path.join(root, relative);
  const names = await readdir(destination);
  if (names.some(name => !['assets', 'index.html', 'favicon.svg'].includes(name))) throw new Error(`Unfamiliar packaged file in ${relative}; inspect before regeneration.`);
  const assets = await readdir(path.join(destination, 'assets'));
  if (assets.some(name => !/^index-[\w-]+\.(?:js|js\.map|css)$/.test(name) && !/^(?:inter|ibm-plex-mono|space-grotesk)-latin-[4-7]00-normal-[\w-]+\.woff2$/.test(name))) throw new Error(`Unfamiliar packaged asset in ${relative}; inspect before regeneration.`);
}
for (const relative of destinations) {
  const destination = path.join(root, relative);
  await rm(path.join(destination, 'assets'), { recursive: true });
  await cp(path.join(ui, 'dist', 'assets'), path.join(destination, 'assets'), { recursive: true });
  for (const name of ['index.html', 'favicon.svg']) await cp(path.join(ui, 'dist', name), path.join(destination, name));
  console.log(`Packaged current Vite assets: ${relative}`);
}
