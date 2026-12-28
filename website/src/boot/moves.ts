import { SKIES } from '../sky/skies';
import { back, clamp, inOut, out, part } from './run';
import { SCENES } from './scenes';

/**
 * What happens in each page's loading scene (drawn in scenes.ts), and how it makes way for the page. No two leave alike:
 * a drive and an umbrella take their places in the page's own sky, a phone's screen becomes the page, a wiper clears it,
 * a bolt cracks it open, the wind carries it off, the sun fills it, snow melts from it, an envelope and an eye open on it.
 */
export const SAYS = Object.fromEntries(Object.entries(SCENES).map(([page, s]) => [page, s.says]));
const INK = '#222629'; const PAPER = '#F0F0ED'; const SUN = '#E9BE4C';
type El = SVGElement & HTMLElement;

export interface Stage {
  get: (name: string) => El; W: number; H: number; /** Screen pixels per unit of the drawing. */ s: number;
  /** A point of the drawing on the screen. */ at: (x: number, y: number) => [number, number];
  /** Calls `f` with 0 to 1 for `ms`, then resolves. */ tween: (ms: number, f: (t: number) => void) => Promise<void>;
  fade: (ms: number, ...names: string[]) => void;
  /** The page is drawn from now on, under what is left of the scene. */ show: () => void;
  /** The page may start moving. */ lift: () => void;
}
interface Move { step: (p: number, ms: number, k: Stage) => void; leave: (k: Stage) => Promise<unknown> }

export function stage(el: HTMLElement, says: [string, string]) {
  const known = new Map<string, El>(); const words = el.querySelector('p')!; let art = { left: 0, top: 0, s: 1 };
  const get = (name: string) => { let e = known.get(name); if (!e) { e = el.querySelector<El>(`[data-b="${name}"]`)!; known.set(name, e); } return e; };
  const k: Stage = { get, W: 0, H: 0, s: 1, at: (x, y) => [art.left + x * art.s, art.top + y * art.s], tween: () => Promise.resolve(), show: () => undefined, lift: () => undefined,
    fade: (ms, ...names) => names.forEach((n) => get(n).animate([{ opacity: 1 }, { opacity: 0 }], { duration: ms, fill: 'forwards' })) };
  return Object.assign(k, {
    say(p: number) { const now = says[p < .56 ? 0 : 1]; if (words.textContent !== now) words.textContent = now; },
    leave(move: Move, lift: () => void, hurried: boolean) {
      const box = get('art').getBoundingClientRect(); art = { left: box.left, top: box.top, s: box.width / 240 }; Object.assign(k, { W: el.clientWidth, H: el.clientHeight, s: art.s });
      let gone = false; let shown = false; const pace = hurried ? .6 : 1;
      k.show = () => { if (shown) return; shown = true; el.dataset.on = ''; document.documentElement.classList.remove('booting'); };
      k.lift = lift;
      k.tween = (ms, f) => new Promise((done) => { const from = performance.now(); const go = (now: number) => { if (gone) return done(); const t = clamp((now - from) / (ms * pace)); f(t); if (t < 1) requestAnimationFrame(go); else done(); }; requestAnimationFrame(go); });
      const finish = () => { if (gone) return; gone = true; k.show(); lift(); el.remove(); };
      move.leave(k).then(finish, finish); window.setTimeout(finish, 1700);
    },
  });
}

const n = (v: number) => v.toFixed(2);
const move = (e: El, x: number, y: number, more = '') => { e.style.transform = `translate(${n(x)}px,${n(y)}px) ${more}`; };
const draw = (e: El, t: number) => { e.style.strokeDashoffset = String(1 - t); e.style.opacity = t > 0 ? '1' : '0'; };
const lerp = (a: number, b: number, t: number) => a + (b - a) * t;
const all = ({ W, H }: Stage) => `M-40-40H${W + 40}V${H + 40}H-40z`;
const ring = (x: number, y: number, r: number) => `M${n(x - r)} ${n(y)}a${n(r)} ${n(r)} 0 1 0 ${n(2 * r)} 0a${n(r)} ${n(r)} 0 1 0 ${n(-2 * r)} 0z`;
/** From here on the field is a shape, not a background, so it can have a hole and an edge. */
const cut = (k: Stage, d: string, edge = 'none', width = 5) => { const a = k.get('a'); a.setAttribute('d', d); if (!('cut' in k.get('page').dataset)) { a.setAttribute('stroke', edge); a.setAttribute('stroke-width', String(width)); a.setAttribute('stroke-linejoin', 'round'); k.get('page').dataset.cut = ''; } };
const over = (k: Stage, tag: string, attrs: Record<string, string>) => { const e = document.createElementNS('http://www.w3.org/2000/svg', tag); Object.entries(attrs).forEach(([a, v]) => e.setAttribute(a, v)); k.get('over').append(e); return e as unknown as El; };

