import { useEffect, useRef, useState, type PointerEvent } from 'react';
import { Socials } from '../components/Socials';
import { FOUNDER, SOCIALS } from '../config';
import { booted } from '../lib/boot';
import { link } from '../lib/paths';
import { useMediaQuery } from '../lib/hooks';
import { FounderPicture } from './FounderPicture';

/** The founder's page opens before sunrise; whoever visits pulls the sun up. The slider does the same by keyboard and by touch, where a swipe on the sun has to scroll the page. */
function Sunrise() {
  const [v, setV] = useState(1); const held = useRef<{ y: number; v: number } | null>(null); const box = useRef<HTMLElement>(null);
  useEffect(() => {
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    let raf = 0; let start = 0; setV(.25);
    const up = (now: number) => { if (held.current) return; const t = Math.min(1, Math.max(0, (now - start - 350) / 2200)); setV(.25 + .75 * (1 - Math.pow(1 - t, 3))); if (t < 1) raf = requestAnimationFrame(up); };
    let here = true; void booted.then(() => { if (!here) return; start = performance.now(); raf = requestAnimationFrame(up); }); return () => { here = false; cancelAnimationFrame(raf); };
  }, []);
  const down = (e: PointerEvent<SVGGElement>) => { if (e.pointerType === 'touch') return; held.current = { y: e.clientY, v }; e.currentTarget.setPointerCapture(e.pointerId); };
  const move = (e: PointerEvent<SVGGElement>) => { if (held.current) setV(Math.max(0, Math.min(1, held.current.v + (held.current.y - e.clientY) / (box.current!.offsetHeight * .5)))); };
  const day = v > .6; const narrow = useMediaQuery('(max-width: 760px)');
  return (
    <header ref={box} className="en-pagehead en-frame relative isolate overflow-hidden" style={{ background: `color-mix(in srgb, #D7A928 ${Math.round(v * 100)}%, #222629)`, color: day ? '#222629' : '#F0F0ED', '--sky-fg': day ? '#222629' : '#F0F0ED' } as React.CSSProperties} data-sky="">
      <svg viewBox="0 0 1440 800" preserveAspectRatio="xMidYMax slice" aria-hidden className="absolute inset-0 -z-10 size-full" stroke="#222629" strokeLinejoin="round" strokeLinecap="round">
        <g style={{ opacity: Math.max(0, 1 - v * 1.7) }} fill="#E9BE4C" stroke="none">{[[120, 160], [330, 90], [610, 210], [840, 100], [1010, 260], [1290, 140], [1370, 320], [480, 330]].map(([x, y], i) => <path key={x} d={`M${x} ${y - 12}l5 12-5 12-5-12z`} transform={i % 2 ? undefined : 'scale(1)'} />)}</g>
        <g onPointerDown={down} onPointerMove={move} onPointerUp={() => { held.current = null; }} onPointerCancel={() => { held.current = null; }} transform={`translate(${narrow ? 720 : 1050} ${860 - v * (narrow ? 130 : 330)})`} style={{ cursor: 'grab', touchAction: 'pan-y' }}>
          {Array.from({ length: 16 }, (_, i) => <line key={i} y1="-212" y2={-238 - v * 34} strokeWidth="13" stroke={day ? '#222629' : '#F0F0ED'} transform={`rotate(${i * 22.5 + v * 40})`} />)}
          <circle r="180" fill="#C9362B" strokeWidth="6" />
        </g>
        <path d="M-20 690q260-120 560-40t540-30 400 10v240H-20z" fill="#16834A" strokeWidth="6" />
        <path d="M-20 760q380-90 760-20t740-30v160H-20z" fill="#12703F" strokeWidth="6" />
      </svg>
      <div className="en-container pointer-events-none">
        <h1 className="en-poster en-poster-xl !text-[clamp(3.2rem,1.2rem+7.6vw,8.4rem)]">Hi, I’m<br />{FOUNDER.first}</h1>
        <label className="en-hint pointer-events-auto mt-7 !flex-wrap">Pull the sun up<input type="range" min={0} max={100} value={Math.round(v * 100)} onChange={(e) => { held.current = null; setV(Number(e.target.value) / 100); }} className="h-11 w-48" style={{ accentColor: '#C9362B' }} /></label>
        <div className="h-[24svh]" />
      </div>
    </header>
  );
}

export function FounderPage() {
  const hasSocials = SOCIALS.some((s) => s.href);
  return (<>
    <Sunrise />
    <section className="en-frame en-section"><div className="en-container en-cols">
      <div className={`max-w-[340px] ${FOUNDER.storyApproved ? '' : 'max-[959px]:order-last'}`}><FounderPicture /></div>
      <div className="en-wide">
        {/* Only words the founder has approved are shown as theirs. */}
        {FOUNDER.storyApproved ? <><h2 className="en-poster en-poster-lg">Why I’m building Enablit</h2>
          <div className="mt-6 grid max-w-[36em] gap-5 text-[clamp(1.1rem,1rem+.5vw,1.35rem)] leading-relaxed">{FOUNDER.story.map((p) => <p key={p}>{p}</p>)}</div>
        </> : <><h2 className="en-poster en-poster-lg">Coming soon</h2>
          <p className="en-lede mt-5 max-w-[32em]">Who I am and why I’m building Enablit: the whole story will be here. Until then, I’d like to hear from you.</p>
        </>}
        <p className="mt-7 font-head text-[22px] font-bold">{FOUNDER.name}</p>
        {(hasSocials || import.meta.env.DEV) && <><h3 className="en-h3 mt-10">Say hello</h3><Socials className="mt-4" /></>}
        <p className="mt-10 flex flex-wrap gap-3"><a href={link('/report/')} className="en-btn en-btn-red">Tell me something</a><a href={link('/about/')} className="en-btn">About Enablit</a></p>
      </div>
    </div></section>
  </>);
}
