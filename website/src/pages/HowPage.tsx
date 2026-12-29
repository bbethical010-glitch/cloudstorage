import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { STORES } from '../config';
import { Demo } from '../components/Demo';
import { DriveArt } from '../home/Drives';
import { booted } from '../lib/boot';
import { link } from '../lib/paths';
import { RELEASES } from '../releases';
import { SkyCanvas } from '../sky/SkyCanvas';
import { SKIES, skyVars, type Sky, type Weather } from '../sky/skies';
import { WeatherDrawing, trick } from '../sky/WeatherSymbol';

const INK = '#222629'; const PAPER = '#F0F0ED';
const L = { stroke: INK, strokeWidth: 4, strokeLinejoin: 'round' as const, strokeLinecap: 'round' as const };
const GREEN: Sky = { ...SKIES.on, field: '#16834A', soft: '#116B3C' };

/* ---------- The way: you take the drive along, and its files go to the people you let in ---------- */
const PLACES: { name: string; art: ReactNode }[] = [
  { name: 'At home', art: <><rect x="8" y="72" width="134" height="52" rx="14" fill="#C9362B" {...L} /><rect x="0" y="92" width="26" height="46" rx="10" fill="#C9362B" {...L} /><rect x="124" y="92" width="26" height="46" rx="10" fill="#C9362B" {...L} /><path d="M12 138v10M138 138v10" {...L} /></> },
  { name: 'At work', art: <><path d="M14 148V40h46v108zM60 148V14h52v134zM112 148V62h28v86z" fill="#D9E5F4" {...L} /><path d="M26 58h8M26 78h8M26 98h8M74 34h8M74 54h8M122 82h8M122 102h8" fill="none" {...L} /></> },
  { name: 'On a train', art: <><path d="M-6 148H156" {...L} /><path d="M2 60a14 14 0 0 1 14-14h92q34 0 40 46v36H2z" fill="#315F9E" {...L} /><path d="M14 62h26v26H14zM108 62h12q12 4 16 26h-28z" fill="#F8E9BD" {...L} strokeWidth={3} /><circle cx="28" cy="136" r="11" fill={PAPER} {...L} /><circle cx="124" cy="136" r="11" fill={PAPER} {...L} /></> },
  { name: 'On holiday', art: <><circle cx="30" cy="34" r="21" fill="#E9BE4C" {...L} /><path d="M-4 148q36-30 80-22t80 22z" fill="#F8E9BD" {...L} /><path d="M122 134Q132 88 116 48" fill="none" {...L} strokeWidth={9} /><path d="M116 48Q92 26 74 50Q98 44 116 48zM116 48Q124 18 154 26Q132 34 116 48zM116 48Q146 46 152 76Q136 56 116 48z" fill="#D5EBDD" {...L} /></> },
];

