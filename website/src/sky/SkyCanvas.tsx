import { useEffect, useRef } from 'react';
import { booted } from '../lib/boot';
import { mix, shadowOn, type Sky, type Weather } from './skies';

/** Extra scenes on top of the nine states: files that rain into a drive or just fall, and rain that an umbrella keeps off. */
export type Scene = Weather | 'files' | 'papers' | 'umbrella';

/** Sent by a weather symbol when it is poked, so the sky answers: lightning, a shooting star, a gust, a clear patch. */
export const poke = (el: Element | null) => el?.closest('[data-sky]')?.dispatchEvent(new CustomEvent('sky-poke'));

const TAU = Math.PI * 2;
const rand = (a: number, b: number) => a + Math.random() * (b - a);
const TINTS = ['#F8E9BD', '#D9E5F4', '#F6DEDB', '#D5EBDD', '#E6DDF1', '#FFFFFF'];

/**
 * How much detail this device can draw: 0 all of it, 1 a coarser picture, 2 also half the shapes, 3 a still picture.
 * It goes up when frames take longer than about 1/25 s on average, so a slow phone gets a simpler sky, not one that
 * stutters below 24 frames a second. A phone that saves its battery runs at a steady 30, and that is fine. Every sky of the visit shares it.
 */
let thrift = 0;
/** A shape drawn once and stamped from then on. Its parts overlap in the stamp, so when it fades it fades as one. */
const stamp = (w: number, h: number, scale: number, paint: (g: CanvasRenderingContext2D) => void) => {
  const c = document.createElement('canvas'); c.width = Math.ceil(w * scale); c.height = Math.ceil(h * scale);
  const g = c.getContext('2d')!; g.scale(scale, scale); g.translate(w / 2, h / 2); paint(g); return c;
};
const smooth = (v: number) => { const t = Math.min(1, Math.max(0, v)); return t * t * (3 - 2 * t); };

interface P { x: number; y: number; vx: number; vy: number; s: number; r: number; vr: number; k: number }

/**
 * The moving sky behind a coloured field. One canvas, plain 2D drawing, at most a few hundred shapes. It follows the
 * pointer anywhere over its section, sleeps when off screen, and draws a single still picture under reduced motion.
 */
