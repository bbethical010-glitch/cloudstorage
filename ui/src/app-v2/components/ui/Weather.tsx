/**
 * The Weather element for the web console and share page (G2), ported from docs/design/redesign/v2/element.js
 * (DRAW.weather). Same 200×200 geometry and CSS timings as the approved mockup, recoloured to Graphite tokens:
 * no hard shadow, outlines in the text colour, mustard sun/moon/stars/bolt, info rain, neutral fog, error badge.
 * Animations stop under prefers-reduced-motion or `still`, leaving each element at its 0% rest pose.
 */
import React, { useId } from 'react';
import { WEATHER_COPY, type WeatherState } from '../../lib/weather';

const CLOUD = 'M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z';
const MOON = 'M112 36a56 56 0 1 0 0 112a70 70 0 0 1 0-112z';
const BOLT = 'M108 108l-18 38h28l-16 44';
const OUTLINE = 2.5;
const line = 'stroke-gs-text';

const Cloud: React.FC<{ x?: number; y?: number; fill?: string }> = ({ x = 0, y = 0, fill = 'fill-gs-surface' }) => (
  <g className="gs-w-drift" transform={`translate(${x} ${y})`}>
    <path d={CLOUD} className={`${fill} ${line}`} strokeWidth={OUTLINE} strokeLinejoin="round" />
  </g>
);

const Rays: React.FC<{ cx: number; cy: number; r1: number; r2: number; n: number; spin?: boolean }> = ({ cx, cy, r1, r2, n, spin }) => (
  <g className={spin ? 'gs-w-turn' : undefined} style={{ transformOrigin: `${cx}px ${cy}px` }}>
    {Array.from({ length: n }, (_, i) => (
      <line key={i} x1={cx} y1={cy - r1} x2={cx} y2={cy - r2} className={line} strokeWidth={5} strokeLinecap="round" transform={`rotate(${(i * 360) / n} ${cx} ${cy})`} />
    ))}
  </g>
);

const Sun: React.FC<{ cx: number; cy: number; r: number }> = ({ cx, cy, r }) => (
  <>
    <Rays cx={cx} cy={cy} r1={r + 9} r2={r + 19} n={8} spin />
    <circle className="gs-w-pulse fill-gs-secondary" style={{ transformOrigin: `${cx}px ${cy}px` }} cx={cx} cy={cy} r={r + 6} opacity={0.35} />
    <circle cx={cx} cy={cy} r={r} className={`fill-gs-secondary ${line}`} strokeWidth={OUTLINE} />
  </>
);

const Badge: React.FC = () => (
  <g className="gs-w-hop">
    <polygon points="166,10 194,58 138,58" className={`fill-gs-error-fill ${line}`} strokeWidth={OUTLINE} strokeLinejoin="round" />
    <rect x={163.5} y={27} width={5} height={17} rx={2} className="fill-gs-on-error" />
    <circle cx={166} cy={50} r={3} className="fill-gs-on-error" />
  </g>
);

