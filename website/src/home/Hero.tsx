import { useCallback, useEffect, useRef, useState } from 'react';
import HelixRibbonHero, { PHASE, type HelixCard } from '../components/ui/helix-ribbon-hero';
import { RIBBON, booted } from '../lib/boot';
import { link } from '../lib/paths';
import { SkyCanvas } from '../sky/SkyCanvas';
import { SKIES, WEATHER, skyVars, type Weather } from '../sky/skies';
import { WeatherDrawing, trick, useLean } from '../sky/WeatherSymbol';

const at = (name: string) => RIBBON.find((src) => src.endsWith(`/${name}.webp`))!;
/** The first six land in the grid. The rest are real screens of the apps, with example files. */
const CARDS: HelixCard[] = [
  { src: at('photos'), title: 'Look at your photos on any phone' }, { src: at('film'), title: 'Watch films from your hard drive' }, { src: at('send'), title: 'Send big files with a link' },
  { src: at('family'), title: 'Let family look, or add their own' }, { src: at('bin'), title: 'Deleted something? You have 30 days' }, { src: at('drive'), title: 'Unplug it. It’s still your drive' },
  { src: at('app-home'), title: 'Home' }, { src: at('app-files'), title: 'Files' }, { src: at('app-phone'), title: 'On a phone' }, { src: at('app-sharing'), title: 'Sharing' }, { src: at('app-moving'), title: 'Moving files' }, { src: at('app-bin'), title: 'Bin' },
];
const CARD_TINT: Partial<Record<Weather, string>> = { off: '#2B3033', starting: '#F8E9BD' };

export function Hero() {
  const [tapped, setTapped] = useState<Weather>('on'); const [act, setAct] = useState<'top' | 'ribbon' | 'grid'>('top');
  const button = useRef<HTMLButtonElement>(null); const lean = useLean();
  // Turning on goes through sunrise, like in the app.
  useEffect(() => { if (tapped !== 'starting') return; const t = setTimeout(() => setTapped('on'), 1900); return () => clearTimeout(t); }, [tapped]);
  // The ribbon is files on their way, so while it passes the weather is rain; the grid lands under a mustard sky.
  const onProgress = useCallback((p: number) => setAct(p < 0.12 ? 'top' : p < PHASE.grid[0] - 0.02 ? 'ribbon' : 'grid'), []);
  const weather: Weather = act === 'top' ? tapped : act === 'ribbon' ? 'busy' : 'starting';
  const sky = SKIES[weather];
  return (
    <div style={skyVars(sky)}>
      <HelixRibbonHero
        line1="Your drive," line2="everywhere." cards={CARDS} after={booted} onProgress={onProgress}
        backdrop={<SkyCanvas scene={weather} sky={sky} />}
        slot={
          <button ref={button} type="button" className="en-switch" style={{ '--card': CARD_TINT[weather] } as React.CSSProperties} aria-label={weather === 'off' ? 'Turn the example cloud on' : 'Turn the example cloud off'} {...lean}
            onClick={() => { setTapped(tapped === 'off' ? 'starting' : 'off'); trick(button.current); }}>
            <WeatherDrawing key={weather} state={weather} />
          </button>
        }
        count={<p className="en-hint" aria-live="polite">{WEATHER[tapped].says}. {tapped === 'off' ? 'Tap the moon.' : tapped === 'on' ? 'Tap the weather.' : ''}</p>}
        foot={
          <div className="flex flex-wrap items-end justify-between gap-x-12 gap-y-5">
            <p className="en-lede max-w-[31em] font-medium text-pretty">Enablit puts your pen drive, SSD, hard drive or SD card on the internet. Plug it into a phone or computer you already have, and open your files from anywhere.</p>
            <div className="flex flex-wrap gap-3"><a href={link('/download/')} className="en-btn">Get Enablit</a><a href="#how" className="en-btn en-btn-sun">See how it works</a></div>
          </div>
        }
      />
    </div>
  );
}