/** Something of the scene travels to where the page's sky draws the very same thing, and the two change places. */
async function hand(k: Stage, from: [number, number], scale: number, to: (sky: DOMRect) => [number, number]) {
  const sky = document.querySelector('.en-pagehead .en-sky-canvas')?.getBoundingClientRect(); const art = k.get('art'); const [x, y] = k.at(...from); k.fade(160, 'words');
  if (sky) { const [tx, ty] = to(sky); const size = scale / k.s; const [ox, oy] = k.at(0, 0);
    await k.tween(560, (t) => { const e = inOut(t); const s = lerp(1, size, e); const px = lerp(x, tx, e); const py = lerp(y, ty, e) - Math.sin(e * Math.PI) * 26; move(art, px - ox - from[0] * k.s * s, py - oy - from[1] * k.s * s, `scale(${s.toFixed(4)})`); }); }
  k.show(); await k.tween(260, (t) => { k.get('page').style.opacity = n(1 - t); });
}

const curve = (t: number): [number, number] => { const u = 1 - t; return [u * u * u * 98 + 3 * u * u * t * 104 + 3 * u * t * t * 190 + t * t * t * 204, u * u * u * 78 - 6 * u * u * t - 6 * u * t * t + t * t * t * 62]; };

export const MOVES: Record<string, Move> = {
  download: {
    step(p, _ms, k) {
      let hit = 0;
      for (let i = 0; i < 3; i++) {
        const t = part(p, .04 + i * .2, .46 + i * .2); const f = k.get(`file${i}`); const side = [-1, 1, -.4][i];
        f.style.opacity = t > 0 && t < 1 ? n(part(t, 0, .2)) : '0'; move(f, 120 + side * 46 * Math.pow(1 - t, 1.5), lerp(-86, 104, t * t), `rotate(${n(side * 34 * (1 - t))}deg) scale(${n(lerp(1.25, .55, part(t, .55, 1)))})`);
        hit = Math.max(hit, Math.sin(part(p, .46 + i * .2, .6 + i * .2) * Math.PI));
      }
      move(k.get('drive'), 120, 112 + 7 * hit, `scale(${n(1 + .05 * hit)},${n(1 - .09 * hit)})`); k.get('light').style.fill = hit > .2 ? '#FFFFFF' : SUN;
    },
    // SkyCanvas draws the same drive here before it starts to move.
    leave: (k) => hand(k, [120, 112], 1, (sky) => [sky.left + sky.width * .5, sky.top + sky.height - 58]),
  },

  'how-it-works': {
    step(p, ms, k) {
      k.get('disc').style.transform = `rotate(${n(ms * .16)}deg)`; k.get('arm').style.transform = `rotate(${n(Math.sin(ms / 260) * 9)}deg)`;
      for (let i = 1; i < 4; i++) { const from = .04 + (i - 1) * .16; const t = part(p, from, from + .24); const f = part(p, from + .22, from + .44); const e = k.get(`screw${i}`); move(e, [62, 178, 178, 62][i] + [0, 34, 26, -30][i] * f, [48, 48, 152, 152][i] - 40 * f + 190 * f * f, `rotate(${n(-540 * inOut(t) - 200 * f)}deg) scale(${n(1 + .35 * inOut(t))})`); e.style.opacity = n(1 - part(f, .55, 1)); }
      k.get('lid').style.transform = `rotate(${n(34 * back(part(p, .72, .98)))}deg)`;
    },
    // The whole screen is a lid too: it swings on its last screw and drops.
    async leave(k) {
      const page = k.get('page'); page.style.borderRight = page.style.borderBottom = `5px solid ${INK}`; page.style.transformOrigin = '0 0'; k.fade(150, 'words'); k.show(); k.lift();
      await k.tween(860, (t) => { const e = t * t * (3 - 2 * t) * (.4 + .6 * t); move(page, 0, k.H * 1.3 * Math.pow(part(t, .42, 1), 2), `rotate(${n(82 * e)}deg)`); });
    },
  },

  about: {
    step(p, _ms, k) {
      k.get('light').style.fill = p > .1 ? SUN : INK; k.get('lamp').style.fill = p > .2 ? SUN : INK;
      for (let i = 0; i < 8; i++) k.get(`dot${i}`).style.opacity = p > .22 + i * .035 ? '1' : '0';
      const t = inOut(part(p, .3, .84)); const [x, y] = curve(t); const f = k.get('file'); f.style.opacity = n(Math.min(part(t, .02, .12), 1 - part(t, .9, 1))); move(f, x, y, `rotate(${n(lerp(-14, 12, t))}deg) scale(${n(lerp(.6, .75, t))})`);
      const got = part(p, .82, .98); const hop = -Math.sin(got * Math.PI) * 7; move(k.get('phone'), 0, hop); const screen = k.get('screen'); move(screen, 0, hop); screen.style.fill = got > 0 ? SKIES.on.field : INK;
    },
    // Into the phone: its screen grows until it is the page.
    async leave(k) {
      const art = k.get('art'); const [ox, oy] = k.at(0, 0); const [x, y] = k.at(204, 125); const w = 40 * k.s; const h = 78 * k.s; const big = Math.max(k.W / w, k.H / h) * 1.12;
      k.fade(120, 'words'); k.show(); k.lift(); k.get('screen').style.display = 'none';
      await k.tween(720, (t) => { const e = inOut(t); const s = Math.pow(big, e); const cx = lerp(x, k.W / 2, e); const cy = lerp(y, k.H / 2, e); const l = cx - (w * s) / 2; const top = cy - (h * s) / 2;
        cut(k, `${all(k)}M${n(l)} ${n(top)}h${n(w * s)}v${n(h * s)}h${n(-w * s)}z`); move(art, cx - ox - 204 * k.s * s, cy - oy - 125 * k.s * s, `scale(${s.toFixed(4)})`); });
    },
  },

  founder: {
    step(p, ms, k) {
      const full = part(p, .36, .5); draw(k.get('draw0'), inOut(part(p, 0, .3))); draw(k.get('draw1'), inOut(part(p, .12, .42)));
      k.get('fill').style.opacity = k.get('ink').style.opacity = n(full);
      const blink = 1 - Math.sin(part(p, .76, .86) * Math.PI) * .9; move(k.get('eyes'), 120, 80, `scaleY(${n(back(part(p, .46, .56)) * blink)})`); draw(k.get('smile'), out(part(p, .52, .66)));
      move(k.get('arm'), 178, 166, `rotate(${n(Math.sin(ms / 85) * 13 * part(p, .6, .7))}deg) scale(${n(back(part(p, .56, .72)))})`);
    },
    // Ducks behind the horizon, which is the bottom of the page's own dusk; there the sun starts to rise.
    async leave(k) {
      const art = k.get('art'); const page = k.get('page'); const line = Math.min(k.H, document.querySelector('.en-pagehead')?.getBoundingClientRect().bottom ?? k.H); const [left, top] = k.at(0, 0);
      Object.assign(art.style, { left: `${left}px`, top: `${top}px`, right: 'auto', bottom: 'auto', margin: '0' }); page.style.overflow = 'hidden'; k.fade(140, 'words'); k.show();
      await k.tween(520, (t) => { page.style.bottom = `${n((k.H - line) * inOut(t))}px`; move(art, 0, -14 * Math.sin(part(t, 0, .3) * Math.PI) + (line - top + 20) * Math.pow(part(t, .2, 1), 2)); });
      k.lift(); await k.tween(240, (t) => { page.style.opacity = n(1 - t); });
    },
  },

  support: {
    step(p, ms, k) {
      const b = k.get('b'); if (!b.hasAttribute('d')) { const W = innerWidth; const H = innerHeight; let d = ''; for (let i = 0; i < 4; i++) { const y = H * (.08 + i * .27); d += `M-480 ${n(y)}q120 ${i % 2 ? 44 : -44} 240 0`; for (let x = -240; x < W + 80; x += 240) d += 't240 0'; d += `v${n(H * .13)}H-480z`; } b.setAttribute('d', d); b.setAttribute('fill', '#DBDDDA'); }
      move(b, Math.sin(ms / 700) * 30, 0); draw(k.get('hook'), inOut(part(p, .04, .62))); k.get('point').style.transform = `scale(${n(back(part(p, .64, .8)))})`;
    },
    // One sweep of a wiper takes the fog, and what was drawn on it.
    async leave(k) {
      const x = k.W / 2; const y = k.H + 90; const far = Math.hypot(x, y) + 80; const page = k.get('page'); const arm = over(k, 'g', {}); const line = (w: string, c: string) => { const l = document.createElementNS('http://www.w3.org/2000/svg', 'path'); l.setAttribute('d', `M0 0V${n(-far)}`); l.setAttribute('stroke', c); l.setAttribute('stroke-width', w); arm.append(l); };
      line('26', INK); line('17', '#C9362B'); k.show(); k.lift();
      await k.tween(820, (t) => { const a = lerp(-100, 100, inOut(t)); let d = `${n(x)}px ${n(y)}px`; for (let i = 0; i <= 8; i++) { const r = (lerp(a, 112, i / 8) * Math.PI) / 180; d += `,${n(x + Math.sin(r) * far * 1.6)}px ${n(y - Math.cos(r) * far * 1.6)}px`; } page.style.clipPath = `polygon(${d})`; arm.setAttribute('transform', `translate(${n(x)} ${n(y)}) rotate(${n(a)})`); });
    },
  },

  report: {
    step(p, ms, k) {
      const push = p * p; move(k.get('cloud'), Math.sin(ms / 19) * 5 * push, Math.cos(ms / 23) * 3 * push, `scale(${n(1 + .13 * push)},${n(1 - .06 * push)})`);
      move(k.get('brow0'), 0, 5 * push); move(k.get('brow1'), 0, 5 * push); k.get('mouth').setAttribute('d', `M108 114q6 ${n(-7 * push)} 12 0t12 0`);
      [[34, -1, .22], [206, 1, .5]].forEach(([x, side, from], i) => { const t = part(p, from, from + .42); const e = k.get(`puff${i}`); e.style.opacity = t > 0 ? n(1 - t * t) : '0'; move(e, x + side * 40 * out(t), 92 - 46 * t, `scale(${n(.5 + t)})`); });
    },
    // One bolt, once, and the sky splits along it.
    async leave(k) {
      const pts = [34, -26, 30, -42, 24, -34, 8].map((x, i) => [k.W / 2 + x * Math.min(1.6, .5 + k.W / 900), -30 + ((k.H + 60) * i) / 6]); const zig = pts.map(([x, y]) => `${n(x)} ${n(y)}`).join('L');
      const bolt = [['22', INK], ['12', SUN]].map(([w, c]) => over(k, 'path', { d: `M${zig}`, fill: 'none', stroke: c, 'stroke-width': w, 'stroke-linejoin': 'miter', pathLength: '1', 'stroke-dasharray': '1 1.1', 'stroke-dashoffset': '1' }));
      k.fade(150, 'words', 'art'); await k.tween(170, (t) => bolt.forEach((e) => draw(e, t)));
      const a = k.get('a'); const b = k.get('b'); cut(k, `M${zig}V${k.H + 60}H-60V-60H${n(pts[0][0])}z`, SUN, 9); b.setAttribute('d', `M${zig}V${k.H + 60}H${k.W + 60}V-60H${n(pts[0][0])}z`); b.setAttribute('stroke', SUN); b.setAttribute('stroke-width', '9');
      bolt.forEach((e) => e.remove()); k.show(); k.lift(); await k.tween(600, (t) => { const x = (k.W / 2 + 130) * t * t * (1.6 - .6 * t); move(a, -x, 0); move(b, x, 0); });
    },
  },

  privacy: {
    step(p, ms, k) {
      const open = back(part(p, .14, .5)); k.get('canopy').style.transform = `scaleX(${n(lerp(.12, 1, open))})`; move(k.get('file'), 120 + Math.sin(ms / 38) * 2 * (1 - clamp(open)), 158, 'scale(1.35)');
      let d = ''; const R = 90 * clamp(open);
      for (let i = 0; i < 12; i++) { const x = -14 + i * 24.5; const y = ((ms * .4 + i * 83) % 260) - 50; const dx = Math.abs(x - 120); const roof = dx < R ? 104 - Math.sqrt(R * R - dx * dx) * .9 : 210; if (y + 15 < roof) d += `M${n(x)} ${n(y)}v14`; }
      k.get('rain').setAttribute('d', d);
    },
    // SkyCanvas holds the same umbrella here, at the same size.
    leave: (k) => { k.fade(200, 'rain', 'file'); return hand(k, [120, 104], 1 / .72, (sky) => [sky.left + Math.max(134, Math.min(sky.width - 134, .8 * sky.width)), sky.top + .86 * sky.height]); },
  },

  terms: {
    step(p, _ms, k) {
      const tidy = back(part(p, .68, .84));
      for (let i = 0; i < 4; i++) { const t = out(part(p, i * .14, .34 + i * .14)); const e = k.get(`sheet${i}`); e.style.opacity = n(part(t, 0, .25)); const lie = [-9, 7, -5, 4][i]; move(e, lerp(-120, 106 + i * 8, t), lerp([10, 170, 40, 130][i], 114 - i * 8, t) - Math.sin(t * Math.PI) * 24, `rotate(${n(lerp([-80, 70, -60, 50][i], lie * (1 - tidy), t))}deg)`); }
      draw(k.get('marker'), inOut(part(p, .8, 1)));
    },
    // The wind takes the whole sheet.
    async leave(k) {
      const page = k.get('page'); page.style.borderLeft = `4px solid ${INK}`; page.style.transformOrigin = '50% 100%'; k.show(); k.lift();
      const gusts = [.22, .47, .74].map((y, i) => over(k, 'path', { d: `M0 ${n(k.H * y)}q${n(k.W * .1)} ${i % 2 ? 26 : -26} ${n(k.W * .2)} 0t${n(k.W * .2)} 0`, fill: 'none', stroke: INK, 'stroke-width': '6', 'stroke-linecap': 'round' }));
      await k.tween(760, (t) => { const e = t * t * (3 - 2 * t) * t; move(page, (k.W * 1.12 + 60) * e, -30 * e, `rotate(${n(7 * e)}deg)`); gusts.forEach((g, i) => move(g, lerp(-k.W * .5, k.W * 1.1, inOut(part(t, i * .1, .74 + i * .13))), 0)); });
    },
  },

  conditions: {
    step(p, ms, k) {
      const t = inOut(part(p, .12, .74)); move(k.get('cloud'), 112 * t, 10 * t - Math.sin(t * Math.PI) * 6); k.get('rays').style.transform = `rotate(${n(ms * .02)}deg) scale(${n(lerp(.6, 1, back(part(p, .56, .84))))})`;
    },
    // The sun grows over everything, and the page is inside it.
    async leave(k) {
      const [x, y] = k.at(120, 96); const r = 42 * k.s; const far = Math.hypot(Math.max(x, k.W - x), Math.max(y, k.H - y)) + 30; k.fade(150, 'words', 'art');
      const glow = over(k, 'path', { fill: '#D7A928', 'fill-rule': 'evenodd', stroke: INK, 'stroke-width': '5' }); k.show(); k.lift();
      await k.tween(780, (t) => { const big = lerp(r, far, inOut(part(t, 0, .82))); const small = far * inOut(part(t, .2, 1)); cut(k, `${all(k)}${ring(x, y, small)}`); glow.setAttribute('d', `${ring(x, y, big)}${small > 1 ? ring(x, y, Math.min(small, big)) : ''}`); });
    },
  },

  deletion: {
    step(p, ms, k) {
      const t = part(p, .06, .72); const busy = t > 0 && t < 1 ? 1 : 0; move(k.get('sheet'), 120, lerp(24, 148, t)); move(k.get('machine'), Math.sin(ms / 18) * 1.2 * busy, 0);
      for (let i = 0; i < 12; i++) { const q = part(p, .1 + i * .048, .5 + i * .048); const e = k.get(`flake${i}`); e.style.opacity = q > 0 ? '1' : '0'; move(e, 66 + ((i * 47) % 109) + Math.sin(q * 5 + i) * 7, lerp(104, 150 + ((i * 29) % 46), q), `scale(${n(lerp(.5, 1.1, q) * (1 - part(p, .8 + (i % 4) * .03, .92 + (i % 4) * .026)))})`); }
    },
    // The snowy field melts down off the page.
    async leave(k) {
      k.fade(170, 'words', 'art'); k.show(); k.lift();
      await k.tween(820, (t) => { const e = t * t * (3 - 2 * t); const y = lerp(-90, k.H + 100, e); const soft = 26 + 26 * Math.sin(t * Math.PI); let d = `M-40 ${k.H + 60}V${n(y)}`; for (let x = -40; x <= k.W + 60; x += 20) d += `L${x} ${n(y + Math.sin(x / 58) * soft * .7 + Math.sin(x / 131 + 2) * soft)}`; cut(k, `${d}V${k.H + 60}z`, INK); });
    },
  },

  join: {
    step(p, _ms, k) {
      const flap = k.get('flap'); const up = part(p, .04, .28); flap.style.transform = `scaleY(${n(1 - up)})`; flap.style.opacity = up < 1 ? '1' : '0'; k.get('back').style.transform = `scaleY(${n(out(part(p, .28, .5)))})`;
      move(k.get('card'), 0, -64 * back(part(p, .4, .86)));
    },
    // The whole screen opens like the envelope did.
    async leave(k) {
      const side = k.H * .34; const tip = k.H * .62; const b = k.get('b'); cut(k, `M-40-40H${k.W + 40}V${n(side)}L${n(k.W / 2)} ${n(tip)}L-40 ${n(side)}z`, INK); b.setAttribute('d', `M-40 ${n(side)}L${n(k.W / 2)} ${n(tip)}L${k.W + 40} ${n(side)}V${k.H + 40}H-40z`); b.setAttribute('stroke', INK); b.setAttribute('stroke-width', '5');
      k.fade(130, 'words', 'art'); k.show(); k.lift(); await k.tween(640, (t) => { const e = inOut(part(t, .16, 1)); move(k.get('a'), 0, -(tip + 60) * e); move(b, 0, (k.H - side + 60) * e); });
    },
  },

  get: {
    step(p, ms, k) {
      const rattle = part(p, .06, .34); const open = back(part(p, .38, .56)); move(k.get('front'), Math.sin(ms / 16) * 3.2 * Math.sin(rattle * Math.PI), 36 * open);
      k.get('light').style.opacity = n(part(p, .36, .46)); move(k.get('drive'), 120, lerp(176, 74, out(part(p, .54, .88))));
    },
    // The light from the drawer opens like a fan until it is the page.
    async leave(k) {
      const [x, y] = k.at(120, 104); const far = k.W + k.H; k.fade(170, 'words', 'art'); k.show(); k.lift();
      await k.tween(680, (t) => { const half = Math.PI * inOut(t); let d = `M${n(x)} ${n(y)}`; for (let i = 0; i <= 16; i++) { const a = lerp(-half, half, i / 16); d += `L${n(x + Math.sin(a) * far)} ${n(y - Math.cos(a) * far)}`; } cut(k, `${all(k)}${d}z`, SUN, 6); });
    },
  },

  404: {
    step(p, ms, k) {
      const wake = part(p, .56, .64); k.get('moon').style.transform = `scale(${n(1 - Math.sin(ms / 230) * .012 * (1 - wake))},${n(1 + Math.sin(ms / 230) * .022 * (1 - wake))})`;
      for (let i = 0; i < 3; i++) { const t = (ms / 1100 + i / 3) % 1; const e = k.get(`z${i}`); e.style.opacity = n(Math.sin(t * Math.PI) * (1 - wake)); move(e, 188 + 30 * t, 62 - 58 * t, `scale(${n(.6 + .9 * t)})`); }
      k.get('eye').style.transform = `scaleY(${n(back(wake))})`; k.get('lid').style.opacity = wake > 0 ? '0' : '1'; k.get('snore').setAttribute('d', wake > 0 ? 'M116 134a4 4 0 1 0 8 0a4 4 0 1 0-8 0' : 'M114 134h12'); move(k.get('pupil'), 5 * Math.sin(part(p, .68, .98) * Math.PI * 1.5), 0);
    },
    // The night opens like an eye.
    async leave(k) {
      const x = k.W / 2; const y = k.H * .48; k.fade(150, 'words', 'art'); k.show(); k.lift();
      await k.tween(840, (q) => { const t = part(q, .15, 1); const w = lerp(0, k.W * 1.25, out(part(t, 0, .8))); const h = lerp(0, k.H * 3.4, Math.pow(t, 2.4)) + 14 * Math.sin(part(t, 0, .5) * Math.PI); cut(k, `${all(k)}M${n(x - w)} ${n(y)}Q${n(x)} ${n(y - h)} ${n(x + w)} ${n(y)}Q${n(x)} ${n(y + h)} ${n(x - w)} ${n(y)}z`, PAPER); });
    },
  },
};
