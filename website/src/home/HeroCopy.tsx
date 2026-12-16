import { AnimatePresence, m } from 'motion/react';
import { Ban, HardDrive, PlayCircle, Usb } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { CtaButton } from '../components/CtaButton';
import { PlayIcon } from '../components/StoreIcons';
import { APP, STORES, WHATS_NEW } from '../config';
import { EASE_OUT, useHydrated } from '../lib/hooks';

const HEADLINE = 'Your drives,';
// The longest phrase sets the headline size (.en-title: 100cqi / 8.6), so keep each at 15 characters or fewer.
const PHRASES = ['online.', 'in any browser.', 'without a NAS.', 'still yours.'];
const PHRASE_EVERY = 2.8;

/** Starts at 1% so the text is painted (under the splash) on first load and counts for LCP. */
const HIDDEN = { opacity: 0.01, transform: 'translateY(16px)' };
const rise = (delay: number, ready: boolean) => ({
  initial: HIDDEN,
  animate: ready ? { opacity: 1, transform: 'translateY(0px)' } : HIDDEN,
  transition: { duration: 0.7, delay, ease: EASE_OUT },
});

/** Calls `run` every `every` ms (first after `first` ms), only while `target` is on screen and the tab is visible. */
function repeatWhileShown(target: Element, every: number, first: number, run: () => void) {
  let timer: ReturnType<typeof setTimeout> | undefined;
  let onScreen = true;
  let due = first;
  let since = 0;
  const schedule = () => { since = performance.now(); timer = setTimeout(() => { run(); due = every; schedule(); }, due); };
  const sync = () => {
    const go = onScreen && !document.hidden;
    if (go && timer === undefined) schedule();
    else if (!go && timer !== undefined) { clearTimeout(timer); timer = undefined; due = Math.max(0, due - (performance.now() - since)); }
  };
  const io = new IntersectionObserver(([e]) => { onScreen = e.isIntersecting; sync(); });
  schedule();
  io.observe(target);
  document.addEventListener('visibilitychange', sync);
  return () => { clearTimeout(timer); io.disconnect(); document.removeEventListener('visibilitychange', sync); };
}

/** One phrase, word by word: each word rises out of a soft blur, and leaves drifting up into one. */
function Phrase({ text }: { text: string }) {
  return (
    <span className="en-phrase inline-flex flex-wrap gap-x-[0.26em]">
      {text.split(' ').map((word, i) => (
        <m.span
          key={`${word}-${i}`}
          initial={{ opacity: 0, transform: 'translateY(0.35em)', filter: 'blur(10px)' }}
          animate={{ opacity: 1, transform: 'translateY(0px)', filter: 'blur(0px)' }}
          exit={{ opacity: 0, transform: 'translateY(-0.3em)', filter: 'blur(10px)', transition: { duration: 0.4, delay: i * 0.05, ease: [0.4, 0, 1, 1] } }}
          transition={{ duration: 0.75, delay: 0.15 + i * 0.09, ease: EASE_OUT }}
          className="inline-block"
        >
          {word}
        </m.span>
      ))}
    </span>
  );
}

const FACTS = [
  { Icon: HardDrive, text: 'SSD, HDD, pen drive or SD card' },
  { Icon: Usb, text: 'No NAS to buy' },
  { Icon: Ban, text: 'No subscription' },
];

