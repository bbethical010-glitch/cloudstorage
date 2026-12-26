import { scrollBehavior } from '../lib/hooks';
import { useEffect, useRef, useState } from 'react';
import { SkyCanvas } from './SkyCanvas';
import { ORDER, SKIES, WEATHER, skyVars, type Weather } from './skies';
import { WeatherDrawing, WeatherSymbol } from './WeatherSymbol';

/** All nine symbols. Choose one: the sky beside it changes, and it says what it means and what to do. */
export function WeatherBoard({ first = 'on' }: { first?: Weather }) {
  const [state, setState] = useState<Weather>(first); const w = WEATHER[state]; const panel = useRef<HTMLDivElement>(null); const chosen = useRef(false);
  // Stacked on a phone, the end of the answer may be below the fold. It is measured with the new answer in it.
  useEffect(() => {
    const el = panel.current; if (!chosen.current || !el || !window.matchMedia('(max-width: 899px)').matches) return;
    const { top, bottom } = el.getBoundingClientRect(); const below = bottom + 12 - window.innerHeight;
    if (below > 0) window.scrollBy({ top: Math.min(below, Math.max(0, top - 80)), behavior: scrollBehavior() });
  }, [state]);
  const choose = (s: Weather) => { chosen.current = true; setState(s); };
  return (
    <div className="en-board">
      <div className="en-tiles" role="group" aria-label="Weather symbols">
        {ORDER.map((s) => <button key={s} type="button" className="en-tile" aria-pressed={s === state} style={skyVars(SKIES[s])} onClick={() => choose(s)}><WeatherDrawing state={s} className="gs-weather-still" />{WEATHER[s].picture}</button>)}
      </div>
      <div ref={panel} className="en-sky grid content-center gap-2 p-5 sm:p-10" data-sky="" style={skyVars(SKIES[state])}>
        <SkyCanvas scene={state} sky={SKIES[state]} />
        <div className="en-board-symbol"><WeatherSymbol key={state} state={state} /></div>
        <div aria-live="polite" className="en-board-words">
          <p className="en-soon">{w.soon}</p>
          <p className="en-poster en-poster-lg !text-[clamp(2.1rem,3.6vw,3.6rem)]">{w.says}</p>
          <p className="en-lede mt-3 max-w-[34em]">{w.means}</p>
          {w.todo && <ul className="mt-4 grid max-w-[36em] list-disc gap-1.5 pl-5 text-[16.5px] leading-normal">{w.todo.map((t) => <li key={t}>{t}</li>)}</ul>}
        </div>
      </div>
    </div>
  );
}