function Way() {
  const [v, setV] = useState(.64); const touched = useRef(false);
  // It sets off by itself once, so the idea is there before anybody moves anything.
  useEffect(() => {
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    let raf = 0; let start = 0; let here = true; setV(0);
    const go = (now: number) => { if (touched.current) return; const t = Math.min(1, Math.max(0, (now - start - 500) / 2600)); setV(.64 * (t * t * (3 - 2 * t))); if (t < 1) raf = requestAnimationFrame(go); };
    void booted.then(() => { if (!here) return; start = performance.now(); raf = requestAnimationFrame(go); }); return () => { here = false; cancelAnimationFrame(raf); };
  }, []);
  const at = Math.min(3, Math.floor(v * 4)); const place = PLACES[at];
  return (
    <header className="en-sky en-pagehead en-frame en-way" data-sky="" style={{ ...skyVars(GREEN), '--v': v.toFixed(4) } as CSSProperties}>
      <svg viewBox="0 0 1600 300" preserveAspectRatio="none" aria-hidden className="en-way-land"><path d="M0 120Q200 20 430 110T900 90T1330 100T1600 60V300H0z" fill="#12703F" /><path d="M0 200Q300 120 640 190T1240 170T1600 190V300H0z" fill="#0E5C33" /></svg>
      <div className="en-container relative">
        <h1 className="en-poster en-poster-xl !text-[clamp(3.2rem,1.2rem+7.6vw,8.4rem)]">How it works</h1>
        <p className="en-lede mt-5 max-w-[34em] font-medium">Plug your drive into the phone or laptop you have with you. Wherever you are, the people you let in can open it with your link, as long as the drive stays plugged in and Enablit is running.</p>
        <label className="en-hint mt-7 !flex-wrap">Where do you take your drive?<input type="range" min={0} max={100} value={Math.round(v * 100)} aria-valuetext={place.name} onChange={(e) => { touched.current = true; setV(Number(e.target.value) / 100); }} className="h-11 w-56" style={{ accentColor: '#E9BE4C' }} /></label>
        <div className="en-way-stage" aria-hidden>
          <div className="en-way-air">
            {Array.from({ length: 9 }, (_, i) => { const t = (i + 1) / 10; return <i key={i} style={{ left: `${t * 100}%`, bottom: `calc(var(--arc) * ${(4 * t * (1 - t)).toFixed(3)})` }} />; })}
            <span className="en-way-file"><svg viewBox="-24 -29 48 58"><path d="M-19-24H7L19-12V24H-19z" fill="#F8E9BD" {...L} strokeWidth={3} /><path d="M7-24V-12H19M-11-2H11M-11 6H11M-11 14H2" fill="none" {...L} strokeWidth={2.4} /></svg></span>
          </div>
          <div className="en-way-them"><svg viewBox="0 0 170 170"><rect x="20" y="52" width="130" height="92" rx="8" fill={INK} {...L} /><path d="M30 62h110v72H30z" fill={PAPER} />{[[36, '#F8E9BD'], [70, '#D9E5F4'], [104, '#D5EBDD']].map(([x, tint]) => <path key={x} d={`M${x} 74h11l4 5h13v19H${x}z`} fill={tint as string} stroke={INK} strokeWidth="2.5" strokeLinejoin="round" />)}<path d="M38 110h64M38 121h42" stroke={INK} strokeWidth="4" strokeLinecap="round" /><path d="M4 146h162v8a10 10 0 0 1-10 10H14a10 10 0 0 1-10-10z" fill="#B8BCB8" {...L} /></svg><p>Your people</p></div>
          <div className="en-way-you">
            <svg viewBox="-10 0 170 164"><g key={at} className="en-way-place">{place.art}</g><g transform="translate(47 56)"><rect width="56" height="104" rx="10" fill={INK} {...L} /><path d="M7 12h42v80H7z" fill={PAPER} /><path d="M12 20h14v14H12z" fill="#F8E9BD" stroke={INK} strokeWidth="2" /><path d="M30 20h14v14H30z" fill="#D9E5F4" stroke={INK} strokeWidth="2" /><path d="M12 39h14v14H12z" fill="#F6DEDB" stroke={INK} strokeWidth="2" /><path d="M30 39h14v14H30z" fill="#D5EBDD" stroke={INK} strokeWidth="2" /><path d="M12 64h32M12 73h32M12 82h20" stroke={INK} strokeWidth="3" strokeLinecap="round" /><path d="M56 76h12" {...L} strokeWidth={9} /><rect x="66" y="61" width="42" height="30" rx="6" fill="#C9362B" {...L} /><circle cx="97" cy="76" r="3.6" fill="#E9BE4C" /></g></svg>
            <p>{place.name}</p>
          </div>
        </div>
      </div>
    </header>
  );
}

/* ---------- Setting it up ---------- */
type Host = 'phone' | 'computer';
const STEPS: Record<Host, [string, string][]> = {
  phone: [
    ['Plug in your drive', 'Plug a pen drive, SSD, hard drive or SD card into an Android phone. Then choose the drive, or one folder on it. Enablit sees only what you choose.'],
    ['Choose a name and password', 'You type these when you open your files from somewhere else. They are made on your phone. There is no account with us.'],
    ['Turn on your cloud', 'Tap the weather and the sun comes up. Now you have your own link. The app also shows you how to stop the phone from dozing off.'],
  ],
  computer: [
    ['Plug in your drive', 'Plug a pen drive, SSD, hard drive or SD card into a Mac or a Windows computer. Enablit finds it by itself. Nothing else on the computer goes online.'],
    ['Choose a name and password', 'You type these when you open your files from somewhere else. They are made on your computer. There is no account with us.'],
    ['Turn on your cloud', 'Press one button and the sun comes up. Now you have your own link. A switch in the app keeps the computer awake.'],
  ],
};

