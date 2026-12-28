import { scrollBehavior } from '../lib/hooks';
import { FileText, Film, Image, Lock, Music } from 'lucide-react';
import { useEffect, useRef, useState, type PointerEvent } from 'react';
import { WeatherDrawing, trick } from '../sky/WeatherSymbol';
import { SKIES, skyVars, type Weather } from '../sky/skies';
import { DriveArt, type DriveKind } from './Drives';

const DRIVES: { kind: DriveKind; name: string; folders: string[]; file: [string, string, typeof Film] }[] = [
  { kind: 'pen', name: 'Pen drive', folders: ['School', 'Slides', 'Forms'], file: ['Essay final.docx', '212 KB', FileText] },
  { kind: 'ssd', name: 'SSD', folders: ['Projects', 'Videos', 'Backups'], file: ['Holiday film.mp4', '1.9 GB', Film] },
  { kind: 'hdd', name: 'Hard drive', folders: ['Old photos', 'Movies', 'Music'], file: ['Grandma’s song.mp3', '6.4 MB', Music] },
  { kind: 'sd', name: 'SD card', folders: ['Camera', 'Drone', 'Trip'], file: ['Beach 014.jpg', '8.1 MB', Image] },
];
const TINTS = ['var(--gs-tint-mustard)', 'var(--gs-tint-blue)', 'var(--gs-tint-red)'];

/**
 * The whole product in one toy: drag a drive onto the phone or computer (or press it), the sky goes from night to
 * sunrise to sun, and the drive's folders turn up in a browser somewhere else. The names are examples.
 */
