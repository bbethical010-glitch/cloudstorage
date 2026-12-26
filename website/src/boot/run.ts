/** The clock behind every loading screen: it follows what is really loading, can be skipped, and always ends. */
export const clamp = (v: number) => Math.min(1, Math.max(0, v));
/** How far `p` is between `a` and `b`, from 0 to 1. */
export const part = (p: number, a: number, b: number) => clamp((p - a) / (b - a));
export const inOut = (t: number) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);
export const out = (t: number) => 1 - Math.pow(1 - t, 3);
/** Goes a little too far and comes back. */
export const back = (t: number) => 1 + 2.7 * Math.pow(t - 1, 3) + 1.7 * Math.pow(t - 1, 2);

interface Run {
  /** Long enough to be read, and never longer than this whatever still loads. In ms. */
  min: number; max: number;
  /** The share of the loading that is done, 0 to 1. */
  share: () => number;
  /** Draws the scene at `p` (0 to 1), `ms` after it began. */
  step: (p: number, ms: number) => void;
  /** The way out: calls `lift` when the page may start its own entrance, and removes the scene. */
  leave: (lift: () => void, hurried: boolean) => void;
}

/** Resolves when the page may start its own entrance. Any tap, key or scroll hurries it along. */
export const run = (el: HTMLElement, { min, max, share, step, leave }: Run) => new Promise<void>((lift) => {
  const html = document.documentElement; const arrived = performance.now(); let start = arrived; let last = arrived; let calm = 0; let p = 0; let fast = false; let ended = false; let raf = 0;
  const skip = () => { fast = true; };
  const events = ['pointerdown', 'keydown', 'wheel', 'touchmove'] as const; events.forEach((e) => window.addEventListener(e, skip, { passive: true }));

  const end = () => {
    if (ended) return; ended = true; cancelAnimationFrame(raf); window.clearTimeout(guard); events.forEach((e) => window.removeEventListener(e, skip));
    // Reloaded half-way down the page, or in a tab nobody sees: no show, just go.
    if (document.hidden || window.scrollY > 40) {
      const finish = () => el.remove(); el.dataset.on = ''; lift(); html.classList.remove('booting');
      el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 350, fill: 'forwards' }).finished.then(finish, finish); window.setTimeout(finish, 600);
    } else leave(lift, fast);
  };
  // Animation frames stop in a background tab; this doesn't.
  const guard = window.setTimeout(end, max + 800);

  const frame = (now: number) => {
    // Nothing moves until the page's own start-up work is over (two quick frames in a row): it would stutter.
    if (calm < 2 && now - arrived < 600) { calm = now > last && now - last < 34 ? calm + 1 : 0; start = last = now; raf = requestAnimationFrame(frame); return; }
    if (!el.dataset.go) el.dataset.go = 'yes';
    const dt = Math.min(50, now - last); last = now; const spent = now - start;
    const goal = fast ? 1.02 : Math.min(1.02, (spent / min) * 1.02, spent > max ? 1.02 : 0.32 + share() * 0.7);
    p = Math.min(1, p + (goal - p) * (1 - Math.exp(-dt / (fast ? 60 : 110))));
    step(p, spent);
    if (p >= 1) end(); else raf = requestAnimationFrame(frame);
  };
  raf = requestAnimationFrame(frame);
});
