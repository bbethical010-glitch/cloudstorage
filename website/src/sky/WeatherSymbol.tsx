import { useId, useRef, type PointerEvent, type ReactNode } from 'react';
import { WEATHER, type Weather } from './skies';
import { poke } from './SkyCanvas';

/**
 * The nine weather symbols of the Enablit apps (docs/design/redesign/v2/element.js, DRAW.weather), same 200-unit
 * drawings and timings. Here they are things to play with: they lean towards the pointer, the cloud can be pulled
 * and springs back, and a tap makes each one do its own trick. Colours come from the sky around them (--sky-*).
 */
const CLOUD = 'M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z';
const MOON = 'M112 36a56 56 0 1 0 0 112a70 70 0 0 1 0-112z';
const BOLT = 'M108 108l-18 38h28l-16 44';
const LINE = 'var(--sky-line)'; const CLOUDY = 'var(--sky-cloud)'; const SUN = 'var(--sky-sun)';

const Part = ({ name, depth, children }: { name: string; depth: number; children: ReactNode }) => <g data-part={name} data-depth={depth} className="en-part">{children}</g>;
const Cloud = ({ x = 0, y = 0 }) => <Part name="cloud" depth={1}><g className="gs-w-drift"><path d={CLOUD} transform={`translate(${x} ${y})`} fill={CLOUDY} stroke={LINE} strokeWidth={4} strokeLinejoin="round" /></g></Part>;
const Rays = ({ cx, cy, r1, r2, n, from = 0, sweep = 360 }: { cx: number; cy: number; r1: number; r2: number; n: number; from?: number; sweep?: number }) => (
  <g className={sweep === 360 ? 'gs-w-turn' : undefined} style={{ transformOrigin: `${cx}px ${cy}px` }}>
    {Array.from({ length: n }, (_, i) => <line key={i} x1={cx} y1={cy - r1} x2={cx} y2={cy - r2} stroke={LINE} strokeWidth={6} strokeLinecap="round" transform={`rotate(${from + (i * sweep) / (sweep === 360 ? n : n - 1)} ${cx} ${cy})`} />)}
  </g>
);
const Sun = ({ cx, cy, r }: { cx: number; cy: number; r: number }) => (
  <Part name="sun" depth={-.7}><g data-spin style={{ transformOrigin: `${cx}px ${cy}px` }}><Rays cx={cx} cy={cy} r1={r + 9} r2={r + 19} n={8} /></g><circle cx={cx} cy={cy} r={r} fill={SUN} stroke={LINE} strokeWidth={4} /></Part>
);
const Badge = () => <Part name="badge" depth={1.6}><g className="gs-w-hop"><path d="M166 10l28 48h-56z" fill="#D93636" stroke={LINE} strokeWidth={4} strokeLinejoin="round" /><rect x={163.5} y={27} width={5} height={17} rx={2} fill="#fff" /><circle cx={166} cy={50} r={3} fill="#fff" /></g></Part>;

function drawing(state: Weather, uid: string): ReactNode {
  switch (state) {
    case 'off': return (<>
      <Part name="moon" depth={-.7}><path d={MOON} transform="translate(-24 14)" fill={SUN} stroke={LINE} strokeWidth={4} strokeLinejoin="round" /></Part>
      <Part name="stars" depth={1.4}>{[[150, 46, 0], [166, 84, .5], [128, 22, 1], [178, 44, 1.5]].map(([x, y, d]) => <path key={x} className="gs-w-twinkle" style={{ animationDelay: `${d}s`, transformOrigin: `${x}px ${y}px` }} d={`M${x} ${y - 11}L${x + 5} ${y}L${x} ${y + 11}L${x - 5} ${y}Z`} fill={SUN} stroke={LINE} strokeWidth={3} strokeLinejoin="round" />)}</Part>
    </>);
    case 'starting': return (<>
      <clipPath id={uid}><rect width={200} height={134} /></clipPath>
      <g clipPath={`url(#${uid})`}><Part name="sun" depth={-.7}><g className="gs-w-rise"><Rays cx={100} cy={136} r1={58} r2={72} n={7} from={-75} sweep={150} /><path d="M52 136a48 48 0 0 1 96 0z" fill={SUN} stroke={LINE} strokeWidth={4} /></g></Part></g>
      <line x1={20} y1={136} x2={180} y2={136} stroke={LINE} strokeWidth={5} strokeLinecap="round" />
      <Part name="arrow" depth={1}><g className="gs-w-arrow"><path d="M100 184V152M84 166l16-16 16 16" fill="none" stroke={LINE} strokeWidth={6} strokeLinecap="round" strokeLinejoin="round" /></g></Part>
    </>);
    case 'on': return <><Sun cx={66} cy={62} r={26} /><Cloud x={14} y={40} /></>;
    case 'busy': return <><Part name="rain" depth={.4}>{[[64, 0], [88, .3], [112, .6], [136, .15]].map(([x, d]) => <line key={x} className="gs-w-rain" style={{ animationDelay: `${d}s` }} x1={x} y1={136} x2={x} y2={152} stroke={LINE} strokeWidth={7} strokeLinecap="round" />)}</Part><Cloud y={-10} /></>;
    case 'waiting': return <><Cloud y={-26} /><Part name="wind" depth={.5}>{['M24 138h104a16 16 0 0 0 0-32', 'M24 162h128a12 12 0 0 1 0 24', 'M40 186h72'].map((d, i) => <path key={d} className="gs-w-wind" style={{ animationDelay: `${i * .3}s` }} d={d} pathLength={1} fill="none" stroke={LINE} strokeWidth={6} strokeLinecap="round" strokeDasharray="1 1" />)}</Part></>;
    case 'local': return <><Sun cx={116} cy={48} r={22} /><Cloud y={40} /></>;
    case 'nofolder': return <><Part name="bolt" depth={.5}><path className="gs-w-flash" d={BOLT} fill={SUN} stroke={LINE} strokeWidth={5} strokeLinecap="round" strokeLinejoin="round" /></Part><Cloud y={-16} /><Badge /></>;
    case 'offline': return <Part name="fog" depth={.6}>{[[52, 28, 0], [76, 32, .5], [100, 24, 1], [124, 30, 1.5], [148, 20, .8]].map(([y, w, d]) => <line key={y} className="gs-w-fog" style={{ animationDelay: `${d}s` }} x1={100 - w * 2} y1={y} x2={100 + w * 2} y2={y} stroke={LINE} strokeWidth={9} strokeLinecap="round" />)}</Part>;
    case 'needs': return <><Part name="snow" depth={.4}>{[[64, 0], [88, .5], [112, .2], [136, .7], [76, 1], [124, .4]].map(([x, d], i) => <circle key={x} className={`gs-w-snow-${i % 2 ? 'r' : 'l'}`} style={{ animationDelay: `${d}s` }} cx={x} cy={140} r={6} fill="#fff" stroke={LINE} strokeWidth={3.5} />)}</Part><Cloud y={-18} /><Badge /></>;
  }
}

