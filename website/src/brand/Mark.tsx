import { useId } from 'react';

/**
 * The Enablit mark: a lowercase "e" whose bar is a horizon with the sun coming up behind it, and whose bar ends in a
 * USB plug. Plug the drive in, the sun comes up. Geometry is shared with scripts/brand.mjs (icons and favicon).
 * Under 24 px the plug is left out, because it would only be a smudge.
 */
export const MARK = {
  viewBox: '20 27 68 54',
  ring: 'M71 54A22 22 0 1 0 63.72 70.35',
  sun: 'M27 54a22 22 0 0 1 44 0z',
  bar: 'M27 54H76',
  plug: 'M75 46.5H86V61.5H75zM80 49.6V52.6H83V49.6zM80 55.4V58.4H83V55.4z',
};

export function Mark({ className = '', sun = 'var(--gs-secondary)', plug = true }: { className?: string; sun?: string; plug?: boolean }) {
  const id = `mk${useId().replace(/[^a-zA-Z0-9]/g, '')}`;
  return (
    <svg viewBox={plug ? MARK.viewBox : '22 27 54 54'} aria-hidden className={`en-mark-logo ${className}`} fill="none">
      <clipPath id={id}><rect x="20" y="20" width="60" height="34" /></clipPath>
      <g clipPath={`url(#${id})`}><path className="en-mark-sun" d={MARK.sun} fill={sun} /></g>
      <path d={MARK.ring} stroke="currentColor" strokeWidth="8.5" />
      <path d={plug ? MARK.bar : 'M27 54H75.2'} stroke="currentColor" strokeWidth="8.5" />
      {plug && <path className="en-mark-plug" d={MARK.plug} fill="currentColor" fillRule="evenodd" />}
    </svg>
  );
}

/** Mark and name side by side. */
export function Logo({ className = '' }: { className?: string }) {
  return (
    <span className={`en-logo ${className}`}>
      <span className="en-logo-tile"><Mark sun="#E9BE4C" /></span>
      <span className="en-logo-name">Enablit</span>
    </span>
  );
}
