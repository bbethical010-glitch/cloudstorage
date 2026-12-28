import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { RobotCheck } from '../components/RobotCheck';
import { SocialIcon } from '../components/SocialIcons';
import { CONTACT, REPORTS, SIGNUP } from '../config';
import { link } from '../lib/paths';
import { SkyCanvas } from '../sky/SkyCanvas';
import { SKIES, skyVars } from '../sky/skies';
import { WeatherSymbol } from '../sky/WeatherSymbol';

const DEVICES = [['android', 'Android phone'], ['windows', 'Windows laptop'], ['macos', 'Mac'], ['iphone', 'I only have an iPhone']] as const;
const WAYS = [['email', 'Email'], ['whatsapp', 'WhatsApp'], ['instagram', 'Instagram']] as const;
type Device = (typeof DEVICES)[number][0]; type Way = (typeof WAYS)[number][0];
/** Set in the dashboard. collecting: the links aren't out yet. */
type Mode = 'collecting' | 'early' | 'launched';
type State = 'idle' | 'sending' | 'sent' | 'mail' | 'contact' | 'check' | 'blocked' | 'busy' | 'failed';

/** The night of the teaser. */
const NIGHT = { ...SKIES.off, field: '#352E49', fg: '#F0F0ED', line: '#F0F0ED', cloud: '#4B4268', soft: '#4B4268' };

const Choice = ({ name, checked, onChange, children }: { name: string; checked: boolean; onChange: () => void; children: ReactNode }) => (
  <label className="en-card flex min-h-14 cursor-pointer items-center gap-3 px-4 py-3 font-head text-[17px] leading-tight font-bold has-checked:!bg-[#D7A928] has-checked:!text-[#222629] has-focus-visible:outline-3 has-focus-visible:outline-offset-3 has-focus-visible:outline-gs-focus"><input type="radio" name={name} required className="size-5 flex-none accent-[#222629]" checked={checked} onChange={onChange} />{children}</label>
);
const Mail = () => <a className="underline" href={`mailto:${CONTACT.email}`}>{CONTACT.email}</a>;

/**
 * The film of "Something is coming". Only until launch day (marketing/CORE_STRATEGY.md). The website's host always sends whole files,
 * while Safari on iPhone plays a film only from a server that also sends parts. So it is fetched once the page is up, and played from memory.
 */
function Teaser() {
  const film = useRef<HTMLVideoElement>(null); const file = link('/teaser/something-is-coming.mp4');
  useEffect(() => {
    let gone = false; let address = '';
    const swap = async () => {
      const blob = await fetch(file).then((r) => (r.ok ? r.blob() : Promise.reject(new Error('film')))); const v = film.current;
      // Already playing from the address: leave it alone.
      if (gone || !v || v.readyState > 1) return;
      const pressed = !v.paused; address = URL.createObjectURL(blob); v.src = address; if (pressed) await v.play();
    };
    void swap().catch(() => undefined);
    return () => { gone = true; if (address) URL.revokeObjectURL(address); };
  }, [file]);
  return (
    <figure className="mx-auto w-[min(270px,72%)] min-[900px]:w-[min(330px,100%)]">
      <video ref={film} controls playsInline preload="none" src={file} poster={link('/teaser/something-is-coming.webp')} width={720} height={1280} aria-describedby="teaser-text" className="block aspect-[9/16] h-auto w-full rounded-[14px] border-2 border-[#F0F0ED] bg-[#352E49]" />
      <figcaption id="teaser-text" className="mt-3 text-center text-[15px] font-medium">15 seconds, with music.<span className="sr-only"> A drawer rattles in a dark room and counts down from three. It opens, light shines out and a red pen drive rises from it. Words: Something is coming. For the drive in your drawer.</span></figcaption>
    </figure>
  );
}

