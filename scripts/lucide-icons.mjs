#!/usr/bin/env node
// Generates the Lucide icon sets for both clients (Graphite Signal G1): Compose ImageVectors for Android and
// the AppIcon React component (lucide-react) for the web console and share page.
// Source: ui/node_modules/lucide-static (pinned, ISC). Names: design/icons/icon-map.json (+ EXTRA below).
//   node scripts/lucide-icons.mjs           write app/.../ui_v2/icons/LucideIcons.kt
//   node scripts/lucide-icons.mjs --check   fail if the generated file is stale or an icon is missing
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const SRC = join(root, 'ui/node_modules/lucide-static/icons');
const OUT = 'app/src/main/java/com/pratham/cloudstorage/ui_v2/icons/LucideIcons.kt';
const WEB_OUT = 'ui/src/app-v2/components/ui/AppIcon.tsx';
const STROKE = 1.75; // Graphite spec: 1.75–2 px line icons
// Icons the Graphite components and upcoming screens need beyond the Material replacements.
const EXTRA = [
  'clock-alert', 'timer-off', 'message-square-warning', 'file-warning', 'hourglass', 'circle-help', 'smartphone-nfc', 'hash',
  'lock-keyhole', 'scan-qr-code', 'lock-open', 'shield', 'arrow-right', 'film', 'camera', 'video', 'file', 'folder-archive',
  'loader-circle', 'arrow-up', 'arrow-left', 'rotate-ccw', 'eye', 'eye-off', 'info', 'bell', 'list-checks',
  'upload', 'download', 'pause', 'play', 'circle-x', 'clock', 'triangle-alert', 'sun', 'moon', 'monitor', 'house',
  'arrow-up-down', 'chevron-down', 'chevron-right', 'chevron-up', 'ellipsis', 'ellipsis-vertical', 'x', 'plus', 'minus',
  'search', 'circle-check', 'circle-pause', 'gauge', 'hard-drive', 'smartphone', 'wifi-off', 'shield-check', 'link-2-off',
  'pin', 'calendar', 'file-code', 'file-type', 'file-archive', 'audio-lines', 'film', 'radio-tower', 'list-filter',
  'chevron-left', 'external-link', 'arrow-down-up', 'folder-input', 'share-2', 'image', 'trash-2', 'pencil', 'copy', 'link', 'users', 'settings',
];

// Web-only icons (console layout controls): added to AppIcon.tsx, not to the Android set.
const WEB_ONLY = ['panel-left-close', 'panel-left-open', 'maximize-2', 'menu'];
// Android-only icons (a computer in the app's list of devices, the same Wi-Fi): added to LucideIcons.kt, not to the console.
const ANDROID_ONLY = ['laptop', 'globe', 'wifi', 'user-plus'];