const SPRING = 'linear(0, .32 8%, .86 20%, 1.14 32%, 1.12 40%, .97 56%, .98 68%, 1.01 80%, 1)';

/** The drawing on its own, for places where the button around it does something else. */
export function WeatherDrawing({ state, className = '' }: { state: Weather; className?: string }) {
  const uid = `w${useId().replace(/[^a-zA-Z0-9]/g, '')}`;
  return <svg viewBox="0 0 200 200" aria-hidden data-weather={state} className={`gs-weather ${className}`}>{drawing(state, uid)}</svg>;
}

/** Every part jumps in its own way; the sun and moon take a turn. Nothing happens under reduced motion. */
export function trick(root: Element | null) {
  if (!root || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  root.querySelectorAll('[data-part]').forEach((part, i) => {
    const name = (part as HTMLElement).dataset.part;
    const frames = name === 'cloud' ? [{ transform: 'none' }, { transform: 'scale(1.1,.86) translateY(10px)' }, { transform: 'scale(.95,1.08) translateY(-20px)' }, { transform: 'none' }]
      : name === 'sun' || name === 'moon' ? [{ transform: 'none' }, { transform: 'scale(1.16) rotate(-12deg)' }, { transform: 'none' }]
        : [{ transform: 'none' }, { transform: 'translateY(-14px) scale(1.12)' }, { transform: 'none' }];
    part.animate(frames, { duration: 700, delay: i * 40, easing: 'cubic-bezier(.3,1.5,.5,1)' });
    part.querySelector('[data-spin]')?.animate([{ transform: 'rotate(0)' }, { transform: 'rotate(180deg)' }], { duration: 900, easing: 'cubic-bezier(.2,.8,.2,1)' });
  });
}

/** Parts follow the pointer by their depth; `pull` lets go of that limit while the symbol is held. */
export function useLean() {
  const held = useRef<{ x: number; y: number } | null>(null);
  const set = (svg: Element, x: number, y: number) => svg.querySelectorAll<SVGGElement>('[data-part]').forEach((p) => { const d = Number(p.dataset.depth); p.style.translate = `${(x * d).toFixed(1)}px ${(y * d).toFixed(1)}px`; });
  const calm = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const move = (e: PointerEvent<HTMLElement>) => {
    const svg = e.currentTarget.querySelector('svg'); if (!svg || calm()) return;
    const b = svg.getBoundingClientRect(); const unit = 200 / b.width;
    if (held.current) set(svg, Math.max(-70, Math.min(70, (e.clientX - held.current.x) * unit)), Math.max(-70, Math.min(70, (e.clientY - held.current.y) * unit)));
    else set(svg, ((e.clientX - b.left) / b.width - .5) * 16, ((e.clientY - b.top) / b.height - .5) * 16);
  };
  const back = (e: PointerEvent<HTMLElement>) => {
    held.current = null; if (calm()) return;
    e.currentTarget.querySelectorAll<SVGGElement>('[data-part]').forEach((p) => { const from = p.style.translate; if (!from) return; p.style.translate = ''; p.animate([{ translate: from }, { translate: '0px 0px' }], { duration: 900, easing: CSS.supports('transition-timing-function', SPRING) ? SPRING : 'ease-out' }); });
  };
  return {
    onPointerMove: move, onPointerLeave: back, onPointerUp: back, onPointerCancel: back,
    onPointerDown: (e: PointerEvent<HTMLElement>) => { held.current = { x: e.clientX, y: e.clientY }; if (e.pointerType === 'mouse') e.currentTarget.setPointerCapture(e.pointerId); },
  };
}

/** A symbol to play with. `onTap` replaces the default, which is to make the sky around it react. */
export function WeatherSymbol({ state, label, onTap, className = '' }: { state: Weather; label?: string; onTap?: () => void; className?: string }) {
  const ref = useRef<HTMLButtonElement>(null); const lean = useLean();
  return (
    <button ref={ref} type="button" className={`en-symbol ${className}`} aria-label={label ?? `${WEATHER[state].picture}. Tap to play with it.`} {...lean}
      onClick={() => { trick(ref.current); poke(ref.current); onTap?.(); }}>
      <WeatherDrawing state={state} />
    </button>
  );
}
