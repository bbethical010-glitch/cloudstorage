import { useEffect, useRef, useState, type PointerEvent, type MutableRefObject } from 'react';
import { Mark } from '../brand/Mark';
import { scrollBehavior } from '../lib/hooks';
import { link } from '../lib/paths';
import type { Scene } from '../sky/SkyCanvas';
import { SKIES, type Sky } from '../sky/skies';
import { DriveArt } from './Drives';

/**
 * What the ribbon leaves behind: Enablit itself, on a laptop with a drive in it and on a phone somewhere else. The laptop
 * opens, its cloud is turned on, and the sky of the page is the sky on its screen. Every picture is a real screen of the
 * apps, drawn by the apps' own screen tests with example files (scripts/screens.mjs). The buttons on the laptop's screen
 * work like the real ones; the tabs beside it do the same for keyboards and screen readers. The scroll moves from one
 * scene to the next, and a pressed tab only scrolls there, so the two never disagree.
 */
export interface Look { sky: Sky; scene: Scene }
type Power = 'off' | 'waking' | 'awake' | 'on';
type Shot = 'off' | 'waking' | 'awake' | 'home' | 'files' | 'share' | 'sharing' | 'moving';
type PhoneShot = 'p-away' | 'p-files' | 'p-share' | 'p-moving';

/** In screen heights of scroll since the top of the page. */
const ENTER = [1.5, 2.2] as const; const OPEN = [2.02, 2.58] as const; const PHONE = [2.36, 2.76] as const; const SAY = [2, 2.25] as const; const SAY_SMALL = [2.26, 2.46] as const;
const CUTS = [3.02, 3.62, 4.22]; const AT = [2.74, 3.32, 3.92, 4.52];
export const SHOW = { from: 1.78, screens: 4.75 };

const GREEN: Sky = { ...SKIES.on, field: '#16834A', soft: '#116B3C' };
const SCENES: { tab: string; title: string; text: string; look: Look; phone: PhoneShot }[] = [
  { tab: 'Turn it on', title: 'Your cloud is on', text: 'Plug in your drive and press one button. The sky tells you how it’s going: moon, sunrise, sun.', look: { sky: SKIES.on, scene: 'on' }, phone: 'p-files' },
  { tab: 'See your files', title: 'Same files, any screen', text: 'The drive is plugged into the laptop. While Enablit is running on it, the phone opens the very same files, however far apart they are.', look: { sky: SKIES.starting, scene: 'papers' }, phone: 'p-files' },
  { tab: 'Share just one', title: 'Send one, keep the rest', text: 'Make a link for a single file. Whoever opens it sees that one file, and nothing else on your drive.', look: { sky: GREEN, scene: 'waiting' }, phone: 'p-share' },
  { tab: 'Watch it move', title: 'Rain means it’s moving', text: 'Files are on their way to or from your drive. Leave it plugged in until the rain stops.', look: { sky: SKIES.busy, scene: 'busy' }, phone: 'p-moving' },
];
const POWER: Record<Exclude<Power, 'on'>, { title: string; look: Look }> = {
  off: { title: 'Your cloud is resting', look: { sky: SKIES.off, scene: 'off' } },
  waking: { title: 'Now it’s waking up', look: { sky: SKIES.starting, scene: 'starting' } },
  awake: { title: 'Your cloud is on', look: { sky: SKIES.on, scene: 'on' } },
};
export const FIRST_LOOK = POWER.off.look;

const SHOTS: Shot[] = ['off', 'waking', 'awake', 'home', 'files', 'share', 'sharing', 'moving'];
const PHONES: PhoneShot[] = ['p-away', 'p-files', 'p-share', 'p-moving'];
const src = (name: Shot | PhoneShot) => link(`/app/${name}.webp`);