function body(state: WeatherState, uid: string): React.ReactNode {
  switch (state) {
    case 'off':
      return (
        <>
          <path d={MOON} transform="translate(-24 14)" className={`fill-gs-secondary ${line}`} strokeWidth={OUTLINE} strokeLinejoin="round" />
          {[[150, 46, 0], [166, 74, 0.5], [134, 26, 1], [174, 50, 1.5]].map(([x, y, d]) => (
            <path key={x} className={`gs-w-twinkle fill-gs-secondary ${line}`} strokeWidth={2} style={{ animationDelay: `${d}s`, transformOrigin: `${x}px ${y}px` }}
              d={`M${x} ${y - 7}L${x + 3} ${y}L${x} ${y + 7}L${x - 3} ${y}Z`} />
          ))}
        </>
      );
    case 'starting':
      return (
        <>
          <line x1={24} y1={136} x2={176} y2={136} className={line} strokeWidth={OUTLINE} strokeLinecap="round" />
          <clipPath id={`${uid}-horizon`}><rect x={0} y={0} width={200} height={134} /></clipPath>
          <g clipPath={`url(#${uid}-horizon)`}>
            <g className="gs-w-rise">
              <Rays cx={100} cy={136} r1={58} r2={70} n={7} />
              <path d="M52 136a48 48 0 0 1 96 0z" className={`fill-gs-secondary ${line}`} strokeWidth={OUTLINE} />
            </g>
          </g>
          <g className="gs-w-arrow">
            <path d="M100 184V150M84 164l16-16 16 16" fill="none" className={line} strokeWidth={5} strokeLinecap="round" strokeLinejoin="round" />
          </g>
        </>
      );
    case 'on':
      return (<><Sun cx={66} cy={62} r={24} /><Cloud x={14} y={40} /></>);
    case 'busy':
      return (
        <>
          <Cloud y={-10} />
          {[[64, 0], [88, 0.3], [112, 0.6], [136, 0.15]].map(([x, d]) => (
            <line key={x} className="gs-w-rain stroke-gs-info" style={{ animationDelay: `${d}s` }} x1={x} y1={136} x2={x} y2={152} strokeWidth={6} strokeLinecap="round" />
          ))}
        </>
      );
    case 'waiting':
      return (
        <>
          <Cloud y={-26} fill="fill-gs-surface-2" />
          {['M24 138h104a16 16 0 0 0 0-32', 'M24 162h128a12 12 0 0 1 0 24', 'M40 186h72'].map((d, i) => (
            <path key={d} className={`gs-w-wind ${line}`} style={{ animationDelay: `${i * 0.3}s` }} d={d} pathLength={1} fill="none" strokeWidth={5} strokeLinecap="round" strokeDasharray="1 1" />
          ))}
        </>
      );
    case 'local':
      return (<><Sun cx={116} cy={44} r={18} /><Cloud y={40} /></>);
    case 'nofolder':
      return (
        <>
          <Cloud y={-16} />
          <path className={`gs-w-flash fill-gs-secondary ${line}`} d={BOLT} strokeWidth={5} strokeLinecap="round" strokeLinejoin="round" />
          <Badge />
        </>
      );
    case 'offline':
      return (
        <>
          {[[52, 28, 0], [76, 32, 0.5], [100, 24, 1], [124, 30, 1.5], [148, 20, 0.8]].map(([y, w, d]) => (
            <line key={y} className="gs-w-fog stroke-gs-neutral" style={{ animationDelay: `${d}s` }} x1={100 - w * 2} y1={y} x2={100 + w * 2} y2={y} strokeWidth={9} strokeLinecap="round" />
          ))}
        </>
      );
    case 'needs':
      return (
        <>
          <Cloud y={-18} fill="fill-gs-info-bg" />
          {[[64, 0], [88, 0.5], [112, 0.2], [136, 0.7], [76, 1.0], [124, 0.4]].map(([x, d], i) => (
            <circle key={x} className={`gs-w-snow-${i % 2 ? 'r' : 'l'} fill-gs-surface ${line}`} style={{ animationDelay: `${d}s` }} cx={x} cy={140} r={5.5} strokeWidth={2.5} />
          ))}
          <Badge />
        </>
      );
  }
}

/**
 * Status as weather. `label` defaults to "Status: <title>. <line>"; pass `decorative` when the same status is
 * already written next to it, so screen readers do not hear it twice.
 */
export const WeatherElement: React.FC<{ state: WeatherState; size?: number; still?: boolean; decorative?: boolean; className?: string; label?: string }> = ({
  state, size = 120, still = false, decorative = false, className, label,
}) => {
  const copy = WEATHER_COPY[state];
  const uid = `gs-w${useId().replace(/[^a-zA-Z0-9_-]/g, '')}`;
  return (
    <svg
      viewBox="0 0 200 200"
      width={size}
      height={size}
      data-weather={state}
      className={['gs-weather shrink-0', still ? 'gs-weather-still' : '', className].filter(Boolean).join(' ')}
      {...(decorative ? { 'aria-hidden': true } : { role: 'img', 'aria-label': label ?? `Status: ${copy.title}. ${copy.line}` })}
    >
      {body(state, uid)}
    </svg>
  );
};
