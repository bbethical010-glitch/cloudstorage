import { useEffect, useRef } from 'react';
import { useMediaQuery, useReducedMotion } from '../lib/hooks';
import { HeroCopy } from './HeroCopy';
import { HeroStage } from './HeroStage';
import { INTRO_AT, SPLASH } from './Splash';

/** Full screen under the floating nav: the panel is the plan, the copy sits on its quiet left, the phone beside it. */
export function Hero() {
  const sectionRef = useRef<HTMLElement>(null);
  const copyRef = useRef<HTMLDivElement>(null);
  const reduceMotion = useReducedMotion();
  const small = useMediaQuery(SPLASH.skip);
  const start = reduceMotion || small ? 0 : INTRO_AT;

  // On phones the phone sits under the copy, so the copy's real bottom edge is kept in a variable.
  useEffect(() => {
    const section = sectionRef.current;
    const copy = copyRef.current;
    if (!section || !copy) return;
    const measure = () => section.style.setProperty('--en-copy-bottom', `${Math.round(copy.getBoundingClientRect().bottom - section.getBoundingClientRect().top)}px`);
    const observer = new ResizeObserver(measure);
    observer.observe(copy);
    observer.observe(section);
    measure();
    document.fonts?.ready.then(measure);
    return () => observer.disconnect();
  }, []);

  return (
    <section ref={sectionRef} aria-labelledby="en-title" className="en-panel">
      <HeroStage reduceMotion={reduceMotion} start={start} />
      <div className="en-frame en-layout pointer-events-none relative">
        <div className="en-inset w-full">
          <div ref={copyRef} className="en-container">
            <HeroCopy reduceMotion={reduceMotion} start={start} />
          </div>
        </div>
      </div>
    </section>
  );
}