export function PlugIn() {
  const [host, setHost] = useState<'phone' | 'computer'>('phone');
  const [drive, setDrive] = useState<DriveKind | null>(null);
  const [weather, setWeather] = useState<Weather>('off');
  const [over, setOver] = useState(false);
  const hostRef = useRef<HTMLDivElement>(null); const browserRef = useRef<HTMLDivElement>(null); const drag = useRef<{ x: number; y: number; moved: boolean } | null>(null);
  const plugged = DRIVES.find((d) => d.kind === drive); const online = weather === 'on';

  useEffect(() => {
    if (!drive) { setWeather('off'); return; }
    setWeather('starting'); const t = setTimeout(() => setWeather('on'), 1500); return () => clearTimeout(t);
  }, [drive]);
  useEffect(() => { trick(hostRef.current); }, [weather]);
  // Stacked on a phone, the drive's files may turn up below the fold: bring them into view, and move nothing if they already are.
  useEffect(() => { if (online && window.matchMedia('(max-width: 999px)').matches) browserRef.current?.scrollIntoView({ block: 'nearest', behavior: scrollBehavior() }); }, [online]);

  const inside = (e: PointerEvent) => { const b = hostRef.current!.getBoundingClientRect(); return e.clientX > b.left && e.clientX < b.right && e.clientY > b.top && e.clientY < b.bottom; };
  const hold = (e: PointerEvent<HTMLButtonElement>) => { if (e.pointerType !== 'mouse') return; drag.current = { x: e.clientX, y: e.clientY, moved: false }; e.currentTarget.setPointerCapture(e.pointerId); };
  const move = (e: PointerEvent<HTMLButtonElement>) => {
    const d = drag.current; if (!d) return; const x = e.clientX - d.x; const y = e.clientY - d.y; if (Math.hypot(x, y) > 6) d.moved = true;
    if (d.moved) { e.currentTarget.style.transform = `translate(${x}px,${y}px) rotate(${Math.max(-10, Math.min(10, x / 14))}deg)`; e.currentTarget.style.zIndex = '9'; setOver(inside(e)); }
  };
  const drop = (e: PointerEvent<HTMLButtonElement>, kind: DriveKind) => {
    const d = drag.current; if (!d) return; const el = e.currentTarget;
    if (d.moved) { const from = el.style.transform; el.style.transform = ''; el.style.zIndex = ''; el.animate([{ transform: from }, { transform: 'none' }], { duration: 380, easing: 'cubic-bezier(.22,1,.36,1)' }); if (inside(e)) setDrive(kind); setOver(false); setTimeout(() => { drag.current = null; }); } else drag.current = null;
  };
  const press = (kind: DriveKind) => { if (drag.current?.moved) return; setDrive(drive === kind ? null : kind); };

  return (
    <div>
      <div className="en-plug-top mb-6 flex flex-wrap items-center justify-between gap-4">
        <p className="en-hint">{plugged ? `${plugged.name} is plugged in. Press it again to take it out.` : <><span className="en-by-mouse">Drag a drive over, or just press one.</span><span className="en-by-finger">Press a drive to plug it in.</span></>}</p>
        <div className="en-seg" role="group" aria-label="What the drive is plugged into">
          {(['phone', 'computer'] as const).map((h) => <button key={h} type="button" aria-pressed={host === h} onClick={() => setHost(h)}>{h === 'phone' ? 'A phone' : 'A computer'}</button>)}
        </div>
      </div>
      <div className="en-plug">
        <div className="en-shelf">
          {DRIVES.map((d) => (
            <button key={d.kind} type="button" className="en-drive" aria-pressed={drive === d.kind} onPointerDown={hold} onPointerMove={move} onPointerUp={(e) => drop(e, d.kind)} onPointerCancel={(e) => drop(e, d.kind)} onClick={() => press(d.kind)}>
              <DriveArt kind={d.kind} />{d.name}
            </button>
          ))}
        </div>
        <div ref={hostRef} className="en-host" data-over={over} style={skyVars(SKIES[weather])}>
          <div className="en-host-in">
            <div className="grid justify-items-center">
            <div className="en-device" data-kind={host} style={{ background: online ? '#D9E5F4' : weather === 'starting' ? '#F8E9BD' : '#2B3033', color: weather === 'off' ? '#F0F0ED' : '#222629', ...skyVars({ ...SKIES[weather], ...(weather === 'off' ? {} : { line: '#222629' }) }) }}>
              <WeatherDrawing state={weather} />
              <p className="font-head text-[17px] leading-tight font-bold text-balance max-[999px]:text-[15px]">{online ? 'Your cloud is on' : weather === 'starting' ? 'Waking up' : 'Your cloud is resting'}</p>
            </div>
            {host === 'computer' && <div className="en-foot-laptop" />}
            </div>
            <div className="en-dock" aria-hidden>{plugged ? <DriveArt kind={plugged.kind} /> : <span className="en-blank" style={{ color: 'var(--sky-fg)' }}>{over ? 'Let go to plug it in' : 'Your drive goes here'}</span>}</div>
          </div>
        </div>
        <div ref={browserRef} className="en-browser" aria-live="polite">
          <div className="flex items-center gap-2 border-b-2 border-gs-outline p-2.5"><span aria-hidden className="flex gap-1.5 pl-1">{['#C9362B', '#D7A928', '#16834A'].map((c) => <i key={c} className="size-3 rounded-full" style={{ background: c }} />)}</span><span className="en-url flex items-center gap-1.5"><Lock aria-hidden className="size-3.5 flex-none" />Your own link</span></div>
          {plugged && online ? (
            <div key={plugged.kind} className="flex flex-1 flex-col p-5 sm:p-7">
              <p className="en-h3">{plugged.name}</p><p className="text-[15px] font-medium text-gs-text-2 max-sm:hidden en-roomy">Open it on any phone or laptop, while Enablit is running</p>
              <div className="mt-4 grid grid-cols-3 gap-3">{plugged.folders.map((f, i) => <div key={f} className="en-folder" style={{ background: TINTS[i], animation: `en-in .5s ${i * .08}s both var(--en-ease)` }}><p className="font-head text-[14.5px] leading-tight font-bold sm:text-[16px]">{f}</p></div>)}</div>
              <div className="mt-5 flex items-center gap-3 rounded-lg border-2 border-gs-outline p-3" style={{ animation: 'en-in .5s .28s both var(--en-ease)' }}>
                {(() => { const Icon = plugged.file[2]; return <span className="grid size-10 place-items-center rounded-md border-2 border-gs-outline bg-gs-tint-violet"><Icon aria-hidden className="size-5" /></span>; })()}
                <span className="min-w-0 flex-1"><span className="block truncate font-head font-bold">{plugged.file[0]}</span><span className="text-[14px] font-medium text-gs-text-2">{plugged.file[1]}</span></span>
              </div>
              <p className="en-roomy mt-auto pt-5 text-[15px] font-medium text-gs-text-2">The files are still on the {plugged.name.toLowerCase().replace('ssd', 'SSD').replace('sd card', 'SD card')}. You’re just looking at them from here.</p>
            </div>
          ) : (
            <div className="grid flex-1 place-content-center justify-items-center gap-2 p-8 text-center">
              <p className="en-h3">{drive ? 'Almost there' : 'Nothing to see yet'}</p><p className="max-w-xs text-gs-text-2">{drive ? 'The sun is coming up.' : 'Plug in a drive and its files turn up here, on any phone or laptop, while Enablit is running.'}</p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
