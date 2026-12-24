import { useEffect, useRef, useState, type ReactNode } from 'react';

/**
 * HelixRibbonHero, from the template the owner supplied (Kedhareswer, kedhar-components "helix-ribbon-hero"). Two
 * lines of a poster headline slide apart while a ribbon of pictures, bent around a helix, rises and spins past; then
 * six of them drop into a captioned grid.
 *
 * Changed for Enablit: pictures and fonts come from this site; the portrait is a slot for the live weather; the site's
 * own navigation is used (`topInset`); colours come from --sky and --sky-fg, so the field can change with the weather;
 * `onProgress` reports the scroll; the grid's cards can be links; the stylesheet is injected raw, so prerendered
 * pages hydrate; it reads without JavaScript; and reduced motion gets a short, still version.
 */
export interface HelixCard { src: string; title: string; href?: string }

export interface HelixRibbonHeroProps {
  /** Screen heights of scroll the story takes. */
  screens?: number;
  line1: string;
  line2: string;
  /** How far line two starts to the right of line one, in font sizes. */
  indent?: number;
  /** Beside line one: a square as tall as the capitals. */
  slot: ReactNode;
  count: ReactNode;
  foot: ReactNode;
  /** Up to twelve ride the ribbon; the first six fill the closing grid. */
  cards: HelixCard[];
  /** Height of whatever floats above the stage, in px. */
  topInset?: number;
  /** The entrance waits for this, e.g. a loading screen. */
  after?: Promise<unknown>;
  /** Drawn behind everything, over the field colour. */
  backdrop?: ReactNode;
  onProgress?: (p: number) => void;
}

