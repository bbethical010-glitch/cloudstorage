import { Plus } from 'lucide-react';
import { Demo } from '../components/Demo';
import { Devices } from '../components/Devices';
import { link } from '../lib/paths';
import { SkyCanvas } from '../sky/SkyCanvas';
import { SKIES, skyVars } from '../sky/skies';
import { WeatherBoard } from '../sky/WeatherBoard';
import { WeatherSymbol } from '../sky/WeatherSymbol';
import { Hero } from './Hero';
import { PlugIn } from './PlugIn';

const FAQ: [string, string][] = [
  ['Do I need to know about computers?', 'No. You plug in the drive, choose a name and a password, and tap once to turn it on. The app says every step in plain words.'],
  ['Where are my files kept?', 'On your drive, where they already are. Enablit doesn’t copy them to us. When you open one from far away, it can pass through our service on its way to you, but it isn’t kept there.'],
  ['Does the phone or computer have to stay on?', 'Yes, with Enablit running on it. That is what keeps your drive online, so it needs power and internet. It can be the one you carry with you, or an old phone on a charger.'],
  ['Does the drive have to stay at home?', 'No. Plug it in wherever you are: at home, at work or on a trip. Your link works while the drive is plugged in, Enablit is running and there is internet. Mobile data works too, but big files use a lot of it.'],
  ['What do other people need to open my files?', 'Only your link, and the name and password you give them. It opens in Chrome or Safari, so they don’t need the app. You choose who can look, add or manage.'],
  ['What happens if I pull out the drive?', 'It goes offline and the app shows thunder. Plug it back in and it carries on. A file that was on its way may have to be sent again.'],
  ['What does it cost?', 'Enablit is free for now, on Android, Mac and Windows.'],
  ['Is it a backup?', 'No. It opens the files on your drive, and doesn’t make a second copy. Keep one of anything you can’t lose.'],
];

export function Home() {
  return (<>
    <Hero />
    <section id="how" className="en-frame en-section scroll-mt-0"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[11em]">Go on, plug one in</h2>
      <p className="en-lede mt-5 mb-10 max-w-[36em] text-gs-text-2">Other ways to put a drive online are complicated. This one isn’t. Plug the drive into the phone or laptop you have with you, wherever you are. <mark>Keep it plugged in and Enablit on, and the people you let in can open it with your link.</mark></p>
      <PlugIn />
      <p className="mt-10"><a href={link('/how-it-works/')} className="en-btn">See it step by step</a></p>
    </div></section>

    <section className="en-frame en-section border-t-2 border-gs-outline"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[12em]">Watch the real thing</h2>
      <p className="en-lede mt-5 mb-10 max-w-[36em] text-gs-text-2">From plugging in a pen drive to opening a photo on another laptop. <mark>These are the real apps.</mark> The files and names in them are examples, and the waiting is cut out.</p>
      <div id="film" className="scroll-mt-[calc(var(--en-nav)+24px)]"><Demo /></div>
    </div></section>

    <section className="en-frame en-section border-t-2 border-gs-outline bg-gs-surface-2"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[12em]">If you can read the sky, you can use Enablit</h2>
      <p className="en-lede mt-5 mb-10 max-w-[36em] text-gs-text-2">No warning lights and no codes. The app shows how your drive is doing as weather. Sun is good. <mark>Thunder means look at the plug.</mark></p>
      <WeatherBoard />
    </div></section>

    <section className="en-sky en-frame en-section border-t-2 border-gs-outline max-[959px]:!pb-[240px]" data-sky="" style={skyVars({ ...SKIES.busy, field: '#7552A3', soft: '#8A68B6' })}>
      <SkyCanvas scene="umbrella" sky={SKIES.busy} rest={[.27, .86]} />
      <div className="en-container en-cols">
        <h2 className="en-poster en-poster-lg">Yours stays yours</h2>
        <div className="en-wide"><dl className="grid gap-7">
          {[['We don’t keep your files', 'They live on your drive. We only pass them along when you or your people open them.'], ['No account with us', 'Your name and password are made on your own phone or computer, and checked there.'], ['No ads, no tracking', 'Not in the app, and not on this page.']].map(([t, d]) => <div key={t}><dt className="en-h3">{t}</dt><dd className="en-lede mt-1">{d}</dd></div>)}
        </dl>
          <a href={link('/privacy/')} className="en-btn mt-7">Read the privacy promise</a></div>
      </div>
    </section>

    <section id="download" className="en-frame en-section border-t-2 border-gs-outline"><div className="en-container">
      <h2 className="en-poster en-poster-lg">Pick yours</h2>
      <p className="en-lede mt-5 mb-10 max-w-[36em] text-gs-text-2">You need Enablit only on the phone or computer the drive is plugged into. <mark>While it’s running there, your link opens on any other phone or laptop.</mark></p>
      <Devices />
    </div></section>

    <section id="faq" className="en-frame en-section !pt-0"><div className="en-container en-cols">
      <h2 className="en-poster en-poster-lg">Good questions</h2>
      <div className="en-card en-wide divide-y-2 divide-gs-outline overflow-hidden">{FAQ.map(([q, a]) => <details key={q} name="faq" className="en-faq"><summary>{q}<Plus aria-hidden className="size-6" /></summary><p className="max-w-[40em] px-5 pb-6 text-[17px] leading-relaxed">{a}</p></details>)}</div>
    </div></section>

    <section className="en-sky en-frame en-section border-t-2 border-gs-outline" data-sky="" style={skyVars(SKIES.on)}>
      <SkyCanvas scene="on" sky={SKIES.on} />
      <div className="en-container en-cols !items-center">
        <div className="en-wide"><h2 className="en-poster en-poster-xl !text-[clamp(3rem,7.4vw,7.5rem)]">There’s a drive in your drawer</h2><p className="mt-7 flex flex-wrap gap-3"><a href={link('/download/')} className="en-btn en-btn-sun">Put it online</a></p></div>
        <div className="mx-auto w-[min(360px,70%)] min-[960px]:w-full"><WeatherSymbol state="on" /></div>
      </div>
    </section>
  </>);
}