function Plugged({ host }: { host: Host }) {
  return (
    <div className="en-step-art" style={{ background: '#D9E5F4' }} aria-hidden>
      {host === 'phone' ? <svg viewBox="0 0 90 150" className="h-[78%]"><rect x="5" y="5" width="80" height="140" rx="14" fill={INK} {...L} /><path d="M14 18h62v112H14z" fill={PAPER} /><path d="M26 34h38M26 46h22" stroke={INK} strokeWidth="5" strokeLinecap="round" /></svg>
        : <svg viewBox="0 0 190 130" className="h-[56%]"><rect x="18" y="6" width="154" height="98" rx="8" fill={INK} {...L} /><path d="M28 16h134v78H28z" fill={PAPER} /><path d="M44 34h60M44 48h34" stroke={INK} strokeWidth="5" strokeLinecap="round" /><path d="M4 106h182v8a10 10 0 0 1-10 10H14a10 10 0 0 1-10-10z" fill="#B8BCB8" {...L} /></svg>}
      <span className="en-step-drive"><DriveArt kind={host === 'phone' ? 'pen' : 'ssd'} /></span>
    </div>
  );
}

const NamePassword = () => (
  <div className="en-step-art" style={{ background: '#F8E9BD' }} aria-hidden>
    <div className="en-step-form"><b>Your name</b><span>sam</span><b>Password</b><span>{Array.from({ length: 9 }, (_, i) => <i key={i} />)}</span></div>
  </div>
);

/** The third step is the app's own button: night, sunrise, sun. */
function TurnOn() {
  const [weather, set] = useState<Weather>('off'); const ref = useRef<HTMLButtonElement>(null);
  useEffect(() => { if (weather !== 'starting') return; const t = setTimeout(() => { set('on'); trick(ref.current); }, 1500); return () => clearTimeout(t); }, [weather]);
  const says = { off: 'Tap the moon', starting: 'Waking up', on: 'Your cloud is on' }[weather as 'off' | 'starting' | 'on'];
  return (
    <button ref={ref} type="button" className="en-step-art en-step-sky" style={skyVars(SKIES[weather])} onClick={() => set(weather === 'off' ? 'starting' : 'off')} aria-label={weather === 'off' ? 'Tap the moon to try it' : `${says}. Tap to turn it off again`}>
      <WeatherDrawing key={weather} state={weather} /><span aria-hidden>{says}</span>
    </button>
  );
}

function SetUp() {
  const [host, setHost] = useState<Host>(STORES.googlePlay.status === 'live' ? 'phone' : 'computer');
  const out = [STORES.googlePlay.status === 'live' && 'Android', RELEASES.macos && 'Mac', RELEASES.windows && 'Windows'].filter(Boolean);
  return (
    <section className="en-frame en-section"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[12em]">Set it up once</h2>
      <p className="en-lede mt-5 max-w-[36em] text-gs-text-2">No complicated setup: three easy steps, about two minutes. <mark>You can do this wherever you are,</mark> on the phone or computer that your drive plugs into.</p>
      <div className="en-seg mt-8 mb-8" role="group" aria-label="What the drive is plugged into">
        {(['computer', 'phone'] as const).map((h) => <button key={h} type="button" aria-pressed={host === h} onClick={() => setHost(h)}>{h === 'phone' ? 'With a phone' : 'With a computer'}</button>)}
      </div>
      <ol className="en-cols en-steps">
        {STEPS[host].map(([title, text], i) => <li key={title}>{[<Plugged key="a" host={host} />, <NamePassword key="b" />, <TurnOn key="c" />][i]}<div><h3 className="en-h3"><span className="en-step-no">{i + 1}</span>{title}</h3><p>{text}</p></div></li>)}
      </ol>
      {out.length < 3 && out.length > 0 && <p className="mt-10 text-[16px] font-medium text-gs-text-2">Test versions are out for {out.join(' and ')}. {STORES.googlePlay.status !== 'live' && 'The Android app is coming to Google Play. '}<a href={link('/download/')} className="font-semibold text-gs-text underline underline-offset-4">See all versions</a></p>}
    </div></section>
  );
}