const clamp01 = (v: number) => (v < 0 ? 0 : v > 1 ? 1 : v);
/** 0 before a, 1 after b, linear between. */
const seg = (p: number, a: number, b: number) => clamp01((p - a) / (b - a));
const easeInOut = (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const easeOut = (t: number) => 1 - Math.pow(1 - t, 3);
const easeSine = (t: number) => 0.5 - 0.5 * Math.cos(Math.PI * t);

/** Scroll windows of the story, 0 to 1 over the pin. */
export const PHASE = { foot: [0, 0.08], split: [0.08, 0.38], helix: [0.03, 0.7], grid: [0.48, 0.61], gridStagger: 0.028, gridScroll: [0.86, 1], calmOut: [0.1, 0.4], calmIn: [0.45, 0.75] } as const;
const HELIX = { perTurn: 7, slices: 4, pitch: 1.34, tiltZ: -17, tiltX: -9 };
/** Anton's cap height and its baseline in a line-height: 1 box, as fractions of the font size. */
const CAP = 0.86; const BASE = 0.925;

const CSS = `
.hrh-root{position:relative;width:100%;isolation:isolate}
.hrh-stage{position:sticky;top:0;height:100svh;overflow:hidden;color:var(--sky-fg);background:var(--sky);transition:background-color .7s ease,color .5s ease;--hrh-g:clamp(16px,2.6vw,40px)}
.hrh-view{position:absolute;inset:0;perspective-origin:50% 50%}
.hrh-scene{position:absolute;left:50%;top:50%;width:0;height:0;transform-style:preserve-3d}
.hrh-group,.hrh-screw,.hrh-line,.hrh-card{will-change:transform}
.hrh-screw,.hrh-group{position:absolute;left:0;top:0;width:0;height:0;transform-style:preserve-3d}
.hrh-slice{position:absolute;left:0;top:0;transform-origin:0 0;background-repeat:no-repeat;backface-visibility:hidden}
.hrh-line{position:absolute;left:0;top:0;margin:0;white-space:nowrap;font-family:Anton,Impact,"Arial Narrow",sans-serif;font-weight:400;line-height:1;letter-spacing:-0.005em;text-transform:uppercase}
.hrh-ch{display:inline-block}
.hrh-slot{position:absolute;left:0;top:0}
.hrh-count{position:absolute;left:0;top:0;z-index:3;white-space:nowrap}
.hrh-foot{position:absolute;left:0;right:0;bottom:0;z-index:4;padding:var(--hrh-g)}
.hrh-grid{position:absolute;inset:0;z-index:5;pointer-events:none}
.hrh-card{position:absolute;left:0;top:0;opacity:0;color:inherit;text-decoration:none;visibility:hidden}
.hrh-card-img{position:relative;overflow:hidden;border:2px solid #222629;border-radius:8px;background:#fff}
.hrh-card-img img{position:absolute;left:0;top:0;width:100%;height:100%;max-width:none;object-fit:cover;transition:transform .5s cubic-bezier(.22,1,.36,1)}
.hrh-card:hover .hrh-card-img img{transform:scale(1.06) rotate(-1deg)}
.hrh-cap{display:flex;justify-content:space-between;gap:10px;padding-top:9px;font-weight:700;font-size:clamp(12px,1.15vw,16px);line-height:1.1}
.hrh-root[data-ready=false] .hrh-view,.hrh-root[data-ready=false] .hrh-count,.hrh-root[data-ready=false] .hrh-foot{visibility:hidden}
.hrh-root[data-ready=true] .hrh-ch{animation:hrh-rise .7s cubic-bezier(.2,.75,.2,1) both}
.hrh-root[data-ready=true] .hrh-slot>*{animation:hrh-pop .8s cubic-bezier(.2,1.3,.4,1) .4s both}
.hrh-root[data-ready=true] .hrh-fade{animation:hrh-fade .7s ease-out .55s both}
@keyframes hrh-rise{from{transform:translateY(60%);filter:blur(12px);opacity:0}60%{opacity:1}to{transform:none;filter:blur(0);opacity:1}}
@keyframes hrh-pop{from{transform:scale(.3) rotate(-14deg);opacity:0}to{transform:none;opacity:1}}
@keyframes hrh-fade{from{opacity:0;transform:translateY(8px)}to{opacity:1;transform:none}}
@media (prefers-reduced-motion:reduce){.hrh-root .hrh-ch,.hrh-root .hrh-slot>*,.hrh-root .hrh-fade{animation:none!important}.hrh-stage{transition:none}}
`;
const px = (v: number) => `${v.toFixed(2)}px`;

export default function HelixRibbonHero({ screens = 3.4, line1, line2, indent = 0.5, slot, count, foot, cards, topInset = 76, after, backdrop, onProgress }: HelixRibbonHeroProps) {
  const rootRef = useRef<HTMLElement>(null); const stageRef = useRef<HTMLDivElement>(null); const viewRef = useRef<HTMLDivElement>(null);
  const groupRef = useRef<HTMLDivElement>(null); const screwRef = useRef<HTMLDivElement>(null); const l1Ref = useRef<HTMLHeadingElement>(null);
  const l2Ref = useRef<HTMLDivElement>(null); const slotRef = useRef<HTMLDivElement>(null); const countRef = useRef<HTMLDivElement>(null);
  const footRef = useRef<HTMLDivElement>(null); const gridRef = useRef<HTMLDivElement>(null);
  const progress = useRef(onProgress); progress.current = onProgress;
  // The ribbon's lower end leaves the screen last, while the grid lands, so the grid's six sit at its upper end.
  const ribbon = cards.slice(0, 12).reverse(); const tiles = cards.slice(0, 6);
  const [ready, setReady] = useState(false); const [reduced, setReduced] = useState(false);

  // Lay out once the face is in (or after 2 s without it), so the headline is measured once and its entrance plays once.
  useEffect(() => {
    setReduced(window.matchMedia('(prefers-reduced-motion: reduce)').matches);
    let live = true; const go = () => { if (live) setReady(true); };
    let timer = 0;
    void Promise.resolve(after).then(() => { if (!live) return; timer = window.setTimeout(go, 2000); void document.fonts.load('400 100px Anton').catch(() => undefined).then(go); });
    return () => { live = false; window.clearTimeout(timer); };
  }, [after]);

  useEffect(() => {
    const root = rootRef.current; const stage = stageRef.current; const view = viewRef.current; const group = groupRef.current; const screw = screwRef.current;
    const l1 = l1Ref.current; const l2 = l2Ref.current; const port = slotRef.current; const countEl = countRef.current; const footEl = footRef.current; const grid = gridRef.current;
    if (!ready || !root || !stage || !view || !group || !screw || !l1 || !l2 || !port || !countEl || !footEl || !grid) return;
    const slices = Array.from(screw.children) as HTMLElement[]; const tileEls = Array.from(grid.children) as HTMLElement[];
    const n = ribbon.length; const S = HELIX.slices;
    const L = { W: 0, H: 0, R: 0, ch: 0, pitch: 0, dTheta: 0, persp: 0, zHead: 0, cols: 3, slot: [] as { x: number; y: number }[], tw: 0, th: 0, gridH: 0, top: 0, g: 0 };

    const layout = () => {
      const W = stage.clientWidth; const H = stage.clientHeight; if (!W || !H) return;
      const mobile = W < 720; const g = parseFloat(getComputedStyle(footEl).paddingLeft) || 24;
      L.W = W; L.H = H; L.g = g;
      const U = Math.max(Math.min(W, H * 1.6), H * 0.62); const cw = U * 0.4;
      L.ch = cw / 1.5; L.dTheta = (Math.PI * 2) / HELIX.perTurn; L.R = cw / L.dTheta; L.pitch = L.ch * HELIX.pitch; L.persp = U * 1.05;
      view.style.perspective = px(L.persp);
      const sw = 2 * L.R * Math.sin(L.dTheta / S / 2); const dy = (L.pitch * (L.dTheta / S)) / (Math.PI * 2); const skew = (Math.atan2(dy, sw) * 180) / Math.PI;
      // Two faces per slice, both readable: the back one is turned round and shows the mirror segment.
      slices.forEach((el, k) => {
        const back = k % 2; const i = Math.floor(k / (2 * S)); const j = Math.floor(k / 2) % S;
        const a = i * L.dTheta + (j + 0.5) * (L.dTheta / S); const y = -(L.pitch * a) / (Math.PI * 2);
        // 1px of overlap each side hides the anti-aliasing hairline at every seam.
        el.style.width = px(sw + 2); el.style.height = px(L.ch); el.style.backgroundSize = `${px(sw * S)} ${px(L.ch)}`;
        el.style.backgroundPosition = `${px(1 - (back ? S - 1 - j : j) * sw)} 0px`;
        el.style.transform = `rotateY(${((a * 180) / Math.PI).toFixed(3)}deg) translate3d(${px(-sw / 2 - 1)},${px(y - L.ch / 2 + dy / 2)},${px(L.R)}) skewY(${(-skew).toFixed(3)}deg)${back ? ` translateX(${px(sw + 2)}) rotateY(180deg)` : ''}`;
      });

      // The headline is measured at 100px, then fitted. It sits a little behind the ribbon's front, so near cards pass
      // in front of it; it is enlarged by exactly what the perspective takes away, so it renders 1:1.
      L.zHead = -L.R * 0.45; const s = L.persp / (L.persp - L.zHead);
      l1.style.fontSize = '100px'; l2.style.fontSize = '100px';
      const w1 = l1.offsetWidth / 100; const w2 = l2.offsetWidth / 100;
      const o2 = mobile ? 0 : indent; const pw = CAP; const gap = 0.12; const lg = CAP * 0.2;
      const bw = mobile ? Math.max(w1, w2) : Math.max(w1 + gap + pw, o2 + w2); const bh = CAP * 2 + lg;
      const f = Math.min(((mobile ? 0.91 : 0.86) * W) / bw, ((mobile ? 0.34 : 0.5) * H) / bh);
      const capH = CAP * f; const left = -(bw * f) / 2; const topY = mobile ? topInset + 26 - H / 2 : topInset / 2 - H * 0.1 - (bh * f) / 2;
      const place = (el: HTMLElement, x: number, y: number) => { el.dataset.x = String(x / s); el.dataset.y = String(y / s); };
      l1.style.fontSize = px(f / s); l2.style.fontSize = px(f / s);
      place(l1, left, topY - BASE * f + capH); place(l2, left + o2 * f, topY + capH + lg * f - BASE * f + capH);
      const under = topY + capH * 2 + lg * f;
      // On a phone the weather gets its own row under the headline, as large as the screen's height allows.
      const card = mobile ? Math.min(W * 0.46, Math.max(84, H - footEl.offsetHeight - (H / 2 + under) - 40)) : capH;
      port.style.width = px(card / s); port.style.height = px(card / s); place(port, mobile ? left : left + (w1 + gap) * f, mobile ? under + 24 : topY);
      countEl.style.left = px(W / 2 + left + (mobile ? card + 22 : o2 * f)); countEl.style.top = px(H / 2 + under + (mobile ? 24 + card / 2 - countEl.offsetHeight / 2 : 22));
      countEl.style.maxWidth = mobile ? px(W - (W / 2 + left + card + 22) - 14) : ''; countEl.style.whiteSpace = mobile ? 'normal' : '';

      const cols = mobile ? 2 : 3; const gx = mobile ? 12 : Math.round(g * 0.8); const gy = mobile ? 14 : Math.round(g * 0.55); const capRow = mobile ? 40 : 34;
      L.cols = cols; const rows = Math.ceil(tiles.length / cols); L.top = topInset + (mobile ? 10 : g * 0.5);
      // As wide as fits, but never so tall that the last row leaves the screen.
      const wide = (W - 2 * g - (cols - 1) * gx) / cols; const tall = ((H - L.top - g - (rows - 1) * gy) / rows - capRow) * 1.5;
      L.tw = Math.min(wide, Math.max(tall, 150)); L.th = L.tw / 1.5; L.gridH = rows * (L.th + capRow) + (rows - 1) * gy;
      const x0 = (W - cols * L.tw - (cols - 1) * gx) / 2;
      L.slot = tiles.map((_, i) => ({ x: x0 + (i % cols) * (L.tw + gx), y: Math.floor(i / cols) * (L.th + capRow + gy) }));
      tileEls.forEach((c) => { const img = c.firstElementChild as HTMLElement; img.style.width = px(L.tw); img.style.height = px(L.th); c.style.width = px(L.tw); c.style.transformOrigin = '0 0'; });
      draw(true);
    };

    let cur = 0; let goal = 0; const shade = new Float32Array(slices.length).fill(-1);
    const draw = (force?: boolean) => {
      const p = cur; const { W, H } = L; if (!W) return; const calm = reduced;
      const split = easeInOut(seg(p, PHASE.split[0], PHASE.split[1])); const out = calm ? 1 - seg(p, PHASE.calmOut[0], PHASE.calmOut[1]) : 1;
      const shift = W * 0.98; const s = L.persp / (L.persp - L.zHead); const gone = calm ? out <= 0 : split >= 1;
      const head = (el: HTMLElement, dx: number) => {
        el.style.transform = `translate3d(${px(Number(el.dataset.x) + dx / s)},${px(Number(el.dataset.y))},${px(L.zHead)})`;
        el.style.opacity = String(out); el.style.visibility = gone ? 'hidden' : '';
      };
      head(l1, calm ? 0 : split * shift); head(port, calm ? 0 : split * shift); head(l2, calm ? 0 : -split * shift);
      const away = (el: HTMLElement, t: number, move: string) => { el.style.opacity = String(1 - t); el.style.transform = move; el.style.visibility = t >= 1 ? 'hidden' : ''; };
      const ft = calm ? 1 - out : seg(p, PHASE.foot[0] + 0.02, PHASE.foot[1] + 0.04); away(footEl, ft, `translateY(${px(ft * 40)})`);
      const ct = calm ? 1 - out : seg(p, PHASE.split[0], PHASE.split[0] + 0.08); away(countEl, ct, `translateX(${px(-ct * 30)})`);

      const ht = seg(p, PHASE.helix[0], PHASE.helix[1]);
      if (calm || ht <= 0 || ht >= 1) group.style.visibility = 'hidden';
      else {
        group.style.visibility = 'visible';
        const span = (L.pitch * ((n - 1) * L.dTheta)) / (Math.PI * 2); const reach = H / 2 + span / 2 + L.ch * 1.6;
        const rise = reach - (easeSine(ht) * 0.35 + ht * 0.65) * 2 * reach; const phi = -0.85 * Math.PI + ht * 2.1 * Math.PI;
        const screwY = -(L.pitch * phi) / (Math.PI * 2); const centre = -(span / 2) + screwY;
        group.style.transform = `translate3d(${px(-W * 0.04)},${px(rise - centre)},${px(-L.R)}) rotateZ(${HELIX.tiltZ}deg) rotateX(${HELIX.tiltX}deg)`;
        screw.style.transform = `rotateY(${((phi * 180) / Math.PI).toFixed(3)}deg) translateY(${px(screwY)})`;
        for (let k = 0; k < slices.length; k++) {
          const a = Math.floor(k / (2 * S)) * L.dTheta + ((Math.floor(k / 2) % S) + 0.5) * (L.dTheta / S) + phi; const c = k % 2 ? -Math.cos(a) : Math.cos(a);
          if (c < -0.05) continue;
          const b = 0.7 + 0.3 * Math.max(0, c); if (force || Math.abs(b - shade[k]) > 0.02) { shade[k] = b; slices[k].style.filter = `brightness(${b.toFixed(3)})`; }
        }
      }

      const avail = H - L.top - L.g; const landY = Math.min(H * 0.4, L.top + Math.max(0, avail - L.gridH)); const endY = L.gridH <= avail ? L.top + (avail - L.gridH) / 2 : H - L.g - L.gridH;
      const baseY = landY + (endY - landY) * easeInOut(seg(p, PHASE.gridScroll[0], PHASE.gridScroll[1]));
      tileEls.forEach((el, i) => {
        const at = L.slot[i]; const a = PHASE.grid[0] + i * PHASE.gridStagger;
        const t = calm ? seg(p, PHASE.calmIn[0], PHASE.calmIn[1]) : easeOut(seg(p, a, a + (PHASE.grid[1] - PHASE.grid[0])));
        el.style.visibility = t > 0 ? 'visible' : 'hidden'; el.style.pointerEvents = t > 0.95 ? 'auto' : 'none'; if (t <= 0) return;
        const cap = el.lastElementChild as HTMLElement; const k = calm ? 0 : 1 - t; const grow = 1 + 0.4 * k; const w = L.tw * grow; const h = L.th * grow;
        // Each card arrives from its own side, so none crosses a landed one.
        const row = Math.floor(i / L.cols); const col = i % L.cols; const sx = at.x - (w - L.tw) / 2; const sy = baseY + at.y;
        const fromX = row > 0 ? sx : col === 0 ? -w * 1.05 : col === L.cols - 1 ? W + w * 0.05 : sx; const fromY = row > 0 ? H + h * 0.1 : col > 0 && col < L.cols - 1 ? -h * 1.05 : sy;
        el.style.opacity = String(calm ? t : Math.min(1, t * 3));
        el.style.transform = `translate(${px(sx + (fromX - sx) * k)},${px(sy + (fromY - sy) * k)}) perspective(${px(L.persp)}) rotateX(${(k * 16).toFixed(2)}deg) scale(${grow.toFixed(4)})`;
        cap.style.opacity = String(calm ? 1 : seg(t, 0.8, 1));
      });
    };

    const target = () => { const r = root.getBoundingClientRect(); const run = r.height - stage.offsetHeight; return run > 0 ? clamp01(-r.top / run) : 0; };
    let raf = 0; let last = performance.now(); let visible = true; let speed = 0; let told = -1;
    const tick = (now: number) => {
      const dt = Math.min(64, now - last); last = now; goal = target();
      // A critically damped spring: it gathers speed and settles softly, so the steps of a mouse wheel don't show.
      if (reduced) cur = goal; else {
        const w = 13; const d = dt / 1000; const x = cur - goal; const k = Math.exp(-w * d); const c = speed + w * x;
        cur = goal + (x + c * d) * k; speed = (speed - w * c * d) * k;
        if (Math.abs(goal - cur) < 0.00003 && Math.abs(speed) < 0.0002) { cur = goal; speed = 0; }
      }
      if (cur !== told) { told = cur; draw(); progress.current?.(cur); }
      raf = visible ? requestAnimationFrame(tick) : 0;
    };
    // The loop sleeps while the scene is off screen.
    const io = new IntersectionObserver((es) => { visible = es[es.length - 1].isIntersecting; if (visible && !raf) { last = performance.now(); raf = requestAnimationFrame(tick); } });
    io.observe(root); const ro = new ResizeObserver(layout); ro.observe(stage);
    layout(); cur = target(); draw(true); progress.current?.(cur); raf = requestAnimationFrame(tick);
    return () => { cancelAnimationFrame(raf); ro.disconnect(); io.disconnect(); };
  }, [ready, reduced, line1, line2, indent, topInset, ribbon.length, tiles.length]);

  const letters = (text: string, from: number) => Array.from(text).map((c, i) => <span key={i} className="hrh-ch" style={{ animationDelay: `${from + i * 0.04}s` }}>{c === ' ' ? <span style={{ display: 'inline-block', width: '0.2em' }} /> : c}</span>);

  return (
    <section ref={rootRef} className="hrh-root" data-ready={ready} data-sky="" style={{ height: `calc(100svh * ${(reduced ? 0.9 : screens) + 1})` }}>
      <style dangerouslySetInnerHTML={{ __html: CSS }} />
      <div ref={stageRef} className="hrh-stage">
        {backdrop}
        <div ref={viewRef} className="hrh-view"><div className="hrh-scene">
          <h1 ref={l1Ref} className="hrh-line" aria-label={`${line1} ${line2}`}>{letters(line1, 0.08)}</h1>
          <div ref={slotRef} className="hrh-slot">{slot}</div>
          <div ref={l2Ref} className="hrh-line" aria-hidden="true">{letters(line2, 0.3)}</div>
          <div ref={groupRef} className="hrh-group" aria-hidden="true" style={{ visibility: 'hidden' }}><div ref={screwRef} className="hrh-screw">
            {ribbon.flatMap((card, i) => Array.from({ length: HELIX.slices * 2 }, (_, j) => <div key={`${i}-${j}`} className="hrh-slice" style={{ backgroundImage: ready ? `url("${card.src}")` : undefined }} />))}
          </div></div>
        </div></div>
        <div ref={countRef} className="hrh-count"><div className="hrh-fade">{count}</div></div>
        <div ref={gridRef} className="hrh-grid">
          {tiles.map((card, i) => {
            const inside = <><div className="hrh-card-img"><img src={card.src} alt="" width={1080} height={720} loading="lazy" draggable={false} /></div><div className="hrh-cap"><span>{card.title}</span><span aria-hidden>{i + 1}/{tiles.length}</span></div></>;
            return card.href ? <a key={card.title} href={card.href} className="hrh-card">{inside}</a> : <div key={card.title} className="hrh-card">{inside}</div>;
          })}
        </div>
        <div ref={footRef} className="hrh-foot"><div className="hrh-fade en-container">{foot}</div></div>
      </div>
    </section>
  );
}