export function HeroCopy({ reduceMotion, start }: { reduceMotion: boolean; start: number }) {
  const [phrase, setPhrase] = useState(0);
  const [note, setNote] = useState(0);
  const rootRef = useRef<HTMLDivElement>(null);
  const ready = useHydrated();
  const at = (delay: number) => (reduceMotion ? 0 : start + delay);

  useEffect(() => {
    const root = rootRef.current;
    if (reduceMotion || !root) return;
    return repeatWhileShown(root, PHRASE_EVERY * 1000, (start + 1.4 + PHRASE_EVERY) * 1000, () => setPhrase((v) => (v + 1) % PHRASES.length));
  }, [reduceMotion, start]);

  useEffect(() => {
    const root = rootRef.current;
    if (reduceMotion || !root || WHATS_NEW.length < 2) return;
    return repeatWhileShown(root, 3600, (start + 3) * 1000, () => setNote((v) => (v + 1) % WHATS_NEW.length));
  }, [reduceMotion, start]);

  return (
    <div ref={rootRef} className="en-copy pointer-events-auto relative z-10 flex flex-col items-start">
      <m.p {...rise(at(0), ready)} className="en-ticker flex max-w-full items-center gap-2.5 rounded-lg py-1.5 pr-3.5 pl-1.5 text-[13px]">
        <span className="en-ticker-tag flex shrink-0 items-center gap-1.5 rounded-md px-2 py-1 font-mono text-[10.5px] font-medium tracking-[0.08em]">
          <span aria-hidden className="en-live-dot" />
          NEW
        </span>
        <span className="relative inline-grid min-w-0 overflow-hidden text-gs-text">
          {WHATS_NEW.map((item) => <span key={item} aria-hidden className="invisible col-start-1 row-start-1 truncate font-medium">{item}</span>)}
          <AnimatePresence mode="popLayout" initial={false}>
            <m.span
              key={WHATS_NEW[note]}
              initial={{ transform: 'translateY(100%)', opacity: 0 }}
              animate={{ transform: 'translateY(0%)', opacity: 1 }}
              exit={{ transform: 'translateY(-100%)', opacity: 0 }}
              transition={{ duration: 0.45, ease: EASE_OUT }}
              className="col-start-1 row-start-1 truncate font-medium"
            >
              {WHATS_NEW[note]}
            </m.span>
          </AnimatePresence>
        </span>
      </m.p>

      <h1 id="en-title" className="en-title mt-5">
        <span className="block overflow-hidden pb-[0.06em]">
          <m.span initial={{ transform: 'translateY(105%)' }} animate={{ transform: ready ? 'translateY(0%)' : 'translateY(105%)' }} transition={{ duration: 0.9, delay: at(0.08), ease: EASE_OUT }} className="block">
            {HEADLINE}
          </m.span>
        </span>{' '}
        <span className="sr-only">{PHRASES[0]}</span>
        <span aria-hidden className="en-title-line block min-h-[1em] pb-[0.08em]">
          <m.span initial={{ transform: 'translateY(105%)' }} animate={{ transform: ready ? 'translateY(0%)' : 'translateY(105%)' }} transition={{ duration: 0.9, delay: at(0.2), ease: EASE_OUT }} className="block">
            <AnimatePresence mode="wait" initial={false}>
              <Phrase key={PHRASES[phrase]} text={PHRASES[phrase]} />
            </AnimatePresence>
          </m.span>
        </span>
      </h1>

      <m.p {...rise(at(0.3), ready)} className="mt-5 max-w-[30rem] text-[16px] leading-[1.6] text-gs-text-2 sm:text-[17px]">
        Plug an SSD, hard drive, pen drive or SD card into a spare Android phone. Enablit puts it online, so you can open,
        upload and share its files from any browser, anywhere, with your own password.
      </m.p>

      <m.div {...rise(at(0.42), ready)} className="mt-8 grid w-full gap-2.5 sm:flex sm:w-auto sm:flex-wrap sm:items-center sm:gap-3">
        <CtaButton href="#download" label="Get the app" hoverLabel={STORES.googlePlay.status === 'live' ? 'Open Google Play' : 'Coming soon to Play'} className="max-sm:justify-between" />
        <a href="#how" className="en-ghost">
          <PlayCircle aria-hidden className="size-[18px]" />
          See how it works
        </a>
      </m.div>

      <m.p {...rise(at(0.48), ready)} className="mt-3.5 flex flex-wrap items-center gap-x-1.5 gap-y-1 pl-0.5 text-[13px] text-gs-text-2">
        <PlayIcon className="size-[14px]" />
        <span>Android app {STORES.googlePlay.status === 'live' ? 'on Google Play' : 'coming soon to Google Play'}</span>
        <span aria-hidden>·</span>
        <span>{APP.minAndroid} and up</span>
        <span aria-hidden>·</span>
        <span>Open it in any browser</span>
      </m.p>

      <m.ul {...rise(at(0.56), ready)} className="mt-6 flex flex-wrap gap-2">
        {FACTS.map(({ Icon, text }) => (
          <li key={text} className="flex items-center gap-1.5 rounded-md border border-gs-border bg-gs-surface/70 px-2.5 py-1.5 text-[12.5px] font-medium backdrop-blur-sm">
            <Icon aria-hidden className="size-3.5 text-gs-primary-text" />
            {text}
          </li>
        ))}
      </m.ul>
    </div>
  );
}