/* ---------- One photo, four pictures ---------- */
const Photo = ({ x, y, s = 1 }: { x: number; y: number; s?: number }) => <g transform={`translate(${x} ${y}) scale(${s})`}><rect x="-26" y="-21" width="52" height="42" rx="4" fill="#fff" {...L} strokeWidth={3.4} /><circle cx="-9" cy="-6" r="6" fill="#E9BE4C" /><path d="M-22 16L-6 2l10 8 8-10 10 10v6z" fill="#16834A" /></g>;
const Hand = ({ photo }: { photo: boolean }) => <><rect x="66" y="26" width="88" height="160" rx="16" fill={INK} {...L} /><path d="M76 42h68v126H76z" fill={PAPER} />{photo ? <><Photo x={110} y={96} s={1.16} /><path d="M86 138h48M86 150h28" {...L} strokeWidth={5} /></> : <>{[[93, 62], [127, 62], [93, 92], [127, 92]].map(([x, y], i) => <rect key={i} x={x - 13} y={y - 11} width="26" height="22" rx="3" fill={['#F8E9BD', '#D9E5F4', '#F6DEDB', '#D5EBDD'][i]} stroke={INK} strokeWidth="3" />)}<circle cx="127" cy="92" r="24" fill="none" stroke="#C9362B" strokeWidth="5" /><path d="M86 130h48M86 144h48" {...L} strokeWidth={5} /></>}</>;
const Dots = ({ d }: { d: string }) => <path d={d} fill="none" stroke={PAPER} strokeWidth="7" strokeLinecap="round" strokeDasharray="0 16" />;
const STORY: { field: string; title: string; text: string; art: ReactNode }[] = [
  { field: '#315F9E', title: 'You tap a photo', text: 'You, or somebody you let in, on another phone or laptop.', art: <><Dots d="M168 110H226" /><Hand photo={false} /></> },
  { field: '#7552A3', title: 'Enablit hears it', text: 'The phone or computer with your drive gets the request, wherever it is.', art: <><Dots d="M-2 110H36" /><rect x="42" y="56" width="72" height="130" rx="14" fill={INK} {...L} /><path d="M52 72h52v98H52z" fill="#E9BE4C" /><path d="M113 128h16" {...L} strokeWidth={12} /><rect x="128" y="108" width="54" height="40" rx="8" fill="#C9362B" {...L} /><circle cx="167" cy="128" r="5" fill="#E9BE4C" /><path d="M46 38q32-28 64 0" fill="none" stroke={PAPER} strokeWidth="6" strokeLinecap="round" /><Dots d="M188 110H226" /></> },
  { field: '#D7A928', title: 'The drive reads it', text: 'Only that photo. Everything else stays where it is.', art: <><Dots d="M-2 110H30M200 110H226" /><Photo x={110} y={56} s={1.5} /><rect x="34" y="78" width="152" height="108" rx="12" fill={PAPER} {...L} /><circle cx="96" cy="132" r="38" fill="#C9362B" {...L} /><circle cx="96" cy="132" r="9" fill={INK} /><path d="M166 168L122 144" {...L} strokeWidth={8} /><circle cx="166" cy="98" r="5" fill="#16834A" /></> },
  { field: '#16834A', title: 'You see it', text: 'It can pass through our service on its way to you, but we don’t keep it. The photo is still on your drive.', art: <><Dots d="M-2 110H56" /><Hand photo /></> },
];

/* ---------- Other people ---------- */
const ROLES: [string, string][] = [['Look', 'See and download files'], ['Add files', 'Also put new files on your drive'], ['Tidy up', 'Also rename, move and delete']];

