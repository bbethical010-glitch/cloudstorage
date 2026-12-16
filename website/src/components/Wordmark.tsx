/*
 * The "enablit" stroke wordmark from the Android boot screen (app/.../EnablitLoader.kt), adapted from
 * Uiverse.io by SelfMadeSystem - https://uiverse.io/SelfMadeSystem/pretty-treefrog-77
 * MIT License, Copyright (c) SelfMadeSystem (SelfMadeSystem)
 * Geometric Bauhaus lowercase; the spinning ring is the bowl of the "a". Styles: .en-wm-* in site.css.
 */
import { useId } from 'react';

type Tone = 'red' | 'blue' | 'yellow' | 'ring';
const PIECES: { dx: number; d: string; tone: Tone; spin?: boolean; w: number }[] = [
  { dx: 0, d: 'M4 42 H36 A16 16 0 1 0 31.31 53.31', tone: 'red', w: 8 },
  { dx: 50, d: 'M4 26 V58 M4 42 A14 14 0 0 1 32 42 V58', tone: 'blue', w: 8 },
  { dx: 96, d: 'M20 26 A16 16 0 1 1 20 58 A16 16 0 1 1 20 26', tone: 'ring', spin: true, w: 9 },
  { dx: 96, d: 'M36 26 V58', tone: 'yellow', w: 8 },
  { dx: 146, d: 'M4 6 V58 M4 42 A16 16 0 1 1 36 42 A16 16 0 1 1 4 42', tone: 'red', w: 8 },
  { dx: 196, d: 'M4 6 V58', tone: 'blue', w: 8 },
  { dx: 214, d: 'M4 26 V58', tone: 'yellow', w: 8 },
  { dx: 232, d: 'M12 10 V50 A8 8 0 0 0 20 58 H26 M4 26 H24', tone: 'red', w: 8 },
];
const STOPS: Record<Tone, [string, string]> = {
  red: ['var(--gs-primary)', 'var(--gs-primary-hover)'],
  blue: ['var(--gs-info)', 'color-mix(in srgb, var(--gs-info) 70%, var(--gs-text))'],
  yellow: ['var(--gs-secondary)', 'var(--gs-secondary-hover)'],
  ring: ['var(--gs-secondary)', 'var(--gs-primary)'],
};

export function Wordmark({ className, still = false, label = 'Enablit' }: { className?: string; still?: boolean; label?: string }) {
  const id = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  return (
    <svg viewBox="-6 -2 274 68" className={[className, still ? 'en-wm-still' : ''].filter(Boolean).join(' ')} role="img" aria-label={label}>
      <defs>
        {(Object.keys(STOPS) as Tone[]).map((tone) => (
          <linearGradient key={tone} id={`${id}-${tone}`} gradientUnits="userSpaceOnUse" x1="0" y1="62" x2="0" y2="2">
            <stop stopColor={STOPS[tone][0]} />
            <stop offset="1" stopColor={STOPS[tone][1]} />
          </linearGradient>
        ))}
      </defs>
      {PIECES.map((p, i) => (
        <g key={i} transform={`translate(${p.dx} 0)`}>
          <path d={p.d} fill="none" stroke={`url(#${id}-${p.tone})`} strokeWidth={p.w} strokeLinecap="round" strokeLinejoin="round"
            pathLength={360} className={p.spin ? 'en-wm-spin' : 'en-wm-dash'} />
        </g>
      ))}
      <rect x="214" y="8" width="8" height="8" fill="var(--gs-primary)" />
    </svg>
  );
}
