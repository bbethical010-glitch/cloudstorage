#!/usr/bin/env node
// Graphite Signal guard for the web console and share page: components use gs-* theme utilities only.
// Fails on old Neo-Bauhaus utilities, raw hex colours, ad-hoc hard shadows (use .gs-press/.gs-lift), Space Grotesk
// named outside the theme (use font-headline), off-scale small text and faded
// placeholder colours in ui/src/app-v2.
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(fileURLToPath(new URL('.', import.meta.url)), '..');
const dir = join(root, 'ui/src/app-v2');
const extraFiles = [join(root, 'ui/index.html')];
const OLD = ['primary', 'on-primary', 'primary-container', 'on-primary-container', 'primary-fixed', 'primary-fixed-dim',
  'secondary', 'on-secondary', 'secondary-container', 'on-secondary-container', 'secondary-fixed', 'on-secondary-fixed',
  'tertiary', 'on-tertiary', 'tertiary-container', 'on-tertiary-container', 'background', 'on-background', 'surface',
  'on-surface', 'on-surface-variant', 'surface-bright', 'surface-dim', 'surface-container', 'surface-container-lowest',
  'surface-container-low', 'surface-container-high', 'surface-container-highest', 'outline', 'outline-variant', 'error',
  'on-error', 'error-container', 'on-error-container', 'success', 'warning', 'info',
  'inverse-surface', 'inverse-on-surface', 'inverse-primary', 'primary-fixed-dim', 'surface-variant', 'surface-tint'];
const PREFIX = '(?:bg|text|border|ring|divide|accent|fill|stroke|from|via|to|outline|decoration|placeholder|caret)';
const rules = [
  { name: 'old kit utility', re: new RegExp(`(?<![\\w-])${PREFIX}-(?:${OLD.join('|')})(?:/\\d+)?(?![\\w-])`, 'g') },
  { name: 'raw hex colour', re: /#[0-9a-fA-F]{3}(?:[0-9a-fA-F]{3}(?:[0-9a-fA-F]{2})?)?\b(?![\w-])/g },
  { name: 'ad-hoc hard shadow (use .gs-press, .gs-lift or .gs-lift-lg)', re: /shadow-\[\d+px_\d+px_0/g },
  { name: 'Space Grotesk by name (use font-headline)', re: /Space Grotesk/g, not: /styles\/(?:graphite-fonts|v2-theme)\.css$/ },
  { name: 'Material Symbols icon (use AppIcon)', re: /material-symbols/g },
  { name: 'third-party font host', re: /fonts\.(?:googleapis|gstatic)\.com/g },
  // G6: the type scale starts at 12 px (caption); smaller text is off-scale and hard to read.
  { name: 'text below the 12 px caption size', re: /(?<![\w-])text-\[(?:[0-9]|1[01])(?:\.\d+)?px\]/g },
  // G6 contrast audit: text colour must not be faded with opacity, which breaks the token contrast pairs.
  { name: 'translucent placeholder text', re: /placeholder:text-gs-[\w-]+\/\d+/g },
];
const files = [];
(function walk(d) {
  for (const n of readdirSync(d)) {
    const p = join(d, n);
    if (statSync(p).isDirectory()) walk(p);
    else if (/\.(tsx?|css)$/.test(n) && !n.startsWith('graphite-tokens')) files.push(p);
  }
})(dir);
files.push(...extraFiles);
const hits = [];
for (const f of files) {
  readFileSync(f, 'utf8').split('\n').forEach((line, i) => {
    if (line.includes('graphite-allow')) return;
    for (const r of rules) if (!r.not?.test(f)) for (const m of line.matchAll(r.re)) hits.push(`${relative(root, f)}:${i + 1} ${r.name}: ${m[0]}`);
  });
}
if (hits.length) { console.error(`Graphite theme usage: ${hits.length} problem(s)\n- ` + hits.join('\n- ')); process.exit(1); }
console.log(`Graphite theme usage check passed: ${files.length} files in ui/src/app-v2.`);