const MISSING: [Weather, string, string][] = [
  ['nofolder', 'The drive comes out', 'Your files go offline. Plug it back in and your cloud comes back by itself.'],
  ['offline', 'The internet drops', 'Nobody can reach the drive for a while. Enablit keeps trying and reconnects by itself.'],
  ['off', 'You turn it off', 'Nobody can open the drive, not even you. The files stay on it, safe, until you turn it on again.'],
];

export function HowPage() {
  return (<>
    <Way />
    <section className="en-frame en-section border-b-2 border-gs-outline bg-gs-surface-2"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[12em]">Watch it once</h2>
      <p className="en-lede mt-5 mb-10 max-w-[36em] text-gs-text-2">From plugging in a pen drive to opening a photo on another laptop. <mark>These are the real apps.</mark> The files and names in them are examples, and the waiting is cut out.</p>
      <div id="film" className="scroll-mt-[calc(var(--en-nav)+24px)]"><Demo /></div>
    </div></section>
    <SetUp />

    <section className="en-frame en-section border-t-2 border-gs-outline bg-gs-surface-2"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[12em]">Then you tap a photo</h2>
      <p className="en-lede mt-5 mb-10 max-w-[36em] text-gs-text-2">While your drive is plugged in and Enablit is running, open your link on another phone or laptop, in Chrome or Safari, and type your name and password. Your folders are there. <mark>Here’s what happens next.</mark></p>
      <ol className="en-story">{STORY.map((s) => <li key={s.title}><div style={{ background: s.field }} aria-hidden><svg viewBox="0 0 220 210">{s.art}</svg></div><h3 className="en-h3">{s.title}</h3><p>{s.text}</p></li>)}</ol>
    </div></section>

    <section className="en-frame en-section border-t-2 border-gs-outline"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[12em]">Let somebody in, or send one file</h2>
      <div className="en-people mt-10">
        <div className="en-card en-tint" style={{ '--tint': 'var(--gs-tint-green)' } as CSSProperties}>
          <h3 className="en-h3">Family and friends</h3><p>Give them a name and password of their own. You choose what they may do, and you can take it back.</p>
          <ul className="en-roles">{ROLES.map(([t, d]) => <li key={t}><strong>{t}</strong><span>{d}</span></li>)}</ul>
        </div>
        <div className="en-card en-tint" style={{ '--tint': 'var(--gs-tint-mustard)' } as CSSProperties}>
          <h3 className="en-h3">Somebody else</h3><p>Make a link for a single file. They need no app and no account, and see nothing else on your drive. After an hour, a day or a week the link stops working.</p>
          <div className="en-shareshot"><img src={link('/app/share.webp')} width={1680} height={1036} loading="lazy" alt="Enablit asks how long the link to Beach 014.jpg works: 1 hour, 1 day or 7 days." /></div>
        </div>
      </div>
    </div></section>

    <section className="en-frame en-section border-t-2 border-gs-outline bg-gs-surface-2"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[13em]">It needs power, internet and the drive</h2>
      <p className="en-lede mt-5 mb-10 max-w-[36em] text-gs-text-2">It can be the phone or laptop you carry with you, or an old phone on a charger. When something is missing, the app shows it as weather, and <mark>your files stay on the drive.</mark></p>
      <ul className="en-cols !gap-y-8">{MISSING.map(([w, t, d]) => <li key={w} className="en-missing"><div style={skyVars(SKIES[w])} aria-hidden><WeatherDrawing state={w} /></div><h3 className="en-h3">{t}</h3><p>{d}</p></li>)}</ul>
      <p className="mt-12"><a href={link('/support/')} className="en-btn">Get help</a></p>
    </div></section>

    <section className="en-sky en-frame en-section border-t-2 border-gs-outline" data-sky="" style={skyVars(SKIES.on)}>
      <SkyCanvas scene="on" sky={SKIES.on} />
      <div className="en-container">
        <h2 className="en-poster en-poster-xl !text-[clamp(3rem,7.4vw,7.5rem)]">That’s all of it</h2>
        <p className="mt-7 flex flex-wrap gap-3"><a href={link('/download/')} className="en-btn en-btn-sun">Get Enablit</a><a href={link('/#faq')} className="en-btn">Good questions</a></p>
      </div>
    </section>
  </>);
}