const map = JSON.parse(readFileSync(join(root, 'design/icons/icon-map.json'), 'utf8'));
const names = [...new Set([...Object.values(map.android), ...Object.values(map.web), ...EXTRA, ...ANDROID_ONLY])].sort();
const pascal = (s) => s.split('-').map((p) => p[0].toUpperCase() + p.slice(1)).join('');
const num = (v) => Number(v);
// Compose reads "0 016 0" as 0, 016, 0; SVG means 0, 0, 1, 6, 0. An arc's two flags are one digit each, so they are written apart.
const spreadArcs = (d) => d.replace(/([aA])([^a-zA-Z]*)/g, (_, command, rest) => {
  const values = [];
  while ((rest = rest.replace(/^[\s,]+/, ''))) {
    const flag = values.length % 7 === 3 || values.length % 7 === 4;
    const value = rest.match(flag ? /^[01]/ : /^[-+]?(?:\d+\.?\d*|\.\d+)(?:e[-+]?\d+)?/i)?.[0];
    if (!value) throw new Error(`unreadable arc: ${command}${rest}`);
    values.push(value); rest = rest.slice(value.length);
  }
  return command + values.join(' ');
});
const attrs = (s) => Object.fromEntries([...s.matchAll(/([\w-]+)="([^"]*)"/g)].map((m) => [m[1], m[2]]));

function toPaths(svg, name) {
  const out = [];
  for (const m of svg.matchAll(/<(path|circle|rect|line|ellipse|polyline|polygon)\b([^>]*?)\/?>/g)) {
    const [, tag, raw] = m;
    const a = attrs(raw);
    const filled = a.fill === 'currentColor';
    let d;
    if (tag === 'path') d = spreadArcs(a.d);
    else if (tag === 'circle' || tag === 'ellipse') {
      const cx = num(a.cx), cy = num(a.cy), rx = num(a.rx ?? a.r), ry = num(a.ry ?? a.r);
      d = `M${cx - rx} ${cy}a${rx} ${ry} 0 1 0 ${2 * rx} 0a${rx} ${ry} 0 1 0 ${-2 * rx} 0Z`;
    } else if (tag === 'rect') {
      const x = num(a.x ?? 0), y = num(a.y ?? 0), w = num(a.width), h = num(a.height);
      const rx = Math.min(num(a.rx ?? a.ry ?? 0), w / 2), ry = Math.min(num(a.ry ?? a.rx ?? 0), h / 2);
      d = rx || ry
        ? `M${x + rx} ${y}H${x + w - rx}A${rx} ${ry} 0 0 1 ${x + w} ${y + ry}V${y + h - ry}A${rx} ${ry} 0 0 1 ${x + w - rx} ${y + h}` +
          `H${x + rx}A${rx} ${ry} 0 0 1 ${x} ${y + h - ry}V${y + ry}A${rx} ${ry} 0 0 1 ${x + rx} ${y}Z`
        : `M${x} ${y}H${x + w}V${y + h}H${x}Z`;
    } else if (tag === 'line') d = `M${a.x1} ${a.y1}L${a.x2} ${a.y2}`;
    else if (tag === 'polyline' || tag === 'polygon') {
      const pts = a.points.trim().split(/[\s,]+/);
      d = `M${pts[0]} ${pts[1]}` + pts.slice(2).reduce((s, v, i) => s + (i % 2 ? ` ${v}` : `L${v}`), '') + (tag === 'polygon' ? 'Z' : '');
    }
    if (!d) throw new Error(`${name}: unsupported <${tag}>`);
    out.push({ d, filled });
  }
  if (!out.length) throw new Error(`${name}: no drawable elements`);
  return out;
}

const problems = [];
const lines = [
  `// GENERATED by scripts/lucide-icons.mjs from lucide-static (ISC licence). Do not edit; run \`npm run icons:generate\`.`,
  'package com.pratham.cloudstorage.ui_v2.icons', '',
  'import androidx.compose.ui.graphics.Color',
  'import androidx.compose.ui.graphics.SolidColor',
  'import androidx.compose.ui.graphics.StrokeCap',
  'import androidx.compose.ui.graphics.StrokeJoin',
  'import androidx.compose.ui.graphics.vector.ImageVector',
  'import androidx.compose.ui.graphics.vector.addPathNodes',
  'import androidx.compose.ui.unit.dp', '',
  `/** Lucide line icons (24 dp grid, ${STROKE} stroke). Tint with Icon(tint = …); they never carry their own colour. */`,
  'object Lucide {',
];
for (const n of names) {
  const file = join(SRC, `${n}.svg`);
  if (!existsSync(file)) { problems.push(`missing lucide icon: ${n}`); continue; }
  const paths = toPaths(readFileSync(file, 'utf8'), n);
  const body = paths.map((p) => `        ${JSON.stringify(p.d)}${p.filled ? ' to true' : ' to false'}`).join(',\n');
  lines.push(`    val ${pascal(n)}: ImageVector by lazy {`, `        icon(${JSON.stringify(n)}, listOf(`, body.replace(/^ {8}/gm, '            '), '        ))', '    }');
}
lines.push('',
  '    /** Every generated icon by Lucide name (gallery and tests). */',
  `    val all: Map<String, ImageVector> get() = mapOf(${names.map((n) => `${JSON.stringify(n)} to ${pascal(n)}`).join(', ')})`,
  '}', '',
  'private fun icon(name: String, paths: List<Pair<String, Boolean>>): ImageVector =',
  '    ImageVector.Builder(name = "lucide-$name", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)',
  '        .apply {',
  '            paths.forEach { (d, filled) ->',
  '                addPath(',
  '                    pathData = addPathNodes(d),',
  '                    fill = if (filled) SolidColor(Color.Black) else null, // graphite-allow: mask only; Icon(tint) recolours it',
  '                    stroke = SolidColor(Color.Black), // graphite-allow: mask only; Icon(tint) recolours it',
  `                    strokeLineWidth = ${STROKE}f,`,
  '                    strokeLineCap = StrokeCap.Round,',
  '                    strokeLineJoin = StrokeJoin.Round',
  '                )',
  '            }',
  '        }',
  '        .build()', '');
const content = lines.join('\n');

// ---- web: AppIcon.tsx (static imports keep the bundle to the icons actually listed) ----
const webNames = [...new Set([...names.filter((n) => !ANDROID_ONLY.includes(n)), ...WEB_ONLY])].sort();
for (const n of WEB_ONLY) if (!existsSync(join(SRC, `${n}.svg`))) problems.push(`missing lucide icon: ${n}`);
const imp = webNames.map(pascal).join(', ');
const web = `// GENERATED by scripts/lucide-icons.mjs from design/icons/icon-map.json. Do not edit; run \`npm run icons:generate\`.
/**
 * Graphite Signal icons for the web console and share page: Lucide line icons (ISC), ${STROKE} px stroke.
 * Icons are decorative by default (aria-hidden). Give the parent control an accessible name, or pass \`label\`.
 */
import React from 'react';
import { ${imp}, type LucideIcon } from 'lucide-react';

const ICONS = {
${webNames.map((n) => `  '${n}': ${pascal(n)},`).join('\n')}
} satisfies Record<string, LucideIcon>;

export type IconName = keyof typeof ICONS;

type AppIconProps = Omit<React.SVGProps<SVGSVGElement>, 'ref'> & {
  name: IconName;
  size?: number;
  strokeWidth?: number;
  /** Accessible name when the icon carries meaning on its own. Omit for decorative icons. */
  label?: string;
};

export const AppIcon: React.FC<AppIconProps> = ({ name, size = 20, strokeWidth = ${STROKE}, label, className, ...rest }) => {
  const Icon = ICONS[name];
  return (
    <Icon
      size={size}
      strokeWidth={strokeWidth}
      className={['shrink-0', className].filter(Boolean).join(' ')}
      focusable="false"
      {...(label ? { role: 'img', 'aria-label': label } : { 'aria-hidden': true })}
      {...rest}
    />
  );
};
`;
for (const [rel, text] of [[OUT, content], [WEB_OUT, web]]) {
  const abs = join(root, rel);
  if (process.argv.includes('--check')) {
    if (!existsSync(abs) || readFileSync(abs, 'utf8') !== text) problems.push(`${rel} is stale: run npm run icons:generate`);
  } else if (!problems.length) writeFileSync(abs, text);
}
if (problems.length) { console.error('Lucide icons: ' + problems.join('; ')); process.exit(1); }
console.log(`Lucide icons ${process.argv.includes('--check') ? 'check passed' : 'generated'}: ${names.length} icons.`);
