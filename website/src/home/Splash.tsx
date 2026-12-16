import { animate, m } from 'motion/react';
import { useEffect, useRef, useState } from 'react';
import { Wordmark } from '../components/Wordmark';
import { EASE_OUT, useMediaQuery, useReducedMotion } from '../lib/hooks';

export const SPLASH = { hold: 1.7, shrink: 0.9, fade: 0.45, skip: '(max-width: 767px)' };
/** The hero's entrances start as the splash lands in the phone. */
export const INTRO_AT = SPLASH.hold + SPLASH.shrink * 0.6;

/**
 * The app's boot screen over the whole page: the "enablit" wordmark drawing itself. It then closes down onto the
 * phone's screen as a rounded clip and fades, so the boot screen becomes the app. Skipped on phones and under
 * reduced motion (the CSS also hides it below 768px, so it never flashes before hydration there).
 */
export function Splash() {
  const [done, setDone] = useState(false);
  const layerRef = useRef<HTMLDivElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);
  const reduceMotion = useReducedMotion();
  const small = useMediaQuery(SPLASH.skip);
  const skip = reduceMotion || small;

  useEffect(() => {
    const layer = layerRef.current;
    const content = contentRef.current;
    if (!layer || !content || skip) return;
    let cancelled = false;
    let current: { stop: () => void } | null = null;
    const play = async () => {
      await new Promise((r) => setTimeout(r, SPLASH.hold * 1000));
      if (cancelled) return;
      const screen = layer.parentElement?.querySelector('.en-screen')?.getBoundingClientRect();
      const width = window.innerWidth;
      const height = window.innerHeight;
      if (screen && screen.bottom < height + 20) {
        const inset = [screen.top, width - screen.right, height - screen.bottom, screen.left];
        const target = `inset(${inset.map((v) => `${Math.round(v)}px`).join(' ')} round ${Math.round(screen.width * 0.13)}px)`;
        animate(content, { transform: ['scale(1)', 'scale(0.42)'], opacity: 0 }, { duration: SPLASH.shrink * 0.7, ease: EASE_OUT });
        current = animate(layer, { clipPath: ['inset(0px 0px 0px 0px round 0px)', target] }, { duration: SPLASH.shrink, ease: [0.76, 0, 0.24, 1] });
        await current;
      }
      if (cancelled) return;
      current = animate(layer, { opacity: 0 }, { duration: SPLASH.fade, ease: 'easeOut' });
      await current;
      if (!cancelled) setDone(true);
    };
    play();
    return () => { cancelled = true; current?.stop(); };
  }, [skip]);

  if (done || skip) return null;
  return (
    <div ref={layerRef} aria-hidden className="en-splash fixed inset-0 z-[70] grid place-items-center">
      <div ref={contentRef} className="flex flex-col items-center">
        <Wordmark className="w-[min(420px,70vw)]" label="" />
        <m.span initial={{ opacity: 0 }} animate={{ opacity: 0.7 }} transition={{ duration: 0.6, delay: 0.4 }} className="mt-6 font-mono text-[13px]">
          Waking up your cloud…
        </m.span>
      </div>
    </div>
  );
}
