import { Play, Volume2 } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { link } from '../lib/paths';

/** What the film shows, for people who would rather read, or can't see it. */
const STEPS = [
  'A pen drive is plugged into a laptop, and Enablit finds it.',
  'You pick that drive, and choose a name and password.',
  'You press one button. The moon turns into a sun, and your drive is online.',
  'On another laptop you open your link, sign in and look at a photo. This works while the drive is plugged in and Enablit is on.',
  'You send a photo from your phone, and it is saved on the drive.',
  'You share one file with a link that stops by itself, and invite people by name.',
  'You turn Enablit off. Now nobody can open the drive until you turn it on again.',
  'An Android phone can do the laptop’s job. You may need a small adapter, and a few phones can’t do it.',
];

/** "offered" waits for a press: the visitor asked for less motion or less data, or the browser refused to start the film by itself. */
type State = 'waiting' | 'offered' | 'loading' | 'ready' | 'failed';

const wantsQuiet = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches
  || !!(navigator as Navigator & { connection?: { saveData?: boolean } }).connection?.saveData;

/**
 * The film of the real apps, made in marketing/demo. It plays by itself, without sound (browsers allow nothing else), once a quarter
 * of it is on the screen: a small window may never show half. It is fetched when the visitor gets near it, in a smaller size on
 * phones. The website's host always sends whole files, while Safari on iPhone plays a film only from a server that also sends parts:
 * so it plays from memory.
 */
export function Demo() {
  const film = useRef<HTMLVideoElement>(null); const address = useRef(''); const stop = useRef<AbortController | null>(null);
  /** True while the film stands still because of us, and not because the visitor paused it or it ended. */
  const held = useRef(true); const seen = useRef(false);
  const [state, setState] = useState<State>('waiting'); const [share, setShare] = useState(0); const [silent, setSilent] = useState(false);

  const start = async () => {
    const v = film.current; if (!v) return;
    held.current = false;
    try { await v.play(); setState('ready'); } catch (e) {
      // Refused, as an iPhone that saves its battery does: then a press starts it. Anything else is only our own pause coming in between.
      if ((e as Error).name === 'NotAllowedError') setState('offered');
    }
  };

  const fetchFilm = async () => {
    const v = film.current; if (!v || (stop.current && !stop.current.signal.aborted)) return false;
    setState('loading'); setShare(0); const ask = new AbortController(); stop.current = ask;
    try {
      const small = window.matchMedia('(max-width: 640px)').matches;
      const r = await fetch(link(small ? '/film/enablit-demo-phone.mp4' : '/film/enablit-demo.mp4'), { signal: ask.signal }); if (!r.ok || !r.body) throw new Error('film');
      const all = Number(r.headers.get('content-length')) || 0; const parts: BlobPart[] = []; let got = 0; const reader = r.body.getReader();
      for (;;) { const { done, value } = await reader.read(); if (done) break; parts.push(value as BlobPart); got += value.length; if (all) setShare(Math.min(99, Math.floor((got / all) * 100))); }
      address.current = URL.createObjectURL(new Blob(parts, { type: 'video/mp4' })); v.src = address.current; setState('ready');
      return true;
    } catch { if (!ask.signal.aborted) { stop.current = null; setState('failed'); } return false; }
  };

  useEffect(() => {
    const v = film.current; if (!v) return;
    if (wantsQuiet()) setState('offered');
    const near = new IntersectionObserver(([e]) => {
      if (!e.isIntersecting || wantsQuiet()) return;
      near.disconnect(); v.muted = true; setSilent(true);
      void fetchFilm().then((here) => { if (here && seen.current && held.current) void start(); });
    }, { rootMargin: '100% 0px' });
    const view = new IntersectionObserver(([e]) => {
      if (e.intersectionRatio >= 0.25) { seen.current = true; if (address.current && held.current && !wantsQuiet()) void start(); }
      else if (e.intersectionRatio < 0.1) {
        seen.current = false;
        const big = document.fullscreenElement || document.pictureInPictureElement || (v as HTMLVideoElement & { webkitDisplayingFullscreen?: boolean }).webkitDisplayingFullscreen;
        if (!v.paused && !big) { held.current = true; v.pause(); }
      }
    }, { threshold: [0, 0.1, 0.25] });
    near.observe(v); view.observe(v);
    return () => { near.disconnect(); view.disconnect(); stop.current?.abort(); if (address.current) URL.revokeObjectURL(address.current); address.current = ''; };
  }, []);

  /** Somebody asked for it, so it plays with sound. */
  const press = async () => {
    const v = film.current; if (!v || state === 'loading') return;
    v.muted = false; setSilent(false);
    if (!address.current) {
      // During the press itself, so that Safari still lets the film start with sound once it is here.
      v.load(); if (!(await fetchFilm())) return;
    }
    await start(); v.focus({ preventScroll: true });
  };
  const sound = () => { const v = film.current; if (!v) return; v.muted = false; if (!v.volume) v.volume = 1; setSilent(false); if (v.paused) void start(); v.focus({ preventScroll: true }); };

  const small = 'max-sm:!min-h-10 max-sm:!gap-2 max-sm:!px-3 max-sm:!py-1.5 max-sm:!text-[14px]';
  return (
    <figure className="relative">
      <div className="en-card relative overflow-hidden !bg-[#9EBAE3]">
        <video ref={film} muted controls={state === 'ready'} playsInline preload="none" tabIndex={state === 'ready' ? 0 : -1} poster={link('/film/enablit-demo.webp')} width={1920} height={1080} onVolumeChange={(e) => { if (!e.currentTarget.muted) setSilent(false); }} aria-label="How Enablit works, 87 seconds" className="block aspect-video h-auto w-full" />
        {state !== 'ready' && state !== 'waiting' && <button type="button" onClick={() => void press()} aria-disabled={state === 'loading'} className="absolute inset-0 grid cursor-pointer items-end justify-items-start p-3 focus-visible:-outline-offset-4 sm:justify-items-end sm:p-6">
          <span className={`en-btn en-btn-sun pointer-events-none ${small}`}><Play aria-hidden className="size-5 fill-current" />{state === 'loading' ? `Loading${share ? ` ${share}%` : '…'}` : state === 'failed' ? 'Try again' : 'Watch the film'}</span>
        </button>}
      </div>
      {state === 'ready' && silent && <button type="button" onClick={sound} className="en-btn en-btn-sun en-btn-sm mt-4 sm:absolute sm:top-4 sm:left-4 sm:mt-0"><Volume2 aria-hidden className="size-5" />Turn on sound</button>}
      <p role="status" className="mt-4 font-medium empty:hidden">{state === 'failed' ? 'The film didn’t load. Check your internet, then press it again.' : ''}</p>
      <figcaption className="mt-4 text-[16px] font-medium text-gs-text-2">87 seconds. Every step is written on the screen, so you can watch it without sound.<span className="sm:hidden"> Turn your phone sideways to see it bigger.</span>
        <details className="mt-2"><summary className="cursor-pointer py-2 font-semibold text-gs-text underline underline-offset-4">Read it instead</summary><ol className="mt-2 grid max-w-[40em] list-decimal gap-2 pl-6 leading-relaxed">{STEPS.map((s) => <li key={s}>{s}</li>)}</ol></details>
      </figcaption>
    </figure>
  );
}
