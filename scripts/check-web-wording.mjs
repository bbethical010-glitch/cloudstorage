#!/usr/bin/env node
// P1 wording guard for the web console and share page (G4). Mirrors the app's P1WordingGuardTest: no
// technical words (node, host, relay…) and no ALL CAPS in anything a person reads. Files still being rebuilt
// are listed in EXEMPT; the list may only shrink (a clean or deleted exempt file fails the check).
//   node scripts/check-web-wording.mjs
import { readFileSync, readdirSync, statSync, existsSync } from 'node:fs';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const SRC = join(root, 'ui/src/app-v2');
const SKIP = new Set(['lib/copy.generated.ts']); // checked by copy-gen.mjs

// Files not yet rebuilt in G4. Shrink only.
const EXEMPT = new Set(process.env.WEB_WORDING_SHOW_ALL ? [] : [
]);

const BANNED = /\b(node|nodes|host|server|relay|tunnel|endpoint|peer|console|credentials?|authenticate|passkey|bridge)\b/i;
const BANNED_ACRONYMS = /\b(TURN|P2P|SAF|URI|WebRTC|NAT)\b/;
const ALLOWED_CAPS = /\b(OK|USB|PDF|ZIP|QR|ID|HTTP|URL|TXT|JPG|PNG|MP4|MOV|GIF)\b|Wi-Fi/g;

// What a person reads: JSX text, text-bearing props, and copy-table fields.
const PATTERNS = [
  />\s*([^<>{}\n][^<>{}]*?)\s*</g,
  /\b(?:aria-label|title|placeholder|label|alt|message|description|subtitle|helper|actionLabel|confirmLabel|line|why|hint|heading)\s*=\s*(["'])((?:(?!\1).)+)\1/g,
  /\b(?:title|message|label|line|why|hint|description|subtitle|heading|actionLabel|confirmLabel)\s*:\s*(['"`])((?:(?!\1).)+)\1/g,
  // JSX text on a line of its own (between an opening and a closing tag on other lines).
  /^\s*([A-Za-z0-9+][^<>{}=;()`'"]*[A-Za-z.!?…:)])\s*$/g,
];

function walk(dir) {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return walk(path);
    return /\.(tsx?|ts)$/.test(name) ? [path] : [];
  });
}

function violations(file) {
  const out = [];
  const lines = readFileSync(file, 'utf8').split('\n');
  lines.forEach((line, i) => {
    const trimmed = line.trim();
    if (trimmed.startsWith('//') || trimmed.startsWith('*') || trimmed.startsWith('/*') || trimmed.startsWith('import ')) return;
    if (line.includes('wording-allow')) return;
    if (/className=.*\buppercase\b/.test(line) || /['"`][^'"`]*\buppercase\b[^'"`]*['"`]/.test(line) && /class/.test(line)) {
      out.push(`${i + 1}: uppercase styling`);
    }
    for (const pattern of PATTERNS) {
      pattern.lastIndex = 0;
      let m;
      while ((m = pattern.exec(line))) {
        const text = (m[2] ?? m[1] ?? '').trim();
        if (!/[A-Za-z]{2,}/.test(text) || /^[\w.-]+$/.test(text) && !/\s/.test(text) && text === text.toLowerCase()) continue;
        if (text.includes('${') && !/\s/.test(text.replace(/\$\{[^}]*\}/g, ''))) continue;
        const visible = text.replace(/\$\{[^}]*\}/g, ' ');
        if (BANNED.test(visible) || BANNED_ACRONYMS.test(visible)) out.push(`${i + 1}: "${text}" uses a banned word`);
        else if (/\b[A-Z]{4,}\b/.test(visible.replace(ALLOWED_CAPS, ''))) out.push(`${i + 1}: "${text}" is ALL CAPS`);
      }
    }
  });
  return out;
}

// The cloud may run on a phone or on a computer, and the page can't tell which: say "your cloud" for what answers,
// "your drive" for where the files are, and name both where a person has to go there.
const SHARED = join(root, 'ui/src/app/lib');
const BOTH = /phone or computer|runs on a phone/gi;
function phoneOnly(file) {
  let comment = false;
  return readFileSync(file, 'utf8').split('\n').flatMap((line, i) => {
    const text = line.trim();
    if (/^(\{?\/\*)/.test(text)) comment = true;
    const skip = comment || text.startsWith('//') || text.startsWith('import ');
    if (text.includes('*/')) comment = false;
    const said = line.replace(BOTH, '').replace(/\s\/\/ .*$/, '').replace(/[\w]+(-[\w]+)+/g, '');
    return !skip && /\b(phones?|Android)\b/i.test(said) ? [`${i + 1}: says "phone" or "Android", but a computer can run the cloud too`] : [];
  });
}

const files = walk(SRC).filter((f) => !SKIP.has(relative(SRC, f)));
const problems = [];
for (const file of files) {
  const name = relative(SRC, file);
  if (EXEMPT.has(name)) continue;
  for (const v of violations(file)) problems.push(`${name}:${v}`);
}
for (const file of [...files, ...walk(SHARED)]) for (const v of phoneOnly(file)) problems.push(`${relative(join(root, 'ui/src'), file)}:${v}`);
for (const name of EXEMPT) {
  const path = join(SRC, name);
  if (!existsSync(path) || violations(path).length === 0) problems.push(`${name}: remove it from EXEMPT (clean or deleted)`);
}
if (process.argv.includes('--list')) {
  const dirty = [...new Set(files.filter((f) => violations(f).length).map((f) => relative(SRC, f)))];
  console.log(dirty.map((d) => `  '${d}',`).join('\n'));
  process.exit(0);
}
if (problems.length) {
  console.error(`Web wording (P1): ${problems.length} problem(s)\n- ` + problems.join('\n- '));
  process.exit(1);
}
console.log(`Web wording check passed: ${files.length - EXEMPT.size} files clean, ${EXEMPT.size} still exempt (shrink only).`);