export function SkyCanvas({ scene, sky, onCatch, rest = [.8, .86] }: { scene: Scene; sky: Sky; onCatch?: () => void; /** Where the umbrella waits, as parts of the section. */ rest?: [number, number] }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const caught = useRef(onCatch);
  caught.current = onCatch;

  useEffect(() => {
    const canvas = ref.current; const host = canvas?.closest('[data-sky]') as HTMLElement | null; const g = canvas?.getContext('2d');
    if (!canvas || !host || !g) return;
    const still = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    let W = 0; let H = 0; let ps: P[] = []; let raf = 0; let last = 0; let t = 0; let seen = true; let open = false;
    const mouse = { x: -999, y: -999, vx: 0, vy: 0, on: false };
    let bolt: { img: HTMLCanvasElement; age: number } | null = null;
    const solidCloud = mix(sky.field, sky.soft, .75); const cloudPath = new Path2D('M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z');
    const pw = scene === 'waiting' ? 40 : 38; const ph = scene === 'waiting' ? 52 : 48; let papers: HTMLCanvasElement[] = []; let flake: HTMLCanvasElement | null = null;
    let gust = 0; let rings: { x: number; y: number; r: number }[] = []; const splashes: P[] = [];
    // Fog is its own picture, so wiping it leaves a hole that slowly closes.
    const fog = document.createElement('canvas'); const fg = fog.getContext('2d')!;

    /** An umbrella that waits on the left has no room beside the words on a small screen: it goes under them. */
    const under = () => scene === 'umbrella' && rest[0] < .5 && W < 960;
    const area = () => (W * H) / 10000;
    const make = (anywhere: boolean): P => {
      const p: P = { x: rand(0, W), y: anywhere ? rand(0, H) : rand(-80, -10), vx: 0, vy: 0, s: rand(.6, 1.4), r: rand(-.5, .5), vr: rand(-.02, .02), k: Math.floor(rand(0, 6)) };
      if (scene === 'needs') { p.vy = rand(.4, 1.3); p.vx = rand(-.2, .2); }
      else if (scene === 'files' || scene === 'papers') { p.vy = rand(1.6, 3.2); p.s = rand(.8, 1.35); }
      else if (scene === 'waiting') { p.vx = rand(1.5, 4); p.y = rand(0, H); p.x = anywhere ? rand(0, W) : -60; }
      else if (scene === 'busy' || scene === 'umbrella' || scene === 'nofolder') p.vy = rand(9, 15);
      return p;
    };
    const count = () => Math.round({ busy: area() * 1.1, umbrella: area() * 1.6, nofolder: area() * .5, files: Math.min(26, 8 + area() * .16), papers: Math.min(22, 7 + area() * .12), needs: area() * .8, off: area() * .9, waiting: Math.min(22, 6 + area() * .12) }[scene as string] ?? 0);

    const layFog = (alpha: number) => {
      for (let i = 0; i < 7; i++) {
        fg.globalAlpha = alpha; fg.fillStyle = i % 2 ? sky.soft : '#D4D6D3';
        const y = (H / 7) * i - 10; fg.beginPath(); fg.moveTo(0, y);
        for (let x = 0; x <= W + 40; x += 40) fg.lineTo(x, y + Math.sin(x / 150 + i * 1.7) * 18);
        fg.lineTo(W, y + H / 7 + 44); fg.lineTo(0, y + H / 7 + 44); fg.fill();
      }
      fg.globalAlpha = 1;
    };
    const size = () => {
      const box = canvas.getBoundingClientRect(); if (!box.width || !box.height) return;
      const d = thrift ? 1 : Math.min(2, window.devicePixelRatio || 1); const same = W === box.width && H === box.height;
      W = box.width; H = box.height; const n = thrift > 1 ? count() / 2 : count(); canvas.width = W * d; canvas.height = H * d; g.setTransform(d, 0, 0, d, 0, 0);
      if (same) ps.length = Math.min(ps.length, Math.ceil(n)); else ps = Array.from({ length: Math.ceil(n) }, () => make(true));
      if (scene === 'files' || scene === 'papers' || scene === 'waiting') papers = TINTS.map((tint) => stamp(pw + 4, ph + 4, d * 1.4, (s) => paperOn(s, tint)));
      if (scene === 'needs') flake = stamp(18, 18, d * 1.4, (s) => { s.fillStyle = '#FFFFFF'; s.strokeStyle = sky.line; s.lineWidth = 2; s.beginPath(); s.arc(0, 0, 7, 0, TAU); s.fill(); s.stroke(); });
      if (scene === 'offline' && !same) { fog.width = W; fog.height = H; layFog(.95); }
      if (still || !raf) draw(0);
    };

    const line = (x1: number, y1: number, x2: number, y2: number) => { g.beginPath(); g.moveTo(x1, y1); g.lineTo(x2, y2); g.stroke(); };
    const paperOn = (s: CanvasRenderingContext2D, tint: string) => {
      const w = pw; const h = ph; s.fillStyle = tint; s.strokeStyle = '#222629'; s.lineWidth = 2; s.lineJoin = 'round'; s.lineCap = 'round';
      const f = w * .32; s.beginPath(); s.moveTo(-w / 2, -h / 2); s.lineTo(w / 2 - f, -h / 2); s.lineTo(w / 2, -h / 2 + f); s.lineTo(w / 2, h / 2); s.lineTo(-w / 2, h / 2); s.closePath(); s.fill(); s.stroke();
      s.beginPath(); s.moveTo(w / 2 - f, -h / 2); s.lineTo(w / 2 - f, -h / 2 + f); s.lineTo(w / 2, -h / 2 + f); s.stroke();
      s.lineWidth = 1.5; s.beginPath(); for (let i = 0; i < 3; i++) { s.moveTo(-w * .3, h * (-.02 + i * .16)); s.lineTo(w * (i === 2 ? .05 : .28), h * (-.02 + i * .16)); } s.stroke();
    };
    const paper = (p: P) => {
      // Papers fade while they pass behind words: the left half on a wide screen, the upper part on a phone.
      const clear = smooth(W < 900 ? (p.y / H - .56) / .12 : (p.x / W - .5) / .12);
      g.save(); g.globalAlpha = .16 + .84 * clear; g.translate(p.x, p.y); g.rotate(p.r); g.scale(p.s, p.s);
      g.drawImage(papers[p.k], -(pw + 4) / 2, -(ph + 4) / 2, pw + 4, ph + 4); g.restore();
    };
    const cloudAt = (x: number, y: number, s: number) => { g.save(); g.fillStyle = solidCloud; g.translate(x, y); g.scale(s, s); g.fill(cloudPath); g.restore(); };
    const strike = (x: number, y: number) => {
      const pts: [number, number][] = [[x + rand(-120, 120), -10]]; const steps = 7;
      for (let i = 1; i < steps; i++) pts.push([pts[0][0] + (x - pts[0][0]) * (i / steps) + rand(-34, 34), (y * i) / steps]);
      pts.push([x, y]);
      const img = document.createElement('canvas'); img.width = W; img.height = H; const s = img.getContext('2d')!; s.lineJoin = 'miter';
      for (const [c, w] of [[sky.line, 15], [sky.sun, 9]] as const) { s.strokeStyle = c; s.lineWidth = w; s.beginPath(); pts.forEach(([px, py], i) => (i ? s.lineTo(px, py) : s.moveTo(px, py))); s.stroke(); }
      bolt = { img, age: 0 };
    };

    const draw = (dt: number) => {
      g.clearRect(0, 0, W, H);
      const f = dt / 16.7; t += dt / 1000;
      const mx = mouse.x; const my = mouse.y;
      if (scene === 'on' || scene === 'local' || scene === 'starting') {
        // Flat clouds pass behind everything; rings spread wherever the visitor touches the sky.
        [[.02, .62, 1.5, 7], [.36, .06, .9, 11], [.68, .5, 1.9, 5], [.86, .02, 1.1, 9]].forEach(([x, y, s, v], i) => {
          const w = 200 * s; const px = ((x * W + t * v + w) % (W + w * 1.4)) - w; const push = mouse.on ? (mx / W - .5) * -26 * s : 0;
          cloudAt(px + push, y * H + Math.sin(t / 3 + i) * 6, s);
        });
        g.strokeStyle = sky.soft; g.lineWidth = 6;
        rings = rings.filter((r) => r.r < 420); rings.forEach((r) => { r.r += 5 * f; g.globalAlpha = Math.max(0, 1 - r.r / 420); g.beginPath(); g.arc(r.x, r.y, r.r, 0, TAU); g.stroke(); }); g.globalAlpha = 1;
      } else if (scene === 'busy' || scene === 'umbrella' || scene === 'nofolder') {
        g.strokeStyle = scene === 'umbrella' ? '#FFFFFF' : sky.fg; g.lineCap = 'round'; g.lineWidth = 2.5; g.globalAlpha = scene === 'busy' ? .5 : .28;
        // Rain runs off a dome around the pointer: wide for the umbrella, small for a finger.
        const R = scene === 'umbrella' ? 120 : 62; 
        const open = mouse.on || scene === 'umbrella'; const cx = mouse.on ? mx : Math.max(R + 14, Math.min(W - R - 14, (under() ? .5 : rest[0]) * W)) + Math.sin(t) * 8; const cy = mouse.on ? (scene === 'umbrella' ? my - 18 : my) : under() ? H - 92 : rest[1] * H;
        // All drops and splashes are one stroke, so where they cross they don't add up.
        g.beginPath();
        for (const p of ps) {
          p.y += p.vy * f; p.x += p.vx * f; p.vx *= .94;
          const dx = p.x - cx; const dy = p.y - cy;
          if (open && dy < 6 && dx * dx + dy * dy < R * R) { const side = dx < 0 ? -1 : 1; p.vx = side * rand(3, 7); p.y = cy - Math.sqrt(Math.max(0, R * R - dx * dx)); if (splashes.length < 70) splashes.push({ ...p, vx: side * rand(.5, 3), vy: rand(-3, -1), s: 1 }); }
          if (p.y > H + 20) Object.assign(p, make(false));
          g.moveTo(p.x, p.y); g.lineTo(p.x - p.vx * .6, p.y - 13 * p.s);
        }
        for (let i = splashes.length - 1; i >= 0; i--) { const s = splashes[i]; s.x += s.vx * f; s.y += s.vy * f; s.vy += .22 * f; s.s -= .035 * f; if (s.s <= 0) splashes.splice(i, 1); else { g.moveTo(s.x, s.y); g.lineTo(s.x - s.vx * 1.6 * s.s, s.y - s.vy * 1.6 * s.s); } }
        g.stroke(); g.globalAlpha = 1;
        if (scene === 'umbrella') {
          g.save(); g.translate(cx, cy); g.rotate(Math.max(-.3, Math.min(.3, mouse.vx * .012))); g.lineWidth = 4; g.lineJoin = 'round'; g.strokeStyle = '#222629';
          g.lineWidth = 7; g.beginPath(); g.moveTo(0, -R + 8); g.lineTo(0, 70); g.arc(-14, 70, 14, 0, Math.PI); g.stroke(); g.lineWidth = 4;
          [['#E9BE4C', -1, -.36], ['#F0F0ED', -.36, .36], ['#E9BE4C', .36, 1]].forEach(([c, a, b]) => { const x1 = Number(a) * R; const x2 = Number(b) * R; g.fillStyle = String(c); g.beginPath(); g.moveTo(0, -R + 8); g.quadraticCurveTo(x1 * .98, -R * .92, x1, 0); g.quadraticCurveTo((x1 + x2) / 2, -20, x2, 0); g.quadraticCurveTo(x2 * .98, -R * .92, 0, -R + 8); g.fill(); g.stroke(); });
          g.restore();
        }
        if (bolt) {
          bolt.age += dt; const a = Math.max(0, 1 - bolt.age / 620);
          g.fillStyle = sky.sun; g.globalAlpha = a * .16; g.fillRect(0, 0, W, H); g.globalAlpha = a; g.drawImage(bolt.img, 0, 0);
          g.globalAlpha = 1; if (a <= 0) bolt = null;
        }
      } else if (scene === 'papers') {
        // The pointer blows them aside.
        for (const p of ps) { p.y += p.vy * f; p.r += p.vr * f; p.x += Math.sin(t + p.k) * .5 * f; const dx = p.x - mx; const dy = p.y - my; const far = Math.hypot(dx, dy); if (mouse.on && far < 150) { p.x += (dx / (far + 1)) * 5 * f; p.r += .04 * f; } if (p.y > H + 60) Object.assign(p, make(false)); paper(p); }
      } else if (scene === 'files') {
        const bx = mouse.on ? Math.max(70, Math.min(W - 70, mx)) : W * .5 + Math.sin(t * .7) * W * .22; const by = H - 58;
        for (const p of ps) {
          p.y += p.vy * f; p.r += p.vr * f; p.x += Math.sin(t + p.k) * .5 * f;
          const dx = bx - p.x; if (p.y > by - 210 && Math.abs(dx) < 120) { p.x += dx * .07 * f; p.s = Math.max(.35, p.s - .018 * f); }
          if (p.y > by - 6 && p.y < by + 40 && Math.abs(bx - p.x) < 42) { rings.push({ x: bx, y: by, r: 26 }); caught.current?.(); Object.assign(p, make(false)); }
          else if (p.y > H + 60) Object.assign(p, make(false));
          paper(p);
        }
        g.strokeStyle = '#E9BE4C'; g.lineWidth = 4; rings = rings.filter((r) => r.r < 90); rings.forEach((r) => { r.r += 3 * f; g.globalAlpha = 1 - r.r / 90; g.beginPath(); g.arc(r.x, r.y, r.r, Math.PI, TAU); g.stroke(); }); g.globalAlpha = 1;
        // The drive that catches them: plug up, like the one in your drawer.
        g.save(); g.translate(bx, by); g.lineWidth = 3; g.lineJoin = 'round'; g.strokeStyle = '#222629';
        g.fillStyle = shadowOn(sky.field); g.beginPath(); g.roundRect(-42, 4, 92, 64, 10); g.fill();
        g.fillStyle = '#F0F0ED'; g.beginPath(); g.rect(-24, -22, 48, 24); g.fill(); g.stroke(); g.fillStyle = '#222629'; g.fillRect(-14, -14, 9, 8); g.fillRect(5, -14, 9, 8);
        g.fillStyle = '#C9362B'; g.beginPath(); g.roundRect(-46, 0, 92, 64, 10); g.fill(); g.stroke(); g.fillStyle = '#E9BE4C'; g.beginPath(); g.arc(28, 18, 6, 0, TAU); g.fill(); g.stroke(); g.restore();
      } else if (scene === 'needs') {
        for (const p of ps) {
          p.y += (p.vy + gust * .2) * f; p.x += (p.vx + Math.sin(t + p.k + p.y / 60) * .5) * f;
          const dx = p.x - mx; const dy = p.y - my; const d = Math.hypot(dx, dy);
          // Warm fingers: snow near the pointer melts away and falls again from the top.
          if (mouse.on && d < 110) { p.s -= .05 * f; if (p.s <= .1) Object.assign(p, make(false)); }
          if (p.y > H + 12) Object.assign(p, make(false));
          const r = 7 * p.s; g.globalAlpha = W >= 900 ? .45 + .55 * smooth((p.x / W - .44) / .12) : 1; g.drawImage(flake!, p.x - r, p.y - r, 2 * r, 2 * r); g.globalAlpha = 1;
        }
      } else if (scene === 'off') {
        g.fillStyle = sky.sun; g.strokeStyle = sky.sun; g.lineWidth = 1.5; const near: P[] = [];
        for (const p of ps) {
          const tw = .55 + .45 * Math.sin(t * (1 + p.s) + p.k); const r = (p.s > 1.2 ? 5 : 2.2) * p.s * (still ? 1 : tw); g.globalAlpha = .35 + .6 * tw;
          g.beginPath(); g.moveTo(p.x, p.y - r * 1.8); g.lineTo(p.x + r * .8, p.y); g.lineTo(p.x, p.y + r * 1.8); g.lineTo(p.x - r * .8, p.y); g.fill();
          if (mouse.on && Math.hypot(p.x - mx, p.y - my) < 170) near.push(p);
        }
        // Stars near the pointer join up into a constellation.
        near.sort((a, b) => a.x - b.x); g.globalAlpha = .7; g.beginPath(); near.forEach((p, i) => (i ? g.lineTo(p.x, p.y) : g.moveTo(p.x, p.y))); g.stroke(); g.globalAlpha = 1;
        for (let i = splashes.length - 1; i >= 0; i--) { const s = splashes[i]; s.x += s.vx * f; s.y += s.vy * f; s.s -= .012 * f; if (s.s <= 0 || s.x > W + 200) { splashes.splice(i, 1); continue; } g.globalAlpha = Math.min(1, s.s); g.lineWidth = 4; g.lineCap = 'round'; line(s.x, s.y, s.x - s.vx * 9, s.y - s.vy * 9); g.globalAlpha = 1; }
      } else if (scene === 'waiting') {
        gust *= .97; g.strokeStyle = sky.soft; g.lineWidth = 5; g.lineCap = 'round';
        for (let i = 0; i < 9; i++) {
          const y = ((i + .5) / 9) * H; g.beginPath();
          for (let x = -20; x <= W + 20; x += 24) { const d = Math.hypot(x - mx, y - my); const bend = mouse.on && d < 190 ? (1 - d / 190) * 46 * (y < my ? -1 : 1) : 0; const yy = y + Math.sin(x / 120 - t * (1.6 + gust * .2) + i) * (9 + gust * 1.4) + bend; if (x < 0) g.moveTo(x, yy); else g.lineTo(x, yy); }
          g.setLineDash([W * .32, W * .2]); g.lineDashOffset = -t * (90 + i * 12) - i * 160; g.stroke();
        }
        g.setLineDash([]);
        for (const p of ps) {
          const dx = p.x - mx; const dy = p.y - my; const d = Math.hypot(dx, dy) || 1; if (mouse.on && d < 170) { p.vx += (mouse.vx * .05 + dx / d * .5) * f; p.vy += (mouse.vy * .05 + dy / d * .5) * f; p.vr += mouse.vx * .0008; }
          p.vx += (2.4 + gust - p.vx) * .02 * f; p.vy += Math.sin(t * 1.4 + p.k + p.x / 90) * .05 * f; p.vy *= .97; p.vr *= .985;
          p.x += p.vx * f; p.y += p.vy * f; p.r += (p.vr + p.vx * .003) * f;
          if (p.x > W + 60) Object.assign(p, make(false)); if (p.y < -60) p.y = H + 40; if (p.y > H + 60) p.y = -40;
          paper(p);
        }
      } else if (scene === 'offline') {
        if (!still) layFog(.011 * f);
        if (mouse.on) { fg.globalCompositeOperation = 'destination-out'; const hole = fg.createRadialGradient(mx, my, 10, mx, my, 120); for (let i = 0; i <= 8; i++) hole.addColorStop(i / 8, `rgba(0,0,0,${(.9 * (1 - smooth(i / 8))).toFixed(3)})`); fg.fillStyle = hole; fg.beginPath(); fg.arc(mx, my, 120, 0, TAU); fg.fill(); fg.globalCompositeOperation = 'source-over'; }
        rings = rings.filter((r) => r.r < Math.max(W, H)); rings.forEach((r) => { r.r += 16 * f; fg.globalCompositeOperation = 'destination-out'; fg.beginPath(); fg.arc(r.x, r.y, r.r, 0, TAU); fg.fill(); fg.globalCompositeOperation = 'source-over'; });
        g.drawImage(fog, 0, 0, W, H);
      }
      mouse.vx *= .85; mouse.vy *= .85;
    };

    // The average gap between frames, from the first quiet moment on. A tab that was asleep doesn't count.
    let pace = 16.7; let frames = 0; let level = thrift;
    const tick = (now: number) => {
      const gap = now - (last || now); last = now;
      if (++frames > 10 && gap > 0 && gap < 400) pace += (Math.min(gap, 100) - pace) * .08;
      if (pace > 39 && thrift < 3) thrift++;
      // Another sky on the page may have been the one to notice.
      if (thrift !== level) { level = thrift; pace = 16.7; frames = 0; size(); if (level === 3) { draw(0); raf = 0; return; } }
      draw(Math.min(50, gap)); raf = seen && open ? requestAnimationFrame(tick) : 0;
    };
    const wake = () => { if (!still && thrift < 3 && seen && open && !raf) { last = 0; raf = requestAnimationFrame(tick); } };
    const move = (e: PointerEvent) => { const b = canvas.getBoundingClientRect(); const x = e.clientX - b.left; const y = e.clientY - b.top; if (mouse.on) { mouse.vx = x - mouse.x; mouse.vy = y - mouse.y; } mouse.x = x; mouse.y = y; mouse.on = true; };
    const act = (x: number, y: number) => {
      if (scene === 'nofolder') strike(x, y); else if (scene === 'waiting') gust = 16; else if (scene === 'off') splashes.push({ x, y, vx: rand(13, 18), vy: rand(5, 8), s: 1, r: 0, vr: 0, k: 0 });
      else if (scene === 'needs') gust = 0; else if (rings.length < 12) rings.push({ x, y, r: 12 });
      if ((still || thrift === 3) && scene === 'offline') { fg.clearRect(0, 0, W, H); rings = []; draw(0); }
    };
    const down = (e: PointerEvent) => { move(e); if (!(e.target as Element).closest('a,button,input,textarea,select,label')) act(mouse.x, mouse.y); };
    const leave = () => { mouse.on = false; };
    const poked = () => act(rand(W * .45, W * .75), scene === 'off' ? H * .2 : H * .5);
    const io = new IntersectionObserver(([e]) => { seen = e.isIntersecting; wake(); }); io.observe(canvas);
    const ro = new ResizeObserver(size); ro.observe(canvas);
    host.addEventListener('pointermove', move, { passive: true }); host.addEventListener('pointerdown', down, { passive: true }); host.addEventListener('pointerleave', leave); host.addEventListener('pointercancel', leave); host.addEventListener('sky-poke', poked);
    // Under a loading screen it waits as a still picture, so the scene has the device to itself.
    size(); void booted.then(() => { open = true; wake(); });
    return () => {
      open = false;
      // The old weather fades out over the new one.
      if (canvas.isConnected && canvas.width && !still) {
        const ghost = canvas.cloneNode() as HTMLCanvasElement; ghost.getContext('2d')?.drawImage(canvas, 0, 0); canvas.after(ghost);
        const gone = () => ghost.remove(); ghost.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 650, easing: 'ease-out', fill: 'forwards' }).finished.then(gone, gone);
        canvas.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 650, easing: 'ease-in' });
      }
      cancelAnimationFrame(raf); io.disconnect(); ro.disconnect(); host.removeEventListener('pointermove', move); host.removeEventListener('pointerdown', down); host.removeEventListener('pointerleave', leave); host.removeEventListener('pointercancel', leave); host.removeEventListener('sky-poke', poked); };
  }, [scene, sky, rest[0], rest[1]]);

  return <canvas ref={ref} aria-hidden className="en-sky-canvas" />;
}