/** Where people ask for their link. In the menu as "Sign up", and given out on Instagram and in messages. "Done" is only said when the service has it. */
export function GetPage() {
  const [mode, setMode] = useState<Mode>('collecting'); const [device, setDevice] = useState<Device | null>(null); const [way, setWay] = useState<Way>('email');
  const [email, setEmail] = useState(''); const [phone, setPhone] = useState('+91 '); const [state, setState] = useState<State>('idle');
  const [started, setStarted] = useState(false); const [answer, setAnswer] = useState(''); const [round, setRound] = useState(0); const done = useRef<HTMLDivElement>(null);
  const byMail = !SIGNUP.robotCheck; const launched = mode === 'launched'; const form = device !== 'iphone' && way !== 'instagram';

  // The page is built for the days before launch; after it, the dashboard's switch changes the words here as well.
  useEffect(() => {
    let gone = false;
    fetch(`${REPORTS.api}/v1/public/config`, { signal: AbortSignal.timeout(8000) }).then((r) => r.json()).then((c: { signup_mode?: Mode }) => { if (!gone && (c.signup_mode === 'early' || c.signup_mode === 'launched')) setMode(c.signup_mode); }).catch(() => undefined);
    return () => { gone = true; };
  }, []);
  useEffect(() => { if (state === 'sent') done.current?.focus(); }, [state]);

  const submit = async (e: FormEvent) => {
    e.preventDefault(); if (state === 'sending' || !form || !device) return;
    const contact = way === 'email' ? email.trim() : phone.trim();
    if (byMail) {
      window.location.href = `mailto:${CONTACT.email}?subject=${encodeURIComponent('My Enablit link')}&body=${encodeURIComponent(`Please send me my Enablit link.\n\nMy drive plugs into: ${DEVICES.find(([d]) => d === device)![1]}\nSend it by: ${way === 'email' ? 'Email' : 'WhatsApp'}, ${contact}`)}`; setState('mail'); return;
    }
    if (!answer) { setState('check'); return; }
    setState('sending');
    try {
      const res = await fetch(`${REPORTS.api}/v1/public/signups`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ device, channel: way, contact, check: answer }), signal: AbortSignal.timeout(20000) });
      const said = await res.json().catch(() => ({})) as { mode?: Mode; error?: string };
      if (res.status === 201) { if (said.mode) setMode(said.mode); setState('sent'); return; }
      setState(said.error === 'invalid_contact' ? 'contact' : res.status === 429 ? 'busy' : said.error === 'robot_check' ? 'check' : 'failed');
    } catch { setState('failed'); }
    // Each answer of the robot check works once.
    setRound((n) => n + 1);
  };
  const change = (f: () => void) => { f(); setStarted(true); if (state !== 'sending') setState('idle'); };

  const bad = 'rounded-md border-2 border-gs-error bg-gs-error-bg p-4'; const wait = 'rounded-md border-2 border-gs-warning bg-gs-warning-bg p-4';
  return (<>
    <header className="en-sky en-pagehead en-frame" data-sky="" style={skyVars(launched ? SKIES.on : NIGHT)}>
      <SkyCanvas scene={launched ? 'on' : 'off'} sky={launched ? SKIES.on : NIGHT} />
      <div className="en-container en-pagehead-grid">
        <div>
          <h1 className="en-poster en-poster-xl !text-[clamp(3.2rem,1.2rem+7.6vw,8.4rem)]">{launched ? 'Get your Enablit link' : 'Get Enablit first'}</h1>
          <p className="en-lede mt-5 max-w-[34em] font-medium">The easy way to open your pen drive or hard drive from anywhere, while your drive is plugged in and Enablit is on. Free for now.</p>
          <p className="mt-7"><a href="#sign-up" className="en-btn en-btn-sun">Send me the link</a></p>
        </div>
        {launched ? <div className="w-[min(300px,62%)] min-[900px]:w-full"><WeatherSymbol state="on" /></div> : <Teaser />}
      </div>
    </header>
    <section id="sign-up" className="en-frame en-section en-anchor"><div className="en-container en-cols">
      {state === 'sent' ? (
        <div ref={done} tabIndex={-1} role="status" className="en-card en-card-lift en-tint en-wide self-start p-8 sm:p-10" style={{ '--tint': 'var(--gs-tint-green)' } as React.CSSProperties}>
          <h2 className="en-poster en-poster-lg">{mode === 'collecting' ? 'You’re on the list' : way === 'email' ? 'It’s on its way' : 'Got it'}</h2>
          <p className="en-lede mt-4 break-words">{way === 'email'
            ? mode === 'collecting' ? <>We’ll email your link to <strong>{email.trim()}</strong> as soon as it’s ready.</> : <>Your link goes to <strong>{email.trim()}</strong> in a few minutes. Look in Spam too. Asked before? Then look for our first email.</>
            : mode === 'collecting' ? <>We’ll message <strong>{phone.trim()}</strong> on WhatsApp as soon as your link is ready.</> : <>A real person will message <strong>{phone.trim()}</strong> on WhatsApp, so it can take a day.</>}</p>
          <p className="mt-7"><button type="button" className="en-btn" onClick={() => { setState('idle'); setEmail(''); setPhone('+91 '); setRound((n) => n + 1); }}>Sign up someone else</button></p>
        </div>
      ) : (
        <form onSubmit={(e) => void submit(e)} onFocusCapture={() => setStarted(true)} className="en-wide grid max-w-[46rem] gap-8">
          <fieldset><legend className="en-h3 mb-4">Where does your drive plug in?</legend>
            <div className="grid gap-3 sm:grid-cols-2">{DEVICES.map(([d, label]) => <Choice key={d} name="device" checked={device === d} onChange={() => change(() => setDevice(d))}>{label}</Choice>)}</div>
          </fieldset>
          {device === 'iphone' ? <p role="status" className="rounded-md border-2 border-gs-info bg-gs-info-bg p-4"><strong>Your drive needs an Android phone or a laptop to plug into.</strong> While Enablit is running there, your iPhone can open your files. If you have one of them, or can borrow one, choose it above.</p> : <>
            <fieldset><legend className="en-h3 mb-4">How should we send your link?</legend>
              <div className="grid gap-3 sm:grid-cols-3">{WAYS.map(([w, label]) => <Choice key={w} name="way" checked={way === w} onChange={() => change(() => setWay(w))}>{label}</Choice>)}</div>
            </fieldset>
            {way === 'email' && <label className="grid gap-2 font-head font-bold">Your email<input key="email" className="en-field font-sans font-normal" type="email" name="email" autoComplete="email" inputMode="email" required maxLength={254} placeholder="name@example.com" value={email} onChange={(e) => change(() => setEmail(e.target.value))} />{device === 'android' && !launched && <span className="font-sans text-[15px] font-normal text-gs-text-2">Best is the one you use in the Play Store on your phone.</span>}</label>}
            {way === 'whatsapp' && <label className="grid gap-2 font-head font-bold">Your WhatsApp number<input key="phone" className="en-field font-sans font-normal" type="tel" name="tel" autoComplete="tel" inputMode="tel" required maxLength={24} pattern="\s*(\+|00)[\d\s().\-]{8,}" title="Start with + and your country, like +91 98765 43210" value={phone} onChange={(e) => change(() => setPhone(e.target.value))} /><span className="font-sans text-[15px] font-normal text-gs-text-2">With your country in front, like +91 98765 43210.</span></label>}
            {way === 'instagram' ? <div className="grid gap-5"><p className="text-[17px] leading-relaxed">Write “Enablit” to us, and tell us if your drive plugs into a phone or a laptop. {mode === 'collecting' ? 'You get your link there as soon as it’s ready.' : 'We answer with your link.'}</p>
              <div><a href={SIGNUP.instagram} target="_blank" rel="noreferrer" className="en-btn en-btn-red"><SocialIcon id="instagram" className="size-5" />Message us on Instagram</a></div></div> : <>
              {!byMail && started && <RobotCheck round={round} onAnswer={(a) => { setAnswer(a); if (a) setState((s) => s === 'check' || s === 'blocked' ? 'idle' : s); }} onBroken={() => setState((s) => s === 'sending' ? s : 'blocked')} />}
              <div aria-live="polite" className="empty:hidden">
                {state === 'contact' && <p className={bad}><strong>{way === 'email' ? 'This email address doesn’t look right.' : 'This number doesn’t look right.'}</strong> {way === 'email' ? 'Please check it for typing mistakes.' : 'It needs your country in front, like +91 98765 43210.'}</p>}
                {state === 'check' && <p className={wait}><strong>One moment.</strong> We’re still checking that you’re a person. If there is a box to tick above, tick it, then press the button again.</p>}
                {state === 'blocked' && <p className={bad}><strong>We couldn’t check that you’re a person.</strong> Reload the page and try again, or write to <Mail />.</p>}
                {state === 'busy' && <p className={wait}><strong>Not sent. Please try again later.</strong> A lot of people signed up just now. What you wrote is still here.</p>}
                {state === 'failed' && <p className={bad}><strong>That didn’t work.</strong> What you wrote is still here: try again, or write to <Mail />.</p>}
                {state === 'mail' && <p className="rounded-md border-2 border-gs-info bg-gs-info-bg p-4"><strong>One more step: press Send in your email app.</strong> Nothing opened? Write to <Mail /> and tell us what your drive plugs into.</p>}
              </div>
              <div><button type="submit" className="en-btn en-btn-red" disabled={state === 'sending'}>{state === 'sending' ? 'Sending' : byMail ? 'Ask for it by email' : way === 'email' ? 'Send me the link' : 'Send it to me on WhatsApp'}</button>
                <p className="mt-5 text-[15px] leading-relaxed text-gs-text-2">{way === 'email' ? 'We use your email only to send your link and help you get started.' : 'We message you on WhatsApp only to send your link and help you get started.'} Under 18? Ask a parent or guardian first. <a className="underline underline-offset-4" href={link('/privacy/#sign-up')}>Privacy policy</a></p></div>
            </>}
          </>}
        </form>
      )}
      <aside className="grid content-start gap-8 text-[17px] leading-relaxed">
        <div><h2 className="en-h3">No complicated setup</h2><p className="mt-2 text-gs-text-2">Plug it in. Pick a folder. Turn it on. That’s all.</p></div>
        <div><h2 className="en-h3">Your files stay on your drive</h2><p className="mt-2 text-gs-text-2">We don’t keep a copy. So keep a second copy of anything you can’t lose.</p></div>
        <div><h2 className="en-h3">What it works with</h2><p className="mt-2 text-gs-text-2">Pen drives, hard drives, SSDs and memory cards. For Android, Mac and Windows.</p></div>
      </aside>
    </div></section>
  </>);
}
