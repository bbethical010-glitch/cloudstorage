import { link } from './paths';

/**
 * The loading screen on the home page. Its drawing is in index.html, so it is there with the first paint; this file
 * moves it. A drive is pushed onto the plug of the "e", power runs round the letter, the sun comes up, the sky turns red
 * and the mark flies to its place in the menu. It follows what is really loading (the fonts and the ribbon's pictures),
 * takes at least MIN so it can be read, and never holds the page longer than MAX. Any tap, key or scroll skips it.
 * index.html decides whether it plays: on arriving and on reload, not when coming back from another page of the site.
 */
const MIN = 1400; const MAX = 3500;
const clamp = (v: number) => Math.min(1, Math.max(0, v));
const part = (p: number, a: number, b: number) => clamp((p - a) / (b - a));
const inOut = (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
const out = (t: number) => 1 - Math.pow(1 - t, 3);

export const RIBBON = ['photos', 'film', 'send', 'family', 'bin', 'drive', 'app-home', 'app-files', 'app-phone', 'app-sharing', 'app-moving', 'app-bin'].map((n) => link(`/ribbon/${n}.webp`));

/** Fetched and decoded ahead, so no picture is unpacked in the middle of a scroll. Kept, or the browser may drop them. */
const kept: HTMLImageElement[] = [];
function load(tell: (share: number) => void) {
  const jobs: Promise<unknown>[] = RIBBON.map((src) => { const img = new Image(); img.src = src; kept.push(img); return img.decode(); });
  jobs.push(document.fonts.load('400 100px Anton'), document.fonts.load('700 16px "Space Grotesk"'));
  let done = 0; jobs.forEach((j) => j.catch(() => undefined).then(() => tell(++done / jobs.length)));
}

function play(): Promise<void> {
  // index.html shows the plain page if this script is very late; take that back.
  document.getElementById('en-bare')?.remove();
  const html = document.documentElement; const el = document.getElementById('en-boot');
  if (!el || !html.classList.contains('booting')) { if (html.dataset.page === 'index') load(() => undefined); return Promise.resolve(); }
  const get = <T extends Element>(name: string) => el.querySelector<T>(`[data-b=${name}]`)!;
  const mark = get<SVGSVGElement>('mark'); const drive = get<SVGGElement>('drive'); const sun = get<SVGPathElement>('sun'); const ring = get<SVGPathElement>('ring'); const bar = get<SVGPathElement>('bar');
  const red = get<HTMLElement>('red'); const words = get<HTMLElement>('words'); const night = get<HTMLElement>('night');
  return new Promise((lift) => {
    let share = 0; load((s) => { share = s; });
    let start = performance.now(); let last = start; const arrived = start; let calm = 0; let p = 0; let fast = false; let ended = false; let raf = 0;
    const skip = () => { fast = true; };
    const events = ['pointerdown', 'keydown', 'wheel', 'touchmove'] as const; events.forEach((e) => window.addEventListener(e, skip, { passive: true }));

    const end = () => {
      if (ended) return; ended = true; cancelAnimationFrame(raf); window.clearTimeout(guard); events.forEach((e) => window.removeEventListener(e, skip));
      const finish = () => el.remove();
      // Reloaded half-way down the page, or in a tab nobody sees: no show, just go.
      if (document.hidden || window.scrollY > 40) { el.dataset.on = ''; lift(); html.classList.remove('booting'); el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 350, fill: 'forwards' }).finished.then(finish, finish); window.setTimeout(finish, 600); return; }
      const m = mark.getBoundingClientRect(); const cx = m.left + m.width * 0.43; const cy = m.top + m.height * 0.5; const far = Math.hypot(Math.max(cx, innerWidth - cx), Math.max(cy, innerHeight - cy)) + 20;
      words.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 200, fill: 'forwards' });
      drive.animate([{ transform: 'translateX(0px)' }, { transform: 'translateX(320px)' }], { duration: 620, easing: 'cubic-bezier(.6,0,.8,.4)', fill: 'forwards' });
      red.animate([{ clipPath: `circle(0px at ${cx}px ${cy}px)` }, { clipPath: `circle(${far}px at ${cx}px ${cy}px)` }], { duration: 720, easing: 'cubic-bezier(.6,0,.2,1)', fill: 'forwards' });
      window.setTimeout(() => {
        // The red field and the page's own first sky are the same colour, so only the clouds seem to appear.
        const home = document.querySelector('.en-nav .en-mark-logo')?.getBoundingClientRect(); el.dataset.on = ''; lift(); html.classList.remove('booting');
        night.style.visibility = drive.style.visibility = 'hidden'; red.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 420, easing: 'ease-out', fill: 'forwards' });
        const fly = home?.width ? mark.animate([{ transform: 'none' }, { transform: `translate(${home.left - m.left}px,${home.top - m.top}px) scale(${home.width / m.width})` }], { duration: 820, easing: 'cubic-bezier(.65,0,.15,1)', fill: 'forwards' }) : null;
        (fly?.finished ?? Promise.resolve()).then(finish, finish); window.setTimeout(finish, 1200);
      }, 640);
    };
    // Animation frames stop in a background tab; this doesn't.
    const guard = window.setTimeout(end, MAX + 800);

    const frame = (now: number) => {
      // Nothing moves until the page's own start-up work is over (two quick frames in a row): it would stutter.
      if (calm < 2 && now - arrived < 600) { calm = now > last && now - last < 34 ? calm + 1 : 0; start = last = now; raf = requestAnimationFrame(frame); return; }
      if (!el.dataset.go) el.dataset.go = 'yes';
      const dt = Math.min(50, now - last); last = now; const spent = now - start;
      const goal = fast ? 1.02 : Math.min(1.02, (spent / MIN) * 1.02, spent > MAX ? 1.02 : 0.32 + share * 0.7);
      p = Math.min(1, p + (goal - p) * (1 - Math.exp(-dt / (fast ? 60 : 110))));
      const push = part(p, 0, 0.3); const power = inOut(part(p, 0.28, 0.82)); const rise = out(part(p, 0.4, 1)); const hit = part(p, 0.24, 0.42);
      drive.style.transform = `translateX(${(170 * (1 - inOut(push))).toFixed(2)}px)`;
      mark.style.transform = `translateX(${(-Math.sin(hit * Math.PI) * 9 * (1 - hit)).toFixed(2)}px)`;
      ring.style.strokeDashoffset = bar.style.strokeDashoffset = String(1 - power); ring.style.opacity = bar.style.opacity = power > 0 ? '1' : '0';
      sun.style.transform = `translateY(${(25 * (1 - rise)).toFixed(2)}px)`;
      const say = p < 0.3 ? 'Plugging in' : p < 0.9 ? 'Waking up' : 'Here we go'; if (words.textContent !== say) words.textContent = say;
      if (p >= 1) end(); else raf = requestAnimationFrame(frame);
    };
    raf = requestAnimationFrame(frame);
  });
}

/** Resolves when the page may start its own entrance: at once, or when the loading screen lifts. */
export const booted: Promise<void> = typeof document === 'undefined' ? Promise.resolve() : play();
