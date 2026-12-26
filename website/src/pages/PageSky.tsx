import type { ReactNode } from 'react';
import { SkyCanvas, type Scene } from '../sky/SkyCanvas';
import { SKIES, skyVars, type Sky, type Weather } from '../sky/skies';
import { WeatherSymbol } from '../sky/WeatherSymbol';

/** Every page opens under its own weather: a coloured sky that answers the pointer, a poster title, a symbol to play with. */
export function PageSky({ weather, scene = weather, sky = SKIES[weather], title, lede, hint, children, onCatch, symbol = true, short = false, calm = false }: {
  weather: Weather; scene?: Scene; sky?: Sky; title: ReactNode; lede?: ReactNode; hint?: string; children?: ReactNode; onCatch?: () => void; symbol?: boolean; short?: boolean; /** Without the warning badge. */ calm?: boolean;
}) {
  return (
    <header className="en-sky en-pagehead en-frame" data-sky="" style={{ ...skyVars(sky), ...(short ? { minHeight: 'min(64svh, 620px)' } : {}) }}>
      <SkyCanvas scene={scene} sky={sky} onCatch={onCatch} />
      <div className={`en-container ${symbol ? 'en-pagehead-grid' : ''}`}>
        <div>
          <h1 className={`en-poster ${short ? 'en-poster-lg' : 'en-poster-xl !text-[clamp(3.2rem,1.2rem+7.6vw,8.4rem)]'}`}>{title}</h1>
          {lede && <div className="en-lede mt-5 max-w-[34em] font-medium">{lede}</div>}
          {children}
          {hint && <p className="en-hint mt-7">{hint}</p>}
          {/* On a small screen what happens in the sky happens under the words. */}
          {!symbol && <div className="h-44 min-[960px]:hidden" />}
        </div>
        {symbol && <div className={short ? 'w-[min(200px,46%)] min-[900px]:w-[min(320px,100%)]' : 'w-[min(300px,62%)] min-[900px]:w-full'}><WeatherSymbol state={weather} className={calm ? 'en-symbol-calm' : ''} /></div>}
      </div>
    </header>
  );
}
