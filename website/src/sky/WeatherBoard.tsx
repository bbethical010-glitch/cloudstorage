import { scrollBehavior } from '../lib/hooks';
import { useRef, useState } from 'react';
import { SkyCanvas } from './SkyCanvas';
import { ORDER, SKIES, WEATHER, skyVars, type Weather } from './skies';
import { WeatherDrawing, WeatherSymbol } from './WeatherSymbol';

/** All nine symbols. Choose one: the sky beside it changes, and it says what it means and what to do. */
export function WeatherBoard({ first = 'on' }: { first?: Weather }) {
  const [state, setState] = useState<Weather>(first); const w = WEATHER[state]; const panel = useRef<HTMLDivElement>(null);
  const choose = (s: Weather) => {
    setState(s);
    // Stacked on a phone, the answer may be below the fold.
    const el = panel.current; if (el && window.matchMedia('(max-width: 899px)').matches && el.getBoundingClientRect().top > window.innerHeight * .75) el.scrollIntoView({ block: 'center', behavior: scrollBehavior() });
  };
  return (
    <div className="en-board">
      <div className="en-tiles" role="group" aria-label="Weather symbols">
        {ORDER.map((s) => <button key={s} type="button" className="en-tile" aria-pressed={s === state} style={skyVars(SKIES[s])} onClick={() => choose(s)}><WeatherDrawing state={s} className="gs-weather-still" />{WEATHER[s].picture}</button>)}
      </div>
      <div ref={panel} className="en-sky grid content-center gap-2 p-7 sm:p-10" data-sky="" style={skyVars(SKIES[state])}>
        <SkyCanvas scene={state} sky={SKIES[state]} />
        <div className="w-[min(230px,56%)]"><WeatherSymbol key={state} state={state} /></div>
        <div aria-live="polite" className="min-h-[13.5rem]">
          <p className="en-soon">{w.soon}</p>
          <p className="en-poster en-poster-lg !text-[clamp(2.1rem,3.6vw,3.6rem)]">{w.says}</p>
          <p className="en-lede mt-3 max-w-[34em]">{w.means}</p>
          {w.todo && <ul className="mt-4 grid max-w-[36em] list-disc gap-1.5 pl-5 text-[16.5px] leading-normal">{w.todo.map((t) => <li key={t}>{t}</li>)}</ul>}
        </div>
      </div>
    </div>
  );
}
