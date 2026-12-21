/*
 * From Uiverse.io by SelfMadeSystem - https://uiverse.io/SelfMadeSystem/pretty-treefrog-77
 * MIT License, Copyright (c) SelfMadeSystem (SelfMadeSystem)
 *
 * The web twin of the phone app's boot screen (EnablitLoader.kt): "enablit" in geometric Bauhaus lowercase, its
 * strokes drawn, erased and redrawn (dash array + dash offset over 2 s) while the bowl of the "a" turns in 270°
 * steps (8 s). Same glyphs, timing and Graphite colours (signal red, yellow, info blue) as the app.
 */
import React, { useEffect, useId, useState } from 'react';

type Tone = 'red' | 'blue' | 'yellow' | 'ring';
const WORD: Array<{ d: string; dx: number; tone: Tone; width: number; ring?: boolean }> = [
  { d: 'M4 42 H36 A16 16 0 1 0 31.31 53.31', dx: 0, tone: 'red', width: 8 },                            // e
  { d: 'M4 26 V58 M4 42 A14 14 0 0 1 32 42 V58', dx: 50, tone: 'blue', width: 8 },                     // n
  { d: 'M20 26 A16 16 0 1 1 20 58 A16 16 0 1 1 20 26', dx: 96, tone: 'ring', width: 9, ring: true },   // a: bowl
  { d: 'M36 26 V58', dx: 96, tone: 'yellow', width: 8 },                                               // a: stem
  { d: 'M4 6 V58 M4 42 A16 16 0 1 1 36 42 A16 16 0 1 1 4 42', dx: 146, tone: 'red', width: 8 },       // b
  { d: 'M4 6 V58', dx: 196, tone: 'blue', width: 8 },                                                  // l
  { d: 'M4 26 V58', dx: 214, tone: 'yellow', width: 8 },                                               // i
  { d: 'M12 10 V50 A8 8 0 0 0 20 58 H26 M4 26 H24', dx: 232, tone: 'red', width: 8 },                 // t
];

const STOPS: Record<Tone, [string, string]> = {
  red: ['var(--gs-primary)', 'var(--gs-primary-hover)'],
  blue: ['var(--gs-info)', 'color-mix(in srgb, var(--gs-info) 70%, var(--gs-text))'],
  yellow: ['var(--gs-secondary)', 'var(--gs-secondary-hover)'],
  ring: ['var(--gs-secondary)', 'var(--gs-primary)'],
};

/** The "enablit" wordmark. Animated unless [still] or the browser asks for reduced motion (then the whole word shows). */
export const EnablitWordmarkV2: React.FC<{ still?: boolean; className?: string; label?: string }> = ({ still = false, className, label }) => {
  const id = useId().replace(/:/g, '');
  return (
    <svg viewBox="0 0 262 64" className={`gs-wordmark${still ? ' gs-wordmark-still' : ''}${className ? ` ${className}` : ''}`}
      {...(label ? { role: 'img', 'aria-label': label } : { 'aria-hidden': true })} focusable="false">
      <defs>
        {(Object.keys(STOPS) as Tone[]).map(tone => (
          <linearGradient key={tone} id={`${id}-${tone}`} gradientUnits="userSpaceOnUse" x1="0" y1="62" x2="0" y2="2">
            <stop offset="0" style={{ stopColor: STOPS[tone][0] }} />
            <stop offset="1" style={{ stopColor: STOPS[tone][1] }} />
          </linearGradient>
        ))}
      </defs>
      {WORD.map((piece, index) => (
        <g key={index} transform={`translate(${piece.dx} 0)`}>
          <path d={piece.d} pathLength={360} fill="none" stroke={`url(#${id}-${piece.tone})`} strokeWidth={piece.width}
            strokeLinecap="round" strokeLinejoin="round" className={piece.ring ? 'gs-wordmark-ring' : 'gs-wordmark-letter'} />
        </g>
      ))}
      <rect x="214" y="8" width="8" height="8" style={{ fill: 'var(--gs-primary)' }} />
    </svg>
  );
};

const DRAW_IN_MS = 1150;
const STILL_MS = 700;
const FADE_MS = 350;

function prefersReducedMotion(): boolean {
  try { return window.matchMedia('(prefers-reduced-motion: reduce)').matches; } catch { return false; }
}

/**
 * The start-up screen, shown once per page load over whatever is loading underneath: the word draws itself in (about
 * a second), then the screen fades. It never blocks: clicks and keys reach the page, and the first one skips it.
 */
export const BootScreenV2: React.FC = () => {
  const [still] = useState(prefersReducedMotion);
  const [phase, setPhase] = useState<'show' | 'fade' | 'gone'>('show');
  useEffect(() => {
    const fade = window.setTimeout(() => setPhase('fade'), still ? STILL_MS : DRAW_IN_MS);
    const skip = () => setPhase(current => current === 'show' ? 'fade' : current);
    window.addEventListener('pointerdown', skip, { once: true, capture: true });
    window.addEventListener('keydown', skip, { once: true, capture: true });
    return () => {
      window.clearTimeout(fade);
      window.removeEventListener('pointerdown', skip, { capture: true });
      window.removeEventListener('keydown', skip, { capture: true });
    };
  }, [still]);
  useEffect(() => {
    if (phase !== 'fade') return;
    const gone = window.setTimeout(() => setPhase('gone'), still ? 0 : FADE_MS);
    return () => window.clearTimeout(gone);
  }, [phase, still]);
  if (phase === 'gone') return null;
  return (
    <div className={`gs-boot${phase === 'fade' ? ' gs-boot-out' : ''}`} aria-hidden="true" data-testid="boot-screen">
      <EnablitWordmarkV2 still={still} className="gs-boot-word" />
    </div>
  );
};