const clamp01 = (v: number) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p: number, [a, b]: readonly [number, number]) => clamp01((p - a) / (b - a));
const inOut = (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const out = (t: number) => 1 - Math.pow(1 - t, 3);

/** Pictures in a stack: the new one fades in over the last one, and only once it is unpacked. */
function Pictures<T extends Shot | PhoneShot>({ names, want, ready }: { names: T[]; want: T; ready: ReadonlySet<string> }) {
  const [[top, under], set] = useState<[T, T]>([want, want]);
  useEffect(() => { if (ready.has(want)) set(([t, u]) => (t === want ? [t, u] : [want, t])); }, [want, ready]);
  return <>{names.map((n) => ready.has(n) && <img key={n} src={src(n)} alt="" draggable={false} data-at={n === top ? 'top' : n === under ? 'under' : undefined} />)}</>;
}

const KEYS = Array.from({ length: 5 }, (_, row) => Array.from({ length: row === 4 ? 7 : 13 }, (_, i) => ({ row, i })));

export function AppShow({ drive, after, reduced, onLook }: { /** Filled in here; the page calls it with the scroll, in screen heights. */ drive: MutableRefObject<((q: number) => void) | null>; after: Promise<unknown>; reduced: boolean; onLook: (look: Look) => void }) {
  const root = useRef<HTMLDivElement>(null); const rig = useRef<HTMLDivElement>(null); const lap = useRef<HTMLDivElement>(null); const lid = useRef<HTMLDivElement>(null); const night = useRef<HTMLDivElement>(null); const phone = useRef<HTMLDivElement>(null); const say = useRef<HTMLDivElement>(null); const tabs = useRef<HTMLDivElement>(null);
  const [scene, setScene] = useState(0); const [power, setPower] = useState<Power>('off'); const [open, setOpen] = useState(false); const [shared, setShared] = useState(false);
  const [ready, setReady] = useState<ReadonlySet<string>>(new Set());
  const byHand = useRef(false); const going = useRef<{ to: number; until: number } | null>(null);
  const turn = useRef({ q: 0, x: 0, y: 0, gx: 0, gy: 0, vx: 0, vy: 0, held: null as { x: number; y: number; id: number } | null, moved: false, raf: 0, last: 0 });

  // The pictures come after the loading screen, which must not wait for them.
  useEffect(() => {
    let live = true; const kept: HTMLImageElement[] = [];
    void after.then(async () => { for (const n of ['off', 'p-away', 'waking', 'awake', 'p-files', 'home', 'files', 'share', 'p-share', 'sharing', 'moving', 'p-moving'] as const) {
      const img = new Image(); img.src = src(n); kept.push(img); try { await img.decode(); } catch { continue; } if (!live) return; setReady((r) => new Set(r).add(n));
    } });
    return () => { live = false; };
  }, [after]);

  // Turning on takes a moment, like in the app. It starts by itself, unless the visitor was the one who turned it off.
  useEffect(() => {
    if (scene > 0) { setPower('on'); byHand.current = false; return; }
    if (!open || power === 'on' || (power === 'off' && byHand.current)) return;
    const next: Power = power === 'off' ? 'waking' : power === 'waking' ? 'awake' : 'on';
    const t = window.setTimeout(() => setPower(next), reduced ? 0 : power === 'off' ? 2200 : 1500); return () => window.clearTimeout(t);
  }, [scene, open, power, reduced]);
  // The third scene is the question first, then what came of it.
  useEffect(() => { if (scene !== 2) { setShared(false); return; } if (shared) return; const t = window.setTimeout(() => setShared(true), reduced ? 0 : 2600); return () => window.clearTimeout(t); }, [scene, shared, reduced]);

  const live = scene === 0 && power !== 'on' ? POWER[power] : null; const look = live?.look ?? SCENES[scene].look;
  useEffect(() => { onLook(look); }, [look, onLook]);

  const paint = () => {
    const t = turn.current; const small = window.innerWidth < 1000; const { q } = t;
    const e = reduced ? 1 : out(seg(q, ENTER)); const o = reduced ? 1 : inOut(seg(q, OPEN)); const p = reduced ? 1 : out(seg(q, PHONE)); const s = reduced ? seg(q, [0.4, 0.68]) : seg(q, small ? SAY_SMALL : SAY);
    if (!root.current) return;
    root.current.style.visibility = ''; root.current.style.opacity = reduced ? String(s) : '1'; root.current.dataset.live = String(s > 0.6);
    rig.current!.style.opacity = e > 0 ? '1' : '0';
    lap.current!.style.transform = `translate3d(0,${((1 - e) * 130).toFixed(2)}%,0) rotateX(${((small ? -13 : -11) + t.y - (1 - o) * 14).toFixed(2)}deg) rotateY(${((small ? 5 : 11) + t.x - (1 - e) * 70).toFixed(2)}deg)`;
    lid.current!.style.transform = `rotateX(${(-89.4 + o * 100).toFixed(2)}deg)`;
    night.current!.style.opacity = String(1 - seg(o, [0.55, 1]));
    phone.current!.style.transform = `translate3d(${((1 - p) * 90).toFixed(2)}%,${((1 - p) * 70).toFixed(2)}%,var(--pz)) rotateX(${(t.y * 0.8 - 3).toFixed(2)}deg) rotateY(${((small ? -5 : -13) + t.x * 1.25 + (1 - p) * 60).toFixed(2)}deg) rotateZ(${((1 - p) * 16).toFixed(2)}deg)`; phone.current!.style.opacity = String(Math.min(1, p * 4));
    for (const el of [say.current!, tabs.current!]) { el.style.opacity = String(s); el.style.transform = `translateY(${((1 - out(s)) * 34).toFixed(1)}px)`; }
  };
  const tick = (now: number) => {
    const t = turn.current; const dt = Math.min(0.05, (now - t.last) / 1000); t.last = now;
    // A soft spring towards where the pointer points.
    t.vx += ((t.gx - t.x) * 70 - t.vx * 13) * dt; t.vy += ((t.gy - t.y) * 70 - t.vy * 13) * dt; t.x += t.vx * dt; t.y += t.vy * dt; paint();
    const calm = Math.abs(t.vx) + Math.abs(t.vy) + Math.abs(t.gx - t.x) + Math.abs(t.gy - t.y) < 0.02; t.raf = calm ? 0 : requestAnimationFrame(tick);
  };
  const lean = (x: number, y: number) => { const t = turn.current; if (reduced) return; t.gx = x; t.gy = y; if (!t.raf) { t.last = performance.now(); t.raf = requestAnimationFrame(tick); } };

  useEffect(() => {
    let was = -1; let wasOpen = false; let at = 0; let lastQ = 0;
    drive.current = (q) => {
      turn.current.q = q; paint();
      // Rushing past, on the way to another part of the page: the scenes and their skies wait, or they would flash by.
      const time = performance.now(); const rush = Math.abs(q - lastQ) / Math.max(1, time - at) > 0.0032 && time - at < 100; at = time; lastQ = q;
      const isOpen = reduced || q > OPEN[1] - 0.1; if (isOpen !== wasOpen) { wasOpen = isOpen; setOpen(isOpen); }
      if (reduced) return;
      const g = going.current; if (g && (Math.abs(q - AT[g.to]) < 0.05 || performance.now() > g.until)) going.current = null;
      const now = going.current?.to ?? CUTS.filter((c) => q > c).length; if (now !== was && (!rush || going.current)) { was = now; setScene(now); }
      if (q < ENTER[0]) { byHand.current = false; setPower('off'); }
    };
    const free = () => { going.current = null; }; const events = ['wheel', 'touchmove'] as const; events.forEach((e) => window.addEventListener(e, free, { passive: true }));
    const t = turn.current; const resize = () => paint(); window.addEventListener('resize', resize);
    return () => { drive.current = null; events.forEach((e) => window.removeEventListener(e, free)); window.removeEventListener('resize', resize); cancelAnimationFrame(t.raf); t.raf = 0; };
  }, [reduced]); // eslint-disable-line react-hooks/exhaustive-deps

  const go = (to: number) => {
    setScene(to); const hero = root.current?.closest('.hrh-root') as HTMLElement | null; const screen = root.current?.offsetHeight; if (!hero || !screen) return;
    const top = hero.getBoundingClientRect().top + window.scrollY;
    if (reduced) { if (window.scrollY < top + screen * 0.85) window.scrollTo(0, top + screen * 0.85); return; }
    going.current = { to, until: performance.now() + 2500 }; window.scrollTo({ top: top + AT[to] * screen, behavior: scrollBehavior() });
  };

  // The whole table turns with the pointer, and further when dragged. A finger that moves up or down scrolls the page.
  const onMove = (e: PointerEvent) => {
    const t = turn.current; const b = root.current!.getBoundingClientRect();
    if (t.held && t.held.id === e.pointerId) { const dx = e.clientX - t.held.x; const dy = e.clientY - t.held.y; if (Math.hypot(dx, dy) > 6) { t.moved = true; root.current!.dataset.held = 'true'; } if (t.moved) lean(Math.max(-48, Math.min(48, dx * 0.16)), Math.max(-16, Math.min(22, -dy * 0.09))); return; }
    if (e.pointerType === 'mouse') lean(((e.clientX - b.left) / b.width - 0.5) * 9, -((e.clientY - b.top) / b.height - 0.5) * 6);
  };
  const letGo = () => { const t = turn.current; t.held = null; if (root.current) delete root.current.dataset.held; if (t.moved) { lean(0, 0); window.setTimeout(() => { t.moved = false; }); } };
  const onDown = (e: PointerEvent) => { const t = turn.current; if ((e.target as Element).closest('.en-show-tabs')) return; t.held = { x: e.clientX, y: e.clientY, id: e.pointerId }; t.moved = false; window.addEventListener('pointerup', letGo, { once: true }); window.addEventListener('pointercancel', letGo, { once: true }); };

  const shot: Shot = scene === 0 ? (power === 'on' ? 'home' : power) : scene === 1 ? 'files' : scene === 2 ? (shared ? 'sharing' : 'share') : 'moving';
  const turnOff = () => { byHand.current = true; go(0); setPower('off'); }; const turnOn = () => { byHand.current = false; setPower('waking'); };
  // Where the real buttons are on the 1080 by 666 screens: [left, top, width, height, what it does, whether it glows].
  type Spot = [number, number, number, number, () => void, boolean?];
  const menu: Spot[] = [[14, 73, 188, 43, () => { go(0); setPower('on'); }], [14, 121, 188, 43, () => go(1), scene === 0], [14, 169, 188, 43, () => go(3), scene === 2], [14, 217, 188, 43, () => { go(2); setShared(true); }], [26, 528, 166, 32, turnOff]];
  const spots: Spot[] = shot === 'off' ? [[386, 414, 308, 70, turnOn, true]] : shot === 'waking' || shot === 'awake' ? []
    : shot === 'share' ? [[530, 390, 90, 42, () => go(1)], [630, 390, 126, 42, () => setShared(true), true]]
      : [...menu, ...(shot === 'home' ? [[247, 25, 461, 180, turnOff], [746, 144, 113, 41, () => go(1)]] as Spot[] : shot === 'files' ? [[871, 357, 112, 40, () => { go(2); setShared(false); }, true]] as Spot[] : [])];
  const press = (does: () => void) => () => { if (!turn.current.moved) does(); };

  return (
    <div ref={root} className="en-show" data-live="false" onPointerMove={onMove} onPointerLeave={(e) => { if (e.pointerType === 'mouse' && !turn.current.held) lean(0, 0); }} onPointerDown={onDown}>
      <div ref={say} className="en-show-say">
        <h2 className="en-poster">{live?.title ?? SCENES[scene].title}</h2>
        <p className="en-lede">{SCENES[scene].text}</p>
      </div>
      <div ref={rig} className="en-show-rig" aria-hidden="true">
        <div ref={lap} className="en-lap">
          <div className="en-lap-shade" />
          <div className="en-lap-base">
            <svg viewBox="0 0 1000 640" preserveAspectRatio="none"><rect x="60" y="36" width="880" height="330" rx="14" fill="#222629" />{KEYS.flat().map(({ row, i }) => { const w = row === 4 ? (i === 3 ? 330 : 78) : 58; const x = row === 4 ? (i < 3 ? 74 + i * 86 : i === 3 ? 332 : 670 + (i - 4) * 86) : 74 + i * 66; return <rect key={`${row}-${i}`} x={x} y={52 + row * 61} width={w} height="52" rx="7" fill={row === 0 && i === 12 ? '#C9362B' : '#F0F0ED'} />; })}<rect x="330" y="400" width="340" height="200" rx="14" fill="#B8BCB8" stroke="#222629" strokeWidth="4" /></svg>
            <div className="en-lap-lip" />
            <div className="en-lap-drive"><DriveArt kind="ssd" /></div>
          </div>
          <div ref={lid} className="en-lap-lid">
            <div className="en-lap-back"><Mark sun="#D7A928" /></div>
            <div className="en-lap-front"><div className="en-lap-screen">
              <Pictures names={SHOTS} want={shot} ready={ready} />
              {spots.map(([x, y, w, h, does, glow]) => <button key={`${x}-${y}`} type="button" tabIndex={-1} className="en-spot" data-glow={glow || undefined} onClick={press(does)} style={{ left: `${x / 10.8}%`, top: `${y / 6.66}%`, width: `${w / 10.8}%`, height: `${h / 6.66}%` }} />)}
              <div ref={night} className="en-lap-night" />
            </div></div>
          </div>
        </div>
        <div className="en-hand-slot" data-away={live !== null && power !== 'awake' || undefined}><div ref={phone} className="en-hand"><div className="en-hand-screen"><Pictures names={PHONES} want={live && power !== 'awake' ? 'p-away' : scene === 2 && !shared ? 'p-files' : SCENES[scene].phone} ready={ready} /></div></div></div>
      </div>
      <div ref={tabs} className="en-show-tabs">
        <div role="group" aria-label="Look around the app">{SCENES.map((s, i) => <button key={s.tab} type="button" aria-pressed={scene === i} onClick={() => { if (i === 0 && power === 'off') turnOn(); go(i); }} onFocus={(e) => { if (root.current?.dataset.live !== 'true' && e.currentTarget.matches(':focus-visible')) go(i); }}>{s.tab}</button>)}</div>
        <p className="en-hint">This is the real app, with example files. Use its menu, or press what glows.</p>
      </div>
      <img className="en-show-still" src={src('home')} alt="Enablit on a computer: the cloud is on, and the drive’s folders are listed" width={1600} height={987} loading="lazy" />
    </div>
  );
}
