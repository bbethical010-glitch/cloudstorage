import { useCallback, useEffect, useRef, useState } from 'react';
import HelixRibbonHero from '../components/ui/helix-ribbon-hero';
import { RIBBON, booted } from '../lib/boot';
import { useMediaQuery } from '../lib/hooks';
import { link } from '../lib/paths';
import { SkyCanvas } from '../sky/SkyCanvas';
import { SKIES, WEATHER, skyVars, type Weather } from '../sky/skies';
import { WeatherDrawing, trick, useLean } from '../sky/WeatherSymbol';
import { AppShow, FIRST_LOOK, SHOW, type Look } from './AppShow';

/** What people keep on a drive, between real screens of the apps. */
const CARDS = ['drive', 'app-home', 'photos', 'app-phone', 'film', 'app-files', 'send', 'app-sharing', 'family', 'app-moving', 'bin', 'app-bin'].map((n) => RIBBON.find((src) => src.endsWith(`/${n}.webp`))!);
const CARD_TINT: Partial<Record<Weather, string>> = { off: '#2B3033', starting: '#F8E9BD' };

export function Hero() {
  const [tapped, setTapped] = useState<Weather>('on'); const [act, setAct] = useState<'top' | 'ribbon' | 'show'>('top');
  const [look, setLook] = useState<Look>(FIRST_LOOK); const show = useRef<((q: number) => void) | null>(null); const reduced = useMediaQuery('(prefers-reduced-motion: reduce)');
  const button = useRef<HTMLButtonElement>(null); const lean = useLean();
  // Turning on goes through sunrise, like in the app.
  useEffect(() => { if (tapped !== 'starting') return; const t = setTimeout(() => setTapped('on'), 1900); return () => clearTimeout(t); }, [tapped]);
  // The ribbon is files on their way, so while it passes the weather is rain. After it, the sky is the one on the app's screen.
  const onScroll = useCallback((q: number) => { show.current?.(q); setAct(q < 0.41 ? 'top' : q < (reduced ? 0.45 : SHOW.from) ? 'ribbon' : 'show'); }, [reduced]);
  const weather: Weather = act === 'ribbon' ? 'busy' : tapped; const sky = act === 'show' ? look.sky : SKIES[weather];
  return (
    <div style={skyVars(sky)}>
      <HelixRibbonHero
        line1="Put your drive" line2="online." indent={0} cards={CARDS} after={booted} onScroll={onScroll} pinned={SHOW.screens}
        finale={<AppShow drive={show} after={booted} reduced={reduced} onLook={setLook} />}
        backdrop={<SkyCanvas scene={act === 'show' ? look.scene : weather} sky={sky} />}
        slot={
          <button ref={button} type="button" className="en-switch" style={{ '--card': CARD_TINT[weather] } as React.CSSProperties} aria-label={weather === 'off' ? 'Turn the example cloud on' : 'Turn the example cloud off'} {...lean}
            onClick={() => { setTapped(tapped === 'off' ? 'starting' : 'off'); trick(button.current); }}>
            <WeatherDrawing key={weather} state={weather} />
          </button>
        }
        count={<p className="en-hint" aria-live="polite">{WEATHER[tapped].says}. {tapped === 'off' ? 'Tap the moon.' : tapped === 'on' ? 'Tap the weather.' : ''}</p>}
        foot={
          <div className="en-cols !items-end !gap-y-5">
            <p className="en-lede en-wide max-w-[31em] font-medium text-pretty">The easy way. Plug your pen drive or hard drive into a phone or laptop you already have, and turn on Enablit. Open your files from anywhere, for as long as Enablit is running.</p>
            <div className="flex flex-wrap gap-3"><a href={link('/download/')} className="en-btn">Get Enablit</a><a href={link('/how-it-works/')} className="en-btn en-btn-sun">See how it works</a></div>
          </div>
        }
      />
    </div>
  );
}
